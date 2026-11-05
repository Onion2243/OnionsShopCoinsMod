package com.onion.onionshopcoins.ticket;

import static com.onion.onionshopcoins.ticket.BountyBoard.message;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class PlayerBounties {
    record Result(Component status, boolean success) {}

    private PlayerBounties() {}

    static Result post(ServerPlayer player, ItemStack item, int quantity, int reward) {
        if (quantity < 1 || quantity > BountyView.maxQuantity(item)) {
            return new Result(message("post_too_many", BountyView.maxQuantity(item)), false);
        }
        if (reward < 1 || reward > BountyView.MAX_REWARD) {
            return new Result(message("post_reward_range", BountyView.MAX_REWARD), false);
        }
        TicketAccounts accounts = TicketAccounts.get(player);
        UUID owner = player.getUUID();
        long balance = accounts.balance(owner);
        if (balance < reward) {
            return new Result(message("post_funds"), false);
        }
        if (accounts.bounties.values().stream().filter(bounty -> bounty.owner().equals(owner)).count()
                >= BountyView.PLAYER_POST_LIMIT) {
            return new Result(message("post_owner_limit"), false);
        }
        if (accounts.bounties.values().stream().filter(bounty -> !bounty.delivered()).count()
                >= BountyView.LIMIT - BountyView.CLAIM_LIMIT) {
            return new Result(message("post_board_limit"), false);
        }
        accounts.bounties.put(UUID.randomUUID(), new TicketAccounts.PlayerBounty(owner,
                player.getGameProfile().getName(), item, quantity, reward, false));
        accounts.setBalance(owner, balance - reward);
        accounts.record(player, "bounty_escrow", item.getHoverName().getString(), -reward, quantity);
        return new Result(message("posted"), true);
    }

    static Result act(ServerPlayer player, UUID id, String action) {
        TicketAccounts accounts = TicketAccounts.get(player);
        var bounty = accounts.bounties.get(id);
        UUID actor = player.getUUID();
        long balance = accounts.balance(actor);
        if (bounty == null) {
            return new Result(message("stale"), false);
        }
        boolean owner = bounty.owner().equals(actor);
        String allowed = owner ? (bounty.delivered() ? "collect" : "cancel") : "fulfill";
        if (!allowed.equals(action) || (!owner && bounty.delivered())) {
            return new Result(message("stale"), false);
        }
        if (bounty.delivered()) {
            // Claim what fits and leave the rest on the board.
            int left = BountyInventory.collect(player, bounty.item(), bounty.quantity());
            if (left == bounty.quantity()) {
                return new Result(message("collect_full"), false);
            }
            if (left == 0) {
                accounts.bounties.remove(id);
            } else {
                accounts.bounties.put(id, new TicketAccounts.PlayerBounty(actor, bounty.name(),
                        bounty.item(), left, bounty.reward(), true));
            }
            accounts.setDirty();
            return new Result(message("collected", bounty.quantity() - left, left), true);
        }
        if (bounty.reward() > Long.MAX_VALUE - balance) {
            return new Result(TicketMachine.message("balance_limit"), false);
        }
        if (owner) {
            accounts.bounties.remove(id);
            accounts.setBalance(actor, balance + bounty.reward());
            accounts.record(player, "bounty_refund", bounty.item().getHoverName().getString(),
                    bounty.reward(), bounty.quantity());
            return new Result(message("post_cancelled", bounty.reward()), true);
        }
        if (BountyInventory.availableItems(player, bounty.item()) < bounty.quantity()) {
            return new Result(message("missing", bounty.quantity(), bounty.item().getHoverName()), false);
        }
        BountyInventory.consume(player, bounty.item(), bounty.quantity());
        accounts.bounties.put(id, new TicketAccounts.PlayerBounty(bounty.owner(), bounty.name(),
                bounty.item(), bounty.quantity(), bounty.reward(), true));
        accounts.setBalance(actor, balance + bounty.reward());
        accounts.record(player, "bounty", bounty.name(), bounty.reward(), bounty.quantity());
        return new Result(message("complete", bounty.reward()), true);
    }
}
