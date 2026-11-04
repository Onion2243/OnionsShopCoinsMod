package com.onion.onionshopcoins.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.onion.onionshopcoins.KioskSettings;
import java.io.IOException;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ShopCoinsConfigScreen extends Screen {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private enum Section {
        SHOP("shop"), COLONY("colony"), BOUNTY("bounty"), QUESTS("quests");

        private final String label;

        Section(String label) {
            this.label = label;
        }
    }

    private final Screen parent;
    private final String original;
    private JsonObject document;
    private Section section = Section.SHOP;
    private String offers;
    private String prices;
    private String quests;
    private String repeatable;
    private boolean editRepeatable;
    private String raw;
    private Component error;

    public ShopCoinsConfigScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
        String source = null;
        try {
            source = KioskSettings.editorText();
            document = KioskSettings.editorDocument(source);
            offers = GSON.toJson(document.get(KioskSettings.SHOP));
            prices = GSON.toJson(document.getAsJsonObject(KioskSettings.COLONY).get(KioskSettings.PRICES));
            quests = GSON.toJson(document.getAsJsonObject(KioskSettings.BOARD).get(KioskSettings.QUESTS));
            repeatable = GSON.toJson(document.getAsJsonObject(KioskSettings.BOARD).get(KioskSettings.REPEATABLE));
        } catch (IOException | RuntimeException exception) {
            error = text("error", exception.getMessage());
        }
        original = source;
        raw = source == null ? "" : source;
    }

    @Override
    protected void init() {
        int editorWidth = Math.min(560, width - 24);
        int left = (width - editorWidth) / 2;
        if (document == null) {
            editor(left, 45, editorWidth, text("repair"), raw, value -> raw = value);
        } else {
            int tabWidth = (editorWidth - 12) / 4;
            for (Section tab : Section.values()) {
                Button button = Button.builder(text(tab.label), pressed -> {
                    section = tab;
                    rebuildWidgets();
                }).bounds(left + tab.ordinal() * (tabWidth + 4), 44, tabWidth, 20).build();
                addRenderableWidget(button).active = section != tab;
            }
            switch (section) {
                case SHOP -> editor(left, 84, editorWidth, text("offer_rows"), offers, value -> offers = value);
                case COLONY -> {
                    toggle(left, 72, editorWidth, KioskSettings.COLONY, KioskSettings.ORDERS);
                    editor(left, 109, editorWidth, text("price_rows"), prices, value -> prices = value);
                }
                case BOUNTY -> {
                    toggle(left, 72, editorWidth, KioskSettings.BOARD, KioskSettings.COLONY_REQUESTS);
                    toggle(left, 96, editorWidth, KioskSettings.BOARD, KioskSettings.COLONIST_DELIVERY);
                }
                case QUESTS -> {
                    addRenderableWidget(Button.builder(text(editRepeatable ? "edit_one_time" : "edit_repeatable"), button -> {
                        editRepeatable = !editRepeatable;
                        rebuildWidgets();
                    }).bounds(left, 70, editorWidth, 20).build());
                    editor(left, 107, editorWidth, text("quest_rows"), editRepeatable ? repeatable : quests, value -> {
                        if (editRepeatable) {
                            repeatable = value;
                        } else {
                            quests = value;
                        }
                    });
                }
            }
        }

        Button save = Button.builder(text("save"), button -> save())
                .bounds(width / 2 - 104, height - 27, 100, 20).build();
        addRenderableWidget(save).active = original != null;
        addRenderableWidget(Button.builder(text("cancel"), button -> onClose())
                .bounds(width / 2 + 4, height - 27, 100, 20).build());
    }

    private void editor(int left, int top, int editorWidth, Component label, String value,
                        Consumer<String> listener) {
        MultiLineEditBox box = new MultiLineEditBox(font, left, top, editorWidth, Math.max(24, height - top - 59),
                Component.empty(), label);
        box.setValue(value);
        box.setValueListener(listener);
        addRenderableWidget(box).active = original != null;
    }

    private void toggle(int left, int top, int editorWidth, String group, String key) {
        JsonObject options = document.getAsJsonObject(group);
        addRenderableWidget(CycleButton.onOffBuilder().withInitialValue(options.get(key).getAsBoolean())
                .create(left, top, editorWidth, 20, Component.literal(key),
                        (button, value) -> options.addProperty(key, value)));
    }

    private void save() {
        try {
            String edited = raw;
            if (document != null) {
                document.add(KioskSettings.SHOP, JsonParser.parseString(offers).getAsJsonArray());
                document.getAsJsonObject(KioskSettings.COLONY).add(KioskSettings.PRICES,
                        JsonParser.parseString(prices).getAsJsonObject());
                document.getAsJsonObject(KioskSettings.BOARD).add(KioskSettings.QUESTS,
                        JsonParser.parseString(quests).getAsJsonArray());
                document.getAsJsonObject(KioskSettings.BOARD).add(KioskSettings.REPEATABLE,
                        JsonParser.parseString(repeatable).getAsJsonArray());
                edited = GSON.toJson(document);
            }
            KioskSettings.save(original, edited);
            onClose();
        } catch (IOException | RuntimeException exception) {
            error = text("error", exception.getMessage());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 9, 0xffffac46);
        graphics.drawCenteredString(font, "config/onionsshopcoins/settings.json", width / 2, 22, 0xffdddddd);
        graphics.drawCenteredString(font, text("local"), width / 2, 33, 0xffaaaaaa);
        if (document != null && section != Section.BOUNTY) {
            String label = switch (section) {
                case SHOP -> "offer_rows";
                case COLONY -> "price_rows";
                case QUESTS -> "quest_rows";
                case BOUNTY -> throw new IllegalStateException();
            };
            int y = section == Section.QUESTS ? 95 : section == Section.COLONY ? 97 : 72;
            graphics.drawCenteredString(font, text(label), width / 2, y, 0xffdddddd);
        }
        if (error != null) {
            graphics.drawWordWrap(font, error, 12, height - 55, width - 24, 0xffff8c8c);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("onionsshopcoins.configuration." + key, arguments);
    }
}
