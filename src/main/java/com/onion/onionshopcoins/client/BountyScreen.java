package com.onion.onionshopcoins.client;

import com.onion.onionshopcoins.CoinText;
import com.onion.onionshopcoins.ticket.BountyPost;
import com.onion.onionshopcoins.ticket.BountyView;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BountyScreen extends Screen {
    private static final int HEIGHT = 252;
    private static final int TURN_IN_Y = 182;
    private static final int ACTION_Y = 202;
    private static final int STATUS_Y = 223;
    private static final int ROWS = 5;
    private static final int ROW_HEIGHT = 24;
    private static final int LIST_TOP = 52;
    private static final int LIST_HEIGHT = ROWS * ROW_HEIGHT;
    private static final int AMBER = 0xffffac46;
    private static final int TEXT = 0xffebedf0;
    private static final int MUTED = 0xffaab1b9;

    private BountyView view;
    private List<BountyHud.Icon> requirementIcons = List.of();
    private List<BountyHud.Icon> rewardIcons = List.of();
    private enum Tab { ONE_TIME, REQUESTS, ACCEPTED, PLAYERS, HUNTS }

    private Tab tab;
    private boolean posting;
    private ItemStack catalogItem = ItemStack.EMPTY;
    private String quantity = "1";
    private String reward = "1";
    private OnlinePlayerPicker.Target huntTarget;
    private String huntReward = "1";
    private boolean draggingScrollbar;
    private int offset;
    private int selected;
    private int left;
    private int top;
    private int panelWidth;
    private int divider;

    private BountyScreen(BountyView view) {
        super(text("title"));
        this.view = view;
        tab = Tab.ONE_TIME;
    }

    // Server updates and tab selection

    public static void receive(BountyView view) {
        BountyHud.update(view);
        Minecraft client = Minecraft.getInstance();
        if (view.open()) {
            client.setScreen(new BountyScreen(view));
            return;
        }
        BountyScreen screen = client.screen instanceof OnlinePlayerPicker picker ? picker.parent()
                : client.screen instanceof BountyScreen board ? board : null;
        if (screen != null) {
            boolean acceptedNew = view.accepted().size() > screen.view.accepted().size();
            screen.view = view;
            if (acceptedNew) {
                screen.tab = Tab.ACCEPTED;
                screen.posting = false;
            }
            if (screen.tab != Tab.PLAYERS) {
                screen.selected = acceptedNew ? view.accepted().size() - 1 : 0;
                screen.offset = Math.max(0, screen.selected - ROWS + 1);
            } else {
                screen.selected = Mth.clamp(screen.selected, 0, Math.max(0, view.playerRequests().size() - 1));
            }
            screen.rebuildWidgets();
        }
    }

    // Board layout and request actions

    @Override
    protected void init() {
        panelWidth = Math.min(430, width - 8);
        left = (width - panelWidth) / 2;
        if (posting && ModList.get().isLoaded("jei") && width >= 300) {
            panelWidth = Math.min(430, width - 78);
            left = 4;
        }
        top = (height - HEIGHT) / 2;
        divider = panelWidth / 2;
        int tabWidth = (panelWidth - 30) / 4;
        questTab(9, tabWidth, Tab.ONE_TIME, "one_time_tab", "one_time_short");
        questTab(13 + tabWidth, tabWidth, Tab.REQUESTS, "repeatable_tab", "repeatable_short");
        button(17 + 2 * tabWidth, 28, tabWidth, text("accepted_tab", view.accepted().size()),
                button -> switchTab(Tab.ACCEPTED), tab != Tab.ACCEPTED);
        button(21 + 3 * tabWidth, 28, tabWidth, text("player_tab"),
                button -> switchTab(Tab.PLAYERS), tab != Tab.PLAYERS || posting);
        button(panelWidth - 79, 7, 70, text("refresh"), button -> send("refresh"), true);
        button(panelWidth - 70, 228, 61, text("close"), button -> onClose(), true);
        if (posting) {
            buildPostForm();
            return;
        }
        if (tab == Tab.REQUESTS || tab == Tab.ACCEPTED) {
            String automation = switch (view.automation()) {
                case ON -> "automation_on";
                case OFF -> "automation_off";
                case OTHER_OWNER -> "automation_other_button";
            };
            button(divider + 6, ACTION_Y, panelWidth - divider - 15, text(automation),
                    button -> send("automation"), view.automation() != BountyView.Automation.OTHER_OWNER);
            if (view.automation() == BountyView.Automation.ON) {
                button(9, ACTION_Y, divider - 17, text("request_supplies"), button -> send("supplies"), true);
            }
        }
        if (view.rewardsReady()) {
            button(panelWidth - 147, 7, 64, text("automation_collect"), button -> send("rewards"), true);
        }
        if (tab == Tab.PLAYERS) {
            button(divider + 6, TURN_IN_Y, panelWidth - divider - 15, text("new_post"), button -> {
                posting = true;
                catalogItem = ItemStack.EMPTY;
                quantity = "1";
                reward = "1";
                rebuildWidgets();
            }, true);
            if (view.pvpEnabled() || !view.pvp().isEmpty()) {
                button(divider + 6, ACTION_Y, panelWidth - divider - 15, text("pvp_tab"),
                        button -> switchTab(Tab.HUNTS), true);
            }
        }

        List<BountyView.Request> rows = requests();
        offset = Mth.clamp(offset, 0, maxOffset());
        for (int index = offset; index < Math.min(rows.size(), offset + ROWS); index++) {
            int row = index;
            var request = rows.get(index);
            var entry = new RequestButton(left + 9, top + LIST_TOP + (index - offset) * ROW_HEIGHT,
                    divider - 46, request, index, button -> {
                        selected = row;
                        rebuildWidgets();
                    });
            entry.setTooltip(Tooltip.create(Component.literal(request.recipient())));
            addRenderableWidget(entry);
            addRenderableWidget(new PinButton(left + divider - 35, entry.getY(), request));
        }

        BountyView.Request request = selectedRequest();
        requirementIcons = request == null ? List.of() : request.requirements().stream().map(BountyHud.Icon::new).toList();
        rewardIcons = request == null ? List.of() : BountyHud.rewardIcons(request);
        if (tab == Tab.HUNTS) {
            buildHuntForm(request);
            return;
        }
        if (request != null) {
            int detailWidth = panelWidth - divider - 15;
            if (tab == Tab.ONE_TIME) {
                button(divider + 6, TURN_IN_Y, detailWidth, text("turn_in_button"),
                        button -> send("quest " + selected), true);
            } else if (tab == Tab.PLAYERS) {
                String action = request.action().name().toLowerCase(Locale.ROOT);
                button(divider + 6, TURN_IN_Y, detailWidth, text("player_" + action),
                        button -> send("player " + selected + " " + action), true);
            } else if (tab == Tab.ACCEPTED) {
                int half = (detailWidth - 4) / 2;
                if (!request.colonistDelivery()) {
                    button(divider + 6, TURN_IN_Y, half, text("turn_in_button"),
                            button -> send("turnin " + selected), true);
                }
                button(divider + 10 + half, TURN_IN_Y, detailWidth - half - 4, text("abandon"),
                        button -> confirmAbandon(), true);
            } else {
                button(divider + 6, TURN_IN_Y, detailWidth, text("accept"), button -> send(Integer.toString(selected)),
                        view.accepted().size() < BountyView.CLAIM_LIMIT);
            }
        }
    }

    // Player bounty forms

    private void buildHuntForm(BountyView.Request request) {
        int x = divider + 6;
        int fieldWidth = panelWidth - divider - 15;
        if (view.pvpEnabled()) {
            Component targetLabel = huntTarget == null ? text("pvp_pick_target") : Component.literal(huntTarget.name());
            button(x, 71, fieldWidth, targetLabel, button ->
                    minecraft.setScreen(new OnlinePlayerPicker(this, target -> huntTarget = target)), true);
            EditBox amount = numberField(x, 109, fieldWidth, "post_reward", huntReward);
            var post = addRenderableWidget(new BoardButton(left + x, top + 132, fieldWidth, 17,
                    text("pvp_post"), button -> {
                        if (canPostHunt()) {
                            send("hunt post " + huntTarget.id() + " " + huntReward);
                        }
                    }));
            amount.setResponder(value -> {
                huntReward = value;
                post.active = canPostHunt();
            });
            post.active = canPostHunt();
        }
        if (request != null && request.action() == BountyView.Action.CANCEL) {
            button(x, 154, fieldWidth, text("player_cancel"), button -> send("hunt cancel " + selected), true);
        }
    }

    private boolean canPostHunt() {
        if (huntTarget == null || huntReward.isEmpty() || !OnlinePlayerPicker.isOnline(huntTarget)) {
            return false;
        }
        int amount = Integer.parseInt(huntReward);
        return amount > 0 && amount <= BountyView.MAX_REWARD && amount <= view.balance();
    }

    @Override
    public void tick() {
        if (tab == Tab.HUNTS && huntTarget != null && !OnlinePlayerPicker.isOnline(huntTarget)) {
            huntTarget = null;
            rebuildWidgets();
        }
    }

    private void questTab(int x, int tabWidth, Tab target, String label, String shortLabel) {
        Component full = text(label);
        Component caption = font.width(full) <= tabWidth - 4 ? full : text(shortLabel);
        BoardButton button = new BoardButton(left + x, top + 28, tabWidth, 17, caption, pressed -> switchTab(target));
        button.setTooltip(Tooltip.create(full));
        addRenderableWidget(button).active = tab != target;
    }

    private void switchTab(Tab next) {
        tab = next;
        posting = false;
        selected = 0;
        offset = 0;
        rebuildWidgets();
    }

    private void buildPostForm() {
        int fieldWidth = Math.min(95, divider - 26);
        EditBox quantityField = numberField(15, 98, fieldWidth, "post_quantity", quantity);
        EditBox rewardField = numberField(15, 137, fieldWidth, "post_reward", reward);
        BoardButton submit = new BoardButton(left + divider + 6, top + 130, panelWidth - divider - 15, 17,
                text("submit_post"), button -> submitPost());
        addRenderableWidget(submit);
        submit.active = canPost();
        quantityField.setResponder(value -> {
            quantity = value;
            submit.active = canPost();
        });
        rewardField.setResponder(value -> {
            reward = value;
            submit.active = canPost();
        });
        button(divider + 6, 151, panelWidth - divider - 15, text("back"),
                button -> switchTab(Tab.PLAYERS), true);
    }

    private EditBox numberField(int x, int y, int fieldWidth, String label, String value) {
        EditBox field = new EditBox(font, left + x, top + y, fieldWidth, 17, text(label));
        field.setMaxLength(7);
        field.setFilter(input -> input.chars().allMatch(character -> character >= '0' && character <= '9'));
        field.setValue(value);
        return addRenderableWidget(field);
    }

    private boolean canPost() {
        ItemStack item = requestedItem();
        if (item.isEmpty() || quantity.isEmpty() || reward.isEmpty()) {
            return false;
        }
        int count = Integer.parseInt(quantity);
        int coins = Integer.parseInt(reward);
        return count > 0 && count <= BountyView.maxQuantity(item) && coins > 0 && coins <= BountyView.MAX_REWARD
                && coins <= view.balance();
    }

    private ItemStack requestedItem() {
        return catalogItem.isEmpty() ? view.sample() : catalogItem;
    }

    private void submitPost() {
        if (catalogItem.isEmpty()) {
            send("post " + quantity + " " + reward);
        } else {
            PacketDistributor.sendToServer(new BountyPost(view.token(), catalogItem,
                    Integer.parseInt(quantity), Integer.parseInt(reward)));
        }
    }

    public Rect2i postingBounds() {
        return posting ? new Rect2i(left, top, panelWidth, HEIGHT) : null;
    }

    public Rect2i itemDropSlot() {
        return posting ? new Rect2i(left + 14, top + 53, 18, 18) : null;
    }

    public void setCatalogItem(ItemStack item) {
        if (posting && !item.isEmpty()) {
            catalogItem = item.copyWithCount(1);
            rebuildWidgets();
        }
    }

    private void confirmAbandon() {
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (confirmed) {
                send("abandon " + selected);
            }
        }, text("abandon"), text("abandon_confirm")));
    }

    private List<BountyView.Request> requests() {
        return switch (tab) {
            case ONE_TIME -> view.oneTime();
            case ACCEPTED -> view.accepted();
            case PLAYERS -> view.playerRequests();
            case HUNTS -> view.pvp();
            case REQUESTS -> view.requests();
        };
    }

    private BountyView.Request selectedRequest() {
        List<BountyView.Request> rows = requests();
        return selected < rows.size() ? rows.get(selected) : null;
    }

    private void button(int x, int y, int buttonWidth, Component label, Button.OnPress action, boolean enabled) {
        addRenderableWidget(new BoardButton(left + x, top + y, buttonWidth, 17, label, action)).active = enabled;
    }

    private void send(String action) {
        if (minecraft.getConnection() != null) {
            minecraft.getConnection().sendCommand("onionbounty " + view.token() + " " + action);
        }
    }

    private int maxOffset() {
        return posting ? 0 : Math.max(0, requests().size() - ROWS);
    }

    private void scrollTo(int target) {
        int next = Mth.clamp(target, 0, maxOffset());
        if (next != offset) {
            offset = next;
            rebuildWidgets();
        }
    }

    private int thumbHeight() {
        return Math.max(12, LIST_HEIGHT * ROWS / Math.max(ROWS, requests().size()));
    }

    private int trackX() {
        return left + divider - 13;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (maxOffset() > 0 && x >= left + 8 && x < left + divider && y >= top + LIST_TOP
                && y < top + LIST_TOP + LIST_HEIGHT && vertical != 0) {
            scrollTo(offset + (vertical > 0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && maxOffset() > 0 && x >= trackX() && x < trackX() + 8
                && y >= top + LIST_TOP && y < top + LIST_TOP + LIST_HEIGHT) {
            draggingScrollbar = true;
            dragTo(y);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && draggingScrollbar) {
            dragTo(y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void dragTo(double y) {
        double travel = LIST_HEIGHT - thumbHeight();
        double fraction = (y - top - LIST_TOP - thumbHeight() / 2.0) / travel;
        scrollTo((int) Math.round(fraction * maxOffset()));
    }

    // Board rendering, item previews, and tooltips

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + HEIGHT, 0xff252a30);
        graphics.fill(left, top, left + panelWidth, top + 3, AMBER);
        graphics.fill(left + 5, top + 6, left + panelWidth - 5, top + 24, 0xff191d22);
        graphics.drawString(font, title, left + 10, top + 11, AMBER);
        graphics.fill(left + 5, top + 48, left + divider - 2, top + 221, 0xff191d22);
        graphics.fill(left + divider + 1, top + 48, left + panelWidth - 5, top + 221, 0xff191d22);
        if (posting) {
            drawPostForm(graphics);
        } else if (requests().isEmpty()) {
            String empty = switch (tab) {
                case ONE_TIME -> "no_one_time";
                case ACCEPTED -> "no_accepted";
                case PLAYERS -> "no_player_posts";
                case HUNTS -> "pvp_empty";
                case REQUESTS -> "empty";
            };
            graphics.drawWordWrap(font, text(empty),
                    left + 10, top + 58, divider - 23, MUTED);
        } else if (maxOffset() > 0) {
            int y = top + LIST_TOP;
            int thumb = y + offset * (LIST_HEIGHT - thumbHeight()) / maxOffset();
            graphics.fill(trackX(), y, trackX() + 7, y + LIST_HEIGHT, 0xff343c45);
            graphics.fill(trackX() + 1, thumb, trackX() + 6, thumb + thumbHeight(), AMBER);
        }
        if (tab == Tab.HUNTS) {
            int x = left + divider + 6;
            if (view.pvpEnabled()) {
                graphics.drawString(font, text("pvp_name"), x, top + 58, TEXT);
                graphics.drawString(font, text("post_reward"), x, top + 96, TEXT);
            } else {
                graphics.drawWordWrap(font, text("pvp_disabled"), x, top + 58, panelWidth - divider - 15, MUTED);
            }
        } else if (!posting) {
            drawRequest(graphics);
        }
        Component status = view.status().getString().isEmpty()
                ? text(posting ? "post_hint" : tab == Tab.HUNTS ? "pvp_hint"
                        : tab == Tab.ACCEPTED ? "accepted_hint" : "browse_hint") : view.status();
        graphics.drawWordWrap(font, status, left + 10, top + STATUS_Y, panelWidth - 86, MUTED);
    }

    private void drawPostForm(GuiGraphics graphics) {
        int x = left + 15;
        ItemStack item = requestedItem();
        graphics.fill(x - 1, top + 53, x + 17, top + 71, AMBER);
        graphics.fill(x, top + 54, x + 16, top + 70, 0xff343c45);
        if (item.isEmpty()) {
            String hint = ModList.get().isLoaded("jei") ? "post_drop_item" : "post_no_sample";
            graphics.drawWordWrap(font, text(hint), x + 21, top + 54, divider - 43, MUTED);
        } else {
            graphics.renderItem(item, x, top + 54);
            drawTwoLines(graphics, item.getHoverName(), x + 21, top + 56, divider - 44);
        }
        Component quantityLabel = item.isEmpty() ? text("post_quantity")
                : text("post_quantity_max", BountyView.maxQuantity(item));
        graphics.drawString(font, quantityLabel, x, top + 85, TEXT);
        graphics.drawString(font, text("post_reward"), x, top + 124, TEXT);
        graphics.drawWordWrap(font, text("post_balance", view.balance()), left + divider + 6, top + 55,
                panelWidth - divider - 15, AMBER);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        var request = selectedRequest();
        if (posting && mouseX >= left + 15 && mouseX < left + 31
                && mouseY >= top + 54 && mouseY < top + 70 && !requestedItem().isEmpty()) {
            graphics.renderTooltip(font, requestedItem(), mouseX, mouseY);
        }
        if (!posting && request != null && tab != Tab.HUNTS) {
            itemGrid(graphics, requirementIcons, top + 93, mouseX, mouseY, true);
            itemGrid(graphics, rewardIcons, top + 124, mouseX, mouseY, true);
        }
    }

    private void drawRequest(GuiGraphics graphics) {
        BountyView.Request request = selectedRequest();
        if (request == null) {
            return;
        }
        int x = left + divider + 6;
        int detailWidth = panelWidth - divider - 15;
        graphics.drawString(font, text(tab == Tab.ONE_TIME ? "one_time_request" : tab == Tab.PLAYERS ? "player_request"
                : request.colony() ? "colony_request" : "daily_request"), x, top + 54, AMBER);
        drawTwoLines(graphics, Component.literal(request.recipient()), x, top + 67, detailWidth);
        graphics.drawString(font, text("requirements_label"), x, top + 83, TEXT);
        itemGrid(graphics, requirementIcons, top + 93, 0, 0, false);
        graphics.drawString(font, text("rewards_label"), x, top + 114, AMBER);
        itemGrid(graphics, rewardIcons, top + 124, 0, 0, false);
        if (tab == Tab.ACCEPTED && request.colonistDelivery()) {
            graphics.drawWordWrap(font, text("colonist_hint"), x, top + 164, detailWidth, MUTED);
        }
    }

    private void itemGrid(GuiGraphics graphics, List<BountyHud.Icon> items, int y, int mouseX, int mouseY, boolean tooltip) {
        int x = left + divider + 6;
        int step = Math.min(22, (panelWidth - divider - 15) / 9);
        if (step <= 0) {
            return;
        }
        float scale = Math.min(1, step / 18f);
        for (int i = 0; i < items.size(); i++) {
            BountyHud.Icon icon = items.get(i);
            int itemX = x + i % 9 * step;
            int itemY = y + i / 9 * 18;
            if (tooltip) {
                if (mouseX >= itemX && mouseX < itemX + step && mouseY >= itemY && mouseY < itemY + 17) {
                    ItemStack item = icon.stack();
                    graphics.renderComponentTooltip(font, List.of(
                            text("requested_item", item.getCount(), item.getHoverName())), mouseX, mouseY);
                }
            } else {
                graphics.pose().pushPose();
                graphics.pose().translate(itemX, itemY, 0);
                graphics.pose().scale(scale, scale, 1);
                BountyHud.drawIcon(graphics, icon, 0, 0);
                graphics.pose().popPose();
            }
        }
    }

    private void drawTwoLines(GuiGraphics graphics, Component text, int x, int y, int width) {
        var lines = font.split(text, width);
        for (int index = 0; index < Math.min(2, lines.size()); index++) {
            graphics.drawString(font, lines.get(index), x, y + index * 9, TEXT);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("bounty.onionsshopcoins." + key, CoinText.groupedArguments(args));
    }

    // Board buttons, pin controls, and request rows

    private class BoardButton extends Button {
        BoardButton(int x, int y, int width, int height, Component message, OnPress action) {
            super(x, y, width, height, message, action, DEFAULT_NARRATION);
        }

        void frame(GuiGraphics graphics, boolean highlight) {
            int x = getX();
            int y = getY();
            graphics.fill(x, y, x + getWidth(), y + getHeight(), highlight ? AMBER : 0xff535d68);
            graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1,
                    highlight ? 0xff454039 : active ? 0xff343c45 : 0xff262b31);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            frame(graphics, active && isHoveredOrFocused());
            String label = font.plainSubstrByWidth(getMessage().getString(), getWidth() - 4);
            graphics.drawCenteredString(font, label, getX() + getWidth() / 2, getY() + 4,
                    active ? TEXT : MUTED);
        }
    }

    private final class PinButton extends BoardButton {
        private final BountyView.Request request;

        PinButton(int x, int y, BountyView.Request request) {
            super(x, y, 20, ROW_HEIGHT - 2, text(BountyHud.pinned(request) ? "unpin" : "pin"), button -> {
                BountyHud.toggle(request, tab == Tab.ACCEPTED);
                rebuildWidgets();
            });
            this.request = request;
            active = BountyHud.canPin(request);
            setTooltip(Tooltip.create(active ? getMessage() : text("pin_limit")));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean pinned = BountyHud.pinned(request);
            frame(graphics, pinned || isHoveredOrFocused() && active);
            int x = getX() + 10;
            int y = getY() + 5;
            int color = pinned ? AMBER : active ? TEXT : MUTED;
            graphics.fill(x - 3, y, x + 3, y + 2, color);
            graphics.fill(x - 2, y + 2, x + 2, y + 6, color);
            graphics.fill(x - 4, y + 6, x + 4, y + 8, color);
            graphics.fill(x, y + 8, x + 1, y + 13, color);
        }
    }

    private final class RequestButton extends BoardButton {
        private final BountyView.Request request;
        private final int row;

        RequestButton(int x, int y, int width, BountyView.Request request, int row, OnPress action) {
            super(x, y, width, ROW_HEIGHT - 2, Component.literal(request.recipient()), action);
            this.request = request;
            this.row = row;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            frame(graphics, row == selected || isHoveredOrFocused());
            graphics.renderItem(request.item(), getX() + 4, getY() + 3);
            graphics.drawString(font, font.plainSubstrByWidth(request.recipient(), getWidth() - 28),
                    getX() + 24, getY() + 3, TEXT);
            String detail = (tab == Tab.HUNTS ? text("reward", request.reward())
                    : request.requirements().size() > 1 ? text("bundle_summary", request.requirements().size())
                    : text("requested_item", request.quantity(), request.item().getHoverName())).getString();
            graphics.drawString(font, font.plainSubstrByWidth(detail, getWidth() - 28),
                    getX() + 24, getY() + 12, MUTED);
        }
    }
}
