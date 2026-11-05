package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.client.BountyScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record BountyView(UUID token, boolean open, List<Request> oneTime, List<Request> requests, List<Request> accepted,
                         List<Request> playerRequests, ItemStack sample, long balance, Component status)
        implements CustomPacketPayload {
    static final int LIMIT = 64;
    public static final int CLAIM_LIMIT = 8;
    public static final int PLAYER_POST_LIMIT = 6;
    public static final int MAX_QUANTITY = Inventory.INVENTORY_SIZE * 64;
    public static final int MAX_REWARD = 1_000_000;
    private static final Type<BountyView> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("onionsshopcoins", "bounty_view"));
    private static final StreamCodec<RegistryFriendlyByteBuf, BountyView> CODEC =
            StreamCodec.ofMember(BountyView::write, BountyView::read);

    public enum Action { NONE, FULFILL, CANCEL, COLLECT }

    public static int maxQuantity(ItemStack item) {
        return Math.min(MAX_QUANTITY, Inventory.INVENTORY_SIZE * item.getMaxStackSize());
    }

    public record Request(String recipient, ItemStack item, int quantity, int reward, boolean colony,
                          boolean colonistDelivery, Action action, List<ItemStack> itemRewards) {
        public Request(String recipient, ItemStack item, int quantity, int reward, boolean colony,
                       boolean colonistDelivery, Action action) {
            this(recipient, item, quantity, reward, colony, colonistDelivery, action, List.of());
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("5")
                .playToClient(TYPE, CODEC, (view, context) -> BountyScreen.receive(view))
                .playToServer(BountyPost.TYPE, BountyPost.CODEC, (post, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BountyBoard.postFromCatalog(player, post);
                    }
                });
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(token);
        buffer.writeBoolean(open);
        writeRequests(buffer, oneTime);
        writeRequests(buffer, requests);
        writeRequests(buffer, accepted);
        writeRequests(buffer, playerRequests);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, sample);
        buffer.writeVarLong(balance);
        ComponentSerialization.STREAM_CODEC.encode(buffer, status);
    }

    private static BountyView read(RegistryFriendlyByteBuf buffer) {
        UUID token = buffer.readUUID();
        boolean open = buffer.readBoolean();
        return new BountyView(token, open, readRequests(buffer, KioskSettings.QUEST_LIMIT),
                readRequests(buffer, LIMIT), readRequests(buffer, CLAIM_LIMIT),
                readRequests(buffer, LIMIT), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
                buffer.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buffer));
    }

    private static void writeRequests(RegistryFriendlyByteBuf buffer, List<Request> requests) {
        buffer.writeVarInt(requests.size());
        requests.forEach(request -> writeRequest(buffer, request));
    }

    private static List<Request> readRequests(RegistryFriendlyByteBuf buffer, int limit) {
        int count = buffer.readVarInt();
        if (count < 0 || count > limit) {
            throw new IllegalArgumentException("Invalid Bounty Board request count");
        }
        List<Request> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            requests.add(readRequest(buffer));
        }
        return List.copyOf(requests);
    }

    private static void writeRequest(RegistryFriendlyByteBuf buffer, Request request) {
        buffer.writeUtf(request.recipient(), 256);
        ItemStack.STREAM_CODEC.encode(buffer, request.item());
        buffer.writeVarInt(request.quantity());
        buffer.writeVarInt(request.reward());
        buffer.writeBoolean(request.colony());
        buffer.writeBoolean(request.colonistDelivery());
        buffer.writeEnum(request.action());
        buffer.writeVarInt(request.itemRewards().size());
        for (ItemStack reward : request.itemRewards()) {
            ItemStack.STREAM_CODEC.encode(buffer, reward.copyWithCount(1));
            buffer.writeVarInt(reward.getCount());
        }
    }

    private static Request readRequest(RegistryFriendlyByteBuf buffer) {
        String name = buffer.readUtf(256);
        ItemStack wanted = ItemStack.STREAM_CODEC.decode(buffer);
        int quantity = buffer.readVarInt();
        int coins = buffer.readVarInt();
        boolean colony = buffer.readBoolean();
        boolean delivery = buffer.readBoolean();
        Action action = buffer.readEnum(Action.class);
        int count = buffer.readVarInt();
        if (count < 0 || count > 16) {
            throw new IllegalArgumentException("Invalid bounty reward count");
        }
        List<ItemStack> rewards = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ItemStack reward = ItemStack.STREAM_CODEC.decode(buffer);
            rewards.add(reward.copyWithCount(buffer.readVarInt()));
        }
        return new Request(name, wanted, quantity, coins, colony, delivery, action, List.copyOf(rewards));
    }

    @Override
    public Type<BountyView> type() {
        return TYPE;
    }
}
