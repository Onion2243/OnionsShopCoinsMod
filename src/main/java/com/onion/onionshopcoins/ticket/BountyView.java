package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import com.onion.onionshopcoins.client.BountyHud;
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
                         List<Request> playerRequests, ItemStack sample, long balance, Component status,
                         Automation automation, boolean rewardsReady, boolean pvpEnabled, List<Request> pvp)
        implements CustomPacketPayload {
    static final int LIMIT = 64;
    public static final int PIN_LIMIT = 2;
    public static final int CLAIM_LIMIT = 8;
    public static final int ACCEPTED_LIMIT = 16;
    public static final int PLAYER_POST_LIMIT = 6;
    public static final int MAX_QUANTITY = Inventory.INVENTORY_SIZE * 64;
    public static final int MAX_REWARD = 1_000_000;
    private static final Type<BountyView> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("onionsshopcoins", "bounty_view"));
    private static final StreamCodec<RegistryFriendlyByteBuf, BountyView> CODEC =
            StreamCodec.ofMember(BountyView::write, BountyView::read);

    public enum Action { NONE, FULFILL, CANCEL, COLLECT }
    public enum Automation { OFF, ON, OTHER_OWNER }

    public static int maxQuantity(ItemStack item) {
        return Math.min(MAX_QUANTITY, Inventory.INVENTORY_SIZE * item.getMaxStackSize());
    }

    public record Request(String recipient, ItemStack item, int quantity, int reward, boolean colony,
                          boolean colonistDelivery, Action action, List<ItemStack> itemRewards,
                          String key, List<ItemStack> requirements, List<Integer> deposits) {
        public Request(String recipient, ItemStack item, int quantity, int reward, boolean colony,
                       boolean colonistDelivery, Action action, List<ItemStack> itemRewards) {
            this(recipient, item, quantity, reward, colony, colonistDelivery, action, itemRewards,
                    "", List.of(item.copyWithCount(quantity)), List.of());
        }

        Request withRequirements(String key, List<ItemStack> requirements, List<Integer> deposits) {
            return new Request(recipient, item, quantity, reward, colony, colonistDelivery, action,
                    itemRewards, key, requirements, deposits);
        }

        public int deposited(int index) {
            return index < deposits.size() ? deposits.get(index) : 0;
        }
        public Request(String recipient, ItemStack item, int quantity, int reward, boolean colony,
                       boolean colonistDelivery, Action action) {
            this(recipient, item, quantity, reward, colony, colonistDelivery, action, List.of());
        }
    }

    public record Tracking(int revision, long day, List<Request> accepted) implements CustomPacketPayload {
        private static final Type<Tracking> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("onionsshopcoins", "bounty_tracking"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Tracking> CODEC = StreamCodec.of(
                (buffer, tracking) -> {
                    buffer.writeVarInt(tracking.revision());
                    buffer.writeVarLong(tracking.day());
                    writeRequests(buffer, tracking.accepted());
                }, buffer -> new Tracking(buffer.readVarInt(), buffer.readVarLong(), readRequests(buffer, PIN_LIMIT)));

        @Override
        public Type<Tracking> type() {
            return TYPE;
        }
    }

    public record PinSelection(int revision, List<String> keys) implements CustomPacketPayload {
        private static final Type<PinSelection> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("onionsshopcoins", "bounty_pins"));
        private static final StreamCodec<RegistryFriendlyByteBuf, PinSelection> CODEC = StreamCodec.of(
                (buffer, selection) -> {
                    buffer.writeVarInt(selection.revision());
                    buffer.writeVarInt(selection.keys().size());
                    selection.keys().forEach(key -> buffer.writeUtf(key, 256));
                }, buffer -> {
                    int revision = buffer.readVarInt();
                    int count = buffer.readVarInt();
                    if (count < 0 || count > PIN_LIMIT) {
                        throw new IllegalArgumentException("Invalid pinned bounty count");
                    }
                    List<String> keys = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        keys.add(buffer.readUtf(256));
                    }
                    return new PinSelection(revision, List.copyOf(keys));
                });

        @Override
        public Type<PinSelection> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("10")
                .playToServer(PinSelection.TYPE, PinSelection.CODEC, (selection, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        BountyBoard.trackPins(player, selection);
                    }
                })
                .playToClient(Tracking.TYPE, Tracking.CODEC,
                        (view, context) -> BountyHud.sync(view))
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
        buffer.writeEnum(automation);
        buffer.writeBoolean(rewardsReady);
        buffer.writeBoolean(pvpEnabled);
        writeRequests(buffer, pvp);
    }

    private static BountyView read(RegistryFriendlyByteBuf buffer) {
        UUID token = buffer.readUUID();
        boolean open = buffer.readBoolean();
        return new BountyView(token, open, readRequests(buffer, KioskSettings.QUEST_LIMIT),
                readRequests(buffer, LIMIT), readRequests(buffer, ACCEPTED_LIMIT),
                readRequests(buffer, LIMIT), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
                buffer.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buffer),
                buffer.readEnum(Automation.class), buffer.readBoolean(), buffer.readBoolean(),
                readRequests(buffer, LIMIT));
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
        buffer.writeUtf(request.key(), 256);
        buffer.writeVarInt(request.requirements().size());
        for (int i = 0; i < request.requirements().size(); i++) {
            var item = request.requirements().get(i);
            ItemStack.STREAM_CODEC.encode(buffer, item.copyWithCount(1));
            buffer.writeVarInt(item.getCount());
            buffer.writeVarInt(request.deposited(i));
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
        String key = buffer.readUtf(256);
        int lines = buffer.readVarInt();
        if (lines < 0 || lines > KioskSettings.REQUIREMENT_LIMIT) {
            throw new IllegalArgumentException("Invalid bounty requirement count");
        }
        List<ItemStack> requirements = new ArrayList<>(lines);
        List<Integer> deposits = new ArrayList<>(lines);
        for (int i = 0; i < lines; i++) {
            ItemStack item = ItemStack.STREAM_CODEC.decode(buffer);
            requirements.add(item.copyWithCount(buffer.readVarInt()));
            deposits.add(buffer.readVarInt());
        }
        return new Request(name, wanted, quantity, coins, colony, delivery, action, List.copyOf(rewards),
                key, List.copyOf(requirements), List.copyOf(deposits));
    }

    @Override
    public Type<BountyView> type() {
        return TYPE;
    }
}
