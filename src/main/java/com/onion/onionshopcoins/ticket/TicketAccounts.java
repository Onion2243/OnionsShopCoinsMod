package com.onion.onionshopcoins.ticket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class TicketAccounts extends SavedData {
    private static final Factory<TicketAccounts> FACTORY =
            new Factory<>(TicketAccounts::new, TicketAccounts::load);
    private final Map<UUID, Long> balances = new HashMap<>();
    private final Map<Output, List<QueuedOrder>> outputs = new HashMap<>();
    private final Map<UUID, List<TicketView.Receipt>> history = new HashMap<>();
    private final Map<UUID, Set<ResourceLocation>> completedQuests = new HashMap<>();
    final Map<UUID, PlayerBounty> bounties = new LinkedHashMap<>();

    record PlayerBounty(UUID owner, String name, ItemStack item, int quantity, int reward, boolean delivered) {}

    record QueuedOrder(UUID id, ItemStack stack) {
        QueuedOrder withCount(int amount) {
            return new QueuedOrder(id, stack.copyWithCount(amount));
        }
    }

    private record Output(UUID player, String dimension, BlockPos chute) {
        static Output at(ServerPlayer player, BlockPos chute) {
            return new Output(player.getUUID(), player.level().dimension().location().toString(), chute.immutable());
        }
    }

    static TicketAccounts get(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getDataStorage()
                .computeIfAbsent(FACTORY, "onionsshopcoins_ticket_accounts");
    }

    long balance(UUID player) {
        return balances.getOrDefault(player, 0L);
    }

    void setBalance(UUID player, long balance) {
        if (balance == 0) {
            balances.remove(player);
        } else {
            balances.put(player, balance);
        }
        setDirty();
    }

    List<QueuedOrder> orders(ServerPlayer player, BlockPos chute) {
        return outputs.getOrDefault(Output.at(player, chute), List.of());
    }

    List<TicketView.Receipt> history(ServerPlayer player) {
        return List.copyOf(history.getOrDefault(player.getUUID(), List.of()));
    }

    Set<ResourceLocation> completedQuests(UUID player) {
        return completedQuests.getOrDefault(player, Set.of());
    }

    // Save the completion marker alongside the coin reward.
    void completeQuest(ServerPlayer player, ResourceLocation id, String title, int quantity) {
        UUID owner = player.getUUID();
        completedQuests.computeIfAbsent(owner, ignored -> new HashSet<>()).add(id);
        record(player, "bounty_items", title, 0, quantity);
    }

    // The charge, receipt and pending payout are saved together.
    void purchase(ServerPlayer player, BlockPos chute, long price, ItemStack stack) {
        purchaseBatch(player, chute, price, List.of(new Purchase(stack, price)));
    }

    record Purchase(ItemStack stack, long price) {}

    void purchaseBatch(ServerPlayer player, BlockPos chute, long total, List<Purchase> purchases) {
        var queue = outputs.computeIfAbsent(Output.at(player, chute), key -> new ArrayList<>());
        for (Purchase purchase : purchases) {
            UUID id = UUID.randomUUID();
            ItemStack stack = purchase.stack();
            queue.add(new QueuedOrder(id, stack.copy()));
            record(player, id, "purchase", stack.getHoverName().getString() + " @ " + chute.toShortString(),
                    -purchase.price(), stack.getCount());
        }
        setBalance(player.getUUID(), balance(player.getUUID()) - total);
    }

    void record(ServerPlayer player, String type, String detail, long coins, long quantity) {
        record(player, UUID.randomUUID(), type, detail, coins, quantity);
    }

    private void record(ServerPlayer player, UUID id, String type, String detail, long coins, long quantity) {
        List<TicketView.Receipt> receipts = history.computeIfAbsent(player.getUUID(), key -> new ArrayList<>());
        String label = detail.length() <= 256 ? detail : detail.substring(0, 256);
        receipts.addFirst(new TicketView.Receipt(id, System.currentTimeMillis(), type, label, coins, quantity, 0, 0));
        if (receipts.size() > TicketView.HISTORY_LIMIT) {
            receipts.removeLast();
        }
        setDirty();
    }

    void track(ServerPlayer player, UUID id, int amount, boolean shipped) {
        if (id == null || amount == 0) {
            return;
        }
        List<TicketView.Receipt> receipts = history.getOrDefault(player.getUUID(), List.of());
        for (int index = 0; index < receipts.size(); index++) {
            TicketView.Receipt receipt = receipts.get(index);
            if (receipt.id().equals(id)) {
                receipts.set(index, new TicketView.Receipt(id, receipt.time(), receipt.type(), receipt.detail(),
                        receipt.coins(), receipt.quantity(), receipt.collected() + (shipped ? 0 : amount),
                        receipt.shipped() + (shipped ? amount : 0)));
                setDirty();
                return;
            }
        }
    }

    void updateOutput(ServerPlayer player, BlockPos chute, List<QueuedOrder> remaining) {
        Output output = Output.at(player, chute);
        if (remaining.isEmpty()) {
            outputs.remove(output);
        } else {
            outputs.put(output, remaining);
        }
        setDirty();
    }

    private static TicketAccounts load(CompoundTag tag, HolderLookup.Provider registries) {
        TicketAccounts accounts = new TicketAccounts();
        for (String key : tag.getAllKeys()) {
            if (tag.contains(key, Tag.TAG_LONG) && tag.getLong(key) > 0) {
                accounts.balances.put(UUID.fromString(key), tag.getLong(key));
            }
        }
        ListTag savedOutputs = tag.getList("outputs", Tag.TAG_COMPOUND);
        for (int index = 0; index < savedOutputs.size(); index++) {
            CompoundTag saved = savedOutputs.getCompound(index);
            ItemStack stack = ItemStack.parseOptional(registries, saved.getCompound("stack"));
            if (saved.hasUUID("player") && !stack.isEmpty() && saved.getInt("quantity") > 0) {
                stack.setCount(saved.getInt("quantity"));
                accounts.outputs.computeIfAbsent(new Output(saved.getUUID("player"), saved.getString("dimension"),
                        BlockPos.of(saved.getLong("chute"))), key -> new ArrayList<>()).add(new QueuedOrder(
                                saved.hasUUID("order") ? saved.getUUID("order") : null, stack));
            }
        }
        CompoundTag savedHistory = tag.getCompound("history");
        for (String key : savedHistory.getAllKeys()) {
            List<TicketView.Receipt> receipts = new ArrayList<>();
            ListTag saved = savedHistory.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(saved.size(), TicketView.HISTORY_LIMIT); i++) {
                CompoundTag row = saved.getCompound(i);
                if (row.hasUUID("id")) {
                    receipts.add(new TicketView.Receipt(row.getUUID("id"), row.getLong("time"), row.getString("type"),
                            row.getString("detail"), row.getLong("coins"), row.getLong("quantity"),
                            row.getLong("collected"), row.getLong("shipped")));
                }
            }
            accounts.history.put(UUID.fromString(key), receipts);
        }
        ListTag savedBounties = tag.getList("playerBounties", Tag.TAG_COMPOUND);
        for (int index = 0; index < savedBounties.size(); index++) {
            CompoundTag row = savedBounties.getCompound(index);
            ItemStack item = ItemStack.parseOptional(registries, row.getCompound("item"));
            int quantity = row.getInt("quantity");
            int reward = row.getInt("reward");
            if (row.hasUUID("id") && row.hasUUID("owner") && !item.isEmpty() && quantity > 0 && reward > 0) {
                accounts.bounties.put(row.getUUID("id"), new PlayerBounty(row.getUUID("owner"),
                        row.getString("name"), item, quantity, reward, row.getBoolean("delivered")));
            }
        }
        CompoundTag savedQuests = tag.getCompound("completedQuests");
        for (String owner : savedQuests.getAllKeys()) {
            ListTag ids = savedQuests.getList(owner, Tag.TAG_STRING);
            Set<ResourceLocation> completed = new HashSet<>();
            for (int i = 0; i < ids.size(); i++) {
                ResourceLocation id = ResourceLocation.tryParse(ids.getString(i));
                if (id != null) {
                    completed.add(id);
                }
            }
            accounts.completedQuests.put(UUID.fromString(owner), completed);
        }
        return accounts;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        balances.forEach((player, balance) -> tag.putLong(player.toString(), balance));
        ListTag savedOutputs = new ListTag();
        outputs.forEach((output, orders) -> orders.forEach(order -> {
            ItemStack stack = order.stack();
            CompoundTag saved = new CompoundTag();
            saved.putUUID("player", output.player());
            if (order.id() != null) {
                saved.putUUID("order", order.id());
            }
            saved.putString("dimension", output.dimension());
            saved.putLong("chute", output.chute().asLong());
            saved.putInt("quantity", stack.getCount());
            saved.put("stack", stack.copyWithCount(1).save(registries));
            savedOutputs.add(saved);
        }));
        tag.put("outputs", savedOutputs);
        CompoundTag savedHistory = new CompoundTag();
        history.forEach((player, receipts) -> {
            ListTag rows = new ListTag();
            for (TicketView.Receipt receipt : receipts) {
                CompoundTag row = new CompoundTag();
                row.putUUID("id", receipt.id());
                row.putLong("time", receipt.time());
                row.putString("type", receipt.type());
                row.putString("detail", receipt.detail());
                row.putLong("coins", receipt.coins());
                row.putLong("quantity", receipt.quantity());
                row.putLong("collected", receipt.collected());
                row.putLong("shipped", receipt.shipped());
                rows.add(row);
            }
            savedHistory.put(player.toString(), rows);
        });
        tag.put("history", savedHistory);
        ListTag savedBounties = new ListTag();
        bounties.forEach((id, bounty) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("id", id);
            row.putUUID("owner", bounty.owner());
            row.putString("name", bounty.name());
            row.put("item", bounty.item().save(registries));
            row.putInt("quantity", bounty.quantity());
            row.putInt("reward", bounty.reward());
            row.putBoolean("delivered", bounty.delivered());
            savedBounties.add(row);
        });
        tag.put("playerBounties", savedBounties);
        CompoundTag savedQuests = new CompoundTag();
        completedQuests.forEach((owner, completed) -> {
            ListTag ids = new ListTag();
            completed.forEach(id -> ids.add(StringTag.valueOf(id.toString())));
            savedQuests.put(owner.toString(), ids);
        });
        tag.put("completedQuests", savedQuests);
        return tag;
    }
}
