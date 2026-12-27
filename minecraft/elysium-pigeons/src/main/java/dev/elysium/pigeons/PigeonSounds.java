package dev.elysium.pigeons;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.LinkedHashSet;
import java.util.Set;

/** Coos from perched pigeons and wingbeats from flying ones. SmallBird is final, so they are played from outside. */
public final class PigeonSounds {
    private PigeonSounds() {}

    /** Heard from further than the usual 16 blocks, so a roof flock can be found by ear. */
    private static final SoundEvent COO = register("entity.pigeon.coo", 28);
    private static final SoundEvent FLAP = register("entity.pigeon.flap", 16);
    static final SoundEvent EAT = register("entity.pigeon.eat", 16);
    public static final SoundEvent HURT = register("entity.pigeon.hurt", 16), DEATH = register("entity.pigeon.death", 16);
    /** A perched bird coos about this often, in ticks. */
    private static final int COO_EVERY = 240;
    /** Ticks between wingbeat sounds; the clip is about 9 ticks long. */
    private static final int FLAP_EVERY = 7;

    private static final Set<SmallBird> LOADED = new LinkedHashSet<>();

    static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getType() == ElysiumPigeons.PIGEON) LOADED.add((SmallBird) entity);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LOADED.remove(entity));
        ServerTickEvents.END_LEVEL_TICK.register(PigeonSounds::tick);
    }

    private static void tick(ServerLevel level) {
        if (!level.tickRateManager().runsNormally()) return;
        for (SmallBird bird : LOADED) {
            if (bird.level() != level || !bird.isAlive() || bird.isSilent()) continue;
            if (bird.isFlying()) {
                // Offset by id so a flock's wings don't beat in unison.
                if ((level.getGameTime() + bird.getId()) % FLAP_EVERY == 0) play(level, bird, FLAP, 0.45f);
            } else if (bird.getRandom().nextInt(COO_EVERY) == 0) {
                play(level, bird, COO, 0.8f);
            }
        }
    }

    static void play(ServerLevel level, SmallBird bird, SoundEvent sound, float volume) {
        float pitch = 0.92f + bird.getRandom().nextFloat() * 0.16f;
        level.playSound(null, bird.getX(), bird.getY(), bird.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    private static SoundEvent register(String name, float range) {
        Identifier id = Identifier.fromNamespaceAndPath(ElysiumPigeons.ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createFixedRangeEvent(id, range));
    }
}
