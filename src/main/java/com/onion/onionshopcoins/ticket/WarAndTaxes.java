package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.OnionsShopCoins;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

final class WarAndTaxes {
    private static boolean warned;

    static boolean coinsEnabled(ServerPlayer player) {
        if (!ModList.get().isLoaded("minecolonytax") || player.serverLevel().getServer().getCommands()
                .getDispatcher().getRoot().getChild("claimtax") == null) {
            return false;
        }

        try {
            Class<?> config = Class.forName("net.machiavelli.minecolonytax.TaxConfig");
            return Boolean.FALSE.equals(config.getMethod("isSDMShopConversionEnabled").invoke(null))
                    && "onionsshopcoins:coin_value_one".equals(config.getMethod("getCurrencyItemName").invoke(null));
        } catch (ReflectiveOperationException | LinkageError e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not read War 'N Taxes currency settings", e);
                warned = true;
            }
            return false;
        }
    }
}
