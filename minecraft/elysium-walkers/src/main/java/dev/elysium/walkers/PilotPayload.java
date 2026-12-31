package dev.elysium.walkers;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: the pilot's keys that vanilla doesn't send. Walking, turning, running and jumping come with its own input. */
public record PilotPayload(int gear, boolean crab, boolean up, boolean down, float leanPitch, float leanRoll) implements CustomPacketPayload {
    public static final PilotPayload NONE = new PilotPayload(3, false, false, false, 0, 0);
    public static final Type<PilotPayload> TYPE = new Type<>(ElysiumWalkers.id("pilot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PilotPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PilotPayload::gear, ByteBufCodecs.BOOL, PilotPayload::crab, ByteBufCodecs.BOOL, PilotPayload::up,
            ByteBufCodecs.BOOL, PilotPayload::down, ByteBufCodecs.FLOAT, PilotPayload::leanPitch, ByteBufCodecs.FLOAT, PilotPayload::leanRoll, PilotPayload::new);

    /** Never trust a client's numbers. */
    public PilotPayload {
        gear = Math.clamp(gear, 1, 5);
        leanPitch = Float.isFinite(leanPitch) ? Math.clamp(leanPitch, -0.35F, 0.35F) : 0;
        leanRoll = Float.isFinite(leanRoll) ? Math.clamp(leanRoll, -0.35F, 0.35F) : 0;
    }

    @Override public Type<PilotPayload> type() { return TYPE; }
}
