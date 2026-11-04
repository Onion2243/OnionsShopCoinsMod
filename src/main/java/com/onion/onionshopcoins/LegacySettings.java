package com.onion.onionshopcoins;

import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;

// Imports older files once. Gameplay reads only the new settings file.
final class LegacySettings {
    private static final Path CONFIG = FMLPaths.CONFIGDIR.get();
    private static final Path JSON = CONFIG.resolve("onionsshopcoins.json");
    private static final Path OFFERS = CONFIG.resolve("onionsshopcoins-offers.json");
    private static final Path TOML = CONFIG.resolve("onionsshopcoins-common.toml");

    private LegacySettings() {}

    static JsonObject importSettings() throws IOException {
        JsonObject result = Files.exists(JSON) ? readJson(JSON) : new JsonObject();
        JsonObject colony = KioskSettings.group(result, KioskSettings.COLONY);
        if (!result.has(KioskSettings.SHOP) && Files.exists(OFFERS)) {
            JsonArray catalog = new JsonArray();
            for (var value : readJson(OFFERS).getAsJsonArray("offers")) {
                var row = value.getAsJsonObject();
                JsonObject offer = new JsonObject();
                offer.add("Item", row.get("item"));
                offer.add("Items per Purchase", row.get("quantity"));
                offer.add("Coin Price", row.get("price"));
                catalog.add(offer);
            }
            result.add(KioskSettings.SHOP, catalog);
        }
        if (Files.exists(TOML)) {
            try (var reader = Files.newBufferedReader(TOML)) {
                var legacy = new TomlParser().parse(reader);
                List<String> offers = legacy.getOrElse("ticketOffers", List.of());
                if (!result.has(KioskSettings.SHOP) && !offers.isEmpty()) {
                    JsonArray catalog = new JsonArray();
                    for (String entry : offers) {
                        String[] fields = entry.strip().split("\\s+");
                        catalog.add(KioskSettings.offer(fields[0], Integer.parseInt(fields[1]), Integer.parseInt(fields[2])));
                    }
                    result.add(KioskSettings.SHOP, catalog);
                }
                if (!colony.has(KioskSettings.ORDERS)) {
                    colony.addProperty(KioskSettings.ORDERS, legacy.<Boolean>getOrElse("colonyOrders", true));
                }
                if (!colony.has(KioskSettings.PRICES)) {
                    JsonObject prices = new JsonObject();
                    for (String entry : legacy.<List<String>>getOrElse("colonyPrices", List.of())) {
                        String[] fields = entry.strip().split("\\s+");
                        prices.addProperty(fields[0], Integer.parseInt(fields[1]));
                    }
                    colony.add(KioskSettings.PRICES, prices);
                }
            }
        }
        result.add(KioskSettings.COLONY, colony);
        if (Files.exists(JSON) && !result.has(KioskSettings.SHOP)) {
            result.add(KioskSettings.SHOP, new JsonArray());
        }
        return result;
    }

    static void archive() {
        Path backup = CONFIG.resolve("onionsshopcoins/legacy-backup");
        try {
            for (Path file : List.of(JSON, OFFERS, TOML)) {
                if (Files.exists(file)) {
                    Files.createDirectories(backup);
                    Files.move(file, backup.resolve(file.getFileName()));
                }
            }
            try (var files = Files.newDirectoryStream(CONFIG, "onionsshopcoins-common*.toml.bak")) {
                for (Path file : files) {
                    Files.createDirectories(backup);
                    Files.move(file, backup.resolve(file.getFileName()));
                }
            }
        } catch (IOException error) {
            OnionsShopCoins.LOGGER.warn("Could not archive all old config files. The new settings file is active.", error);
        }
    }

    private static JsonObject readJson(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
