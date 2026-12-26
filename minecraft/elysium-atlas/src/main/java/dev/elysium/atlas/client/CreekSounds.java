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
 * patches; the nearest few each get a looping voice (in two layers) at their middle: the stream sound from level water, the
 * waterfall sound from the steps, louder the taller the step. How loud a stream is follows how fast it runs, judged by how
 * far its surface falls within hearing: a level river, however wide, is next to silent, and a creek murmurs. Voices fade
 * in and out, there are never more than {@link #VOICES} of each kind, and further ones count for less, so a long creek
 * does not stack up. Rides the Ambient volume slider. The same pass notes where water falls, and throws spray off those
 * steps every tick. -Delysium.creeksounds.log=true prints what plays.
 */
public final class CreekSounds {
    private static final int REACH = 24, PATCH = 12, VOICES = 3;
    // each sound is two loops of unlike lengths, so what is heard does not come round (tools/make_water_sounds.py)
    private static final SoundEvent[] STREAM = {event("water.stream"), event("water.stream_bed")};
    private static final SoundEvent[] WATERFALL = {event("water.waterfall"), event("water.waterfall_bed")};
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int SPRAY = 24;                 // most droplets a tick
    private static final Map<Long, Voice> PLAYING = new HashMap<>();
    /** The stepping columns near the player: the top of the falling water there, and how far it drops. */
    private static final List<double[]> FALLS = new ArrayList<>();
    private static final boolean LOG = Boolean.getBoolean("elysium.creeksounds.log");
    /** Blocks one water surface lies below the next for it to count as a fall. */
    private static final int STEP = 2;
    /** Volume of a fall by the blocks it drops. */
    private static final float[] FALL = {0, 0.07f, 0.25f, 0.42f, 0.6f};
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
        /** Blocks the water's surface falls in the stretch about it. */
        int run;
    }

    /** Volume of level water: 0.03 where its surface does not fall within hearing, 0.09 for one block, 0.17 for two, at most 0.5. */
    static float stream(int run, int columns) {
        return (float) ((0.03 + 0.47 * (1 - Math.exp(-Math.pow(run / 4.0, 1.5)))) * (0.7 + 0.3 * Math.min(1, columns / 64.0)));
    }

    /** Volume of a fall: a step of one block is a ripple in a calm river. Less where it is a few blocks wide. */
    static float fall(int drop, int columns) {
        return FALL[Math.min(drop, 4)] * (0.6f + 0.4f * Math.min(1, columns / 8f));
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
            for (int n = 0; n < Math.min(VOICES, near.size()); n++) {
                var e = near.get(n);
                Patch p = e.getValue();
                float target = (falls ? fall(p.drop, p.columns) : stream(p.run, p.columns)) / (n + 1);
                if (LOG && ticks % 100 == 0) System.out.printf("[creeksounds] %s %d: %.0f blocks away, %d columns, drop %d, run %d, volume %.2f%n",
                        falls ? "fall" : "stream", n, Math.sqrt(p.distance), p.columns, p.drop, p.run, target);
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
        int across = 2 * REACH + 1;
        int[] tops = new int[across * across], drops = new int[across * across];
        java.util.Arrays.fill(tops, Integer.MIN_VALUE);
        for (int x = at.getX() - REACH; x <= at.getX() + REACH; x++) {
            for (int z = at.getZ() - REACH; z <= at.getZ() + REACH; z++) {
                if (CreekFlow.at(level, x, z) == null) continue;
                for (int y = at.getY() + 8; y >= at.getY() - 16; y--) {
                    FluidState f = level.getFluidState(p.set(x, y, z));
                    if (!f.is(FluidTags.WATER)) continue;
                    int drop = 0;
                    while (!f.isSource() && f.is(FluidTags.WATER) && drop < 4) f = level.getFluidState(p.setY(y - ++drop));
                    if (drop > 0) FALLS.add(new double[]{x, y + 0.9, z, drop});
                    int i = (x - at.getX() + REACH) * across + z - at.getZ() + REACH;
                    tops[i] = y;
                    drops[i] = drop;
                    break;
                }
            }
        }
        for (int i = 0; i < tops.length; i++) {
            if (tops[i] == Integer.MIN_VALUE) continue;
            int col = i / across, row = i % across, drop = drops[i];
            // Real rivers are still blocks all through, so there a fall shows only in the next surface being lower.
            for (int[] side : SIDES) {
                int c = col + side[0], r = row + side[1];
                if (c < 0 || r < 0 || c >= across || r >= across || tops[c * across + r] == Integer.MIN_VALUE) continue;
                int below = tops[i] - tops[c * across + r];
                if (below >= STEP) drop = Math.max(drop, Math.min(below, 4));
            }
            int x = at.getX() - REACH + col, z = at.getZ() - REACH + row;
            long key = ((long) Math.floorDiv(x, PATCH) << 33) ^ ((Math.floorDiv(z, PATCH) & 0xffffffffL) << 1) ^ (drop > 0 ? 1 : 0);
            Patch patch = patches.computeIfAbsent(key, k -> new Patch());
            patch.x += x + 0.5; patch.y += tops[i] + 0.5; patch.z += z + 0.5;
            patch.columns++;
            patch.drop = Math.max(patch.drop, drop);
        }
        int[] sorted = java.util.Arrays.stream(tops).filter(y -> y != Integer.MIN_VALUE).sorted().toArray();
        // A few odd columns at either end, such as a spring on the bank, are not the river's fall.
        int odd = sorted.length / 50, run = sorted.length == 0 ? 0 : sorted[sorted.length - 1 - odd] - sorted[odd];
        for (Patch patch : patches.values()) {
            patch.x /= patch.columns; patch.y /= patch.columns; patch.z /= patch.columns;
            patch.run = run;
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
            volume += Math.max(-0.02f, Math.min(0.02f, target - volume));
            if (volume <= 0 && target == 0) stop();
        }
    }
}
