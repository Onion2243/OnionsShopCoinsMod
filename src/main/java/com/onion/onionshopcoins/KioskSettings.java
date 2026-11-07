package com.onion.onionshopcoins;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

public final class KioskSettings {
    public static final String SHOP = "Shop Offers";
    public static final String SHOP_LIMIT = "Daily Shop Purchase Limit";
    public static final String BUYBACK = "Buyback Offers";
    public static final String MERCHANTS = "Traveling Merchants";
    public static final String COLONY = "MineColonies";
    public static final String BOARD = "Bounty Board";
    public static final String ORDERS = "Enable Building Orders";
    public static final String PRICES = "Price per Item";
    public static final String COLONY_REQUESTS = "Enable MineColonies Requests";
    public static final String COLONIST_DELIVERY = "Deliver Colony Requests to Colonists";
    public static final String PVP_BOUNTIES = "Enable PvP Bounties";
    public static final String QUESTS = "One-Time Bounties";
    public static final String REPEATABLE = "Repeatable Bounties";
    public static final String REWARDS = "Item Rewards";
    public static final String COIN_REWARDS = "Coin Rewards";
    public static final int QUEST_LIMIT = 256;
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("onionsshopcoins/settings.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final JsonObject DEFAULTS = loadDefaults();
    private static Settings current = parse(DEFAULTS);
    private static FileStamp stamp;
    private static long lastCheck = System.nanoTime() - TimeUnit.SECONDS.toNanos(1);
    private static String lastWarning;

    // Typed settings shared by the server and config editor

    public record ShopOffer(ResourceLocation item, int quantity, int price, int dailyLimit) {}
    public record MerchantOffer(ResourceLocation item, int quantity, int price, int stock) {}
    public record Merchant(ResourceLocation id, String name, List<MerchantOffer> offers) {}
    public record MerchantOptions(int daysPerVisit, List<Merchant> rotation) {}
    public record BuybackOffer(ResourceLocation item, int payout, int dailyLimit) {}
    public record ColonyOptions(boolean buildingOrders, Map<ResourceLocation, Integer> prices) {}
    public record BountyDefinition(ResourceLocation id, String title, List<ItemRequirement> requirements,
                                List<ItemReward> rewards, int coins,
                                List<ResourceLocation> dependencies) {}
    public record ItemReward(ResourceLocation item, int count) {}
    public record ItemRequirement(ResourceLocation item, int quantity) {}
    public static final int REQUIREMENT_LIMIT = 6;
    public record BountyOptions(boolean colonyRequests, boolean colonistDelivery, boolean pvpBounties,
                                List<BountyDefinition> oneTimeBounties,
                                List<BountyDefinition> repeatableBounties) {}
    public record Settings(int dailyShopLimit, List<ShopOffer> offers, List<BuybackOffer> buyback, MerchantOptions merchants,
                           ColonyOptions colony, BountyOptions bounty) {}
    private record FileStamp(FileTime modified, long size, Object fileKey) {}

    private KioskSettings() {}

    // File initialization and upgrades

    static void initialize() {
        if (Files.notExists(FILE)) {
            try {
                JsonObject settings = withDefaults(LegacySettings.importSettings());
                normalizeRewards(settings);
                parse(settings);
                write(format(settings));
                LegacySettings.archive();
            } catch (IOException | RuntimeException error) {
                OnionsShopCoins.LOGGER.warn("Could not initialize {}. Existing files were kept.", FILE, error);
            }
        } else {
            try {
                JsonObject document = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
                JsonObject board = group(document, BOARD);
                boolean changed = addDailyLimitFields(document);
                if (!document.has(SHOP_LIMIT)) {
                    document.addProperty(SHOP_LIMIT, 0);
                    changed = true;
                }
                if (!document.has(MERCHANTS)) {
                    document.add(MERCHANTS, DEFAULTS.get(MERCHANTS).deepCopy());
                    changed = true;
                }
                if (!document.has(BUYBACK)) {
                    document.add(BUYBACK, DEFAULTS.get(BUYBACK).deepCopy());
                    changed = true;
                }
                if (!board.has(PVP_BOUNTIES)) {
                    changed = true;
                    board.addProperty(PVP_BOUNTIES, false);
                }
                for (String key : List.of(QUESTS, REPEATABLE)) {
                    if (!board.has(key)) {
                        board.add(key, DEFAULTS.getAsJsonObject(BOARD).get(key).deepCopy());
                        changed = true;
                    }
                    changed |= migrateRewards(board.getAsJsonArray(key));
                }
                changed |= upgradeStockBounties(board);
                if (changed) {
                    document.add(BOARD, board);
                    parse(document);
                    write(format(document));
                }
            } catch (IOException | RuntimeException error) {
                OnionsShopCoins.LOGGER.warn("Could not update bounty settings in {}.", FILE, error);
            }
        }
        settings();
    }

    // Share one validated snapshot across board and Kiosk lookups.
    public static synchronized Settings settings() {
        long now = System.nanoTime();
        if (now - lastCheck < TimeUnit.SECONDS.toNanos(1)) {
            return current;
        }
        lastCheck = now;
        try {
            BasicFileAttributes attributes = Files.readAttributes(FILE, BasicFileAttributes.class);
            FileStamp next = new FileStamp(attributes.lastModifiedTime(), attributes.size(), attributes.fileKey());
            if (!next.equals(stamp)) {
                stamp = next;
                current = parse(JsonParser.parseString(Files.readString(FILE)).getAsJsonObject());
                lastWarning = null;
            }
        } catch (IOException | RuntimeException error) {
            String warning = error.toString();
            if (!warning.equals(lastWarning)) {
                OnionsShopCoins.LOGGER.warn("Could not read {}. Keeping the last valid settings.", FILE, error);
                lastWarning = warning;
            }
        }
        return current;
    }

    public static BountyOptions bountyOptions() {
        return settings().bounty();
    }

    // Config editor and atomic saves

    public static String editorText() throws IOException {
        return Files.exists(FILE) ? Files.readString(FILE) : format(DEFAULTS);
    }

    public static JsonObject editorDocument(String source) {
        JsonObject document = withDefaults(JsonParser.parseString(source).getAsJsonObject());
        normalizeRewards(document);
        parse(document);
        return document;
    }

    private static JsonObject withDefaults(JsonObject source) {
        JsonObject document = DEFAULTS.deepCopy();
        source.entrySet().forEach(entry -> {
            var existing = document.get(entry.getKey());
            if (existing != null && existing.isJsonObject() && entry.getValue().isJsonObject()) {
                entry.getValue().getAsJsonObject().entrySet().forEach(setting ->
                        existing.getAsJsonObject().add(setting.getKey(), setting.getValue()));
            } else {
                document.add(entry.getKey(), entry.getValue());
            }
        });
        return document;
    }

    public static synchronized void save(String original, String edited) throws IOException {
        JsonObject document = withDefaults(JsonParser.parseString(edited).getAsJsonObject());
        normalizeRewards(document);
        Settings next = parse(document);
        if (!editorText().equals(original)) {
            throw new IOException("The settings file changed on disk. Reopen the editor to load it again.");
        }
        write(format(document));
        current = next;
        stamp = null;
        lastWarning = null;
    }

    static JsonObject offer(String id, int quantity, int price) {
        JsonObject entry = new JsonObject();
        entry.addProperty("Item", id);
        entry.addProperty("Items per Purchase", quantity);
        entry.addProperty("Coin Price", price);
        entry.addProperty("Daily Purchase Limit", 0);
        return entry;
    }

    // Parse market, colony, and bounty sections

    private static Settings parse(JsonObject document) {
        List<ShopOffer> offers = new ArrayList<>();
        JsonArray rows = document.has(SHOP) ? document.getAsJsonArray(SHOP) : DEFAULTS.getAsJsonArray(SHOP);
        for (var row : rows) {
            var entry = row.getAsJsonObject();
            if (!entry.has("Item") || !entry.getAsJsonPrimitive("Item").isString()) {
                throw new IllegalArgumentException("Each Shop Offers entry needs an Item ID.");
            }
            offers.add(new ShopOffer(itemId(entry.get("Item").getAsString()),
                    integer(entry, "Items per Purchase", 1, 64), integer(entry, "Coin Price", 1, Integer.MAX_VALUE),
                    limit(entry, "Daily Purchase Limit")));
        }
        JsonObject colony = group(document, COLONY);
        Map<ResourceLocation, Integer> prices = new HashMap<>();
        if (colony.has(PRICES)) {
            JsonObject overrides = colony.getAsJsonObject(PRICES);
            for (String id : overrides.keySet()) {
                prices.put(itemId(id), integer(overrides, id, 0, Integer.MAX_VALUE));
            }
        }
        JsonObject board = group(document, BOARD);
        return new Settings(limit(document, SHOP_LIMIT), List.copyOf(offers), parseBuyback(document), parseMerchants(document), new ColonyOptions(option(colony, ORDERS), Map.copyOf(prices)),
                new BountyOptions(option(board, COLONY_REQUESTS), option(board, COLONIST_DELIVERY),
                        board.has(PVP_BOUNTIES) && option(board, PVP_BOUNTIES),
                        parseBounties(board, QUESTS), parseBounties(board, REPEATABLE)));
    }

    private static MerchantOptions parseMerchants(JsonObject document) {
        JsonObject options = (document.has(MERCHANTS) ? document : DEFAULTS).getAsJsonObject(MERCHANTS);
        int days = integer(options, "Days per Visit", 1, 365);
        List<Merchant> rotation = new ArrayList<>();
        Set<ResourceLocation> ids = new HashSet<>();
        for (var row : options.getAsJsonArray("Rotation")) {
            var entry = row.getAsJsonObject();
            ResourceLocation id = itemId(string(entry, "ID"));
            if (!ids.add(id)) {
                throw new IllegalArgumentException("Duplicate traveling merchant ID: " + id);
            }
            Set<ResourceLocation> items = new HashSet<>();
            List<MerchantOffer> offers = new ArrayList<>();
            for (var stock : entry.getAsJsonArray("Offers")) {
                var offer = stock.getAsJsonObject();
                ResourceLocation item = itemId(string(offer, "Item"));
                if (!items.add(item)) {
                    throw new IllegalArgumentException("Duplicate item for merchant " + id + ": " + item);
                }
                offers.add(new MerchantOffer(item, integer(offer, "Items per Purchase", 1, 64),
                        integer(offer, "Coin Price", 1, Integer.MAX_VALUE),
                        limit(offer, "Stock per Visit")));
            }
            rotation.add(new Merchant(id, string(entry, "Name"), List.copyOf(offers)));
        }
        return new MerchantOptions(days, List.copyOf(rotation));
    }

    private static List<BuybackOffer> parseBuyback(JsonObject document) {
        JsonArray rows = (document.has(BUYBACK) ? document : DEFAULTS).getAsJsonArray(BUYBACK);
        List<BuybackOffer> offers = new ArrayList<>();
        Set<ResourceLocation> items = new HashSet<>();
        for (var row : rows) {
            var entry = row.getAsJsonObject();
            ResourceLocation item = itemId(string(entry, "Item"));
            if (!items.add(item)) {
                throw new IllegalArgumentException("Duplicate buyback item: " + item);
            }
            offers.add(new BuybackOffer(item, integer(entry, "Coins per Item", 1, Integer.MAX_VALUE),
                    limit(entry, "Daily Sell Limit")));
        }
        return List.copyOf(offers);
    }

    private static List<BountyDefinition> parseBounties(JsonObject board, String key) {
        JsonArray rows = board.has(key) ? board.getAsJsonArray(key)
                : DEFAULTS.getAsJsonObject(BOARD).getAsJsonArray(key);
        if (rows.size() > QUEST_LIMIT) {
            throw new IllegalArgumentException(key + " supports up to " + QUEST_LIMIT + " entries.");
        }
        Map<ResourceLocation, BountyDefinition> quests = new LinkedHashMap<>();
        for (var row : rows) {
            JsonObject entry = row.getAsJsonObject();
            ResourceLocation id = itemId(string(entry, "ID"));
            List<ResourceLocation> dependencies = new ArrayList<>();
            if (key.equals(QUESTS) && entry.has("Dependencies")) {
                for (var dependency : entry.getAsJsonArray("Dependencies")) {
                    if (!dependency.isJsonPrimitive() || !dependency.getAsJsonPrimitive().isString()) {
                        throw new IllegalArgumentException("Dependencies must contain bounty IDs.");
                    }
                    dependencies.add(itemId(dependency.getAsString()));
                }
            }
            int coins = entry.has(COIN_REWARDS) ? integer(entry, COIN_REWARDS, 0, Integer.MAX_VALUE) : 0;
            var rewards = parseRewards(entry);
            if (coins == 0 && rewards.isEmpty()) {
                throw new IllegalArgumentException("A bounty needs Item Rewards or Coin Rewards: " + id);
            }
            var quest = new BountyDefinition(id, string(entry, "Title"), parseRequirements(entry), rewards, coins,
                    List.copyOf(dependencies));
            if (quests.putIfAbsent(id, quest) != null) {
                throw new IllegalArgumentException("Duplicate bounty ID: " + id);
            }
        }
        Set<ResourceLocation> checked = new HashSet<>();
        Set<ResourceLocation> visiting = new HashSet<>();
        for (ResourceLocation id : quests.keySet()) {
            checkDependencies(id, quests, checked, visiting);
        }
        return List.copyOf(quests.values());
    }

    private static List<ItemRequirement> parseRequirements(JsonObject entry) {
        if (!entry.has("Requirements")) {
            return List.of(new ItemRequirement(itemId(string(entry, "Item")), integer(entry, "Quantity", 1, 2304)));
        }
        JsonArray rows = entry.getAsJsonArray("Requirements");
        if (rows.isEmpty() || rows.size() > REQUIREMENT_LIMIT) {
            throw new IllegalArgumentException("Requirements must contain 1 to " + REQUIREMENT_LIMIT + " items.");
        }
        Set<ResourceLocation> items = new HashSet<>();
        List<ItemRequirement> requirements = new ArrayList<>();
        for (var row : rows) {
            JsonObject requirement = row.getAsJsonObject();
            ResourceLocation item = itemId(string(requirement, "Item"));
            if (!items.add(item)) {
                throw new IllegalArgumentException("Duplicate bounty requirement: " + item);
            }
            requirements.add(new ItemRequirement(item, integer(requirement, "Quantity", 1, 2304)));
        }
        return List.copyOf(requirements);
    }

    private static List<ItemReward> parseRewards(JsonObject entry) {
        if (!entry.has(REWARDS) && entry.has("Coin Reward")) {
            return physicalCoins(integer(entry, "Coin Reward", 1, Integer.MAX_VALUE));
        }
        JsonArray rows = entry.getAsJsonArray(REWARDS);
        if (rows == null) {
            return List.of();
        }
        if (rows.size() > 16) {
            throw new IllegalArgumentException("Item Rewards supports up to 16 entries.");
        }
        List<ItemReward> rewards = new ArrayList<>();
        for (var row : rows) {
            JsonObject reward = row.getAsJsonObject();
            rewards.add(new ItemReward(itemId(string(reward, "Item")), integer(reward, "Count", 1, Integer.MAX_VALUE)));
        }
        return List.copyOf(rewards);
    }

    // Upgrade legacy settings without replacing custom offers or quests.

    private static boolean migrateRewards(JsonArray quests) {
        boolean changed = false;
        for (var row : quests) {
            JsonObject quest = row.getAsJsonObject();
            if (!quest.has(REWARDS) && quest.has("Coin Reward")) {
                JsonArray rewards = new JsonArray();
                for (ItemReward reward : parseRewards(quest)) {
                    JsonObject item = new JsonObject();
                    item.addProperty("Item", reward.item().toString());
                    item.addProperty("Count", reward.count());
                    rewards.add(item);
                }
                quest.add(REWARDS, rewards);
                quest.remove("Coin Reward");
                changed = true;
            }
        }
        return changed;
    }

    private static boolean addDailyLimitFields(JsonObject document) {
        if (!document.has(SHOP)) {
            return false;
        }
        boolean changed = false;
        for (var row : document.getAsJsonArray(SHOP)) {
            JsonObject offer = row.getAsJsonObject();
            if (!offer.has("Daily Purchase Limit")) {
                offer.addProperty("Daily Purchase Limit", 0);
                changed = true;
            }
        }
        return changed;
    }

    private static boolean upgradeStockBounties(JsonObject board) {
        JsonArray stock = DEFAULTS.getAsJsonObject(BOARD).getAsJsonArray(REPEATABLE);
        JsonArray previous = new JsonArray();
        for (var entry : stock) {
            if (!entry.getAsJsonObject().has("Requirements")) {
                previous.add(entry);
            }
        }
        if (!previous.equals(board.getAsJsonArray(REPEATABLE))) {
            return false;
        }
        board.add(REPEATABLE, stock.deepCopy());
        return true;
    }

    private static void normalizeRewards(JsonObject document) {
        JsonObject board = document.getAsJsonObject(BOARD);
        for (String key : List.of(QUESTS, REPEATABLE)) {
            migrateRewards(board.getAsJsonArray(key));
        }
    }

    public static List<ItemReward> physicalCoins(int amount) {
        int[] values = {200, 100, 50, 10, 5, 1};
        String[] names = {"200", "100", "fifty", "ten", "five", "one"};
        List<ItemReward> rewards = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            int count = amount / values[i];
            if (count > 0) {
                rewards.add(new ItemReward(ResourceLocation.fromNamespaceAndPath(OnionsShopCoins.MODID,
                        "coin_value_" + names[i]), count));
                amount %= values[i];
            }
        }
        return List.copyOf(rewards);
    }

