package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.item.CoinPouchItem;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public final class BountyAutomation {
    private record Extraction(int slot, ItemStack stack) {}

    private BountyAutomation() {}

    // Board ownership and ticking

    static Component toggle(ServerPlayer player, BountyData.Board board) {
        BountyData data = BountyData.get(player);
        UUID owner = data.automation.get(board);
        if (player.getUUID().equals(owner)) {
            data.automation.remove(board);
            data.setDirty();
            return BountyBoard.message("automation_disabled");
        }
        if (owner != null) {
            return BountyBoard.message("automation_other");
        }
        if (data.automation.containsValue(player.getUUID())) {
            return BountyBoard.message("automation_elsewhere");
        }
        data.automation.put(board, player.getUUID());
        data.setDirty();
        process(player.serverLevel(), data, board, player.getUUID());
        return BountyBoard.message("automation_enabled");
    }

    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) {
            return;
        }
        BountyData data = BountyData.get(level);
        String dimension = level.dimension().location().toString();
        var iterator = data.automation.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var board = entry.getKey();
            if (!board.dimension().equals(dimension) || !loaded(level, board)) {
                continue;
            }
            if (!TicketBlocks.boardAssembled(level, board.position(), board.facing())) {
                iterator.remove();
                data.setDirty();
                continue;
            }
            process(level, data, board, entry.getValue());
        }
    }

    private static boolean loaded(ServerLevel level, BountyData.Board board) {
        Direction side = board.facing().getCounterClockWise();
        return level.isLoaded(board.position()) && level.isLoaded(board.position().relative(side))
                && level.isLoaded(board.position().relative(side.getOpposite()));
    }

    // Daily claims and automated turn-ins

    static void process(ServerLevel level, BountyData data, BountyData.Board board, UUID owner) {
        long day = level.getServer().overworld().getDayTime() / 24000;
        data.expire(day);
        int slots = BountyView.ACCEPTED_LIMIT - data.claims(owner).size();
        if (slots > 0) {
            var claimed = new HashSet<UUID>();
            data.claims.values().forEach(claims -> claims.forEach(claim -> claimed.add(claim.recipient())));
            var settings = KioskSettings.bountyOptions();
            var posts = BountyBoard.dailyPosts(level, board.position(), board.facing(), day, data, claimed, settings);
            for (int i = 0; i < Math.min(slots, posts.size()); i++) {
                data.add(owner, posts.get(i));
            }
        }

        BlockPos input = board.position().below();
        IItemHandler inventory = inputInventory(level, input, owner);
        if (inventory == null) {
            return;
        }
        var claims = localClaims(data, board, owner, day);
        if (claims.isEmpty()) {
            return;
        }
        TicketAccounts accounts = TicketAccounts.get(level);
        for (var claim : claims) {
            var rewards = BountyRewards.resolve(level, claim.itemRewards());
            if (rewards.size() != claim.itemRewards().size()) {
                continue;
            }
            long coins = claim.reward();
            List<ItemStack> items = new ArrayList<>();
            for (ItemStack reward : rewards) {
                int denomination = CoinPouchItem.coinValue(reward);
                if (denomination > 0) {
                    coins += (long) denomination * reward.getCount();
                } else {
                    items.add(reward);
                }
            }
            if (coins > Long.MAX_VALUE - accounts.balance(owner)
                    || !take(inventory, claim.requirements(), level, input)) {
                continue;
            }
            accounts.queueBountyItems(owner, level, board.position(), items);
            accounts.creditBounty(owner, claim.name(), claim.totalRemaining(), coins);
            data.remove(owner, claim);
            data.fulfilled.put(claim.recipient(), day);
            data.setDirty();
        }
    }

    // Courier and Create supply requests

    static Component requestSupplies(ServerPlayer player, BountyData.Board board) {
        ServerLevel level = player.serverLevel();
        BountyData data = BountyData.get(player);
        UUID owner = player.getUUID();
        if (!owner.equals(data.automation.get(board))) {
            return BountyBoard.message("supplies_owner");
        }
        BlockPos input = board.position().below();
        IItemHandler inventory = inputInventory(level, input, owner);
        if (inventory == null) {
            return BountyBoard.message("supplies_input");
        }
        process(level, data, board, owner);
        long day = level.getServer().overworld().getDayTime() / 24000;
        List<ItemStack> demand = missingSupplies(localClaims(data, board, owner, day), inventory);
        if (demand.isEmpty()) {
            return BountyBoard.message("supplies_none");
        }
        if (MineColoniesOrders.isPostbox(level, input)) {
            int requested = MineColoniesOrders.requestBountySupplies(level, input, demand);
            return requested < 0 ? BountyBoard.message("supplies_postbox_failed")
                    : requested == 0 ? BountyBoard.message("supplies_pending")
                    : BountyBoard.message("supplies_postbox_sent", requested);
        }
        UUID marker = UUID.nameUUIDFromBytes(("onionsshopcoins:create/" + board.dimension() + "/"
                + board.position().asLong()).getBytes(StandardCharsets.UTF_8));
        if (data.fulfilled.getOrDefault(marker, Long.MIN_VALUE) == day) {
            return BountyBoard.message("supplies_create_pending");
        }
        String address = CreateBountyDelivery.address(board.position());
        return switch (CreateBountyDelivery.request(player, input, demand, address)) {
            case SENT -> {
                data.fulfilled.put(marker, day);
                data.setDirty();
                yield BountyBoard.message("supplies_create_sent", address);
            }
            case NO_LINK -> BountyBoard.message("supplies_no_link");
            case FORBIDDEN -> BountyBoard.message("supplies_create_forbidden");
            case NO_STOCK -> BountyBoard.message("supplies_create_stock");
            case UNAVAILABLE -> BountyBoard.message("supplies_create_failed");
        };
    }

    // Input inventory and item insertion

    private static IItemHandler inputInventory(ServerLevel level, BlockPos input, UUID owner) {
        if (level.getBlockState(input).is(TicketBlocks.BOUNTY_BOARD.get())) {
            return null;
        }
        if (MineColoniesOrders.isPostbox(level, input)) {
            return MineColoniesOrders.bountyPostbox(level, input, owner);
        }
        IItemHandler inventory = level.getCapability(Capabilities.ItemHandler.BLOCK, input, Direction.UP);
        return inventory != null ? inventory : OccultismBountyInput.inventory(level, input);
    }

    static ItemStack acceptSupply(ServerLevel level, BlockPos clicked, ItemStack offered, boolean simulate) {
        var state = level.getBlockState(clicked);
        if (!state.is(TicketBlocks.BOUNTY_BOARD.get())) {
            return offered;
        }
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos center = TicketBlocks.boardCenter(level, clicked, facing);
        if (center == null) {
            return offered;
        }
        BountyData data = BountyData.get(level);
        var board = new BountyData.Board(level.dimension().location().toString(), center, facing);
        UUID owner = data.automation.get(board);
        IItemHandler input = owner == null ? null : inputInventory(level, center.below(), owner);
        if (input == null) {
            return offered;
        }
        long day = level.getServer().overworld().getDayTime() / 24000;
        var demand = missingSupplies(localClaims(data, board, owner, day), input).stream()
                .filter(item -> BountyInventory.matches(offered, item)).findFirst().orElse(ItemStack.EMPTY);
        if (demand.isEmpty()) {
            return offered;
        }
        int amount = Math.min(Math.min(offered.getCount(), offered.getMaxStackSize()), demand.getCount());
        ItemStack remaining = ItemHandlerHelper.insertItemStacked(input, offered.copyWithCount(amount), simulate);
        return offered.copyWithCount(offered.getCount() - amount + remaining.getCount());
    }

    private static List<BountyData.Claim> localClaims(BountyData data, BountyData.Board board, UUID owner, long day) {
        return data.claims(owner).stream().filter(claim -> claim.day() == day && claim.workKey().isEmpty()
                && claim.dimension().equals(board.dimension()) && claim.board().equals(board.position())).toList();
    }

    // Shared supply accounting for logistics and the HUD

    static List<ItemStack> missingSupplies(List<BountyData.Claim> claims, IItemHandler inventory) {
        List<ItemStack> demand = new ArrayList<>();
        for (var claim : claims) {
            for (ItemStack requirement : claim.requirements()) {
                ItemStack line = demand.stream().filter(item -> BountyInventory.matches(item, requirement))
                        .findFirst().orElse(ItemStack.EMPTY);
                if (line.isEmpty()) {
                    demand.add(requirement.copy());
                } else {
                    line.grow(requirement.getCount());
                }
            }
        }
        for (int slot = 0; slot < inventory.getSlots() && !demand.isEmpty(); slot++) {
            ItemStack stored = inventory.extractItem(slot, Integer.MAX_VALUE, true);
            for (int i = 0; i < demand.size(); i++) {
                ItemStack line = demand.get(i);
                if (BountyInventory.matches(line, stored)) {
                    if (stored.getCount() >= line.getCount()) {
                        demand.remove(i);
                    } else {
                        line.shrink(stored.getCount());
                    }
                    break;
                }
            }
        }
        return demand;
    }

    static List<Integer> deposited(ServerPlayer player, BountyData.Claim claim) {
        if (!claim.workKey().isEmpty()) {
            return List.of(claim.delivered());
        }
        var server = player.serverLevel().getServer();
        var dimension = ResourceLocation.tryParse(claim.dimension());
        if (dimension == null) {
            return List.of();
        }
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        var board = new BountyData.Board(claim.dimension(), claim.board(), claim.facing());
        UUID owner = player.getUUID();
        if (level == null || !level.isLoaded(claim.board().below())
                || !owner.equals(BountyData.get(level).automation.get(board))) {
            return List.of();
        }
        IItemHandler input = inputInventory(level, claim.board().below(), owner);
        if (input == null) {
            return List.of();
        }
        List<BountyData.Claim> preceding = new ArrayList<>();
        for (var current : localClaims(BountyData.get(level), board, owner, claim.day())) {
            if (current.recipient().equals(claim.recipient())) {
                preceding.add(current);
                // Earlier claims get first use of shared input stock.
                List<ItemStack> missing = missingSupplies(preceding, input);
                return current.requirements().stream()
                        .map(item -> Math.max(0, item.getCount() - outstanding(missing, item)))
                        .toList();
            }
            preceding.add(current);
        }
        return List.of();
    }

    private static int outstanding(List<ItemStack> demand, ItemStack item) {
        return demand.stream().filter(stack -> BountyInventory.matches(stack, item))
                .mapToInt(ItemStack::getCount).findFirst().orElse(0);
    }

    // Require a complete batch and leave unrelated stock in the input.
    private static boolean take(IItemHandler inventory, List<ItemStack> requirements, ServerLevel level, BlockPos input) {
        List<Extraction> plan = new ArrayList<>();
        for (ItemStack wanted : requirements) {
            int remaining = wanted.getCount();
            for (int slot = 0; slot < inventory.getSlots() && remaining > 0; slot++) {
                ItemStack probe = inventory.extractItem(slot, remaining, true);
                if (BountyInventory.matches(probe, wanted)) {
                    plan.add(new Extraction(slot, probe.copy()));
                    remaining -= probe.getCount();
                }
            }
            if (remaining != 0) {
                return false;
            }
        }
        List<Extraction> taken = new ArrayList<>();
        for (Extraction entry : plan.reversed()) {
            ItemStack extracted = inventory.extractItem(entry.slot(), entry.stack().getCount(), false);
            if (!extracted.isEmpty()) {
                taken.add(new Extraction(entry.slot(), extracted));
            }
            if (!ItemStack.matches(extracted, entry.stack())) {
                for (Extraction item : taken) {
                    Block.popResource(level, input.above(), ItemHandlerHelper.insertItemStacked(inventory, item.stack(), false));
                }
                return false;
            }
        }
        return true;
    }
}
