package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.KioskSettings.ItemReward;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class BountyData extends SavedData {
    private static final Factory<BountyData> FACTORY = new Factory<>(BountyData::new, BountyData::load);
    final Map<UUID, List<Claim>> claims = new HashMap<>();
    final Map<UUID, Long> fulfilled = new HashMap<>();
    final Map<Board, UUID> automation = new HashMap<>();

    record Board(String dimension, BlockPos position, Direction facing) {}

    record Claim(UUID recipient, String name, String dimension, BlockPos board, Direction facing, long day,
                 String workKey, ItemStack wanted, int remaining, int reward, List<ItemReward> itemRewards,
                 List<ItemStack> extraRequirements, int delivered) {
        List<ItemStack> requirements() {
            List<ItemStack> items = new ArrayList<>();
            items.add(wanted.copyWithCount(remaining));
            items.addAll(extraRequirements);
            return List.copyOf(items);
        }

        int totalRemaining() { return remaining + extraRequirements.stream().mapToInt(ItemStack::getCount).sum(); }
        Claim(UUID recipient, String name, String dimension, BlockPos board, Direction facing, long day,
              String workKey, ItemStack wanted, int remaining, int reward) {
            this(recipient, name, dimension, board, facing, day, workKey, wanted, remaining, reward, List.of(), List.of(), 0);
        }

        Claim withRemaining(int count, int unpaid) {
            return new Claim(recipient, name, dimension, board, facing, day, workKey, wanted, count, unpaid,
                    itemRewards, extraRequirements, delivered + remaining - count);
        }
    }

    static BountyData get(ServerPlayer player) {
        return get(player.serverLevel());
    }

    static BountyData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(FACTORY, "onionsshopcoins_bounties");
    }

    List<Claim> claims(UUID player) {
        return claims.getOrDefault(player, List.of());
    }

    void add(UUID player, Claim claim) {
        claims.computeIfAbsent(player, key -> new ArrayList<>()).add(claim);
        setDirty();
    }

    void remove(UUID player, Claim claim) {
        List<Claim> current = claims.get(player);
        if (current != null && current.remove(claim)) {
            if (current.isEmpty()) {
                claims.remove(player);
            }
            setDirty();
        }
    }

    void expire(long day) {
        boolean changed = false;
        for (List<Claim> current : claims.values()) {
            changed |= current.removeIf(claim -> claim.day() < day);
        }
        claims.values().removeIf(List::isEmpty);
        changed |= fulfilled.values().removeIf(completed -> completed < day);
        if (changed) {
            setDirty();
        }
    }

    private static BountyData load(CompoundTag tag, HolderLookup.Provider registries) {
        BountyData data = new BountyData();
        var claims = tag.getList("claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < claims.size(); i++) {
            CompoundTag row = claims.getCompound(i);
            ItemStack item = ItemStack.parseOptional(registries, row.getCompound("item"));
            Direction facing = Direction.byName(row.getString("facing"));
            String workKey = row.getString("workKey");
            int coins = row.getInt("reward");
            List<ItemReward> rewards = new ArrayList<>();
            for (Tag savedReward : row.getList("itemRewards", Tag.TAG_COMPOUND)) {
                CompoundTag reward = (CompoundTag) savedReward;
                ResourceLocation id = ResourceLocation.tryParse(reward.getString("item"));
                if (id != null && reward.getInt("count") > 0) {
                    rewards.add(new ItemReward(id, reward.getInt("count")));
                }
            }
            if (workKey.isEmpty() && !row.contains("coinRewards") && rewards.isEmpty() && coins > 0) {
                rewards.addAll(KioskSettings.physicalCoins(coins));
                coins = 0;
            }
            List<ItemStack> extra = new ArrayList<>();
            for (Tag saved : row.getList("extraRequirements", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag) saved;
                ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("item"));
                if (!stack.isEmpty() && entry.getInt("count") > 0) {
                    extra.add(stack.copyWithCount(entry.getInt("count")));
                }
            }
            if (row.hasUUID("player") && row.hasUUID("recipient") && !item.isEmpty()
                    && facing != null && facing.getAxis().isHorizontal() && row.getInt("remaining") > 0
                    && (coins > 0 || !rewards.isEmpty())) {
                data.add(row.getUUID("player"), new Claim(row.getUUID("recipient"), row.getString("name"),
                        row.getString("dimension"), BlockPos.of(row.getLong("board")), facing, row.getLong("day"),
                        workKey, item, row.getInt("remaining"), coins, List.copyOf(rewards), List.copyOf(extra), row.getInt("delivered")));
            }
        }
        CompoundTag fulfilled = tag.getCompound("fulfilled");
        for (String key : fulfilled.getAllKeys()) {
            data.fulfilled.put(UUID.fromString(key), fulfilled.getLong(key));
        }
        for (Tag entry : tag.getList("automation", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            Direction facing = Direction.byName(row.getString("facing"));
            if (row.hasUUID("owner") && facing != null && facing.getAxis().isHorizontal()) {
                data.automation.put(new Board(row.getString("dimension"), BlockPos.of(row.getLong("position")), facing),
                        row.getUUID("owner"));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var saved = new ListTag();
        claims.forEach((player, current) -> current.forEach(claim -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("player", player);
            row.putUUID("recipient", claim.recipient());
            row.putString("name", claim.name());
            row.putString("dimension", claim.dimension());
            row.putLong("board", claim.board().asLong());
            row.putString("facing", claim.facing().getName());
            row.putLong("day", claim.day());
            row.putString("workKey", claim.workKey());
            row.put("item", claim.wanted().save(registries));
            row.putInt("remaining", claim.remaining());
            row.putInt("delivered", claim.delivered());
            ListTag extra = new ListTag();
            for (ItemStack stack : claim.extraRequirements()) {
                CompoundTag entry = new CompoundTag();
                entry.put("item", stack.copyWithCount(1).save(registries));
                entry.putInt("count", stack.getCount());
                extra.add(entry);
            }
            row.put("extraRequirements", extra);
            row.putInt("reward", claim.reward());
            row.putBoolean("coinRewards", true);
            if (!claim.itemRewards().isEmpty()) {
                ListTag rewards = new ListTag();
                for (ItemReward reward : claim.itemRewards()) {
                    CompoundTag entry = new CompoundTag();
                    entry.putString("item", reward.item().toString());
                    entry.putInt("count", reward.count());
                    rewards.add(entry);
                }
                row.put("itemRewards", rewards);
            }
            saved.add(row);
        }));
        tag.put("claims", saved);
        CompoundTag completed = new CompoundTag();
        fulfilled.forEach((recipient, day) -> completed.putLong(recipient.toString(), day));
        tag.put("fulfilled", completed);
        ListTag automated = new ListTag();
        automation.forEach((board, owner) -> {
            CompoundTag row = new CompoundTag();
            row.putString("dimension", board.dimension());
            row.putLong("position", board.position().asLong());
            row.putString("facing", board.facing().getName());
            row.putUUID("owner", owner);
            automated.add(row);
        });
        tag.put("automation", automated);
        return tag;
    }
}
