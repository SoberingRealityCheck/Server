package dev.elysium.walkers;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.joml.Vector3f;

/**
 * Client to server: the pilot's keys that vanilla doesn't send. In the seat, walking, turning, running and jumping come with vanilla's own input;
 * a remote sends those in {@code moves}. {@code limb} is the one moved by hand, from 1, or 0; its end goes where {@code aim} points.
 */
public record PilotPayload(int gear, boolean crab, boolean up, boolean down, float leanPitch, float leanRoll, int limb, Vector3f aim, int moves) implements CustomPacketPayload {
    public static final int AHEAD = 1, BACK = 2, LEFT = 4, RIGHT = 8, RUN = 16, JUMP = 32, REMOTE = 64, LIMBS = 4;
    public static final PilotPayload NONE = new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0);
    public static final Type<PilotPayload> TYPE = new Type<>(ElysiumWalkers.id("pilot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PilotPayload> CODEC = StreamCodec.of((out, p) -> {
        out.writeByte(p.gear); out.writeByte((p.crab ? 1 : 0) | (p.up ? 2 : 0) | (p.down ? 4 : 0));
        out.writeFloat(p.leanPitch); out.writeFloat(p.leanRoll);
        out.writeByte(p.limb); out.writeVector3f(p.aim); out.writeByte(p.moves);
    }, in -> {
        int gear = in.readByte(), keys = in.readByte();
        return new PilotPayload(gear, (keys & 1) != 0, (keys & 2) != 0, (keys & 4) != 0, in.readFloat(), in.readFloat(), in.readByte(), in.readVector3f(), in.readByte());
    });

    /** Never trust a client's numbers. */
    public PilotPayload {
        gear = Math.clamp(gear, 1, 5);
        leanPitch = Float.isFinite(leanPitch) ? Math.clamp(leanPitch, -0.35F, 0.35F) : 0;
        leanRoll = Float.isFinite(leanRoll) ? Math.clamp(leanRoll, -0.35F, 0.35F) : 0;
        if (limb < 0 || limb > LIMBS || !aim.isFinite() || aim.lengthSquared() < 0.5F || aim.lengthSquared() > 2) limb = 0;
    }

    public boolean remote() { return (moves & REMOTE) != 0; }
    boolean has(int move) { return (moves & move) != 0; }

    @Override public Type<PilotPayload> type() { return TYPE; }
}
