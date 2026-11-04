package com.onion.onionshopcoins.item;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import java.util.List;

public final class CoinPouchItem extends Item {
    private static final String COINS = "onionsshopcoins_balance";

    public CoinPouchItem(Properties properties) {
        super(properties);
    }

    public static long balance(ItemStack pouch) {
        return Math.max(0, pouch.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getLong(COINS));
    }

    public static void setBalance(ItemStack pouch, long amount) {
        CustomData.update(DataComponents.CUSTOM_DATA, pouch, tag -> tag.putLong(COINS, amount));
    }

    // All six physical denominations retain their face value inside the pouch.
    public static int coinValue(ItemStack stack) {
        if (stack.is(ModItems.COIN_VALUE_200.get())) return 200;
        if (stack.is(ModItems.COIN_VALUE_100.get())) return 100;
        if (stack.is(ModItems.COIN_VALUE_FIFTY.get())) return 50;
        if (stack.is(ModItems.COIN_VALUE_TEN.get())) return 10;
        if (stack.is(ModItems.COIN_VALUE_FIVE.get())) return 5;
        return stack.is(ModItems.COIN_VALUE_ONE.get()) ? 1 : 0;
    }

    public static void pickUpCoins(ItemEntityPickupEvent.Pre event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || player.isSpectator() || event.canPickup().isFalse()) {
            return;
        }
        var entity = event.getItemEntity();
        if (entity.hasPickUpDelay() || (entity.getTarget() != null && !entity.getTarget().equals(player.getUUID()))) {
            return;
        }
        ItemStack coins = entity.getItem();
        int value = coinValue(coins);
        if (value == 0) {
            return;
        }
        ItemStack pouch = player.getOffhandItem();
        if (!pouch.is(ModItems.COIN_POUCH.get())) {
            pouch = player.getInventory().items.stream().filter(stack -> stack.is(ModItems.COIN_POUCH.get()))
                    .findFirst().orElse(ItemStack.EMPTY);
        }
        if (pouch.isEmpty()) {
            return;
        }
        long balance = balance(pouch);
        int count = coins.getCount();
        long amount = (long) count * value;
        if (amount > Long.MAX_VALUE - balance) {
            return;
        }
        setBalance(pouch, balance + amount);
        player.getInventory().setChanged();
        event.setCanPickup(TriState.FALSE);
        player.take(entity, count);
        player.awardStat(Stats.ITEM_PICKED_UP.get(coins.getItem()), count);
        player.onItemPickup(entity);
        entity.discard();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.onionsshopcoins.coin_pouch.balance", balance(stack)));
        tooltip.add(Component.translatable("item.onionsshopcoins.coin_pouch.hint"));
    }
}
