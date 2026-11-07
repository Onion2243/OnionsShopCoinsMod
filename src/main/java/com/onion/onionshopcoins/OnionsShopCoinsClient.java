package com.onion.onionshopcoins;

import com.onion.onionshopcoins.client.ShopCoinsConfigScreen;
import com.onion.onionshopcoins.client.BountyHud;
import com.onion.onionshopcoins.compat.ShopCoinsPonderPlugin;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = OnionsShopCoins.MODID, dist = Dist.CLIENT)
public class OnionsShopCoinsClient {
    public OnionsShopCoinsClient(ModContainer container) {
        NeoForge.EVENT_BUS.addListener(BountyHud::render);
        NeoForge.EVENT_BUS.addListener(BountyHud::logout);
        NeoForge.EVENT_BUS.addListener(ShopCoinsPonderPlugin::skipPonderOpeningTransition);
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ShopCoinsConfigScreen(parent));
    }
}