    private static void checkDependencies(ResourceLocation id, Map<ResourceLocation, BountyDefinition> quests,
                                          Set<ResourceLocation> checked, Set<ResourceLocation> visiting) {
        if (checked.contains(id)) {
            return;
        }
        if (!quests.containsKey(id)) {
            throw new IllegalArgumentException("Unknown bounty dependency: " + id);
        }
        if (!visiting.add(id)) {
            throw new IllegalArgumentException("Circular bounty dependency: " + id);
        }
        for (ResourceLocation dependency : quests.get(id).dependencies()) {
            checkDependencies(dependency, quests, checked, visiting);
        }
        visiting.remove(id);
        checked.add(id);
    }

    // Common JSON field validation

    private static String string(JsonObject entry, String key) {
        var value = entry.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank() || value.getAsString().length() > 256) {
            throw new IllegalArgumentException(key + " must contain 1 to 256 characters.");
        }
        return value.getAsString();
    }

    static JsonObject group(JsonObject document, String key) {
        return document.has(key) ? document.getAsJsonObject(key) : new JsonObject();
    }

    private static boolean option(JsonObject group, String key) {
        if (!group.has(key)) {
            return true;
        }
        if (!group.get(key).isJsonPrimitive() || !group.getAsJsonPrimitive(key).isBoolean()) {
            throw new IllegalArgumentException(key + " must be true or false.");
        }
        return group.get(key).getAsBoolean();
    }

    private static ResourceLocation itemId(String id) {
        ResourceLocation item = ResourceLocation.tryParse(id);
        if (item == null || item.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid item ID: " + id);
        }
        return item;
    }

    private static int limit(JsonObject entry, String key) {
        return entry.has(key) ? integer(entry, key, 0, Integer.MAX_VALUE) : 0;
    }

    private static int integer(JsonObject group, String key, int min, int max) {
        var value = group.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                int number = value.getAsBigDecimal().intValueExact();
                if (number >= min && number <= max) {
                    return number;
                }
            } catch (ArithmeticException ignored) {
                // Report the field name for fractional and out-of-range numbers.
            }
        }
        throw new IllegalArgumentException(key + " must be a whole number from " + min + " to " + max + ".");
    }

    // Bundled defaults and file replacement

    private static JsonObject loadDefaults() {
        var resource = KioskSettings.class.getResourceAsStream("/defaults/onionsshopcoins.json");
        if (resource == null) {
            throw new IllegalStateException("Bundled Kiosk settings are missing");
        }
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException error) {
            throw new IllegalStateException("Could not read bundled Kiosk settings", error);
        }
    }

    private static String format(JsonObject document) {
        return GSON.toJson(document) + System.lineSeparator();
    }

    private static void write(String text) throws IOException {
        Files.createDirectories(FILE.getParent());
        Path temporary = Files.createTempFile(FILE.getParent(), "settings-", ".tmp");
        try {
            Files.writeString(temporary, text);
            try {
                Files.move(temporary, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
