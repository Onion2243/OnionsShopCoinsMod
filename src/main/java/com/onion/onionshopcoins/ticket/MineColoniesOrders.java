package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.OnionsShopCoins;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

final class MineColoniesOrders {
    private static boolean warned;

    static boolean isPostbox(ServerLevel level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())
                .equals(ResourceLocation.fromNamespaceAndPath("minecolonies", "blockpostbox"));
    }

    // Use the postbox as the courier's native destination and respect colony hut access.
    static IItemHandler bountyPostbox(ServerLevel level, BlockPos pos, UUID owner) {
        Object tile = level.getBlockEntity(pos);
        if (tile == null) {
            return null;
        }
        try {
            Object colony = call(tile, "getColony");
            if (colony == null) {
                return null;
            }
            Object permissions = call(colony, "getPermissions");
            Class<?> type = Class.forName("com.minecolonies.api.colony.permissions.IPermissions");
            Class<?> action = Class.forName("com.minecolonies.api.colony.permissions.Action");
            Class<?> rankType = Class.forName("com.minecolonies.api.colony.permissions.Rank");
            Object rank = type.getMethod("getRank", UUID.class).invoke(permissions, owner);
            if (!(boolean) type.getMethod("hasPermission", rankType, action)
                    .invoke(permissions, rank, action.getField("ACCESS_HUTS").get(null))) {
                return null;
            }
            return (IItemHandler) tile.getClass().getMethod("getItemHandlerCap", Direction.class)
                    .invoke(tile, (Direction) null);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not access the MineColonies bounty postbox", error);
                warned = true;
            }
            return null;
        }
    }

    static int requestBountySupplies(ServerLevel level, BlockPos input, List<ItemStack> demand) {
        int requested = 0;
        try {
            Object tile = level.getBlockEntity(input);
            Object postbox = tile == null ? null : call(tile, "getBuilding");
            if (postbox == null) {
                return -1;
            }
            Class<?> requestable = Class.forName("com.minecolonies.api.colony.requestsystem.requestable.IRequestable");
            Class<?> stackType = Class.forName("com.minecolonies.api.colony.requestsystem.requestable.Stack");
            Class<?> requestType = Class.forName("com.minecolonies.api.colony.requestsystem.request.IRequest");
            var stackConstructor = stackType.getConstructor(ItemStack.class, int.class, int.class);
            var create = postbox.getClass().getMethod("createRequest", requestable, boolean.class);
            var open = (Collection<?>) postbox.getClass().getMethod("getOpenRequests", int.class).invoke(postbox, -1);
            for (ItemStack item : demand) {
                int missing = item.getCount();
                for (Object request : open) {
                    Object value = requestType.getMethod("getRequest").invoke(request);
                    if (stackType.isInstance(value) && (boolean) stackType.getMethod("matches", ItemStack.class)
                            .invoke(value, item)) {
                        missing = Math.max(0, missing - (int) stackType.getMethod("getCount").invoke(value));
                    }
                }
                if (missing > 0) {
                    Object stack = stackConstructor.newInstance(item.copyWithCount(1), missing, missing);
                    if (create.invoke(postbox, stack, false) != null) {
                        requested += missing;
                    }
                }
            }
            return requested;
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not submit bounty supplies to the MineColonies Postbox", error);
                warned = true;
            }
            return requested > 0 ? requested : -1;
        }
    }

    static List<TicketMachine.Offer> offers(ServerPlayer player, BlockPos terminal) {
        if (!ModList.get().isLoaded("minecolonies")) {
            return List.of();
        }
        var settings = KioskSettings.settings().colony();
        if (!settings.buildingOrders()) {
            return List.of();
        }
        try {
            return readOffers(player, terminal, settings, null);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not read MineColonies building orders", e);
                warned = true;
            }
            return List.of();
        }
    }

    static List<net.minecraft.world.entity.LivingEntity> colonyCitizens(ServerPlayer player, BlockPos board) {
        if (!ModList.get().isLoaded("minecolonies")) {
            return List.of();
        }
        try {
            Class<?> managerType = Class.forName("com.minecolonies.api.colony.IColonyManager");
            Object colony = managerType.getMethod("getColonyByPosFromWorld", Level.class, BlockPos.class)
                    .invoke(managerType.getMethod("getInstance").invoke(null), player.level(), board);
            if (colony == null || !canAccess(colony, player)) {
                return List.of();
            }
            List<net.minecraft.world.entity.LivingEntity> citizens = new ArrayList<>();
            for (Object data : (List<?>) call(call(colony, "getCitizenManager"), "getCitizens")) {
                var entity = ((java.util.Optional<?>) call(data, "getEntity")).orElse(null);
                if (entity instanceof net.minecraft.world.entity.LivingEntity citizen && citizen.isAlive()
                        && citizen.level() == player.level()) {
                    citizens.add(citizen);
                }
            }
            return citizens;
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not find citizens for the bounty board", e);
                warned = true;
            }
            return List.of();
        }
    }

    static List<TicketMachine.Offer> citizenOffers(ServerPlayer player, BlockPos board,
                                                   net.minecraft.world.entity.LivingEntity citizen) {
        if (!ModList.get().isLoaded("minecolonies") || !BuiltInRegistries.ENTITY_TYPE.getKey(citizen.getType())
                .getNamespace().equals("minecolonies")) {
            return List.of();
        }
        try {
            Object data = call(citizen, "getCitizenData");
            Object work = data == null ? null : call(data, "getWorkBuilding");
            if (work == null || !Class.forName("com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder")
                    .isInstance(work)) {
                return List.of();
            }
            BlockPos hut = (BlockPos) call(work, "getPosition");
            var settings = KioskSettings.settings().colony();
            return settings.buildingOrders() ? readOffers(player, board, settings, hut) : List.of();
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not read MineColonies citizen bounties", e);
                warned = true;
            }
            return List.of();
        }
    }

    // Keep the optional integration independent of MineColonies at class loading and build time.
    private static List<TicketMachine.Offer> readOffers(ServerPlayer player, BlockPos terminal, KioskSettings.ColonyOptions settings, BlockPos builderFilter)
            throws ReflectiveOperationException {
        Class<?> managerType = Class.forName("com.minecolonies.api.colony.IColonyManager");
        Object manager = managerType.getMethod("getInstance").invoke(null);
        Object colony = managerType.getMethod("getColonyByPosFromWorld", Level.class, BlockPos.class)
                .invoke(manager, player.level(), terminal);
        if (colony == null || !canAccess(colony, player)) {
            return List.of();
        }

        Object buildings = call(call(colony, "getServerBuildingManager"), "getBuildings");
        BlockPos scrollTarget = builderFilter == null ? scrollTarget(player.getMainHandItem()) : builderFilter;
        Class<?> builderType = Class.forName("com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder");
        Map<ResourceLocation, Integer> overrides = settings.prices();

        List<TicketMachine.Offer> offers = new ArrayList<>();
        for (var building : ((Map<?, ?>) buildings).entrySet()) {
            Object builder = building.getValue();
            BlockPos hutPos = (BlockPos) building.getKey();
            if (scrollTarget != null && !scrollTarget.equals(hutPos)) {
                continue;
            }
            if (!builderType.isInstance(builder) || !(boolean) call(builder, "hasWorkOrder")) {
                continue;
            }
            Object order = call(builder, "getWorkOrder");
            if (order == null) {
                continue;
            }
            BlockPos target = (BlockPos) call(order, "getLocation");
            Component group = TicketMachine.message("colony_order", call(order, "getDisplayName"),
                    target.toShortString());
            String prefix = "colony/" + call(colony, "getID") + "/" + building.getKey() + "/"
                    + call(order, "getID") + "/";
            IItemHandler inventory = player.level().isLoaded(hutPos) ? builderInventory(builder) : null;
            Map<?, ?> resources = (Map<?, ?>) call(builder, "getNeededResources");
            for (var entry : resources.entrySet()) {
                Object resource = entry.getValue();
                ItemStack stack = (ItemStack) call(resource, "getItemStack");
                int needed = (int) call(resource, "getAmount") - stocked(inventory, stack);
                if (stack.isEmpty() || needed <= 0) {
                    continue;
                }
                int unitPrice = unitPrice(stack, overrides);
                int quantity = Math.min(needed, stack.getMaxStackSize());
                offers.add(new TicketMachine.Offer(prefix + entry.getKey(), group,
                            stack.copyWithCount(quantity), (long) quantity * unitPrice, inventory, unitPrice == 0 ? 0 : Math.min(TicketMachine.MAX_SETS, needed / quantity), prefix, needed));
            }
        }
        offers.sort(Comparator.comparing(TicketMachine.Offer::key));
        return offers;
    }

    // A bound Resource Scroll narrows the import to its builder in this colony.
    private static BlockPos scrollTarget(ItemStack stack) throws ReflectiveOperationException {
        if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(
                ResourceLocation.fromNamespaceAndPath("minecolonies", "resourcescroll"))) {
            return null;
        }
        Class<?> type = Class.forName("com.minecolonies.api.items.component.BuildingId");
        Object id = type.getMethod("readFromItemStack", ItemStack.class).invoke(null, stack);
        return (boolean) call(id, "hasId") ? (BlockPos) call(id, "id") : null;
    }

    // Paid player orders can be handed off to the colony's warehouse for its native couriers.
    static Object warehouse(ServerPlayer player, BlockPos chute) {
        if (!ModList.get().isLoaded("minecolonies")) {
            return null;
        }
        try {
            Class<?> managerType = Class.forName("com.minecolonies.api.colony.IColonyManager");
            Object colony = managerType.getMethod("getColonyByPosFromWorld", Level.class, BlockPos.class)
                    .invoke(managerType.getMethod("getInstance").invoke(null), player.level(), chute);
            if (colony == null || !canAccess(colony, player)) {
                return null;
            }
            Object buildings = call(colony, "getServerBuildingManager");
            Object warehouse = buildings.getClass().getMethod("getClosestWarehouseInColony", BlockPos.class)
                    .invoke(buildings, chute);
            if (warehouse == null || !player.level().isLoaded((BlockPos) call(warehouse, "getPosition"))) {
                return null;
            }
            return call(warehouse, "getTileEntity");
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not find the MineColonies warehouse", e);
                warned = true;
            }
            return null;
        }
    }

    static ItemStack stockWarehouse(Object warehouse, ItemStack item) {
        ItemStack remaining = item.copy();
        try {
            var selectRack = warehouse.getClass().getMethod("getRackForStack", ItemStack.class);
            while (!remaining.isEmpty()) {
                Object rack = selectRack.invoke(warehouse, remaining.copyWithCount(1));
                if (rack == null) {
                    break;
                }
                IItemHandler inventory = (IItemHandler) call(rack, "getItemHandlerCap");
                if (inventory == null) {
                    break;
                }
                int before = remaining.getCount();
                remaining = ItemHandlerHelper.insertItemStacked(inventory, remaining, false);
                if (remaining.getCount() >= before) {
                    break;
                }
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            if (!warned) {
                OnionsShopCoins.LOGGER.warn("Could not stock the MineColonies warehouse", e);
                warned = true;
            }
        }
        return remaining;
    }

    private static IItemHandler builderInventory(Object builder) throws ReflectiveOperationException {
        Object hut = call(builder, "getTileEntity");
        if (hut == null) {
            return null;
        }
        IItemHandler inventory = (IItemHandler) hut.getClass().getMethod("getItemHandlerCap", Direction.class)
                .invoke(hut, (Direction) null);
        return inventory != null && inventory.getSlots() > 0 ? inventory : null;
    }

    private static int stocked(IItemHandler inventory, ItemStack wanted) {
        int stocked = 0;
        if (inventory != null && !wanted.isEmpty()) {
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack stored = inventory.getStackInSlot(slot);
                if (ItemStack.isSameItemSameComponents(wanted, stored)) {
                    stocked += stored.getCount();
                }
            }
        }
        return stocked;
    }

    private static boolean canAccess(Object colony, ServerPlayer player) throws ReflectiveOperationException {
        Class<?> action = Class.forName("com.minecolonies.api.colony.permissions.Action");
        Class<?> permissions = Class.forName("com.minecolonies.api.colony.permissions.IPermissions");
        return (boolean) permissions.getMethod("hasPermission", Player.class, action)
                .invoke(call(colony, "getPermissions"), player, action.getField("ACCESS_HUTS").get(null));
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    static int unitPrice(ItemStack stack, Map<ResourceLocation, Integer> overrides) {
        return overrides.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()),
                Math.max(1, (int) Math.round(defaultPrice(stack) * 0.4)));
    }

    private static int defaultPrice(ItemStack stack) {
        return switch (stack.getRarity()) {
            case EPIC -> 32;
            case RARE -> 16;
            case UNCOMMON -> 8;
            case COMMON -> {
                if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)
                        || stack.is(ItemTags.STONE_CRAFTING_MATERIALS)) {
                    yield 1;
                }
                yield stack.getItem() instanceof BlockItem ? 2 : 4;
            }
        };
    }
}
