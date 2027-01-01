package dev.elysium.pottery;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The clay on a wheel as a player's hands have it now. {@code lift} takes the finished pot off. */
public record ThrowPayload(BlockPos wheel, byte[] radii, int handle, Vessel vessel, boolean lift) implements CustomPacketPayload {
    public static final Type<ThrowPayload> TYPE = new Type<>(ElysiumPottery.id("throw"));
    public static final StreamCodec<ByteBuf, ThrowPayload> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ThrowPayload::wheel, ByteBufCodecs.byteArray(32), ThrowPayload::radii,
            ByteBufCodecs.VAR_INT, ThrowPayload::handle, Vessel.STREAM, ThrowPayload::vessel, ByteBufCodecs.BOOL, ThrowPayload::lift, ThrowPayload::new);
    @Override public Type<ThrowPayload> type() { return TYPE; }
}
