package com.onion.onionshopcoins.client;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;

final class OnlinePlayerPicker extends Screen {
    private static final int ROWS = 6;
    private static final int ROW_HEIGHT = 20;

    record Target(UUID id, String name) {}

    private final BountyScreen parent;
    private final Consumer<Target> onSelect;
    private List<Target> players = List.of();
    private int page;
    private int ticks;

    OnlinePlayerPicker(BountyScreen parent, Consumer<Target> onSelect) {
        super(text("pvp_pick_target"));
        this.parent = parent;
        this.onSelect = onSelect;
    }

    BountyScreen parent() {
        return parent;
    }

    @Override
    protected void init() {
        players = onlinePlayers();
        int lastPage = Math.max(0, (players.size() - 1) / ROWS);
        page = Math.min(page, lastPage);
        int listWidth = Math.min(210, width - 20);
        int left = (width - listWidth) / 2;
        int top = (height - 188) / 2;
        int start = page * ROWS;
        for (int index = start; index < Math.min(players.size(), start + ROWS); index++) {
            Target target = players.get(index);
            addRenderableWidget(Button.builder(Component.literal(target.name()), button -> {
                if (isOnline(target)) {
                    onSelect.accept(target);
                    onClose();
                } else {
                    rebuildWidgets();
                }
            }).bounds(left, top + 24 + (index - start) * ROW_HEIGHT, listWidth, 18).build());
        }
        addRenderableWidget(Button.builder(Component.literal("<"), button -> changePage(-1))
                .bounds(left, top + 147, 24, 18).build()).active = page > 0;
        addRenderableWidget(Button.builder(Component.literal(">"), button -> changePage(1))
                .bounds(left + listWidth - 24, top + 147, 24, 18).build()).active = page < lastPage;
        addRenderableWidget(Button.builder(text("back"), button -> onClose())
                .bounds(width / 2 - 42, top + 167, 84, 18).build());
    }

    static boolean isOnline(Target target) {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.getListedOnlinePlayers().stream().anyMatch(info ->
                info.getGameMode() != GameType.SPECTATOR && target.id().equals(info.getProfile().getId()));
    }

    private void changePage(int direction) {
        page += direction;
        rebuildWidgets();
    }

    static List<Target> onlinePlayers() {
        Minecraft client = Minecraft.getInstance();
        var connection = client.getConnection();
        if (connection == null || client.player == null) {
            return List.of();
        }
        UUID self = client.player.getUUID();
        return connection.getListedOnlinePlayers().stream()
                .filter(info -> info.getGameMode() != GameType.SPECTATOR && !self.equals(info.getProfile().getId()))
                .map(info -> new Target(info.getProfile().getId(), info.getProfile().getName()))
                .sorted(Comparator.comparing(Target::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && !onlinePlayers().equals(players)) {
            rebuildWidgets();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = (height - 188) / 2;
        graphics.drawCenteredString(font, title, width / 2, top + 5, 0xffffac46);
        if (players.isEmpty()) {
            graphics.drawCenteredString(font, text("pvp_no_targets"), width / 2, top + 53, 0xffaab1b9);
        }
        graphics.drawCenteredString(font, text("pvp_picker_page", page + 1,
                Math.max(1, (players.size() + ROWS - 1) / ROWS)), width / 2, top + 152, 0xffaab1b9);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("bounty.onionsshopcoins." + key, arguments);
    }
}
