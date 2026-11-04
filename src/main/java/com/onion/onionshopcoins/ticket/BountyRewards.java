package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings.ItemReward;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class BountyRewards {
    private BountyRewards() {}

    static List<ItemStack> resolve(ServerPlayer player, List<ItemReward> rewards) {
        List<ItemStack> items = new ArrayList<>();
        for (ItemReward reward : rewards) {
            var item = BuiltInRegistries.ITEM.get(reward.item());
            if (item == Items.AIR || !item.isEnabled(player.level().enabledFeatures())) {
                return List.of();
            }
            items.add(new ItemStack(item, reward.count()));
        }
        return List.copyOf(items);
    }

    public static Component describe(List<ItemStack> rewards) {
        MutableComponent label = Component.empty();
        for (ItemStack reward : rewards) {
            if (!label.getSiblings().isEmpty()) {
                label.append(", ");
            }
            label.append(BountyBoard.message("requested_item", reward.getCount(), reward.getHoverName()));
        }
        return label;
    }
}
