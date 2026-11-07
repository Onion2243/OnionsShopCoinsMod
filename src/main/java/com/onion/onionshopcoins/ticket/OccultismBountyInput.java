package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.OnionsShopCoins;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.IItemHandler;

final class OccultismBountyInput {
    private static final String BLOCK_ENTITIES = "com.klikli_dev.occultism.common.blockentity.";
    private static boolean warned;

    private OccultismBountyInput() {}

    static IItemHandler inventory(ServerLevel level, BlockPos pos) {
        if (!ModList.get().isLoaded("occultism")) {
            return null;
        }
        var tile = level.getBlockEntity(pos);
        if (tile == null || !tile.getClass().getName().equals(BLOCK_ENTITIES + "StableWormholeBlockEntity")) {
            return null;
        }
        try {
            // The wormhole resolves its controller only while the linked storage is loaded.
            Object controller = tile.getClass().getMethod("getLinkedStorageController").invoke(tile);
            if (controller != null && Class.forName(BLOCK_ENTITIES + "StorageControllerBlockEntity").isInstance(controller)) {
                return (IItemHandler) controller.getClass().getField("itemStackHandler").get(controller);
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not read the Occultism Wormhole bounty input", error);
                warned = true;
            }
        }
        return null;
    }
}
