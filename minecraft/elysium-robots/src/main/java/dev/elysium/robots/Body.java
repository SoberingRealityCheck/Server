package dev.elysium.robots;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Where every part of a machine's body is this tick, for the players who see it: the hull, then a knee and an ankle to each leg, from the hull. */
public record Body(int id, Vec3 at, Quaternionf turn, Vec3[] joints) implements CustomPacketPayload {
    public static final Type<Body> TYPE = new Type<>(ElysiumRobots.id("body"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Body> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.id);
        b.writeDouble(p.at.x);
        b.writeDouble(p.at.y);
        b.writeDouble(p.at.z);
        for (float f : new float[] {p.turn.x, p.turn.y, p.turn.z, p.turn.w}) b.writeShort((int) (f * 32000));
        b.writeByte(p.joints.length);
        for (Vec3 j : p.joints) for (double d : new double[] {j.x, j.y, j.z}) b.writeShort((int) Math.clamp(Math.round(d * 1024), -32768, 32767));
    }, b -> {
        int id = b.readVarInt();
        Vec3 at = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        Quaternionf turn = new Quaternionf(b.readShort() / 32000f, b.readShort() / 32000f, b.readShort() / 32000f, b.readShort() / 32000f).normalize();
        Vec3[] joints = new Vec3[Math.min(b.readUnsignedByte(), 64)];
        for (int i = 0; i < joints.length; i++) joints[i] = new Vec3(b.readShort() / 1024.0, b.readShort() / 1024.0, b.readShort() / 1024.0);
        return new Body(id, at, turn, joints);
    });

    @Override public Type<Body> type() { return TYPE; }

    /** Part of the way from an earlier one to this. */
    public Body since(Body was, float partial) {
        if (was == null || was.joints.length != joints.length) return this;
        Vec3[] j = new Vec3[joints.length];
        for (int i = 0; i < j.length; i++) j[i] = was.joints[i].lerp(joints[i], partial);
        return new Body(id, was.at.lerp(at, partial), new Quaternionf(was.turn).slerp(turn, partial), j);
    }

    /** A spot on the hull, in the world. */
    public Vec3 on(double x, double y, double z) {
        org.joml.Vector3f p = turn.transform(new org.joml.Vector3f((float) x, (float) y, (float) z));
        return at.add(p.x, p.y, p.z);
    }
}
