package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.OnionsShopCoins;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

final class CreateBountyDelivery {
    private static final String LOGISTICS = "com.simibubi.create.content.logistics.";
    private static final String LINKS = LOGISTICS + "packagerLink.";
    private static boolean warned;

    enum Result { SENT, NO_LINK, FORBIDDEN, NO_STOCK, UNAVAILABLE }

    private CreateBountyDelivery() {}

    static String address(BlockPos board) {
        return "bounty-" + board.getX() + "-" + board.getY() + "-" + board.getZ();
    }

    static Result request(ServerPlayer player, BlockPos input, List<ItemStack> demand, String address) {
        if (!ModList.get().isLoaded("create")) {
            return Result.NO_LINK;
        }
        try {
            var level = player.serverLevel();
            Class<?> linkClass = Class.forName(LINKS + "PackagerLinkBlockEntity");
            Object link = null;
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = input.relative(direction);
                if (level.isLoaded(neighbor) && linkClass.isInstance(level.getBlockEntity(neighbor))) {
                    link = level.getBlockEntity(neighbor);
                    break;
                }
            }
            if (link == null) {
                return Result.NO_LINK;
            }
            Object behavior = linkClass.getField("behaviour").get(link);
            Class<?> behaviorClass = Class.forName(LINKS + "LogisticallyLinkedBehaviour");
            if (!(boolean) behaviorClass.getMethod("mayInteract", Player.class).invoke(behavior, player)) {
                return Result.FORBIDDEN;
            }
            UUID frequency = (UUID) behaviorClass.getField("freqId").get(behavior);
            Class<?> manager = Class.forName(LINKS + "LogisticsManager");
            Object stock = manager.getMethod("getSummaryOfNetwork", UUID.class, boolean.class)
                    .invoke(null, frequency, true);
            var countOf = stock.getClass().getMethod("getCountOf", ItemStack.class);
            Class<?> stackClass = Class.forName(LOGISTICS + "BigItemStack");
            var stackConstructor = stackClass.getConstructor(ItemStack.class, int.class);
            List<Object> lines = new ArrayList<>();
            for (ItemStack item : demand) {
                if ((int) countOf.invoke(stock, item) < item.getCount()) {
                    return Result.NO_STOCK;
                }
                lines.add(stackConstructor.newInstance(item.copyWithCount(1), item.getCount()));
            }
            Class<?> orderClass = Class.forName(LOGISTICS + "stockTicker.PackageOrderWithCrafts");
            Object order = orderClass.getMethod("simple", List.class).invoke(null, lines);
            Class<?> requestType = Class.forName(LINKS + "LogisticallyLinkedBehaviour$RequestType");
            Class<?> identifiedInventory = Class.forName(LOGISTICS + "packager.IdentifiedInventory");
            boolean sent = (boolean) manager.getMethod("broadcastPackageRequest", UUID.class, requestType,
                            orderClass, identifiedInventory, String.class)
                    .invoke(null, frequency, requestType.getField("PLAYER").get(null), order, null, address);
            return sent ? Result.SENT : Result.UNAVAILABLE;
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not send a bounty order to Create logistics", error);
                warned = true;
            }
            return Result.UNAVAILABLE;
        }
    }
}
