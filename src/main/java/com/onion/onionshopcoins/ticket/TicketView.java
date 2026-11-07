package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.client.TicketScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record TicketView(UUID token, long balance, int page, int lastPage, boolean colony, boolean buyback, boolean open,
                         boolean tax, int pendingOrders, String search, List<Row> rows, Component status,
                         boolean picker, Component orderName, long orderPrice, boolean builder, boolean warehouse,
                         List<Receipt> history, List<CartRow> cart, boolean merchant, Component merchantName, int visitDaysLeft)
        implements CustomPacketPayload {
    public record Row(ItemStack stack, int quantity, long price, Component group, boolean builder, int maxSets, int needed) {}

    public static final int HISTORY_LIMIT = 64;
    static final int CART_LIMIT = 32;

    public record CartRow(ItemStack stack, int quantity, long price) {}

    public record Receipt(UUID id, long time, String type, String detail, long coins, long quantity,
                          long collected, long shipped) {}

    private static final Type<TicketView> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OnionsShopCoins.MODID, "ticket_view"));
    private static final StreamCodec<RegistryFriendlyByteBuf, TicketView> CODEC =
            StreamCodec.ofMember(TicketView::write, TicketView::read);

    // Registers the server-authored shop view for the client screen.
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("7").playToClient(TYPE, CODEC, (view, context) -> TicketScreen.receive(view));
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(token);
        buffer.writeVarLong(balance);
        buffer.writeVarInt(page);
        buffer.writeVarInt(lastPage);
        buffer.writeBoolean(colony);
        buffer.writeBoolean(buyback);
        buffer.writeBoolean(open);
        buffer.writeBoolean(tax);
        buffer.writeVarInt(pendingOrders);
        buffer.writeUtf(search, 64);
        buffer.writeVarInt(rows.size());
        for (Row row : rows) {
            ItemStack.STREAM_CODEC.encode(buffer, row.stack());
            buffer.writeVarInt(row.quantity());
            buffer.writeVarLong(row.price());
            ComponentSerialization.STREAM_CODEC.encode(buffer, row.group());
            buffer.writeBoolean(row.builder());
            buffer.writeVarInt(row.maxSets());
            buffer.writeVarInt(row.needed());
        }
        ComponentSerialization.STREAM_CODEC.encode(buffer, status);
        buffer.writeBoolean(picker);
        ComponentSerialization.STREAM_CODEC.encode(buffer, orderName);
        buffer.writeVarLong(orderPrice);
        buffer.writeBoolean(builder);
        buffer.writeBoolean(warehouse);
        buffer.writeVarInt(history.size());
        for (Receipt receipt : history) {
            buffer.writeUUID(receipt.id());
            buffer.writeLong(receipt.time());
            buffer.writeUtf(receipt.type(), 32);
            buffer.writeUtf(receipt.detail(), 256);
            buffer.writeLong(receipt.coins());
            buffer.writeVarLong(receipt.quantity());
            buffer.writeVarLong(receipt.collected());
            buffer.writeVarLong(receipt.shipped());
        }
        buffer.writeVarInt(cart.size());
        for (CartRow row : cart) {
            ItemStack.STREAM_CODEC.encode(buffer, row.stack());
            buffer.writeVarInt(row.quantity());
            buffer.writeVarLong(row.price());
        }
        buffer.writeBoolean(merchant);
        ComponentSerialization.STREAM_CODEC.encode(buffer, merchantName);
        buffer.writeVarInt(visitDaysLeft);
    }

    private static TicketView read(RegistryFriendlyByteBuf buffer) {
        UUID token = buffer.readUUID();
        long balance = buffer.readVarLong();
        int page = buffer.readVarInt();
        int lastPage = buffer.readVarInt();
        boolean colony = buffer.readBoolean();
        boolean buyback = buffer.readBoolean();
        boolean open = buffer.readBoolean();
        boolean tax = buffer.readBoolean();
        int pendingOrders = buffer.readVarInt();
        String search = buffer.readUtf(64);
        int count = buffer.readVarInt();
        if (count < 0 || count > TicketMachine.PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid Kiosk Machine page size");
        }
        List<Row> rows = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            rows.add(new Row(ItemStack.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarLong(),
                    ComponentSerialization.STREAM_CODEC.decode(buffer), buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt()));
        }
        return new TicketView(token, balance, page, lastPage, colony, buyback, open, tax, pendingOrders, search, List.copyOf(rows),
                ComponentSerialization.STREAM_CODEC.decode(buffer), buffer.readBoolean(),
                ComponentSerialization.STREAM_CODEC.decode(buffer), buffer.readVarLong(), buffer.readBoolean(),
                buffer.readBoolean(), readHistory(buffer), readCart(buffer), buffer.readBoolean(),
                ComponentSerialization.STREAM_CODEC.decode(buffer), buffer.readVarInt());
    }

    private static List<CartRow> readCart(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > CART_LIMIT) {
            throw new IllegalArgumentException("Invalid Kiosk cart size");
        }
        List<CartRow> cart = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            cart.add(new CartRow(ItemStack.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarLong()));
        }
        return List.copyOf(cart);
    }

    private static List<Receipt> readHistory(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > HISTORY_LIMIT) {
            throw new IllegalArgumentException("Invalid Kiosk history size");
        }
        List<Receipt> history = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            history.add(new Receipt(buffer.readUUID(), buffer.readLong(), buffer.readUtf(32), buffer.readUtf(256),
                    buffer.readLong(), buffer.readVarLong(), buffer.readVarLong(), buffer.readVarLong()));
        }
        return List.copyOf(history);
    }

    @Override
    public Type<TicketView> type() {
        return TYPE;
    }
}
