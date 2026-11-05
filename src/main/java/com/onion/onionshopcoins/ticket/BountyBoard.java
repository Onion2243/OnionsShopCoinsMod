package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.CoinText;

import com.onion.onionshopcoins.KioskSettings;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BountyBoard {
    private static final int MAX_POSTS = BountyView.LIMIT;
    private static final Map<ServerPlayer, View> VIEWS = new WeakHashMap<>();

    private record View(UUID token, String dimension, BlockPos board, Direction facing, long day,
                        List<BountyData.Claim> posts, List<BountyData.Claim> accepted, List<UUID> playerPosts,
                        List<OneTimeBounties.Quest> oneTime, ItemStack sample) {}

    private static final int DAILY_COUNT = 8;

    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("onionbounty")
                .then(Commands.argument("view", StringArgumentType.word())
                        .then(Commands.literal("abandon")
                                .then(Commands.argument("claim", IntegerArgumentType.integer(0, BountyView.CLAIM_LIMIT - 1))
                                        .executes(ctx -> update(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "view"),
                                                IntegerArgumentType.getInteger(ctx, "claim")))))
                        .then(Commands.literal("turnin")
                                .then(Commands.argument("claim", IntegerArgumentType.integer(0, BountyView.CLAIM_LIMIT - 1))
                                        .executes(ctx -> turnIn(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "view"),
                                                IntegerArgumentType.getInteger(ctx, "claim")))))
                        .then(Commands.literal("refresh").executes(ctx -> update(ctx.getSource().getPlayerOrException(),
                                StringArgumentType.getString(ctx, "view"), -1)))
                        .then(Commands.literal("quest")
                                .then(Commands.argument("row", IntegerArgumentType.integer(0, KioskSettings.QUEST_LIMIT - 1))
                                        .executes(ctx -> turnInQuest(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "view"),
                                                IntegerArgumentType.getInteger(ctx, "row")))))
                        .then(Commands.literal("post")
                                .then(Commands.argument("quantity", IntegerArgumentType.integer(1, BountyView.MAX_QUANTITY))
                                        .then(Commands.argument("reward", IntegerArgumentType.integer(1, BountyView.MAX_REWARD))
                                                .executes(ctx -> post(ctx.getSource().getPlayerOrException(),
                                                        StringArgumentType.getString(ctx, "view"),
                                                        IntegerArgumentType.getInteger(ctx, "quantity"),
                                                        IntegerArgumentType.getInteger(ctx, "reward"))))))
                        .then(Commands.literal("player")
                                .then(Commands.argument("row", IntegerArgumentType.integer(0, MAX_POSTS - 1))
                                        .then(Commands.argument("action", StringArgumentType.word())
                                                .executes(ctx -> playerAction(ctx.getSource().getPlayerOrException(),
                                                        StringArgumentType.getString(ctx, "view"),
                                                        IntegerArgumentType.getInteger(ctx, "row"),
                                                        StringArgumentType.getString(ctx, "action"))))))
                        .then(Commands.argument("row", IntegerArgumentType.integer(0, MAX_POSTS - 1))
                                .executes(ctx -> accept(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "view"),
                                        IntegerArgumentType.getInteger(ctx, "row"))))));
    }

    static void open(ServerPlayer player, BlockPos board, Direction facing) {
        if (!player.isSpectator()) {
            show(player, board, facing, true, Component.empty());
        }
    }

    private static void show(ServerPlayer player, BlockPos board, Direction facing, boolean open, Component status) {
        BountyData data = BountyData.get(player);
        long day = day(player);
        data.expire(day);
        List<BountyData.Claim> active = List.copyOf(data.claims(player.getUUID()));

        Set<UUID> claimed = new HashSet<>();
        data.claims.values().forEach(claims -> claims.forEach(claim -> claimed.add(claim.recipient())));

        var settings = KioskSettings.bountyOptions();
        List<BountyData.Claim> posts = dailyPosts(player, board, facing, day, data, claimed, settings);
        List<LivingEntity> nearby = settings.colonyRequests()
                ? new ArrayList<>(MineColoniesOrders.colonyCitizens(player, board)) : new ArrayList<>();
        nearby.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(Vec3.atCenterOf(board))));
        for (LivingEntity entity : nearby) {
            if (posts.size() == MAX_POSTS) {
                break;
            }
            if (claimed.contains(entity.getUUID()) || data.fulfilled.getOrDefault(entity.getUUID(), -1L) == day) {
                continue;
            }
            BountyData.Claim post = createPost(player, board, facing, day, entity);
            if (post != null) {
                posts.add(post);
            }
        }

        TicketAccounts accounts = TicketAccounts.get(player);
        List<UUID> playerPosts = new ArrayList<>();
        List<BountyView.Request> playerRequests = new ArrayList<>();
        accounts.bounties.forEach((id, bounty) -> {
            boolean owner = bounty.owner().equals(player.getUUID());
            if (!bounty.delivered() || owner) {
                playerPosts.add(id);
                var action = owner ? (bounty.delivered() ? BountyView.Action.COLLECT : BountyView.Action.CANCEL)
                        : BountyView.Action.FULFILL;
                playerRequests.add(new BountyView.Request(bounty.name(), bounty.item(), bounty.quantity(),
                        bounty.reward(), false, false, action));
            }
        });
        ItemStack sample = player.getMainHandItem().copyWithCount(1);
        var oneTime = OneTimeBounties.available(player, accounts, settings);
        View view = new View(UUID.randomUUID(), dimension(player), board.immutable(), facing, day,
                List.copyOf(posts), active, playerPosts, oneTime, sample);
        VIEWS.put(player, view);
        if (!(player instanceof FakePlayer)) {
            PacketDistributor.sendToPlayer(player, new BountyView(view.token(), open,
                    oneTime.stream().map(OneTimeBounties.Quest::row).toList(),
                    posts.stream().map(claim -> request(player, claim, settings)).toList(),
                    active.stream().map(claim -> request(player, claim, settings)).toList(), playerRequests, sample,
                    accounts.balance(player.getUUID()), status));
        }
    }

    private static BountyView.Request request(ServerPlayer player, BountyData.Claim claim, KioskSettings.BountyOptions settings) {
        String name = claim.name();
        return new BountyView.Request(name.length() <= 256 ? name : name.substring(0, 256),
                claim.wanted(), claim.remaining(), claim.reward(), !claim.workKey().isEmpty(),
                !claim.workKey().isEmpty() && settings.colonistDelivery(), BountyView.Action.NONE, BountyRewards.resolve(player, claim.itemRewards()));
    }

    private static List<BountyData.Claim> dailyPosts(ServerPlayer player, BlockPos board, Direction facing,
                                                    long day, BountyData data, Set<UUID> claimed,
                                                    KioskSettings.BountyOptions settings) {
        String dimension = dimension(player);
        var pool = settings.repeatableBounties();
        List<BountyData.Claim> posts = new ArrayList<>();
        if (pool.isEmpty()) {
            return posts;
        }
        int start = Math.floorMod(day * 5, pool.size());
        int slot = 0;
        for (int offset = 0; offset < pool.size() && slot < DAILY_COUNT; offset++) {
            var request = pool.get((start + offset) % pool.size());
            var item = BuiltInRegistries.ITEM.get(request.item());
            if (item == Items.AIR || !item.isEnabled(player.level().enabledFeatures())
                    || BountyRewards.resolve(player, request.rewards()).isEmpty()) {
                continue;
            }
            ItemStack wanted = new ItemStack(item);
            if (request.quantity() > BountyView.maxQuantity(wanted)) {
                continue;
            }
            UUID id = UUID.nameUUIDFromBytes(("onionsshopcoins:daily/" + dimension + "/" + board.asLong() + "/" + slot++)
                    .getBytes(StandardCharsets.UTF_8));
            if (!claimed.contains(id) && data.fulfilled.getOrDefault(id, -1L) != day) {
                posts.add(new BountyData.Claim(id, request.title(), dimension, board.immutable(), facing,
                        day, "", wanted, request.quantity(), 0, request.rewards()));
            }
        }
        return posts;
    }

    private static BountyData.Claim createPost(ServerPlayer player, BlockPos board, Direction facing, long day,
                                                LivingEntity entity) {
        String name = entity.getName().getString() + " (" + entity.blockPosition().toShortString() + ")";
        for (TicketMachine.Offer offer : MineColoniesOrders.citizenOffers(player, board, entity)) {
            if (offer.price() > 0 && offer.builderInventory() != null) {
                int amount = Math.min(offer.needed(), 16);
                long unitPrice = offer.price() / offer.stack().getCount();
                int reward = (int) Math.min(Integer.MAX_VALUE, Math.max(3, unitPrice) * amount);
                return new BountyData.Claim(entity.getUUID(), name, dimension(player), board.immutable(), facing, day,
                        offer.key(), offer.stack().copyWithCount(1), amount, reward);
            }
        }
        return null;
    }

    private static View validate(ServerPlayer player, String token) {
        View view = VIEWS.get(player);
        if (view == null || !view.token().toString().equals(token)) {
            return null;
        }
        if (player.isSpectator() || !player.isAlive() || !view.dimension().equals(dimension(player))
                || player.distanceToSqr(Vec3.atCenterOf(view.board())) > 36
                || !TicketBlocks.boardAssembled(player.level(), view.board(), view.facing())) {
            if (!(player instanceof FakePlayer)) {
                PacketDistributor.sendToPlayer(player, new BountyView(view.token(), false, List.of(), List.of(), List.of(),
                        List.of(), ItemStack.EMPTY, 0, message("stale")));
            }
            return null;
        }
        return view;
    }

    private static int accept(ServerPlayer player, String token, int index) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        BountyData data = BountyData.get(player);
        data.expire(day(player));
        if (view.day() != day(player) || index >= view.posts().size()) {
            show(player, view.board(), view.facing(), false, message("stale"));
            return 0;
        }
        BountyData.Claim claim = view.posts().get(index);
        if (data.claims(player.getUUID()).size() >= BountyView.CLAIM_LIMIT || !available(data, claim.recipient(), view.day())) {
            show(player, view.board(), view.facing(), false, message("stale"));
            return 0;
        }
        data.add(player.getUUID(), claim);
        show(player, view.board(), view.facing(), false, message("accepted_status"));
        return 1;
    }

    private static int turnInQuest(ServerPlayer player, String token, int index) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        Component status = index < view.oneTime().size()
                ? OneTimeBounties.turnIn(player, view.oneTime().get(index)) : message("stale");
        return report(player, view, status, true);
    }

    private static int post(ServerPlayer player, String token, int quantity, int reward) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        ItemStack item = view.sample();
        if (!BountyInventory.matches(player.getMainHandItem(), item)) {
            return report(player, view, message("post_sample_changed"), false);
        }
        return report(player, view, PlayerBounties.post(player, item, quantity, reward));
    }

    static void postFromCatalog(ServerPlayer player, BountyPost post) {
        View view = validate(player, post.token().toString());
        if (view == null) {
            return;
        }
        if (post.item().isEmpty() || !post.item().isItemEnabled(player.level().enabledFeatures())) {
            report(player, view, message("post_invalid_item"), false);
            return;
        }
        report(player, view, PlayerBounties.post(player, post.item().copyWithCount(1), post.quantity(), post.reward()));
    }

    private static int playerAction(ServerPlayer player, String token, int index, String action) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        UUID id = index < view.playerPosts().size() ? view.playerPosts().get(index) : null;
        return report(player, view, PlayerBounties.act(player, id, action));
    }

    private static int report(ServerPlayer player, View view, PlayerBounties.Result result) {
        return report(player, view, result.status(), result.success());
    }

    private static int report(ServerPlayer player, View view, Component status, boolean success) {
        show(player, view.board(), view.facing(), false, status);
        return success ? 1 : 0;
    }

    private static int update(ServerPlayer player, String token, int abandon) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        BountyData data = BountyData.get(player);
        Component status = Component.empty();
        if (abandon >= 0 && abandon < view.accepted().size()) {
            data.remove(player.getUUID(), view.accepted().get(abandon));
            status = message("abandoned");
        }
        show(player, view.board(), view.facing(), false, status);
        return 1;
    }

    private static int turnIn(ServerPlayer player, String token, int index) {
        View view = validate(player, token);
        if (view == null) {
            return 0;
        }
        BountyData data = BountyData.get(player);
        data.expire(day(player));
        if (index >= view.accepted().size() || view.day() != day(player)) {
            show(player, view.board(), view.facing(), false, message("stale"));
            return 0;
        }
        BountyData.Claim claim = view.accepted().get(index);
        if (!data.claims(player.getUUID()).contains(claim)) {
            show(player, view.board(), view.facing(), false, message("stale"));
            return 0;
        }
        if (!claim.dimension().equals(view.dimension()) || !claim.board().equals(view.board())) {
            show(player, view.board(), view.facing(), false, message("return_to_board", claim.board().toShortString()));
            return 0;
        }
        if (!claim.workKey().isEmpty() && KioskSettings.bountyOptions().colonistDelivery()) {
            show(player, view.board(), view.facing(), false, message("deliver_to_colonist"));
            return 0;
        }
        Component result = complete(player, data, claim);
        show(player, view.board(), view.facing(), false, result);
        return 1;
    }

    // Sneak-right-click the assigned colonist to hand in their bounty.
    public static void deliver(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !player.isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getTarget() instanceof LivingEntity colonist) || !colonist.isAlive()) {
            return;
        }
        BountyData data = BountyData.get(player);
        BountyData.Claim claim = data.claims(player.getUUID()).stream()
                .filter(active -> !active.workKey().isEmpty() && active.recipient().equals(colonist.getUUID())
                        && active.day() == day(player) && active.dimension().equals(dimension(player)))
                .findFirst().orElse(null);
        if (claim == null || !KioskSettings.bountyOptions().colonistDelivery()) {
            return;
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        player.displayClientMessage(complete(player, data, claim), true);
    }

    private static Component complete(ServerPlayer player, BountyData data, BountyData.Claim claim) {
        if (!claim.itemRewards().isEmpty()) {
            var rewards = BountyRewards.resolve(player, claim.itemRewards());
            if (rewards.isEmpty()) {
                return message("reward_unavailable");
            }
            if (BountyInventory.availableItems(player, claim.wanted()) < claim.remaining()) {
                return message("missing", claim.remaining(), claim.wanted().getHoverName());
            }
            if (!BountyInventory.exchange(player, claim.wanted(), claim.remaining(), rewards)) {
                return message("reward_space");
            }
            data.remove(player.getUUID(), claim);
            data.fulfilled.put(claim.recipient(), claim.day());
            data.setDirty();
            TicketAccounts.get(player).record(player, "bounty_items", claim.name(), 0, claim.remaining());
            return message("complete_items");
        }
        long balance = TicketAccounts.get(player).balance(player.getUUID());
        if (claim.reward() > Long.MAX_VALUE - balance) {
            return TicketMachine.message("balance_limit");
        }
        int available = BountyInventory.availableItems(player, claim.wanted());
        if (available < claim.remaining()) {
            return message("missing", claim.remaining(), claim.wanted().getHoverName());
        }
        int delivered = claim.remaining();
        if (!claim.workKey().isEmpty()) {
            if (!(player.serverLevel().getEntity(claim.recipient()) instanceof LivingEntity recipient)
                    || !recipient.isAlive()) {
                return message("builder_unavailable");
            }
            var offer = MineColoniesOrders.citizenOffers(player, claim.board(), recipient).stream()
                    .filter(candidate -> candidate.key().equals(claim.workKey()) && candidate.price() > 0
                            && BountyInventory.matches(candidate.stack(), claim.wanted())).findFirst().orElse(null);
            if (offer == null || offer.needed() < claim.remaining() || offer.builderInventory() == null) {
                return message("changed");
            }
            ItemStack supply = claim.wanted().copyWithCount(claim.remaining());
            if (!ItemHandlerHelper.insertItemStacked(offer.builderInventory(), supply.copy(), true).isEmpty()) {
                return TicketMachine.message("builder_full");
            }
            delivered -= ItemHandlerHelper.insertItemStacked(offer.builderInventory(), supply, false).getCount();
        }
        if (delivered <= 0) {
            return TicketMachine.message("builder_full");
        }

        BountyInventory.consume(player, claim.wanted(), delivered);
        int payment = (int) ((long) claim.reward() * delivered / claim.remaining());
        if (payment > 0) {
            TicketAccounts accounts = TicketAccounts.get(player);
            accounts.setBalance(player.getUUID(), balance + payment);
            accounts.record(player, "bounty", claim.name(), payment, delivered);
        }
        if (delivered < claim.remaining()) {
            data.remove(player.getUUID(), claim);
            data.add(player.getUUID(), claim.withRemaining(claim.remaining() - delivered,
                    claim.reward() - payment));
            data.setDirty();
            return message("partial", claim.remaining() - delivered);
        }

        data.remove(player.getUUID(), claim);
        data.fulfilled.put(claim.recipient(), claim.day());
        data.setDirty();
        return message("complete", payment);
    }

    private static boolean available(BountyData data, UUID recipient, long day) {
        return data.fulfilled.getOrDefault(recipient, -1L) != day
                && data.claims.values().stream().flatMap(List::stream).noneMatch(claim -> claim.recipient().equals(recipient));
    }

    private static long day(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getDayTime() / 24000;
    }

    private static String dimension(ServerPlayer player) {
        return player.level().dimension().location().toString();
    }

    static net.minecraft.network.chat.MutableComponent message(String key, Object... args) {
        return Component.translatable("bounty.onionsshopcoins." + key, CoinText.groupedArguments(args));
    }
}
