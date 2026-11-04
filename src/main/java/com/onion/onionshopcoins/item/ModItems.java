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

    public static final DeferredItem<Item> COIN_VALUE_FIVE = ITEMS.register("coin_value_five",
            () -> new Item(new Item.Properties()));

    public static final DeferredItem<Item> COIN_VALUE_TEN = ITEMS.register("coin_value_ten",
            () -> new Item(new Item.Properties()));

    public static final DeferredItem<Item> COIN_VALUE_FIFTY = ITEMS.register("coin_value_fifty",
            () -> new Item(new Item.Properties()));

    public static final DeferredItem<Item> COIN_VALUE_100 = ITEMS.register("coin_value_100",
            () -> new Item(new Item.Properties()));

    public static final DeferredItem<Item> COIN_VALUE_200 = ITEMS.register("coin_value_200",
            () -> new Item(new Item.Properties()));

    // Stores loose coins as a single balance.
    public static final DeferredItem<Item> COIN_POUCH = ITEMS.register("coin_pouch",
            () -> new CoinPouchItem(new Item.Properties().stacksTo(1)));

    // Class To Register All Items
    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
