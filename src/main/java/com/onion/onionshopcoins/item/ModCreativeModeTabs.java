package com.onion.onionshopcoins.item;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.ticket.TicketBlocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModCreativeModeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TAB =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, OnionsShopCoins.MODID);

    public static final Supplier<CreativeModeTab> ONIONS_SHOP_COINS_TAB = CREATIVE_MODE_TAB.register("onions_shop_coins_tab",
            () -> CreativeModeTab.builder().icon(() -> new ItemStack(ModItems.COIN_VALUE_ONE.get()))
                    .title(Component.translatable("creativetab.onionsshopcoins.onions_shop_coins_tab"))
                    .displayItems(((itemDisplayParameters, output) -> {

                        output.accept(ModItems.COIN_VALUE_ONE);
                        output.accept(ModItems.COIN_VALUE_FIVE);
                        output.accept(ModItems.COIN_VALUE_TEN);
                        output.accept(ModItems.COIN_VALUE_FIFTY);
                        output.accept(ModItems.COIN_VALUE_100);
                        output.accept(ModItems.COIN_VALUE_200);
                        output.accept(ModItems.COIN_POUCH);
                        output.accept(TicketBlocks.BASE.get());
                        output.accept(TicketBlocks.TERMINAL.get());
                        output.accept(TicketBlocks.CHUTE.get());
                        output.accept(TicketBlocks.BOUNTY_BOARD.get());


                    })).build());

    public static void register(IEventBus eventBus) {
        CREATIVE_MODE_TAB.register(eventBus);
    }
}
