package com.onion.onionshopcoins;

import com.onion.onionshopcoins.client.ShopCoinsConfigScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = OnionsShopCoins.MODID, dist = Dist.CLIENT)
public class OnionsShopCoinsClient {
    public OnionsShopCoinsClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ShopCoinsConfigScreen(parent));
    }
}
