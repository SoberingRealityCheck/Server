package dev.elysium.radio;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: where a player's needle stands (0 to 4), and whether somebody is being heard. */
public record Meter(byte bars, boolean hearing) implements CustomPacketPayload {
    static final Meter DEAD = new Meter((byte) 0, false);
    public static final Type<Meter> TYPE = new Type<>(ElysiumRadio.id("meter"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Meter> CODEC = StreamCodec.composite(ByteBufCodecs.BYTE, Meter::bars, ByteBufCodecs.BOOL, Meter::hearing, Meter::new);

    @Override public Type<Meter> type() { return TYPE; }
}
