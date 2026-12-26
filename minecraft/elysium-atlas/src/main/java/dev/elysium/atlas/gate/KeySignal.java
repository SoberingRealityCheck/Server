package dev.elysium.atlas.gate;

import dev.elysium.atlas.ElysiumAtlas;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What an orbital key (the eye of ender) does when it is used: it throws no eye, but projects a signal of blue light over
 * the hand, which searches about and then points the way. It gives a direction and never a distance, and costs nothing.
 */
public final class KeySignal {
    public static final SimpleParticleType LIGHT = new SimpleParticleType(true) {};
    /** Ticks a signal lasts, and the key rests. */
    public static final int LASTS = 100;
    /** Blocks from the place within which there is no way to point any more. */
    private static final double THERE = 64;

    /** @param way radians from east through south, NaN where nothing answers
     *  @param there right at the place */
    public record Payload(double x, double y, double z, float way, boolean there) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, "key_signal"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeDouble(p.x); buf.writeDouble(p.y); buf.writeDouble(p.z); buf.writeFloat(p.way); buf.writeBoolean(p.there);
        }, buf -> new Payload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readBoolean()));
        @Override public Type<Payload> type() { return TYPE; }
    }

    private KeySignal() {}

    public static void register() {
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, "signal"), LIGHT);
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, "gate_spark"), Gates.SPARK);
    }

    /** Projects the signal in front of a player, for everyone near. */
    public static void project(ServerLevel level, ServerPlayer player, ItemStack key, BlockPos to) {
        Vec3 look = player.getLookAngle();
        double flat = Math.max(1e-3, Math.hypot(look.x, look.z));
        double x = player.getX() + 1.7 * look.x / flat, y = player.getEyeY() - 0.45, z = player.getZ() + 1.7 * look.z / flat;
        double dx = to == null ? 0 : to.getX() + 0.5 - x, dz = to == null ? 0 : to.getZ() + 0.5 - z;
        Payload signal = new Payload(x, y, z, to == null ? Float.NaN : (float) Math.atan2(dz, dx), to != null && Math.hypot(dx, dz) < THERE);
        for (ServerPlayer near : PlayerLookup.around(level, new Vec3(x, y, z), 48)) if (ServerPlayNetworking.canSend(near, Payload.TYPE)) ServerPlayNetworking.send(near, signal);
        player.getCooldowns().addCooldown(key, LASTS);
    }
}
