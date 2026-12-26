package dev.elysium.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: the player has let go of the rope. */
public record ReleasePayload() implements CustomPacketPayload {
    public static final Type<ReleasePayload> TYPE = new Type<>(ElysiumGear.id("release"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReleasePayload> CODEC = StreamCodec.unit(new ReleasePayload());

    @Override
    public Type<ReleasePayload> type() { return TYPE; }
}
