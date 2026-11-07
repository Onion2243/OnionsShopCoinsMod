package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

public final class PvpBounties {
    static final long COOLDOWN = Duration.ofMinutes(30).toMillis();
    final LinkedHashMap<UUID, Hunt> active = new LinkedHashMap<>();
    private final HashMap<UUID, Long> cooldowns = new HashMap<>();

    record Hunt(UUID poster, String targetName, int reward) {}

    static Component post(ServerPlayer poster, UUID targetId, int reward) {
        if (!KioskSettings.bountyOptions().pvpBounties()) {
            return BountyBoard.message("pvp_disabled");
        }
        var server = poster.serverLevel().getServer();
        if (!server.isPvpAllowed()) {
            return BountyBoard.message("pvp_server_disabled");
        }
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null || target.isSpectator() || !target.isAlive()) {
            return BountyBoard.message("pvp_target");
        }
        TicketAccounts accounts = TicketAccounts.get(poster);
        return accounts.pvp.post(accounts, poster, target.getUUID(), target.getGameProfile().getName(), reward,
                System.currentTimeMillis());
    }

    Component post(TicketAccounts accounts, ServerPlayer poster, UUID target, String name, int reward, long now) {
        UUID owner = poster.getUUID();
        if (target.equals(owner)) {
            return BountyBoard.message("pvp_self");
        }
        if (active.containsKey(target)) {
            return BountyBoard.message("pvp_exists");
        }
        long remaining = cooldowns.getOrDefault(target, 0L) - now;
        if (remaining > 0) {
            return BountyBoard.message("pvp_cooldown", (remaining + 59_999) / 60_000);
        }
        if (active.size() >= BountyView.LIMIT || accounts.postedBounties(owner) >= BountyView.PLAYER_POST_LIMIT) {
            return BountyBoard.message("pvp_limit");
        }
        long balance = accounts.balance(owner);
        if (reward <= 0 || reward > BountyView.MAX_REWARD || balance < reward) {
            return BountyBoard.message("post_funds");
        }
        cooldowns.values().removeIf(until -> until <= now);
        active.put(target, new Hunt(owner, name, reward));
        accounts.setBalance(owner, balance - reward);
        accounts.record(poster, "bounty_escrow", name, -reward, 0);
        return BountyBoard.message("pvp_posted", name, reward);
    }

    Component cancel(TicketAccounts accounts, ServerPlayer poster, UUID target) {
        Hunt hunt = active.get(target);
        UUID owner = poster.getUUID();
        if (hunt == null || !hunt.poster().equals(owner)) {
            return BountyBoard.message("stale");
        }
        long balance = accounts.balance(owner);
        if (hunt.reward() > Long.MAX_VALUE - balance) {
            return TicketMachine.message("balance_limit");
        }
        active.remove(target);
        accounts.setBalance(owner, balance + hunt.reward());
        accounts.record(poster, "bounty_refund", hunt.targetName(), hunt.reward(), 0);
        return BountyBoard.message("post_cancelled", hunt.reward());
    }

    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer target
                && event.getSource().getEntity() instanceof ServerPlayer hunter
                && !hunter.isSpectator() && KioskSettings.bountyOptions().pvpBounties()) {
            TicketAccounts accounts = TicketAccounts.get(target);
            int paid = accounts.pvp.complete(accounts, target.getUUID(), hunter, System.currentTimeMillis());
            if (paid > 0) {
                hunter.displayClientMessage(BountyBoard.message("pvp_paid", paid), true);
            }
        }
    }

    int complete(TicketAccounts accounts, UUID target, ServerPlayer hunter, long now) {
        Hunt hunt = active.get(target);
        UUID winner = hunter.getUUID();
        if (hunt == null || target.equals(winner) || hunt.poster().equals(winner)
                || hunt.reward() > Long.MAX_VALUE - accounts.balance(winner)) {
            return 0;
        }
        active.remove(target);
        cooldowns.values().removeIf(until -> until <= now);
        cooldowns.put(target, now + COOLDOWN);
        accounts.creditBounty(winner, hunt.targetName(), 1, hunt.reward());
        return hunt.reward();
    }

    void load(CompoundTag tag) {
        for (Tag entry : tag.getList("active", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (row.hasUUID("target") && row.hasUUID("poster") && row.getInt("reward") > 0) {
                active.put(row.getUUID("target"), new Hunt(row.getUUID("poster"), row.getString("name"),
                        row.getInt("reward")));
            }
        }
        long now = System.currentTimeMillis();
        for (Tag entry : tag.getList("cooldowns", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (row.hasUUID("target") && row.getLong("until") > now) {
                cooldowns.put(row.getUUID("target"), row.getLong("until"));
            }
        }
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag posts = new ListTag();
        active.forEach((target, hunt) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("target", target);
            row.putUUID("poster", hunt.poster());
            row.putString("name", hunt.targetName());
            row.putInt("reward", hunt.reward());
            posts.add(row);
        });
        tag.put("active", posts);
        ListTag savedCooldowns = new ListTag();
        cooldowns.forEach((target, until) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("target", target);
            row.putLong("until", until);
            savedCooldowns.add(row);
        });
        tag.put("cooldowns", savedCooldowns);
        return tag;
    }
}
