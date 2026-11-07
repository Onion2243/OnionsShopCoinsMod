package com.onion.onionshopcoins.ticket;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.onion.onionshopcoins.CoinText;
import com.onion.onionshopcoins.item.CoinPouchItem;
import com.onion.onionshopcoins.item.ModItems;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

public final class TicketMachine {
    private static final String COMMAND = "onionticket";
    public static final int PAGE_SIZE = 6;
    public static final int MAX_SETS = 64;
    private static final int MAX_WITHDRAWAL = 12_800;
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();

    private record Coin(Item item, int value) {}

    record Offer(String key, Component group, ItemStack stack, long price, IItemHandler builderInventory, int maxSets, String order, int needed) {
        Quote quote() {
            return new Quote(key, stack, price, needed);
        }
    }

    private record Quote(String key, ItemStack stack, long price, int needed) {
        boolean matches(Offer offer) {
            return key.equals(offer.key()) && price == offer.price()
                    && (key.startsWith("merchant/") || needed == offer.needed())
                    && ItemStack.matches(stack, offer.stack());
        }
    }

    private record CartLine(Market market, Quote quote, int sets) {
        TicketView.CartRow row() {
            return new TicketView.CartRow(quote.stack().copyWithCount(1), quote.stack().getCount() * sets,
                    quote.price() * sets);
        }
    }

    private enum Market { SHOP, COLONY, BUYBACK, MERCHANT }

    private record Session(UUID token, ResourceKey<Level> dimension, BlockPos pos, long expiresAt,
                           int page, Market market, String search, String order, List<Quote> visible,
                           List<String> orderChoices, List<Quote> entireOrder, List<CartLine> cart) {
        boolean colony() { return market == Market.COLONY; }
    }

