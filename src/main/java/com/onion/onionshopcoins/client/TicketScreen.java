package com.onion.onionshopcoins.client;

import com.onion.onionshopcoins.CoinText;

import com.onion.onionshopcoins.ticket.TicketMachine;
import com.onion.onionshopcoins.ticket.TicketView;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class TicketScreen extends Screen {
    private static final int AMBER = 0xffffac46;
    private static final int TEXT = 0xffebedf0;
    private static final int MUTED = 0xffaab1b9;
    private static final int ROW_TOP = 74;
    private static final int ROW_HEIGHT = 17;
    private static final int PAGER_Y = ROW_TOP + TicketMachine.PAGE_SIZE * ROW_HEIGHT + 2;

    private enum Tab { OFFERS, CART, WALLET }

    private TicketView view;
    private Tab tab = Tab.OFFERS;
    private int selected = -1;
    private int cartSelected = -1;
    private int cartPage;
    private int sets = 1;
    private String withdrawal = "1";
    private EditBox search;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int divider;

    private TicketScreen(TicketView view) {
        super(text("title"));
        this.view = view;
    }

    // Server updates and selection retention

    public static void receive(TicketView view) {
        Minecraft client = Minecraft.getInstance();
        if (view.open()) {
            client.setScreen(new TicketScreen(view));
        } else if (client.screen instanceof TicketScreen screen) {
            if (!screen.sameSelection(view)) {
                screen.selected = -1;
                screen.sets = 1;
            }
            if (!screen.view.cart().equals(view.cart())) {
                screen.cartSelected = -1;
            }
            screen.view = view;
            screen.cartPage = Math.min(screen.cartPage, screen.lastCartPage());
            screen.rebuildWidgets();
        } else if (client.screen instanceof TicketHistoryScreen history) {
            history.parent.view = view;
            history.update(view.history());
        }
    }

    private boolean sameSelection(TicketView next) {
        if (selected < 0 || selected >= next.rows().size() || view.colony() != next.colony() || view.buyback() != next.buyback()
                || view.merchant() != next.merchant() || !view.merchantName().equals(next.merchantName())
                || view.picker() != next.picker() || !view.orderName().equals(next.orderName())
                || view.page() != next.page() || !view.search().equals(next.search())) {
            return false;
        }
        TicketView.Row old = view.rows().get(selected);
        TicketView.Row current = next.rows().get(selected);
        return old.price() == current.price() && old.quantity() == current.quantity()
                && old.group().equals(current.group()) && ItemStack.matches(old.stack(), current.stack());
    }

    // Tabs and controls

    @Override
    protected void init() {
        panelWidth = Math.min(430, width - 8);
        panelHeight = Math.min(250, height - 6);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        divider = panelWidth * 3 / 5;
        search = null;
        int tabWidth = (panelWidth - 38) / 6;
        int step = tabWidth + 4;
        button(9, 30, tabWidth, text("shop_tab"), () -> showMarket("catalog"),
                tab != Tab.OFFERS || view.colony() || view.buyback() || view.merchant());
        button(9 + step, 30, tabWidth, text("buyback_tab"), () -> showMarket("buyback"),
                tab != Tab.OFFERS || !view.buyback());
        var merchantTab = button(9 + 2 * step, 30, tabWidth, text("merchant_tab"), () -> showMarket("merchant"),
                tab != Tab.OFFERS || !view.merchant());
        if (view.merchant() && view.visitDaysLeft() > 0) {
            merchantTab.setTooltip(Tooltip.create(text("merchant_visit", view.merchantName(), view.visitDaysLeft())));
        }
        button(9 + 3 * step, 30, tabWidth, text("import_tab"), () -> showMarket("import"),
                tab != Tab.OFFERS || !view.picker());
        button(9 + 4 * step, 30, tabWidth, text("cart_tab", view.cart().size()),
                () -> switchTab(Tab.CART), tab != Tab.CART);
        button(9 + 5 * step, 30, tabWidth, text("wallet_tab"), () -> switchTab(Tab.WALLET), tab != Tab.WALLET);

        switch (tab) {
            case OFFERS -> buildOffers();
            case CART -> buildCart();
            case WALLET -> buildWallet();
        }

        int footer = panelHeight - 32;
        action(panelWidth - 66, footer, 57, "collect_gui", "collect", view.pendingOrders() > 0);
        if (view.warehouse()) {
            var ship = button(panelWidth - 123, footer, 53, text("ship"), () -> send("warehouse"), true);
            ship.setTooltip(Tooltip.create(text("ship_tip")));
        }
    }

    private void showMarket(String market) {
        switchTab(Tab.OFFERS);
        boolean alreadyOpen = switch (market) {
            case "import" -> view.picker();
            case "buyback" -> view.buyback();
            case "merchant" -> view.merchant();
            default -> !view.colony() && !view.buyback() && !view.merchant();
        };
        if (!alreadyOpen) {
            send(market);
        }
    }

    private void switchTab(Tab next) {
        tab = next;
        rebuildWidgets();
    }

    // Market, cart, and wallet layouts

    private void buildOffers() {
        search = addRenderableWidget(new EditBox(font, left + 9, top + 52, divider - 61, 17, text("search")));
        search.setMaxLength(64);
        search.setHint(text(view.picker() ? "building_search" : "search_hint"));
        search.setValue(view.search());
        button(divider - 48, 52, 40, text("search"), this::submitSearch, true);
        if (view.colony() && !view.picker()) {
            button(divider + 6, 52, detailWidth(), text("fulfill"), this::confirmOrder, true);
        } else if (view.merchant()) {
            action(divider + 6, 52, detailWidth(), "merchant_refresh", "page " + view.page(), true);
        } else if (!view.search().isEmpty()) {
            action(divider + 6, 52, detailWidth(), "clear_search", "search", true);
        }

        for (int index = 0; index < view.rows().size(); index++) {
            int rowIndex = index;
            TicketView.Row row = view.rows().get(index);
            Component name = view.picker() ? row.group() : row.stack().getHoverName();
            Component price = view.picker() ? Component.empty()
                    : view.buyback() ? text("sell_rate", row.price())
                    : row.price() == 0 ? text("not_for_sale") : text("cost", row.price());
            var button = addRenderableWidget(new ItemRow(index, row.stack(), name, price, !view.picker() && selected == index,
                    press -> {
                        if (view.picker()) {
                            send("order " + rowIndex);
                        } else {
                            selected = rowIndex;
                            sets = 1;
                            rebuildWidgets();
                        }
                    }));
            if (view.picker()) {
                button.setTooltip(Tooltip.create(name));
            }
        }

        pager(view.page(), view.lastPage(), page -> send("page " + page));
        if (selected >= 0 && view.rows().get(selected).price() > 0) {
            quantityControls(view.rows().get(selected));
        }
    }

    private void buildCart() {
        int start = cartPage * TicketMachine.PAGE_SIZE;
        int end = Math.min(view.cart().size(), start + TicketMachine.PAGE_SIZE);
        for (int index = start; index < end; index++) {
            int rowIndex = index;
            var row = view.cart().get(index);
            addRenderableWidget(new ItemRow(index - start, row.stack(), row.stack().getHoverName(),
                    text("total", row.quantity(), row.price()), cartSelected == index, press -> {
                        cartSelected = rowIndex;
                        rebuildWidgets();
                    }));
        }
        pager(cartPage, lastCartPage(), page -> {
            cartPage = page;
            cartSelected = -1;
            rebuildWidgets();
        });
        if (cartSelected >= 0) {
            action(divider + 6, 133, detailWidth(), "cart_remove", "cart remove " + cartSelected, true);
        }
        button(divider + 6, 155, detailWidth(), text("cart_checkout"), this::confirmCheckout,
                !view.cart().isEmpty() && cartTotal() <= view.balance());
    }

    private void buildWallet() {
        action(12, 81, divider - 24, "deposit_gui", "deposit", true);
        int fieldWidth = Math.max(35, (divider - 28) / 3);
        EditBox amount = addRenderableWidget(new EditBox(font, left + 12, top + 106, fieldWidth, 17,
                text("withdraw_field")));
        amount.setMaxLength(5);
        amount.setFilter(value -> value.chars().allMatch(c -> c >= '0' && c <= '9'));
        amount.setValue(withdrawal);
        Button withdraw = button(16 + fieldWidth, 106, divider - 28 - fieldWidth, text("withdraw_short"),
                () -> send("withdraw " + withdrawal), canWithdraw(withdrawal));
        amount.setResponder(value -> {
            withdrawal = value;
            withdraw.active = canWithdraw(value);
        });
        button(divider + 6, 81, detailWidth(), text("history_button"),
                () -> minecraft.setScreen(new TicketHistoryScreen(this, view.history())), true);
        if (view.tax()) {
            button(divider + 6, 106, detailWidth(), text("tax_gui"), () -> {
                onClose();
                if (minecraft.getConnection() != null) {
                    minecraft.getConnection().sendCommand("claimtax");
                }
            }, true);
        }
    }

    private void pager(int page, int lastPage, java.util.function.IntConsumer change) {
        button(9, PAGER_Y, 24, text("page_back"), () -> change.accept(page - 1), page > 0);
        button(divider - 32, PAGER_Y, 24, text("page_next"), () -> change.accept(page + 1), page < lastPage);
    }

    private int lastCartPage() {
        return Math.max(0, (view.cart().size() - 1) / TicketMachine.PAGE_SIZE);
    }

    private long cartTotal() {
        long total = 0;
        for (TicketView.CartRow row : view.cart()) {
            if (row.price() > Long.MAX_VALUE - total) {
                return Long.MAX_VALUE;
            }
            total += row.price();
        }
        return total;
    }

    // Purchase confirmation and quantity controls

    private void confirmCheckout() {
        confirm(text("cart_checkout"), text("cart_confirm", view.cart().size(), cartTotal()), "cart checkout");
    }

    private void confirmOrder() {
        if (view.orderPrice() <= 0) {
            send("fulfill");
            return;
        }
        confirm(text("fulfill"), text("order_confirm", view.orderName(), view.orderPrice()), "fulfill");
    }

    private void confirm(Component title, Component prompt, String action) {
        minecraft.setScreen(new ConfirmScreen(accepted -> {
            minecraft.setScreen(this);
            if (accepted) {
                send(action);
            }
        }, title, prompt));
    }

    private void quantityControls(TicketView.Row row) {
        int x = divider + 6;
        int maximum = row.maxSets();
        if (maximum == 0) {
            String reason = view.merchant() ? "merchant_sold_out" : !view.buyback() ? "daily_sold_out" : row.needed() == 0 ? "sell_limit" : "sell_no_items";
            button(x, 144, detailWidth(), text(reason), () -> {}, false);
            return;
        }
        sets = Math.min(Math.max(1, sets), maximum);
        int fieldWidth = view.buyback() ? 36 : 28;
        EditBox quantity = addRenderableWidget(new EditBox(font, left + x + 22, top + 123, fieldWidth, 17, text("sets")));
        quantity.setMaxLength(view.buyback() ? 4 : 2);
        quantity.setFilter(value -> value.isEmpty() || value.chars().allMatch(c -> c >= '0' && c <= '9')
                && Integer.parseInt(value) <= maximum);
        quantity.setValue(Integer.toString(sets));
        Button less = button(x, 123, 18, Component.literal("-"), () -> quantity.setValue(Integer.toString(sets - 1)), true);
        Button more = button(x + 26 + fieldWidth, 123, 18, Component.literal("+"), () -> quantity.setValue(Integer.toString(sets + 1)), true);
        Button add = button(x, 144, detailWidth(), text(view.buyback() ? "sell_button" : "cart_add"),
                () -> send((view.buyback() ? "sell " : "cart add ") + selected + " " + sets), true);
        Button builder = row.builder() ? button(x, 165, detailWidth(), text("send_builder"),
                () -> send("deliver " + selected + " " + sets), true) : null;
        Runnable update = () -> {
            less.active = sets > 1;
            more.active = sets < maximum;
            add.active = sets > 0;
            if (builder != null) {
                builder.active = sets > 0 && sets <= view.balance() / row.price();
            }
        };
        quantity.setResponder(value -> {
            sets = value.isEmpty() ? 0 : Integer.parseInt(value);
            update.run();
        });
        update.run();
    }

    private int detailWidth() {
        return panelWidth - divider - 15;
    }

    private void submitSearch() {
        String query = search.getValue().strip();
        send(query.isEmpty() ? "search" : "search " + query);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (search != null && hasControlDown() && keyCode == GLFW.GLFW_KEY_F) {
            setFocused(search);
            return true;
        }
        if (search != null && search.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            submitSearch();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean canWithdraw(String value) {
        if (value.isEmpty()) {
            return false;
        }
        int amount = Integer.parseInt(value);
        return amount > 0 && amount <= Math.min(view.balance(), 12_800);
    }

    // Widget helpers and server commands

    private void action(int x, int y, int buttonWidth, String label, String command, boolean enabled) {
        button(x, y, buttonWidth, text(label), () -> send(command), enabled);
    }

    private Button button(int x, int y, int buttonWidth, Component label, Runnable action, boolean enabled) {
        Button button = addRenderableWidget(new MachineButton(left + x, top + y, buttonWidth, 17, label, press -> action.run()));
        button.active = enabled;
        return button;
    }

    private void send(String action) {
        if (minecraft.getConnection() != null) {
            minecraft.getConnection().sendCommand("onionticket " + view.token() + " " + action);
        }
    }

    // Panel rendering and tooltips

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xff252a30);
        graphics.fill(left, top, left + panelWidth, top + 3, AMBER);
        graphics.fill(left + 5, top + 7, left + panelWidth - 5, top + 25, 0xff191d22);
        graphics.fill(left + 5, top + 71, left + divider - 3, top + PAGER_Y + 19, 0xff191d22);
        graphics.fill(left + divider + 1, top + 71, left + panelWidth - 5, top + PAGER_Y + 19, 0xff191d22);
        graphics.drawString(font, title, left + 10, top + 12, AMBER);
        Component balance = text("balance_gui", view.balance());
        graphics.drawString(font, balance, left + panelWidth - 10 - font.width(balance), top + 12, TEXT);
        if (tab == Tab.OFFERS) {
            drawOffers(graphics);
            drawPage(graphics, view.page(), view.lastPage());
        } else if (tab == Tab.CART) {
            drawCart(graphics);
            drawPage(graphics, cartPage, lastCartPage());
        }
        Component status = view.status().getString().isEmpty()
                ? (view.pendingOrders() > 0 ? text("queue_count", view.pendingOrders()) : text("output_hint"))
                : view.status();
        int footerWidth = panelWidth - (view.warehouse() ? 135 : 78);
        graphics.drawWordWrap(font, status, left + 10, top + panelHeight - 33, footerWidth, MUTED);
    }

    private void drawPage(GuiGraphics graphics, int page, int lastPage) {
        graphics.drawCenteredString(font, text("page", page + 1, lastPage + 1),
                left + divider / 2, top + PAGER_Y + 4, MUTED);
    }

    private void drawOffers(GuiGraphics graphics) {
        int x = left + divider + 6;
        if (view.rows().isEmpty()) {
            graphics.drawWordWrap(font, text(!view.search().isEmpty() ? "no_search" : view.colony() ? "no_colony_orders" : view.buyback() ? "buyback_empty" : view.merchant() ? "merchant_empty" : "empty"),
                    left + 10, top + 78, divider - 22, MUTED);
        }
        if (selected < 0) {
            Component hint = view.picker() ? text("select_building") : view.colony() ? view.orderName() : text(view.buyback() ? "select_buyback" : "select_offer");
            if (view.merchant() && view.visitDaysLeft() > 0) {
                hint = text("merchant_visit", view.merchantName(), view.visitDaysLeft());
            }
            graphics.drawWordWrap(font, hint, x, top + 78, detailWidth(), MUTED);
            if (view.colony() && !view.picker() && view.orderPrice() > 0) {
                graphics.drawWordWrap(font, text("order_total", view.orderPrice()), x, top + 110, detailWidth(), AMBER);
            }
            return;
        }
        var row = view.rows().get(selected);
        drawItemName(graphics, row.stack(), x, top + 77);
        if (view.buyback()) {
            drawDetail(graphics, text("sell_rate", row.price()), 98, MUTED);
            drawDetail(graphics, row.needed() < 0 ? text("sell_unlimited") : text("sell_left", row.needed()), 111, MUTED);
            if (row.maxSets() > 0) {
                drawDetail(graphics, text("sell_total", row.price() * sets), 166, AMBER);
            }
            return;
        }
        if (view.merchant()) {
            drawDetail(graphics, row.needed() < 0 ? text("merchant_unlimited") : text("merchant_stock", row.needed()), 166, MUTED);
        }
        drawDetail(graphics, text("per_set", row.quantity(), row.price()), 98, MUTED);
        drawDetail(graphics, row.price() == 0 ? text("not_for_sale")
                : text("total", row.quantity() * sets, row.price() * sets), 111, AMBER);
    }

    private void drawCart(GuiGraphics graphics) {
        if (view.cart().isEmpty()) {
            graphics.drawWordWrap(font, text("cart_empty"), left + 10, top + 78, divider - 22, MUTED);
        }
        drawDetail(graphics, text("cart_total", cartTotal()), 78, AMBER);
        if (cartSelected >= 0) {
            var row = view.cart().get(cartSelected);
            drawItemName(graphics, row.stack(), left + divider + 6, top + 94);
            drawDetail(graphics, text("total", row.quantity(), row.price()), 117, TEXT);
        } else if (!view.cart().isEmpty() && cartTotal() > view.balance()) {
            graphics.drawWordWrap(font, text("insufficient"), left + divider + 6, top + 94, detailWidth(), MUTED);
        }
    }

    private void drawItemName(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.renderItem(stack, x, y);
        var name = font.split(stack.getHoverName(), detailWidth() - 20);
        for (int line = 0; line < Math.min(name.size(), 2); line++) {
            graphics.drawString(font, name.get(line), x + 20, y + line * 9, TEXT);
        }
    }

    private void drawDetail(GuiGraphics graphics, Component detail, int y, int color) {
        graphics.drawString(font, font.plainSubstrByWidth(detail.getString(), detailWidth()),
                left + divider + 6, top + y, color);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (tab == Tab.OFFERS && view.picker()) {
            return;
        }
        for (var widget : children()) {
            if (widget instanceof ItemRow row && row.isMouseOver(mouseX, mouseY)) {
                if (tab == Tab.OFFERS && view.colony()) {
                    var offer = view.rows().get(row.index);
                    graphics.renderComponentTooltip(font, List.of(offer.stack().getHoverName(), offer.group(),
                            text("remaining", offer.needed()), text("per_set", offer.quantity(), offer.price())),
                            mouseX, mouseY);
                } else {
                    graphics.renderTooltip(font, row.stack, mouseX, mouseY);
                }
                break;
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("ticket.onionsshopcoins." + key, CoinText.groupedArguments(args));
    }

    // Kiosk buttons and item rows

    private class MachineButton extends Button {
        MachineButton(int x, int y, int width, int height, Component label, OnPress press) {
            super(x, y, width, height, label, press, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            frame(graphics, active && isHoveredOrFocused());
            String label = font.plainSubstrByWidth(getMessage().getString(), getWidth() - 4);
            graphics.drawCenteredString(font, label, getX() + getWidth() / 2, getY() + 4, active ? TEXT : MUTED);
        }

        void frame(GuiGraphics graphics, boolean highlighted) {
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    highlighted ? AMBER : 0xff535d68);
            graphics.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1,
                    highlighted ? 0xff454039 : active ? 0xff343c45 : 0xff262b31);
        }
    }

    private final class ItemRow extends MachineButton {
        private final int index;
        private final ItemStack stack;
        private final Component price;
        private final boolean selected;

        ItemRow(int index, ItemStack stack, Component title, Component price, boolean selected, OnPress press) {
            super(left + 9, top + ROW_TOP + index * ROW_HEIGHT, divider - 17, ROW_HEIGHT - 1, title, press);
            this.index = index;
            this.stack = stack;
            this.price = price;
            this.selected = selected;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            frame(graphics, selected || isHoveredOrFocused());
            graphics.renderItem(stack, getX() + 3, getY());
            String cost = font.plainSubstrByWidth(price.getString(), getWidth() / 2);
            int costWidth = font.width(cost);
            String name = font.plainSubstrByWidth(getMessage().getString(), getWidth() - 29 - costWidth);
            graphics.drawString(font, name, getX() + 23, getY() + 4, TEXT);
            graphics.drawString(font, cost, getX() + getWidth() - 4 - costWidth, getY() + 4, AMBER);
        }
    }
}
