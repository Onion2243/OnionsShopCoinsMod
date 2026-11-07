package com.onion.onionshopcoins.ticket;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.List;

final class BountyInventory {
    private BountyInventory() {}

    static int collect(ServerPlayer player, ItemStack item, int remaining) {
        var inventory = player.getInventory();
        int maximum = Math.min(item.getMaxStackSize(), inventory.getMaxStackSize());
        for (int slot = 0; slot < inventory.items.size() && remaining > 0; slot++) {
            ItemStack stack = inventory.items.get(slot);
            if (stack.isEmpty() || matches(stack, item)) {
                int amount = Math.min(remaining, maximum - stack.getCount());
                if (amount > 0) {
                    inventory.setItem(slot, item.copyWithCount(stack.getCount() + amount));
                    remaining -= amount;
                }
            }
        }
        inventory.setChanged();
        return remaining;
    }

    static boolean matches(ItemStack stack, ItemStack wanted) {
        return !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, wanted);
    }

    static int availableItems(ServerPlayer player, ItemStack wanted) {
        return player.getInventory().items.stream().filter(stack -> matches(stack, wanted))
                .mapToInt(ItemStack::getCount).sum();
    }

    // Simulate both sides before consuming the requested items or paying rewards.
    static boolean exchange(ServerPlayer player, ItemStack wanted, int remaining, List<ItemStack> rewards) {
        return exchange(player, List.of(wanted.copyWithCount(remaining)), rewards);
    }

    static ItemStack missing(ServerPlayer player, List<ItemStack> requirements) {
        return requirements.stream().filter(item -> availableItems(player, item) < item.getCount())
                .findFirst().orElse(ItemStack.EMPTY);
    }

    static boolean exchange(ServerPlayer player, List<ItemStack> requirements, List<ItemStack> rewards) {
        var inventory = player.getInventory();
        var slots = TicketMachine.copySlots(inventory);
        for (ItemStack wanted : requirements) {
            int remaining = wanted.getCount();
            for (ItemStack stack : slots) {
                if (matches(stack, wanted)) {
                    int removed = Math.min(remaining, stack.getCount());
                    stack.shrink(removed);
                    remaining -= removed;
                }
            }
            if (remaining != 0) {
                return false;
            }
        }
        for (ItemStack reward : rewards) {
            if (TicketMachine.insert(slots, inventory, reward) != 0) {
                return false;
            }
        }
        TicketMachine.applySlots(inventory, slots);
        return true;
    }

    static void consume(ServerPlayer player, ItemStack wanted, int remaining) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.items.size() && remaining > 0; slot++) {
            ItemStack stack = inventory.items.get(slot);
            if (matches(stack, wanted)) {
                int removed = Math.min(stack.getCount(), remaining);
                inventory.removeItem(slot, removed);
                remaining -= removed;
            }
        }
        inventory.setChanged();
    }
}
