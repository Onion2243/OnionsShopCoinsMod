package com.onion.onionshopcoins.client;

import com.onion.onionshopcoins.CoinText;
import com.onion.onionshopcoins.item.ModItems;
import com.onion.onionshopcoins.ticket.BountyView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BountyHud {
    private static final int WIDTH = 208;
    private static final LinkedHashMap<String, BountyView.Request> pins = new LinkedHashMap<>();
    private static final Set<String> accepted = new HashSet<>();
    private static List<Panel> panels = List.of();
    private static int panelHeight;
    private static int displayTick = Integer.MIN_VALUE;
    private static List<String> trackedKeys = List.of();
    private static int trackingRevision;

    private record Requirement(ItemStack icon, String name, String progress, int color) {}
    record Icon(ItemStack stack, ItemStack sprite, String count) {
        Icon(ItemStack stack) {
            this(stack, stack.copyWithCount(1), stack.getCount() > 1 ? CoinText.grouped(stack.getCount()) : null);
        }
    }
    private record Panel(String name, List<Requirement> requirements, List<Icon> rewards, int height) {}

    private BountyHud() {}

    // Pin selection and server updates

    static boolean pinned(BountyView.Request request) {
        return pins.containsKey(request.key());
    }

    static boolean canPin(BountyView.Request request) {
        return pinned(request) || pins.size() < BountyView.PIN_LIMIT;
    }

    static void toggle(BountyView.Request request, boolean claimed) {
        if (pinned(request)) {
            pins.remove(request.key());
            accepted.remove(request.key());
        } else if (canPin(request)) {
            pins.put(request.key(), request);
            if (claimed) {
                accepted.add(request.key());
            }
        }
        refreshPins();
    }

    static void update(BountyView view) {
        Set<String> missing = view.open() ? Set.of() : new HashSet<>(pins.keySet());
        for (var rows : List.of(view.oneTime(), view.requests(), view.accepted(), view.playerRequests(), view.pvp())) {
            for (var row : rows) {
                if (pins.replace(row.key(), row) != null && !view.open()) {
                    missing.remove(row.key());
                }
            }
        }
        for (var row : view.accepted()) {
            if (pinned(row)) {
                accepted.add(row.key());
            }
        }
        for (String key : missing) {
            if (key.startsWith("quest/") || key.startsWith("player/") || key.startsWith("hunt/")) {
                pins.remove(key);
            }
        }
        refreshPins();
    }

    public static void sync(BountyView.Tracking view) {
        if (view.revision() != trackingRevision) {
            return;
        }
        var active = new HashSet<String>();
        view.accepted().forEach(row -> {
            active.add(row.key());
            pins.replace(row.key(), row);
        });
        pins.keySet().removeIf(key -> !active.contains(key)
                && (accepted.contains(key) || isExpired(key, view.day())));
        accepted.clear();
        accepted.addAll(active);
        refreshPins();
    }

    private static void refreshPins() {
        displayTick = Integer.MIN_VALUE;
        List<String> keys = pins.keySet().stream().filter(key -> key.indexOf('/') == 36).toList();
        if (!trackedKeys.equals(keys) && Minecraft.getInstance().getConnection() != null) {
            trackedKeys = keys;
            PacketDistributor.sendToServer(
                    new BountyView.PinSelection(++trackingRevision, keys));
        }
    }

    private static boolean isExpired(String key, long day) {
        // Daily keys start with the claim UUID and end with the overworld day.
        return key.indexOf('/') == 36 && !key.endsWith("/" + day);
    }

    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        pins.clear();
        accepted.clear();
        panels = List.of();
        trackedKeys = List.of();
        trackingRevision = 0;
        displayTick = Integer.MIN_VALUE;
    }

    // HUD placement and progress rendering

    public static void render(RenderGuiEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.screen != null || client.options.hideGui || pins.isEmpty()) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        if (displayTick != client.player.tickCount) {
            preparePanels(client);
        }
        int width = WIDTH;
        int height = panelHeight;
        float scale = Math.min(1, Math.min((graphics.guiHeight() - 42f) / height,
                (graphics.guiWidth() - 12f) / width));
        var map = XaeroMinimapBounds.read();
        boolean bottom = map != null && map.y() + map.height() / 2 < graphics.guiHeight() / 2;
        if (map != null) {
            int room = bottom ? graphics.guiHeight() - 28 - (map.y() + map.height() + 6) : map.y() - 12;
            int beside = graphics.guiWidth() - 12 - (map.x() + map.width());
            // Fit above or below the minimap, or beside it when there is more room.
            scale = Math.min(scale, Math.max(room / (float) height, beside / (float) width));
        }
        if (scale <= 0) {
            return;
        }
        int x = graphics.guiWidth() - Math.round(width * scale) - 6;
        int y = bottom ? graphics.guiHeight() - Math.round(height * scale) - 28 : 6;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        int top = 0;
        for (var panel : panels) {
            graphics.fill(0, top, width, top + panel.height() - 3, 0xd921262c);
            graphics.drawString(client.font, panel.name(), 6, top + 5, 0xffffac46);
            int line = top + 17;
            for (var requirement : panel.requirements()) {
                graphics.renderItem(requirement.icon(), 5, line);
                graphics.drawString(client.font, requirement.name(), 24, line, 0xffebedf0);
                graphics.drawString(client.font, requirement.progress(), 24, line + 9, requirement.color());
                line += 19;
            }
            for (int i = 0; i < panel.rewards().size(); i++) {
                var reward = panel.rewards().get(i);
                int iconX = 6 + i % 8 * 23;
                int iconY = line + i / 8 * 18;
                drawIcon(graphics, reward, iconX, iconY);
            }
            top += panel.height();
        }
        graphics.pose().popPose();
    }

    // Prepare display data once per game tick, even on a high-refresh display.
    private static void preparePanels(Minecraft client) {
        Inventory inventory = client.player.getInventory();
        var next = new ArrayList<Panel>(pins.size());
        panelHeight = 0;
        for (var row : pins.values()) {
            var requirements = new ArrayList<Requirement>(row.requirements().size());
            for (int i = 0; i < row.requirements().size(); i++) {
                ItemStack item = row.requirements().get(i);
                int inBag = 0;
                for (ItemStack stack : inventory.items) {
                    if (ItemStack.isSameItemSameComponents(stack, item)) {
                        inBag += stack.getCount();
                    }
                }
                int deposited = row.deposited(i);
                int total = item.getCount() + (row.colony() ? deposited : 0);
                String progress = Component.translatable("bounty.onionsshopcoins.hud_progress",
                        CoinText.groupedArguments(inBag, deposited, total)).getString();
                requirements.add(new Requirement(item.copyWithCount(1),
                        client.font.plainSubstrByWidth(item.getHoverName().getString(), WIDTH - 28),
                        client.font.plainSubstrByWidth(progress, WIDTH - 28),
                        inBag + deposited >= total ? 0xff9fdf9d : 0xffc2cad2));
            }
            var rewards = rewardIcons(row);
            int height = 23 + requirements.size() * 19 + (rewards.size() + 7) / 8 * 18;
            next.add(new Panel(client.font.plainSubstrByWidth(row.recipient(), WIDTH - 12),
                    requirements, rewards, height));
            panelHeight += height;
        }
        panels = next;
        displayTick = client.player.tickCount;
    }

    static List<Icon> rewardIcons(BountyView.Request row) {
        if (row.reward() == 0) {
            return row.itemRewards().stream().map(Icon::new).toList();
        }
        var icons = new ArrayList<Icon>(row.itemRewards().size() + 1);
        icons.add(new Icon(new ItemStack(ModItems.COIN_VALUE_ONE.get(), row.reward())));
        row.itemRewards().forEach(item -> icons.add(new Icon(item)));
        return icons;
    }

    static void drawIcon(GuiGraphics graphics, Icon icon, int x, int y) {
        graphics.renderItem(icon.sprite(), x, y);
        if (icon.count() != null) {
            graphics.renderItemDecorations(Minecraft.getInstance().font, icon.sprite(), x, y, icon.count());
        }
    }
}