    // Kiosk commands

    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(COMMAND)
                .then(Commands.argument("session", StringArgumentType.word())
                        .then(Commands.literal("deposit").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                            return session == null ? 0 : deposit(player, session);
                        }))
                        .then(Commands.literal("withdraw")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, MAX_WITHDRAWAL))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                                            return session == null ? 0 : withdraw(player, session,
                                                    IntegerArgumentType.getInteger(ctx, "amount"));
                                        })))
                        .then(Commands.literal("page")
                                .then(Commands.argument("page", IntegerArgumentType.integer(0)).executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                                    if (session == null) {
                                        return 0;
                                    }
                                    show(player, session.pos(), IntegerArgumentType.getInteger(ctx, "page"), session.market(), session.search(), session.order(), false, Component.empty());
                                    return 1;
                                })))
                        .then(Commands.literal("search")
                                .executes(ctx -> search(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "session"), ""))
                                .then(Commands.argument("query", StringArgumentType.greedyString()).executes(ctx ->
                                        search(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "session"),
                                                StringArgumentType.getString(ctx, "query")))))
                        .then(Commands.literal("collect").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                            if (session == null) {
                                return 0;
                            }
                            refresh(player, session, collectOutput(player, TicketBlocks.outputPos(player.level(),
                                    session.pos())));
                            return 1;
                        }))
                        .then(Commands.literal("order").then(Commands.argument("row", IntegerArgumentType.integer(0, PAGE_SIZE - 1))
                                .executes(ctx -> selectOrder(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "session"), IntegerArgumentType.getInteger(ctx, "row")))))
                        .then(Commands.literal("fulfill").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                            return session == null ? 0 : fulfill(player, session);
                        }))
                        .then(Commands.literal("warehouse").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                            return session == null ? 0 : sendToWarehouse(player, session);
                        }))
                        .then(tabAction("catalog", Market.SHOP))
                        .then(tabAction("import", Market.COLONY))
                        .then(tabAction("buyback", Market.BUYBACK))
                        .then(tabAction("merchant", Market.MERCHANT))
                        .then(Commands.literal("sell")
                                .then(Commands.argument("row", IntegerArgumentType.integer(0, PAGE_SIZE - 1))
                                        .then(Commands.argument("quantity", IntegerArgumentType.integer(1, BountyView.MAX_QUANTITY))
                                                .executes(ctx -> {
                                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                                    Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                                                    return session == null ? 0 : sell(player, session,
                                                            IntegerArgumentType.getInteger(ctx, "row"),
                                                            IntegerArgumentType.getInteger(ctx, "quantity"));
                                                }))))
                        .then(cartCommands())
                        .then(offerAction("buy", false))
                        .then(offerAction("deliver", true))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cartCommands() {
        return Commands.literal("cart")
                .then(Commands.literal("add")
                        .then(Commands.argument("row", IntegerArgumentType.integer(0, PAGE_SIZE - 1))
                                .then(Commands.argument("sets", IntegerArgumentType.integer(1, MAX_SETS))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                                            return session == null ? 0 : addToCart(player, session,
                                                    IntegerArgumentType.getInteger(ctx, "row"),
                                                    IntegerArgumentType.getInteger(ctx, "sets"));
                                        }))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("row", IntegerArgumentType.integer(0, TicketView.CART_LIMIT - 1))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                                    int row = IntegerArgumentType.getInteger(ctx, "row");
                                    if (session == null || row >= session.cart().size()) {
                                        return 0;
                                    }
                                    session.cart().remove(row);
                                    refresh(player, session, message("cart_removed"));
                                    return 1;
                                })))
                .then(Commands.literal("checkout").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    Session session = validate(player, StringArgumentType.getString(ctx, "session"));
                    return session == null ? 0 : checkout(player, session);
                }));
    }

    // Open a market with its default page and search.
    private static LiteralArgumentBuilder<CommandSourceStack> tabAction(String action, Market market) {
        return Commands.literal(action).executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            Session session = validate(player, StringArgumentType.getString(ctx, "session"));
            if (session == null) {
                return 0;
            }
            show(player, session.pos(), 0, market, "", "", false, Component.empty());
            return 1;
        });
    }

    private static int search(ServerPlayer player, String token, String query) {
        Session session = validate(player, token);
        if (session == null || query.length() > 64) {
            return 0;
        }
        show(player, session.pos(), 0, session.market(), query.strip(), session.order(), false, Component.empty());
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> offerAction(String action, boolean deliver) {
        return Commands.literal(action)
                .then(Commands.argument("row", IntegerArgumentType.integer(0, PAGE_SIZE - 1))
                        .executes(ctx -> runOffer(ctx.getSource().getPlayerOrException(),
                                StringArgumentType.getString(ctx, "session"), IntegerArgumentType.getInteger(ctx, "row"),
                                1, deliver))
                        .then(Commands.argument("sets", IntegerArgumentType.integer(1, MAX_SETS))
                                .executes(ctx -> runOffer(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "session"),
                                        IntegerArgumentType.getInteger(ctx, "row"),
                                        IntegerArgumentType.getInteger(ctx, "sets"), deliver))));
    }

    private static int runOffer(ServerPlayer player, String token, int row, int sets, boolean deliver) {
        Session session = validate(player, token);
        return session == null ? 0 : buy(player, session, row, sets, deliver);
    }

    // Views, sessions, and server-side offer quotes

    static void open(ServerPlayer player, BlockPos pos) {
        show(player, pos, 0, Market.SHOP, "", "", true, Component.empty());
    }

    private static int selectOrder(ServerPlayer player, String token, int row) {
        Session session = validate(player, token);
        if (session == null || row >= session.orderChoices().size()) {
            return 0;
        }
        show(player, session.pos(), 0, Market.COLONY, "", session.orderChoices().get(row), false, Component.empty());
        return 1;
    }

    private static void show(ServerPlayer player, BlockPos pos, int requestedPage, Market market,
                             String search, String order, boolean open, Component status) {
        boolean colony = market == Market.COLONY;
        var visit = market == Market.MERCHANT ? TicketCatalog.merchant(player) : null;
        List<Offer> available = visit == null ? offers(player, pos, market) : visit.offers();
        boolean picker = colony && order.isEmpty();
        List<Offer> entire = colony && !picker
                ? available.stream().filter(offer -> order.equals(offer.order())).toList() : List.of();
        String query = search.toLowerCase(Locale.ROOT);
        List<Offer> entries;
        if (picker) {
            Map<String, Offer> grouped = new LinkedHashMap<>();
            for (Offer offer : available) {
                if (offer.group().getString().toLowerCase(Locale.ROOT).contains(query)) {
                    grouped.putIfAbsent(offer.order(), offer);
                }
            }
            entries = List.copyOf(grouped.values());
        } else {
            entries = colony ? entire : available;
            if (!query.isEmpty()) {
                String[] terms = query.split("\\s+");
                entries = entries.stream().filter(offer -> matchesSearch(offer, terms)).toList();
            }
        }

        int lastPage = Math.max(0, (entries.size() - 1) / PAGE_SIZE);
        int page = Math.min(requestedPage, lastPage);
        int start = page * PAGE_SIZE;
        List<Offer> visible = entries.subList(start, Math.min(entries.size(), start + PAGE_SIZE));
        Session previous = SESSIONS.get(player);
        List<CartLine> cart = previous != null && previous.dimension().equals(player.level().dimension())
                && previous.pos().equals(pos) ? previous.cart() : new ArrayList<>();
        Session session = new Session(UUID.randomUUID(), player.level().dimension(), pos.immutable(),
                player.serverLevel().getGameTime() + 6000, page, market, search, order,
                picker ? List.of() : visible.stream().map(Offer::quote).toList(),
                picker ? visible.stream().map(Offer::order).toList() : List.of(),
                entire.stream().filter(offer -> offer.price() > 0).map(Offer::quote).toList(), cart);
        SESSIONS.put(player, session);

        List<TicketView.Row> rows = visible.stream().map(offer -> picker
                ? new TicketView.Row(new ItemStack(Items.WRITABLE_BOOK), 1, 0, offer.group(), false, 0, 0)
                : new TicketView.Row(offer.stack().copyWithCount(1), offer.stack().getCount(), offer.price(),
                        offer.group(), offer.builderInventory() != null && offer.price() > 0, offer.maxSets(),
                        offer.needed())).toList();
        TicketAccounts accounts = TicketAccounts.get(player);
        BlockPos chute = TicketBlocks.outputPos(player.level(), pos);
        int pending = accounts.orders(player, chute).size();
        Component orderName = entire.isEmpty() ? Component.empty() : entire.getFirst().group();
        long orderPrice = totalPrice(entire);
        if (!(player instanceof FakePlayer)) {
            PacketDistributor.sendToPlayer(player, new TicketView(session.token(), accounts.balance(player.getUUID()),
                    page, lastPage, colony, market == Market.BUYBACK, open, WarAndTaxes.coinsEnabled(player), pending, search, rows, status,
                    picker, orderName, orderPrice, !entire.isEmpty() && entire.getFirst().builderInventory() != null,
                    pending > 0 && MineColoniesOrders.warehouse(player, chute) != null, accounts.history(player),
                    cart.stream().map(CartLine::row).toList(), market == Market.MERCHANT,
                    visit == null ? Component.empty() : visit.name(), visit == null ? 0 : visit.daysLeft()));
        }
    }

    private static void refresh(ServerPlayer player, Session session, Component status) {
        show(player, session.pos(), session.page(), session.market(), session.search(), session.order(), false, status);
    }

    private static Session validate(ServerPlayer player, String token) {
        Session session = SESSIONS.get(player);
        if (session != null && session.token().toString().equals(token)
                && player.isAlive() && !player.isSpectator()
                && player.level().dimension().equals(session.dimension())
                && player.serverLevel().getGameTime() <= session.expiresAt()
                && player.distanceToSqr(Vec3.atCenterOf(session.pos())) <= 36
                && TicketBlocks.assembled(player.level(), session.pos())) {
            return session;
        }
        player.sendSystemMessage(message("expired"));
        return null;
    }

    // Wallet deposits and withdrawals

    private static int deposit(ServerPlayer player, Session session) {
        TicketAccounts accounts = TicketAccounts.get(player);
        long balance = accounts.balance(player.getUUID());
        Inventory inventory = player.getInventory();
        List<Integer> coinSlots = new ArrayList<>();
        List<ItemStack> pouches = new ArrayList<>();
        long deposited = 0;
        for (int slot = 0; slot < inventory.items.size(); slot++) {
            ItemStack stack = inventory.items.get(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(ModItems.COIN_POUCH.get())) {
                pouches.add(stack);
                continue;
            }
            int value = CoinPouchItem.coinValue(stack);
            if (value > 0) {
                deposited += (long) value * stack.getCount();
                coinSlots.add(slot);
            }
        }
        if (player.getOffhandItem().is(ModItems.COIN_POUCH.get())) {
            pouches.add(player.getOffhandItem());
        }
        for (ItemStack pouch : pouches) {
            long stored = CoinPouchItem.balance(pouch);
            if (stored > Long.MAX_VALUE - deposited) {
                refresh(player, session, message("balance_limit"));
                return 0;
            }
            deposited += stored;
        }
        if (deposited == 0 || deposited > Long.MAX_VALUE - balance) {
            refresh(player, session, message(deposited == 0 ? "no_coins" : "balance_limit"));
            return 0;
        }
        for (int slot : coinSlots) {
            inventory.setItem(slot, ItemStack.EMPTY);
        }
        inventory.setChanged();
        pouches.forEach(pouch -> CoinPouchItem.setBalance(pouch, 0));
        accounts.setBalance(player.getUUID(), balance + deposited);
        accounts.record(player, "deposit", "", deposited, 0);
        refresh(player, session, Component.empty());
        return 1;
    }

    private static int withdraw(ServerPlayer player, Session session, int amount) {
        List<ItemStack> payout = new ArrayList<>();
        int remaining = amount;
        for (Coin coin : coins()) {
            int count = remaining / coin.value();
            if (count > 0) {
                payout.add(new ItemStack(coin.item(), count));
                remaining %= coin.value();
            }
        }
        return purchase(player, session, amount, payout);
    }

    // Purchases, buyback, and the cart

    private static int buy(ServerPlayer player, Session session, int row, int sets, boolean toBuilder) {
        if (session.market() == Market.BUYBACK || (toBuilder && !session.colony()) || row >= session.visible().size()) {
            return 0;
        }
        Quote quote = session.visible().get(row);
        for (Offer current : offers(player, session.pos(), session.market())) {
            if (quote.matches(current) && sets <= current.maxSets()) {
                Offer order = new Offer(current.key(), current.group(),
                        current.stack().copyWithCount(current.stack().getCount() * sets),
                        current.price() * sets, current.builderInventory(), current.maxSets(), current.order(), current.needed());
                return toBuilder ? deliverToBuilder(player, session, order)
                        : purchaseToChute(player, session, order);
            }
        }
        refresh(player, session, message("changed"));
        return 0;
    }

    // Revalidate the quote and quota before removing stock or crediting coins.
    private static int sell(ServerPlayer player, Session session, int row, int quantity) {
        if (session.market() != Market.BUYBACK || row >= session.visible().size()) {
            return 0;
        }
        Quote quote = session.visible().get(row);
        Offer offer = TicketCatalog.buyback(player).stream()
                .filter(current -> current.key().equals(quote.key()) && current.price() == quote.price())
                .findFirst().orElse(null);
        if (offer == null) {
            refresh(player, session, message("changed"));
            return 0;
        }
        if (quantity > offer.maxSets()) {
            refresh(player, session, message("sell_unavailable"));
            return 0;
        }
        TicketAccounts accounts = TicketAccounts.get(player);
        long payout = offer.price() * quantity;
        if (payout > Long.MAX_VALUE - accounts.balance(player.getUUID())) {
            refresh(player, session, message("balance_limit"));
            return 0;
        }
        BountyInventory.consume(player, offer.stack(), quantity);
        accounts.sell(player, offer.stack(), quantity, payout);
        refresh(player, session, message("sell_success", quantity, offer.stack().getHoverName(), payout));
        return 1;
    }

    private static int addToCart(ServerPlayer player, Session session, int row, int sets) {
        if (session.market() == Market.BUYBACK || row >= session.visible().size()) {
            return 0;
        }
        Quote quote = session.visible().get(row);
        Offer offer = findOffer(offers(player, session.pos(), session.market()), quote);
        if (offer == null || offer.price() <= 0) {
            refresh(player, session, message("changed"));
            return 0;
        }
        List<CartLine> cart = session.cart();
        for (int index = 0; index < cart.size(); index++) {
            CartLine line = cart.get(index);
            if (line.market() == session.market() && line.quote().matches(offer)) {
                return putCartLine(player, session, offer, index, line.sets() + sets);
            }
        }
        return putCartLine(player, session, offer, cart.size(), sets);
    }

    private static int putCartLine(ServerPlayer player, Session session, Offer offer, int index, int sets) {
        List<CartLine> cart = session.cart();
        if (sets > offer.maxSets() || offer.price() > Long.MAX_VALUE / sets) {
            refresh(player, session, message("cart_sets_limit", offer.maxSets()));
            return 0;
        }
        if (index == TicketView.CART_LIMIT) {
            refresh(player, session, message("cart_full"));
            return 0;
        }
        CartLine line = new CartLine(session.market(), offer.quote(), sets);
        if (index == cart.size()) {
            cart.add(line);
        } else {
            cart.set(index, line);
        }
        refresh(player, session, message("cart_added"));
        return 1;
    }

    private static int checkout(ServerPlayer player, Session session) {
        List<CartLine> cart = session.cart();
        if (cart.isEmpty()) {
            return 0;
        }
        Map<Market, List<Offer>> markets = new EnumMap<>(Market.class);
        var shop = cart.stream().anyMatch(line -> line.market() == Market.SHOP) ? TicketCatalog.shop(player) : null;
        if (shop != null) {
            markets.put(Market.SHOP, shop.offers());
        }
        TicketAccounts accounts = TicketAccounts.get(player);
        long balance = accounts.balance(player.getUUID());
        long total = 0;
        List<TicketAccounts.Purchase> purchases = new ArrayList<>(cart.size());
        List<ItemStack> catalogPurchases = new ArrayList<>();
        long shopRemaining = shop == null ? 0 : shop.totalRemaining();
        Map<ItemStack, String> merchantPurchases = new LinkedHashMap<>();
        // Recheck every quote before charging or adding anything to the chute.
        for (CartLine line : cart) {
            List<Offer> available = markets.computeIfAbsent(line.market(),
                    market -> offers(player, session.pos(), market));
            Offer offer = findOffer(available, line.quote());
            if (offer == null || offer.price() <= 0 || line.sets() > offer.maxSets()) {
                refresh(player, session, message("cart_changed", line.quote().stack().getHoverName()));
                return 0;
            }
            if (offer.price() > (balance - total) / line.sets()) {
                refresh(player, session, message("insufficient"));
                return 0;
            }
            long price = offer.price() * line.sets();
            total += price;
            ItemStack stack = offer.stack().copyWithCount(offer.stack().getCount() * line.sets());
            if (line.market() == Market.SHOP) {
                var item = BuiltInRegistries.ITEM.getKey(stack.getItem());
                long left = shop.remaining().getOrDefault(item, Long.MAX_VALUE);
                if (stack.getCount() > left) {
                    refresh(player, session, message("daily_limit", stack.getHoverName()));
                    return 0;
                }
                if (stack.getCount() > shopRemaining) {
                    refresh(player, session, message("shop_daily_limit"));
                    return 0;
                }
                shopRemaining -= stack.getCount();
                shop.remaining().put(item, left - stack.getCount());
                catalogPurchases.add(stack);
            } else if (line.market() == Market.MERCHANT) {
                merchantPurchases.put(stack, offer.order());
            }
            purchases.add(new TicketAccounts.Purchase(stack, price));
        }
        BlockPos chute = TicketBlocks.outputPos(player.level(), session.pos());
        accounts.purchaseBatch(player, chute, total, purchases);
        catalogPurchases.forEach(stack -> accounts.countPurchase(player, stack));
        merchantPurchases.forEach((stack, visit) -> accounts.countMerchantPurchase(visit, stack));
        cart.clear();
        refresh(player, session, message("cart_checked_out", purchases.size(), total));
        return 1;
    }

    private static Offer findOffer(List<Offer> offers, Quote quote) {
        return offers.stream().filter(quote::matches).findFirst().orElse(null);
    }

    // Queues paid orders privately until the player collects them.
    private static int purchaseToChute(ServerPlayer player, Session session, Offer offer) {
        TicketAccounts accounts = TicketAccounts.get(player);
        BlockPos chute = TicketBlocks.outputPos(player.level(), session.pos());
        if (accounts.balance(player.getUUID()) < offer.price()) {
            refresh(player, session, message("insufficient"));
            return 0;
        }
        accounts.purchase(player, chute, offer.price(), offer.stack());
        if (session.market() == Market.SHOP) {
            accounts.countPurchase(player, offer.stack());
        } else if (session.market() == Market.MERCHANT) {
            accounts.countMerchantPurchase(offer.order(), offer.stack());
        }
        refresh(player, session, message("output_pending"));
        return 1;
    }

    // Output chute and colony delivery

    static void collect(ServerPlayer player, BlockPos chute) {
        player.sendSystemMessage(collectOutput(player, chute));
    }

    static Component collectOutput(ServerPlayer player, BlockPos chute) {
        TicketAccounts accounts = TicketAccounts.get(player);
        List<TicketAccounts.QueuedOrder> orders = accounts.orders(player, chute);
        if (orders.isEmpty()) {
            return message("output_empty");
        }
        Inventory inventory = player.getInventory();
        List<ItemStack> slots = copySlots(inventory);
        List<TicketAccounts.QueuedOrder> remaining = new ArrayList<>();
        long collected = 0;
        for (TicketAccounts.QueuedOrder order : orders) {
            int left = insert(slots, inventory, order.stack());
            int moved = order.stack().getCount() - left;
            collected += moved;
            accounts.track(player, order.id(), moved, false);
            if (left > 0) {
                remaining.add(order.withCount(left));
            }
        }
        if (collected == 0) {
            return message("full");
        }
        applySlots(inventory, slots);
        accounts.updateOutput(player, chute, remaining);
        return message(remaining.isEmpty() ? "collected_all" : "collected_partial", collected);
    }

    private static long totalPrice(List<Offer> order) {
        if (order.isEmpty()) {
            return -1;
        }
        long total = 0;
        for (Offer offer : order) {
            if (offer.price() <= 0) {
                continue;
            }
            try {
                total = Math.addExact(total, Math.multiplyExact(offer.price() / offer.stack().getCount(),
                        offer.needed()));
            } catch (ArithmeticException e) {
                return -1;
            }
        }
        return total > 0 ? total : -1;
    }

    private static int fulfill(ServerPlayer player, Session session) {
        List<Offer> current = MineColoniesOrders.offers(player, session.pos()).stream()
                .filter(offer -> offer.price() > 0 && session.order().equals(offer.order())).toList();
        if (session.entireOrder().isEmpty()) {
            refresh(player, session, message("order_unavailable"));
            return 0;
        }
        if (current.isEmpty() || current.size() != session.entireOrder().size()) {
            refresh(player, session, message("changed"));
            return 0;
        }
        for (int index = 0; index < current.size(); index++) {
            if (!session.entireOrder().get(index).matches(current.get(index))) {
                refresh(player, session, message("changed"));
                return 0;
            }
        }

        long price = totalPrice(current);
        TicketAccounts accounts = TicketAccounts.get(player);
        long balance = accounts.balance(player.getUUID());
        if (price < 0 || balance < price) {
            refresh(player, session, message(price < 0 ? "order_unavailable" : "insufficient"));
            return 0;
        }
        IItemHandler inventory = current.getFirst().builderInventory();
        if (inventory == null) {
            refresh(player, session, message("builder_unavailable"));
            return 0;
        }

        Delivery delivery = deliverOrder(inventory, current);
        if (delivery.quantity() == 0) {
            refresh(player, session, message("builder_full"));
            return 0;
        }
        accounts.setBalance(player.getUUID(), balance - delivery.cost());
        boolean complete = delivery.cost() == price;
        accounts.record(player, complete ? "builder" : "builder_partial",
                current.getFirst().group().getString(), -delivery.cost(), delivery.quantity());
        refresh(player, session, message(complete ? "order_sent" : "order_partial", delivery.cost()));
        return 1;
    }

    record Delivery(long cost, long quantity) {}

    static Delivery deliverOrder(IItemHandler inventory, List<Offer> offers) {
        var stock = offers.stream().map(offer -> offer.stack().copyWithCount(offer.needed())).toList();
        long paid = 0;
        long quantity = 0;
        for (Placement placement : planDelivery(inventory, stock)) {
            int remaining = inventory.insertItem(placement.slot(), placement.stack().copy(), false).getCount();
            int delivered = placement.stack().getCount() - remaining;
            Offer offer = offers.get(placement.line());
            quantity += delivered;
            paid += (offer.price() / offer.stack().getCount()) * delivered;
        }
        return new Delivery(paid, quantity);
    }

    private record Placement(int line, int slot, ItemStack stack) {}

    // Reserve available capacity across all lines before inserting any part of the order.
    private static List<Placement> planDelivery(IItemHandler inventory, List<ItemStack> stock) {
        List<ItemStack> reserved = new ArrayList<>();
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            reserved.add(inventory.getStackInSlot(slot).copy());
        }
        List<Placement> plan = new ArrayList<>();
        for (int line = 0; line < stock.size(); line++) {
            ItemStack item = stock.get(line);
            int remaining = item.getCount();
            // Top up matching stacks before using slots needed by other materials.
            for (int pass = 0; pass < 2 && remaining > 0; pass++) {
                boolean emptySlots = pass == 1;
                for (int slot = 0; slot < reserved.size() && remaining > 0; slot++) {
                    ItemStack held = reserved.get(slot);
                    if (held.isEmpty() != emptySlots
                            || (!emptySlots && !ItemStack.isSameItemSameComponents(held, item))) {
                        continue;
                    }
                    int capacity = Math.min(item.getMaxStackSize(), inventory.getSlotLimit(slot)) - held.getCount();
                    int amount = Math.min(remaining, capacity);
                    if (amount <= 0) {
                        continue;
                    }
                    ItemStack probe = item.copyWithCount(amount);
                    int accepted = amount - inventory.insertItem(slot, probe, true).getCount();
                    if (accepted > 0) {
                        plan.add(new Placement(line, slot, item.copyWithCount(accepted)));
                        reserved.set(slot, item.copyWithCount(held.getCount() + accepted));
                        remaining -= accepted;
                    }
                }
            }
        }
        return plan;
    }

    private static int sendToWarehouse(ServerPlayer player, Session session) {
        BlockPos chute = TicketBlocks.outputPos(player.level(), session.pos());
        Object warehouse = MineColoniesOrders.warehouse(player, chute);
        if (warehouse == null) {
            refresh(player, session, message("warehouse_unavailable"));
            return 0;
        }
        TicketAccounts accounts = TicketAccounts.get(player);
        List<TicketAccounts.QueuedOrder> remaining = new ArrayList<>();
        long moved = 0;
        for (TicketAccounts.QueuedOrder order : accounts.orders(player, chute)) {
            ItemStack leftover = MineColoniesOrders.stockWarehouse(warehouse, order.stack());
            int shipped = order.stack().getCount() - leftover.getCount();
            moved += shipped;
            accounts.track(player, order.id(), shipped, true);
            if (!leftover.isEmpty()) {
                remaining.add(order.withCount(leftover.getCount()));
            }
        }
        accounts.updateOutput(player, chute, remaining);
        refresh(player, session, message(moved > 0 ? "warehouse_sent" : "warehouse_full", moved));
        return moved > 0 ? 1 : 0;
    }

    private static int deliverToBuilder(ServerPlayer player, Session session, Offer offer) {
        TicketAccounts accounts = TicketAccounts.get(player);
        long balance = accounts.balance(player.getUUID());
        if (balance < offer.price()) {
            refresh(player, session, message("insufficient"));
            return 0;
        }
        IItemHandler inventory = offer.builderInventory();
        ItemStack stack = offer.stack();
        if (inventory == null || !ItemHandlerHelper.insertItemStacked(inventory, stack.copy(), true).isEmpty()) {
            refresh(player, session, message("builder_full"));
            return 0;
        }
        int delivered = stack.getCount() - ItemHandlerHelper.insertItemStacked(inventory, stack.copy(), false).getCount();
        if (delivered == 0) {
            refresh(player, session, message("builder_full"));
            return 0;
        }
        long paid = offer.price() / stack.getCount() * delivered;
        accounts.setBalance(player.getUUID(), balance - paid);
        accounts.record(player, delivered == stack.getCount() ? "builder" : "builder_partial",
                stack.getHoverName().getString(), -paid, delivered);
        refresh(player, session, message("delivered", delivered, stack.getDisplayName(), paid));
        return 1;
    }

    private static int purchase(ServerPlayer player, Session session, long price, List<ItemStack> payout) {
        TicketAccounts accounts = TicketAccounts.get(player);
        long balance = accounts.balance(player.getUUID());
        if (balance < price) {
            refresh(player, session, message("insufficient"));
            return 0;
        }
        if (!deliver(player.getInventory(), payout)) {
            refresh(player, session, message("full"));
            return 0;
        }
        accounts.setBalance(player.getUUID(), balance - price);
        accounts.record(player, "withdraw", "", -price, 0);
        refresh(player, session, Component.empty());
        return 1;
    }

    private static boolean deliver(Inventory inventory, List<ItemStack> payout) {
        List<ItemStack> slots = copySlots(inventory);
        for (ItemStack item : payout) {
            if (insert(slots, inventory, item) > 0) {
                return false;
            }
        }
        applySlots(inventory, slots);
        return true;
    }

    // Inventory snapshots for operations that must fit before committing

    static List<ItemStack> copySlots(Inventory inventory) {
        List<ItemStack> slots = new ArrayList<>(inventory.items.size());
        inventory.items.forEach(stack -> slots.add(stack.copy()));
        return slots;
    }

    static int insert(List<ItemStack> slots, Inventory inventory, ItemStack item) {
        int remaining = item.getCount();
        int limit = Math.min(item.getMaxStackSize(), inventory.getMaxStackSize());
        for (ItemStack stack : slots) {
            if (ItemStack.isSameItemSameComponents(stack, item)) {
                int amount = Math.min(remaining, Math.max(0, limit - stack.getCount()));
                stack.grow(amount);
                remaining -= amount;
            }
        }
        for (int slot = 0; slot < slots.size() && remaining > 0; slot++) {
            if (slots.get(slot).isEmpty()) {
                int amount = Math.min(remaining, limit);
                slots.set(slot, item.copyWithCount(amount));
                remaining -= amount;
            }
        }
        return remaining;
    }

    static void applySlots(Inventory inventory, List<ItemStack> slots) {
        for (int slot = 0; slot < slots.size(); slot++) {
            inventory.setItem(slot, slots.get(slot));
        }
        inventory.setChanged();
    }

    // Search the complete catalog before slicing it into pages.
    private static boolean matchesSearch(Offer offer, String[] terms) {
        String name = (offer.stack().getHoverName().getString() + " "
                + BuiltInRegistries.ITEM.getKey(offer.stack().getItem())).toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (!name.contains(term)) {
                return false;
            }
        }
        return true;
    }

    private static List<Offer> offers(ServerPlayer player, BlockPos pos, Market market) {
        return switch (market) {
            case SHOP -> TicketCatalog.shop(player).offers();
            case COLONY -> MineColoniesOrders.offers(player, pos);
            case BUYBACK -> TicketCatalog.buyback(player);
            case MERCHANT -> TicketCatalog.merchant(player).offers();
        };
    }

    private static List<Coin> coins() {
        return List.of(new Coin(ModItems.COIN_VALUE_200.get(), 200), new Coin(ModItems.COIN_VALUE_100.get(), 100),
                new Coin(ModItems.COIN_VALUE_FIFTY.get(), 50), new Coin(ModItems.COIN_VALUE_TEN.get(), 10),
                new Coin(ModItems.COIN_VALUE_FIVE.get(), 5), new Coin(ModItems.COIN_VALUE_ONE.get(), 1));
    }

    static MutableComponent message(String key, Object... args) {
        return Component.translatable("ticket.onionsshopcoins." + key, CoinText.groupedArguments(args));
    }
}
