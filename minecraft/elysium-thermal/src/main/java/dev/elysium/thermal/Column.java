package dev.elysium.thermal;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * One column of rising air. Its size, life and strength are drawn once on the server and sent to clients,
 * so everyone sees and rides the same one.
 */
public final class Column implements CustomPacketPayload {
    public static final Type<Column> TYPE = new Type<>(Identifier.fromNamespaceAndPath("elysium_thermal", "column"));
    public static final StreamCodec<FriendlyByteBuf, Column> CODEC = StreamCodec.of(
            (b, c) -> {
                b.writeDouble(c.base.x); b.writeDouble(c.base.y); b.writeDouble(c.base.z);
                b.writeFloat(c.radius); b.writeFloat(c.height); b.writeVarInt(c.life); b.writeFloat(c.strength);
                b.writeFloat(c.twist);
            },
            b -> new Column(new Vec3(b.readDouble(), b.readDouble(), b.readDouble()),
                    b.readFloat(), b.readFloat(), b.readVarInt(), b.readFloat(), b.readFloat()));

    public final Vec3 base;
    public final float radius, height, strength, twist;
    public final int life;
    public int age;

    public Column(Vec3 base, float radius, float height, int life, float strength, float twist) {
        this.base = base;
        this.radius = radius;
        this.height = height;
        this.life = life;
        this.strength = strength;
        this.twist = twist;
    }

    public boolean contains(Vec3 p) {
        double dx = p.x - base.x, dz = p.z - base.z;
        return p.y >= base.y - 1.5 && p.y <= base.y + height && dx * dx + dz * dz <= radius * radius;
    }

    /** Upward speed (blocks per tick) the air pushes toward at this height, with a quick start and a soft end. */
    public double target(double y) {
        double start = Math.min(1.0, (age + 1) / 4.0);
        double end = Math.min(1.0, (life - age) / 12.0);
        double top = Math.clamp((base.y + height - y) / 6.0, 0.35, 1.0);
        return strength * start * end * top;
    }

    @Override
    public Type<Column> type() { return TYPE; }
}
