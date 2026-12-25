package dev.elysium.atlas.client;

import dev.elysium.atlas.CreekFlow;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The sound of the creeks near the listener. Twice a second the creek water around the player is gathered into
 * patches; the nearest few each get a looping voice (in two layers) at their middle (the stream sound from level water only, the
 * waterfall sound from the steps only, louder the wider the creek or the taller the step). Voices fade in and out, and there are never more than
 * {@link #VOICES} of each kind, so a long creek does not stack up. Rides the Ambient volume slider. The same pass
 * notes where water falls, and throws spray off those steps every tick.
 */
public final class CreekSounds {
    private static final int REACH = 24, PATCH = 12, VOICES = 3;
    // each sound is two loops of unlike lengths, so what is heard does not come round (tools/make_water_sounds.py)
    private static final SoundEvent[] STREAM = {event("water.stream"), event("water.stream_bed")};
    private static final SoundEvent[] WATERFALL = {event("water.waterfall"), event("water.waterfall_bed")};
    private static final int SPRAY = 24;                 // most droplets a tick
    private static final Map<Long, Voice> PLAYING = new HashMap<>();
    /** The stepping columns near the player: the top of the falling water there, and how far it drops. */
    private static final List<double[]> FALLS = new ArrayList<>();
    private static int ticks;

    private static SoundEvent event(String name) {
        return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("elysium_atlas", name));
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(CreekSounds::tick);
    }

    private static final class Patch {
        double x, y, z, distance;
        int columns, drop;
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) { PLAYING.clear(); FALLS.clear(); return; }
        if (mc.isPaused()) return;
        spray(mc.level);
        if (++ticks % 10 != 0) return;
        Map<Long, Patch> patches = listen(mc.level, mc.player.blockPosition());
        PLAYING.values().removeIf(v -> v.isStopped() || !mc.getSoundManager().isActive(v));
        PLAYING.values().forEach(v -> v.target = 0);
        for (boolean falls : new boolean[]{false, true}) {
            List<Map.Entry<Long, Patch>> near = new ArrayList<>();
            for (var e : patches.entrySet()) if (e.getValue().drop > 0 == falls) near.add(e);
            near.sort(Comparator.comparingDouble(e -> e.getValue().distance));
            for (var e : near.subList(0, Math.min(VOICES, near.size()))) {
                Patch p = e.getValue();
                float target = falls ? 0.35f + 0.18f * Math.min(p.drop, 4) : 0.45f + 0.35f * Math.min(1, p.columns / 64f);
                for (int layer = 0; layer < 2; layer++) {
                    long id = e.getKey() * 2 + layer;
                    Voice v = PLAYING.get(id);
                    if (v == null) {
                        v = new Voice((falls ? WATERFALL : STREAM)[layer], id);
                        v.place(p);
                        PLAYING.put(id, v);
                        mc.getSoundManager().play(v);
                    }
                    v.place(p);
                    v.target = target;
                }
            }
        }
    }

    private static void spray(ClientLevel level) {
        if (FALLS.isEmpty()) return;
        RandomSource r = level.getRandom();
        for (int n = Math.min(SPRAY, FALLS.size() * 2); n > 0; n--) {
            double[] f = FALLS.get(r.nextInt(FALLS.size()));
            if (r.nextFloat() * 4 > f[3] + 1) continue;          // taller falls throw more
            level.addParticle(ParticleTypes.SPLASH, f[0] + r.nextDouble(), f[1] + 0.1, f[2] + r.nextDouble(), 0, 0, 0);
            if (r.nextInt(12) == 0) {                             // a fleck of white water
                level.addParticle(ParticleTypes.POOF, f[0] + r.nextDouble(), f[1], f[2] + r.nextDouble(), 0, 0.01, 0);
            }
        }
    }

    /** Creek water around {@code at}, column by column, grouped into patches (falls apart from level water). */
    private static Map<Long, Patch> listen(ClientLevel level, BlockPos at) {
        Map<Long, Patch> patches = new HashMap<>();
        FALLS.clear();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = at.getX() - REACH; x <= at.getX() + REACH; x++) {
            for (int z = at.getZ() - REACH; z <= at.getZ() + REACH; z++) {
                if (CreekFlow.at(level, x, z) == null) continue;
                for (int y = at.getY() + 8; y >= at.getY() - 16; y--) {
                    FluidState f = level.getFluidState(p.set(x, y, z));
                    if (!f.is(FluidTags.WATER)) continue;
                    int drop = 0;
                    while (!f.isSource() && f.is(FluidTags.WATER) && drop < 4) f = level.getFluidState(p.setY(y - ++drop));
                    if (drop > 0) FALLS.add(new double[]{x, y + 0.9, z, drop});
                    long key = ((long) Math.floorDiv(x, PATCH) << 33) ^ ((Math.floorDiv(z, PATCH) & 0xffffffffL) << 1) ^ (drop > 0 ? 1 : 0);
                    Patch patch = patches.computeIfAbsent(key, k -> new Patch());
                    patch.x += x + 0.5; patch.y += y + 0.5; patch.z += z + 0.5;
                    patch.columns++;
                    patch.drop = Math.max(patch.drop, drop);
                    break;
                }
            }
        }
        for (Patch patch : patches.values()) {
            patch.x /= patch.columns; patch.y /= patch.columns; patch.z /= patch.columns;
            patch.distance = at.distToCenterSqr(patch.x, patch.y, patch.z);
        }
        return patches;
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        float target;

        Voice(SoundEvent sound, long key) {
            super(sound, SoundSource.AMBIENT, RandomSource.create(key));
            looping = true;
            delay = 0;
            volume = 0.01f;
            pitch = 0.92f + random.nextFloat() * 0.16f;     // neighbouring loops must not play in step
        }

        void place(Patch p) { x = p.x; y = p.y; z = p.z; }

        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            volume += Math.max(-0.04f, Math.min(0.04f, target - volume));
            if (volume <= 0 && target == 0) stop();
        }
    }
}
