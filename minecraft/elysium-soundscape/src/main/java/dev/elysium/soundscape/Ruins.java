package dev.elysium.soundscape;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * A ruined city settling: timber cracks, steel shifts, loose things knock, masonry slides, and wind resonates faintly in
 * the empty frames. Nothing here may
 * sound like a voice (see tools/make_sounds.py). Sounds come from the buildings (tall columns around the player), are answered by one or two quieter
 * echoes off other buildings, and now and then shake a thread of dust loose from something overhead. The mix
 * changes with night and with being under a roof, and slow quiet and busy spells keep it from being even.
 */
final class Ruins {
    /** One kind of sound: the shortest and mean gap in ticks by day, how night changes the rate, how loud. */
    private enum Voice {
        CREAK(300, 1700, 1.3f, 0.35f), GROAN(900, 3900, 1.6f, 0.4f), CLATTER(700, 3300, 1.1f, 0.3f),
        RUBBLE(1400, 5700, 0.9f, 0.35f), FRAMES(600, 1800, 1.3f, 0.25f);

        final int min, mean;
        final float night, volume;
        final SoundEvent sound;

        Voice(int min, int mean, float night, float volume) {
            this.min = min;
            this.mean = mean;
            this.night = night;
            this.volume = volume;
            sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("elysium_soundscape", name().toLowerCase()));
        }
    }

    private static final class Trickle {
        final double x, y, z;
        final BlockState state;
        int ticks;

        Trickle(BlockPos under, BlockState state, int ticks, RandomSource r) {
            x = under.getX() + 0.2 + r.nextDouble() * 0.6;
            y = under.getY() - 0.05;
            z = under.getZ() + 0.2 + r.nextDouble() * 0.6;
            this.state = state;
            this.ticks = ticks;
        }
    }

    private final RandomSource random = RandomSource.create();
    private final int[] next = new int[Voice.values().length];
    private final List<Trickle> trickles = new ArrayList<>();
    private int dustIn, spellLeft;
    private float spell = 1;
    private boolean awake;

    void reset() {
        awake = false;
        trickles.clear();
    }

    void tick(Minecraft mc, ClientLevel level, LocalPlayer player, boolean here) {
        trickle(level);
        if (!here) { awake = false; return; }
        if (!awake) {                                       // arriving: stagger the first sounds, none at once
            awake = true;
            for (Voice v : Voice.values()) next[v.ordinal()] = 40 + random.nextInt(v.mean);
            dustIn = 60 + random.nextInt(300);
        }
        if (--spellLeft <= 0) {                             // a quiet or busy stretch of one to four minutes
            spellLeft = 1200 + random.nextInt(3600);
            spell = 0.5f + random.nextFloat() * 1.2f;
        }
        BlockPos at = player.blockPosition();
        boolean night = level.isDarkOutside(), inside = level.getBrightness(LightLayer.SKY, at.above()) < 4;
        for (Voice v : Voice.values()) {
            float rate = spell * (night ? v.night : 1);
            if (inside) rate *= v == Voice.FRAMES ? 0.2f : v == Voice.CREAK ? 1.5f : 0.7f;
            next[v.ordinal()] -= 1;
            if (next[v.ordinal()] > 0) continue;
            next[v.ordinal()] = Soundscape.wait(random, v.min, Math.max(v.min + 20, (int) (v.mean / rate)));
            play(mc, level, at, v, inside);
        }
        if (--dustIn <= 0) {
            dustIn = Soundscape.wait(random, 60, 260);
            loosen(level, at, 1);
        }
    }

    private void play(Minecraft mc, ClientLevel level, BlockPos at, Voice voice, boolean inside) {
        BlockPos from = source(level, at, inside, voice == Voice.GROAN || voice == Voice.FRAMES);
        if (from == null) return;                            // open ground: nothing here to make the noise
        float volume = voice.volume * (0.7f + random.nextFloat() * 0.45f);
        float pitch = 0.82f + random.nextFloat() * 0.34f;
        // the wind is louder the higher you stand: faint in the street, up to half as much again 60 blocks up
        if (voice == Voice.FRAMES) volume *= 1 + 0.5f * Math.max(0, Math.min(1, (at.getY() - 64) / 60f));
        sound(mc, voice.sound, from, volume, pitch, 0);
        if (Soundscape.TRACE) Soundscape.LOG.info("{} at {} volume {} pitch {}", voice, from.toShortString(), volume, pitch);
        // echoes: the same event again off another building, later, duller and weaker
        int echoes = inside || voice == Voice.FRAMES ? 0 : random.nextInt(5) / 3;   // usually none, sometimes one
        int delay = 0;
        for (int i = 0; i < echoes; i++) {
            BlockPos off = source(level, at, false, true);
            if (off == null) break;
            delay += 6 + random.nextInt(14);
            volume *= 0.3f + random.nextFloat() * 0.25f;
            pitch *= 0.95f + random.nextFloat() * 0.03f;
            sound(mc, voice.sound, off, volume, pitch, delay);
        }
        if (voice == Voice.RUBBLE || voice == Voice.GROAN && random.nextBoolean()) loosen(level, at, 2 + random.nextInt(4));
    }

    private void sound(Minecraft mc, SoundEvent event, BlockPos from, float volume, float pitch, int delay) {
        var s = new SimpleSoundInstance(event, SoundSource.AMBIENT, volume, pitch, RandomSource.create(random.nextLong()), from);
        if (delay == 0) mc.getSoundManager().play(s);
        else mc.getSoundManager().playDelayed(s, delay);
    }

    /** A place for a sound: in the upper part of a building around the player, or among the walls when indoors. */
    private BlockPos source(ClientLevel level, BlockPos at, boolean inside, boolean high) {
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = inside ? 5 + random.nextDouble() * 14 : 10 + random.nextDouble() * 34;
            int x = at.getX() + (int) (Math.cos(angle) * distance), z = at.getZ() + (int) (Math.sin(angle) * distance);
            if (inside) return new BlockPos(x, at.getY() + random.nextInt(9) - 3, z);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int rise = top - at.getY();
            if (rise < (high ? 8 : 4)) continue;
            return new BlockPos(x, at.getY() + 2 + random.nextInt(Math.min(rise, 40)), z);
        }
        return null;
    }

    /** Start up to {@code count} threads of dust falling from the undersides of things near and above the player. */
    private void loosen(ClientLevel level, BlockPos at, int count) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < count * 12 && count > 0; attempt++) {
            p.set(at.getX() + random.nextInt(25) - 12, at.getY() + 2 + random.nextInt(9), at.getZ() + random.nextInt(25) - 12);
            BlockState above = level.getBlockState(p);
            if (!above.isSolidRender() || !level.getBlockState(p.below()).isAir()) continue;
            trickles.add(new Trickle(p, above, 15 + random.nextInt(50), random));
            count--;
            if (Soundscape.TRACE) Soundscape.LOG.info("dust under {}", p.toShortString());
        }
    }

    private void trickle(ClientLevel level) {
        trickles.removeIf(t -> --t.ticks < 0);
        for (Trickle t : trickles) {
            if (random.nextInt(3) == 0) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, t.state),
                    t.x + random.nextGaussian() * 0.05, t.y, t.z + random.nextGaussian() * 0.05, 0, 0, 0);
        }
    }
}
