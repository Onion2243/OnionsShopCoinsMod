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
import net.minecraft.world.level.Level;

final class OneTimeBounties {
    record Quest(BountyDefinition definition, List<ItemStack> requirements, List<ItemStack> rewards) {
        BountyView.Request row() {
            return new BountyView.Request(definition.title(), requirements.getFirst(), requirements.getFirst().getCount(),
                    definition.coins(), false, false, BountyView.Action.NONE, rewards)
                    .withRequirements("quest/" + definition.id(), requirements, List.of());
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
            var requirements = resolveRequirements(player.level(), definition);
            var rewards = BountyRewards.resolve(player.level(), definition.rewards());
            if (!requirements.isEmpty() && rewards.size() == definition.rewards().size()) {
                quests.add(new Quest(definition, requirements, rewards));
            }
        }
        return List.copyOf(quests);
    }

    static List<ItemStack> resolveRequirements(Level level, BountyDefinition definition) {
        List<ItemStack> requirements = new ArrayList<>();
        for (var row : definition.requirements()) {
            var item = BuiltInRegistries.ITEM.get(row.item());
            if (item == Items.AIR || !item.isEnabled(level.enabledFeatures())) {
                return List.of();
            }
            ItemStack stack = new ItemStack(item, row.quantity());
            if (row.quantity() > BountyView.maxQuantity(stack)) {
                return List.of();
            }
            requirements.add(stack);
        }
        return List.copyOf(requirements);
    }

    static Component turnIn(ServerPlayer player, Quest quoted) {
        TicketAccounts accounts = TicketAccounts.get(player);
        var definition = quoted.definition();
        boolean stillAvailable = available(player, accounts, KioskSettings.bountyOptions()).stream()
                .anyMatch(quest -> quest.definition().equals(definition));
        if (!stillAvailable) {
            return BountyBoard.message("stale");
        }
        if (definition.coins() > Long.MAX_VALUE - accounts.balance(player.getUUID())) {
            return TicketMachine.message("balance_limit");
        }
        ItemStack missing = BountyInventory.missing(player, quoted.requirements());
        if (!missing.isEmpty()) {
            return BountyBoard.message("missing", missing.getCount(), missing.getHoverName());
        }
        if (!BountyInventory.exchange(player, quoted.requirements(), quoted.rewards())) {
            return BountyBoard.message("reward_space");
        }
        accounts.completeQuest(player, definition.id(), definition.title(),
                quoted.requirements().stream().mapToInt(ItemStack::getCount).sum(), definition.coins());
        return BountyBoard.rewardMessage(definition.coins(), quoted.rewards());
    }
}
