package dev.elysium.pottery;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What a player painted on the pot standing there, as {@link PotCodec#pack} writes it. */
public record PaintPayload(BlockPos pot, byte[] paint) implements CustomPacketPayload {
    public static final Type<PaintPayload> TYPE = new Type<>(ElysiumPottery.id("paint"));
    public static final StreamCodec<ByteBuf, PaintPayload> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, PaintPayload::pot, ByteBufCodecs.byteArray(10000), PaintPayload::paint, PaintPayload::new);
    @Override public Type<PaintPayload> type() { return TYPE; }
}
