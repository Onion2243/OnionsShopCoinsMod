package com.onion.onionshopcoins.client;

import com.onion.onionshopcoins.ticket.TicketView;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class TicketHistoryScreen extends Screen {
    private static final int PER_PAGE = 6;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(ZoneId.systemDefault());
    final TicketScreen parent;
    private List<TicketView.Receipt> receipts;
    private int page;
    private int left;
    private int top;
    private int panelWidth;

    TicketHistoryScreen(TicketScreen parent, List<TicketView.Receipt> receipts) {
        super(text("history"));
        this.parent = parent;
        this.receipts = receipts;
    }

    void update(List<TicketView.Receipt> receipts) {
        this.receipts = receipts;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(420, width - 8);
        left = (width - panelWidth) / 2;
        top = (height - 206) / 2;
        int lastPage = Math.max(0, (receipts.size() - 1) / PER_PAGE);
        page = Math.min(page, lastPage);
        addRenderableWidget(Button.builder(text("history_back"), button -> onClose())
                .bounds(left + 8, top + 179, 86, 18).build());
        addRenderableWidget(Button.builder(text("page_back"), button -> move(-1))
                .bounds(left + panelWidth - 60, top + 179, 23, 18).build()).active = page > 0;
        addRenderableWidget(Button.builder(text("page_next"), button -> move(1))
                .bounds(left + panelWidth - 32, top + 179, 23, 18).build()).active = page < lastPage;
    }

    private void move(int step) {
        page += step;
        rebuildWidgets();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + 206, 0xff252a30);
        graphics.fill(left, top, left + panelWidth, top + 3, 0xffffac46);
        graphics.drawString(font, title, left + 9, top + 11, 0xffffac46);
        if (receipts.isEmpty()) {
            graphics.drawString(font, text("history_empty"), left + 9, top + 35, 0xffaab1b9);
        }
        int start = page * PER_PAGE;
        for (int index = start; index < Math.min(start + PER_PAGE, receipts.size()); index++) {
            TicketView.Receipt receipt = receipts.get(index);
            int y = top + 27 + (index - start) * 24;
            graphics.fill(left + 7, y, left + panelWidth - 7, y + 22, 0xff191d22);
            String amount = receipt.type().equals("bounty_items") ? ""
                    : (receipt.coins() > 0 ? "+" : "") + com.onion.onionshopcoins.CoinText.grouped(receipt.coins());
            graphics.drawString(font, amount, left + panelWidth - 12 - font.width(amount), y + 3, 0xffffac46);
            Component type = text("receipt_" + receipt.type());
            String label = receipt.detail().isEmpty() ? type.getString() : type.getString() + " | " + receipt.detail();
            graphics.drawString(font, font.plainSubstrByWidth(label, panelWidth - font.width(amount) - 29),
                    left + 11, y + 3, 0xffebedf0);
            String status = DATE.format(Instant.ofEpochMilli(receipt.time()));
            if (receipt.type().equals("purchase")) {
                long pending = Math.max(0, receipt.quantity() - receipt.collected() - receipt.shipped());
                status += "  " + text("receipt_tracking", pending, receipt.collected(), receipt.shipped()).getString();
            }
            graphics.drawString(font, font.plainSubstrByWidth(status, panelWidth - 22),
                    left + 11, y + 13, 0xffaab1b9);
        }
        graphics.drawCenteredString(font, text("page", page + 1, Math.max(1, (receipts.size() + PER_PAGE - 1) / PER_PAGE)),
                left + panelWidth / 2, top + 184, 0xffaab1b9);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int localY = mouseY - top - 27;
        int index = page * PER_PAGE + localY / 24;
        if (mouseX >= left + 7 && mouseX < left + panelWidth - 7 && localY >= 0 && localY < PER_PAGE * 24
                && index < receipts.size()) {
            var receipt = receipts.get(index);
            if (!receipt.detail().isEmpty()) {
                graphics.renderTooltip(font, Component.literal(receipt.detail()), mouseX, mouseY);
            }
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("ticket.onionsshopcoins." + key, args);
    }
}
