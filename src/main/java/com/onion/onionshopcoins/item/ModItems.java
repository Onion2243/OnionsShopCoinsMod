package com.onion.onionshopcoins.item;

import com.onion.onionshopcoins.OnionsShopCoins;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {

    // Item Class That Allows For The Basic Creation Of Items
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OnionsShopCoins.MODID);

    public static final DeferredItem<Item> COIN_VALUE_ONE = ITEMS.register("coin_value_one",
            () -> new Item(new Item.Properties()));

    // Class To Register All Items
    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
