package com.onion.onionshopcoins.ticket;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public record BountyPost(UUID token, ItemStack item, int quantity, int reward) implements CustomPacketPayload {
    private static final int MAX_ITEM_BYTES = 4096;
    static final Type<BountyPost> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("onionsshopcoins", "bounty_post"));
    static final StreamCodec<RegistryFriendlyByteBuf, BountyPost> CODEC = StreamCodec.of(
            (buffer, post) -> {
                buffer.writeUUID(post.token());
                ItemStack.STREAM_CODEC.encode(buffer, post.item());
                buffer.writeVarInt(post.quantity());
                buffer.writeVarInt(post.reward());
            },
            BountyPost::read);

    private static BountyPost read(RegistryFriendlyByteBuf buffer) {
        UUID token = buffer.readUUID();
        int start = buffer.readerIndex();
        ItemStack item = ItemStack.STREAM_CODEC.decode(buffer);
        if (buffer.readerIndex() - start > MAX_ITEM_BYTES) {
            item = ItemStack.EMPTY;
        }
        return new BountyPost(token, item, buffer.readVarInt(), buffer.readVarInt());
    }

    @Override
    public Type<BountyPost> type() {
        return TYPE;
    }
}
