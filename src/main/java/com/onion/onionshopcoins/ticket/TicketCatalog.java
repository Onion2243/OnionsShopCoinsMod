package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class TicketCatalog {
    record Visit(Component name, int daysLeft, List<TicketMachine.Offer> offers) {}

    record Shop(List<TicketMachine.Offer> offers, Map<ResourceLocation, Long> remaining, long totalRemaining) {}

    // The active traveling merchant and shared stock

    static Visit merchant(ServerPlayer player) {
        var options = KioskSettings.settings().merchants();
        if (options.rotation().isEmpty()) {
            return new Visit(Component.empty(), 0, List.of());
        }
        long day = BountyBoard.day(player);
        int duration = options.daysPerVisit();
        long period = Math.floorDiv(day, duration);
        var merchant = options.rotation().get(Math.floorMod(period, options.rotation().size()));
        String visit = duration + "/" + period + "/" + merchant.id();
        Component name = Component.literal(merchant.name());
        var accounts = TicketAccounts.get(player);
        List<TicketMachine.Offer> offers = new ArrayList<>();
        for (var entry : merchant.offers()) {
            Item item = BuiltInRegistries.ITEM.get(entry.item());
            if (item == Items.AIR || !item.isEnabled(player.level().enabledFeatures())) {
                continue;
            }
            long left = entry.stock() == 0 ? Long.MAX_VALUE
                    : Math.max(0, entry.stock() - accounts.merchantSold(visit, entry.item()));
            int sets = (int) Math.min(TicketMachine.MAX_SETS, left / entry.quantity());
            offers.add(new TicketMachine.Offer("merchant/" + visit + "/" + entry.item(), name,
                    new ItemStack(item, entry.quantity()), entry.price(), null, sets, visit, left == Long.MAX_VALUE ? -1 : (int) left));
        }
        return new Visit(name, duration - Math.floorMod(day, duration), List.copyOf(offers));
    }

    // Daily purchase limits shared by the Shop view and cart checkout

    private static Map<ResourceLocation, Long> remaining(ServerPlayer player, List<KioskSettings.ShopOffer> rows) {
        Map<ResourceLocation, Long> limits = new HashMap<>();
        for (var row : rows) {
            if (row.dailyLimit() > 0) {
                limits.merge(row.item(), (long) row.dailyLimit(), Math::min);
            }
        }
        TicketAccounts accounts = TicketAccounts.get(player);
        limits.replaceAll((item, limit) -> Math.max(0, limit - accounts.purchasedToday(player, item)));
        return limits;
    }

    // Buyback limits include both inventory and the daily sell quota.

    static List<TicketMachine.Offer> buyback(ServerPlayer player) {
        var accounts = TicketAccounts.get(player);
        List<TicketMachine.Offer> offers = new ArrayList<>();
        for (var entry : KioskSettings.settings().buyback()) {
            Item item = BuiltInRegistries.ITEM.get(entry.item());
            if (item == Items.AIR || !item.isEnabled(player.level().enabledFeatures())) {
                continue;
            }
            ItemStack sample = new ItemStack(item);
            int remaining = entry.dailyLimit() == 0 ? -1
                    : (int) Math.max(0, entry.dailyLimit() - accounts.soldToday(player, entry.item()));
            int maximum = Math.min(BountyView.MAX_QUANTITY, BountyInventory.availableItems(player, sample));
            if (remaining >= 0) {
                maximum = Math.min(maximum, remaining);
            }
            offers.add(new TicketMachine.Offer("buyback/" + entry.item(), TicketMachine.message("buyback_tab"),
                    sample, entry.payout(), null, maximum, "", remaining));
        }
        return offers;
    }

    // Build the Shop and its remaining limits from the same settings snapshot.

    static Shop shop(ServerPlayer player) {
        List<TicketMachine.Offer> offers = new ArrayList<>();
        var settings = KioskSettings.settings();
        var rows = settings.offers();
        var remaining = remaining(player, rows);
        long totalRemaining = settings.dailyShopLimit() == 0 ? Long.MAX_VALUE
                : Math.max(0, settings.dailyShopLimit() - TicketAccounts.get(player).purchasedToday(player));
        for (var entry : rows) {
            Item item = BuiltInRegistries.ITEM.get(entry.item());
            if (item != Items.AIR) {
                offers.add(new TicketMachine.Offer("catalog/" + entry.item(), TicketMachine.message("catalog"),
                        new ItemStack(item, entry.quantity()), entry.price(), null,
                        (int) Math.min(TicketMachine.MAX_SETS,
                                Math.min(totalRemaining, remaining.getOrDefault(entry.item(), Long.MAX_VALUE))
                                        / entry.quantity()),
                        "", entry.quantity()));
            }
        }
        return new Shop(offers, remaining, totalRemaining);
    }
}
