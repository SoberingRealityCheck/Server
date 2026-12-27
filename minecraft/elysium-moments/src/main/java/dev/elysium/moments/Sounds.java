package dev.elysium.moments;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Calls that carry. Each has the range it can really be heard over, far past the 16 blocks of an ordinary mob. */
final class Sounds {
    static final int BUGLE_CARRIES = 420;
    private static final double NEAR = 80;           // beyond this the bugle that comes over the valley

    static Holder<SoundEvent> BUGLE, BUGLE_FAR, ANTLERS, CRANE, ROOST, LIFTOFF;

    static void register() {
        BUGLE = add("bugle", 200);
        BUGLE_FAR = add("bugle_far", BUGLE_CARRIES);
        ANTLERS = add("antlers", 130);
        CRANE = add("crane_call", 170);
        ROOST = add("crane_roost", 190);
        LIFTOFF = add("crane_liftoff", 320);
    }

    private static Holder<SoundEvent> add(String name, float range) {
        var id = ElysiumMoments.id(name);
        return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createFixedRangeEvent(id, range));
    }

    static void play(ServerLevel level, Vec3 at, Holder<SoundEvent> sound, float pitch) {
        double range = sound.value().getRange(1);
        long seed = level.getRandom().nextLong();
        for (ServerPlayer p : level.players())
            if (p.position().distanceToSqr(at) < range * range)
                p.connection.send(new ClientboundSoundPacket(sound, SoundSource.NEUTRAL, at.x, at.y, at.z, 1, pitch, seed));
    }

    /** One bugle: close by the call itself, from afar what is left of it with the slopes answering. */
    static void bugle(ServerLevel level, Vec3 at, float pitch) {
        long seed = level.getRandom().nextLong();
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(at);
            if (d < BUGLE_CARRIES)
                p.connection.send(new ClientboundSoundPacket(d < NEAR ? BUGLE : BUGLE_FAR, SoundSource.NEUTRAL, at.x, at.y, at.z, 1, pitch, seed));
        }
    }

    private Sounds() {}
}
