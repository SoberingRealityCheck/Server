package dev.elysium.atlas.client;

import dev.elysium.atlas.CreekFlow;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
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
 * patches; the nearest few each get one looping voice at their middle (a trickle for level water, a rush for steps,
 * louder the wider the creek or the taller the step). Voices fade in and out, and there are never more than
 * {@link #VOICES} of each kind, so a long creek does not stack up. Rides the Ambient volume slider.
 */
public final class CreekSounds {
    private static final int REACH = 24, PATCH = 12, VOICES = 3;
    private static final SoundEvent TRICKLE = event("water.trickle"), FALL = event("water.fall");
    private static final Map<Long, Voice> PLAYING = new HashMap<>();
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
        if (mc.level == null || mc.player == null) { PLAYING.clear(); return; }
        if (mc.isPaused() || ++ticks % 10 != 0) return;
        Map<Long, Patch> patches = listen(mc.level, mc.player.blockPosition());
        PLAYING.values().removeIf(v -> v.isStopped() || !mc.getSoundManager().isActive(v));
        PLAYING.values().forEach(v -> v.target = 0);
        for (boolean falls : new boolean[]{false, true}) {
            List<Map.Entry<Long, Patch>> near = new ArrayList<>();
            for (var e : patches.entrySet()) if (e.getValue().drop > 0 == falls) near.add(e);
            near.sort(Comparator.comparingDouble(e -> e.getValue().distance));
            for (var e : near.subList(0, Math.min(VOICES, near.size()))) {
                Patch p = e.getValue();
                Voice v = PLAYING.get(e.getKey());
                if (v == null) {
                    v = new Voice(falls ? FALL : TRICKLE, e.getKey());
                    v.place(p);
                    PLAYING.put(e.getKey(), v);
                    mc.getSoundManager().play(v);
                }
                v.place(p);
                v.target = falls ? 0.45f + 0.18f * Math.min(p.drop, 4) : 0.2f + 0.35f * Math.min(1, p.columns / 16f);
            }
        }
    }

    /** Creek water around {@code at}, sampled every other column, grouped into patches (falls apart from level water). */
    private static Map<Long, Patch> listen(ClientLevel level, BlockPos at) {
        Map<Long, Patch> patches = new HashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = at.getX() - REACH; x <= at.getX() + REACH; x += 2) {
            for (int z = at.getZ() - REACH; z <= at.getZ() + REACH; z += 2) {
                if (CreekFlow.at(level, x, z) == null) continue;
                for (int y = at.getY() + 8; y >= at.getY() - 16; y--) {
                    FluidState f = level.getFluidState(p.set(x, y, z));
                    if (!f.is(FluidTags.WATER)) continue;
                    int drop = 0;
                    while (!f.isSource() && f.is(FluidTags.WATER) && drop < 4) f = level.getFluidState(p.setY(y - ++drop));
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
