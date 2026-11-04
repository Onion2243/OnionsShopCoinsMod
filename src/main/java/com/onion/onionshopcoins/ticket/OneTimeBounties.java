package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.KioskSettings.BountyDefinition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class OneTimeBounties {
    record Quest(BountyDefinition definition, ItemStack item, List<ItemStack> rewards) {
        BountyView.Request row() {
            return new BountyView.Request(definition.title(), item, definition.quantity(), 0,
                    false, false, BountyView.Action.NONE, rewards);
        }
    }

    private OneTimeBounties() {}

    static List<Quest> available(ServerPlayer player, TicketAccounts accounts, KioskSettings.BountyOptions settings) {
        var completed = accounts.completedQuests(player.getUUID());
        List<Quest> quests = new ArrayList<>();
        for (BountyDefinition definition : settings.oneTimeBounties()) {
            if (completed.contains(definition.id()) || !completed.containsAll(definition.dependencies())) {
                continue;
            }
            var item = BuiltInRegistries.ITEM.get(definition.item());
            if (item != Items.AIR && item.isEnabled(player.level().enabledFeatures())) {
                ItemStack sample = new ItemStack(item);
                var rewards = BountyRewards.resolve(player, definition.rewards());
                if (definition.quantity() <= BountyView.maxQuantity(sample) && !rewards.isEmpty()) {
                    quests.add(new Quest(definition, sample, rewards));
                }
            }
        }
        return List.copyOf(quests);
    }

    static Component turnIn(ServerPlayer player, Quest quoted) {
        TicketAccounts accounts = TicketAccounts.get(player);
        var definition = quoted.definition();
        boolean stillAvailable = available(player, accounts, KioskSettings.bountyOptions()).stream()
                .anyMatch(quest -> quest.definition().equals(definition));
        if (!stillAvailable) {
            return BountyBoard.message("stale");
        }
        if (BountyInventory.availableItems(player, quoted.item()) < definition.quantity()) {
            return BountyBoard.message("missing", definition.quantity(), quoted.item().getHoverName());
        }
        if (!BountyInventory.exchange(player, quoted.item(), definition.quantity(), quoted.rewards())) {
            return BountyBoard.message("reward_space");
        }
        accounts.completeQuest(player, definition.id(), definition.title(), definition.quantity());
        return BountyBoard.message("complete_items");
    }
}
