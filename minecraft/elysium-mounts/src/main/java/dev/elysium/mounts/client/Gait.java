package dev.elysium.mounts.client;

import dev.elysium.mounts.Deck;
import dev.elysium.mounts.Elk;
import dev.elysium.mounts.ElysiumMounts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What tells the rider how fast they go: hoofbeats in the rhythm of each pace, the stride in the view, a wider view and rushing air at a
 * gallop, dust, and breath that gets heavier as the wind runs out. All of it follows the speed the animal really has, not the one asked
 * for, and the beats fall as the drawn legs do.
 */
public final class Gait {
    /** When in a stride the hooves come down. A walk has four even beats, a trot two, a canter three and a rest, a gallop four quick ones and a rest. */
    private static final float[][] BEATS = {{}, {0, 0.25f, 0.5f, 0.75f}, {0, 0.5f}, {0, 0.2f, 0.42f}, {0, 0.13f, 0.3f, 0.43f}};

    /** The speed, as a part of the animal's own (a canter is 1), and how far from a canter to its gallop that is, 0 to 1. */
    private static float speed, speedWas, quick, quickWas;
    private static double last;
    private static int airborne, breath, calls;
    private static Rush rush;

    private Gait() {}

    static float quick() { return quick; }

    /** Strides since it began to move. AbstractHorseMixin sets how fast the legs go, and both the legs and this read it. */
    private static double stride(AbstractHorse m, float partial) { return m.walkAnimation.position(partial) * 0.6662 / (2 * Math.PI); }

    private static int pace() { return speed < 0.1f ? 0 : speed < 0.46f ? 1 : speed < 0.81f ? 2 : quick < 0.35f ? 3 : 4; }

    static void tick(Minecraft mc, Rider r) {
        speedWas = speed;
        quickWas = quick;
        if (mc.level != null) others(mc);
        AbstractHorse m = r.mount();
        if (m == null) { speed = quick = 0; last = -1; return; }
        double own = Math.max(0.01, m.getAttributeValue(Attributes.MOVEMENT_SPEED)), dx = m.getX() - m.xo, dz = m.getZ() - m.zo;
        speed += (Mth.clamp((float) (Math.sqrt(dx * dx + dz * dz) / (2.2 * own)), 0, Math.min(1.7f, r.going() + 0.15f)) - speed) * 0.35f;
        // (No faster than it runs itself: a ship under it or a current may carry it along.)
        // A very fast animal gains less by a gallop (Rider.FASTEST): it still shows as one.
        float top = (float) Mth.clamp(Rider.FASTEST / own, 1.1, 1.55);
        quick = Mth.clamp((speed - 1.04f) / (top - 1.08f), 0, 1);
        airborne = m.onGround() || m.isInWater() ? 0 : airborne + 1;
        breathe(m, r);
        // Asked of the game, as a new dimension or sound device ends it without a word; and not at every tick, as it may be muted.
        if (calls > 0) calls--;
        else if (speed > 0.9f && (rush == null || !mc.getSoundManager().isActive(rush))) { mc.getSoundManager().play(rush = new Rush()); calls = 20; }
    }

    /** Before every picture: the hooves that came down since the last one. */
    public static void frame(float partial) {
        AbstractHorse m = Rider.ME.mount();
        if (m == null) return;
        double now = stride(m, partial);
        int pace = pace();
        if (last >= 0 && now > last && now - last < 1.5 && airborne < 2)
            for (int i = 0; i < BEATS[pace].length; i++) {
                float at = BEATS[pace][i];
                if (Math.floor(now - at) > Math.floor(last - at)) hoof(m, pace, i);
            }
        last = now;
    }

    private static void hoof(AbstractHorse m, int pace, int beat) {
        Level level = m.level();
        var random = level.getRandom();
        BlockPos pos = BlockPos.containing(m.getX(), m.getY() - 0.2, m.getZ());
        var at = new BlockPos.MutableBlockPos();
        Deck deck = Deck.under(m);
        BlockState under = Deck.see(level, deck, m.getX(), m.getY() - 0.2, m.getZ(), at), over = Deck.see(level, deck, m.getX(), m.getY() + 0.8, m.getZ(), at);
        if (over.is(Blocks.SNOW)) under = over;
        boolean water = m.isInWater();
        if (under.isAir() && !water) {
            if (!ElysiumMounts.aboard(m)) return;
            under = Blocks.OAK_PLANKS.defaultBlockState();                                                // something the world knows nothing of
        }
        var type = under.getSoundType();
        boolean hard = !water && !(under.is(BlockTags.MINEABLE_WITH_SHOVEL) || under.is(BlockTags.WOOL) || under.is(BlockTags.LEAVES));
        boolean accent = beat == BEATS[pace].length - 1;
        float force = new float[]{0, 0.16f, 0.24f, 0.32f, 0.36f}[pace] * (accent ? 1.25f : 0.9f) * (m instanceof Elk ? 0.75f : 1);
        float pitch = (pace == 4 ? 1.06f : 1) * (m instanceof Elk ? 1.15f : 1) * (0.94f + random.nextFloat() * 0.1f) * (beat % 2 == 0 ? 1 : 0.95f);
        if (water) play(m, SoundEvents.PLAYER_SWIM, force * 0.7f, pitch);
        else {
            play(m, hard ? SoundEvents.HORSE_STEP_WOOD : SoundEvents.HORSE_STEP, force, pitch);
            play(m, type.getStepSound(), force * 0.45f * type.getVolume(), type.getPitch() * pitch);
            if (pace == 4 || pace == 3 && accent) play(m, SoundEvents.HORSE_GALLOP, pace == 4 ? accent ? 0.16f : 0.1f : 0.08f, pitch * (hard ? 1.1f : 0.92f));
        }
        if (pace >= 3 && (deck != null || !level.getBlockState(pos).isAir())) dust(m, under, pace == 4 ? 4 : 1, pace == 4, beat);
    }

    private static void play(AbstractHorse m, SoundEvent sound, float volume, float pitch) {
        m.level().playLocalSound(m.getX(), m.getY(), m.getZ(), sound, SoundSource.NEUTRAL, volume, pitch, false);
    }

    /** What the hooves throw up: bits of the ground, and off dry ground a cloud in its colour. */
    private static void dust(AbstractHorse m, BlockState under, int bits, boolean cloud, int side) {
        Level level = m.level();
        var random = level.getRandom();
        double yaw = m.getYRot() * Mth.DEG_TO_RAD, across = side % 2 == 0 ? 0.3 : -0.3;
        double x = m.getX() + Math.sin(yaw) * 0.7 + Math.cos(yaw) * across, z = m.getZ() - Math.cos(yaw) * 0.7 + Math.sin(yaw) * across;
        if (m.isInWater()) {
            for (int i = 0; i < bits * 2; i++) level.addParticle(ParticleTypes.SPLASH, x + random.nextGaussian() * 0.3, m.getY() + 0.4, z + random.nextGaussian() * 0.3, 0, 0.1, 0);
            return;
        }
        var engine = Minecraft.getInstance().particleEngine;
        for (int i = 0; i < bits; i++) {
            var bit = engine.createParticle(new BlockParticleOption(ParticleTypes.BLOCK, under), x + random.nextGaussian() * 0.15, m.getY() + 0.1, z + random.nextGaussian() * 0.15,
                    Math.sin(yaw) * 1.5 + random.nextGaussian(), 1.5 + random.nextFloat() * 1.5, -Math.cos(yaw) * 1.5 + random.nextGaussian());
            // The game draws such bits at 0.6 of the block's brightness: in the animal's own shadow, with a shader, that is black.
            if (bit instanceof net.minecraft.client.particle.SingleQuadParticle q && !under.is(BlockTags.LEAVES)) q.setColor(0.9f, 0.9f, 0.9f);
        }
        if (!cloud || !under.is(BlockTags.MINEABLE_WITH_SHOVEL) || level.isRainingAt(m.blockPosition())) return;
        boolean green = under.is(Blocks.GRASS_BLOCK);
        if (green && random.nextInt(3) > 0) return;
        int colour = green ? 0x8A7A5C : under.getMapColor(level, m.blockPosition()).col;
        // Puffs, as Matcha has made the game's own dust a single dot. Drawn along behind for a while, or at this speed they would be out of
        // sight of their own rider in a quarter of a second.
        for (int i = 0; i < 2; i++) {
            var puff = engine.createParticle(ParticleTypes.POOF, x + random.nextGaussian() * 0.15, m.getY() + 0.15 + random.nextFloat() * 0.2, z + random.nextGaussian() * 0.15,
                    (m.getX() - m.xo) * 0.75 + random.nextGaussian() * 0.04, 0.02 + random.nextFloat() * 0.03, (m.getZ() - m.zo) * 0.75 + random.nextGaussian() * 0.04);
            if (!(puff instanceof net.minecraft.client.particle.SingleQuadParticle q)) continue;
            float pale = 0.35f + random.nextFloat() * 0.25f;
            q.setColor(Mth.lerp(pale, (colour >> 16 & 255) / 255f, 1), Mth.lerp(pale, (colour >> 8 & 255) / 255f, 1), Mth.lerp(pale, (colour & 255) / 255f, 1));
            q.setLifetime(10 + random.nextInt(10));
        }
    }

    /** Other riders' dust, seen from outside. Their hooves are heard as the game has them. */
    private static void others(Minecraft mc) {
        for (Player p : mc.level.players()) {
            if (p == mc.player || !(p.getVehicle() instanceof AbstractHorse m) || m.tickCount % 2 != 0 || !m.onGround()) continue;
            double dx = m.getX() - m.xo, dz = m.getZ() - m.zo;
            if (dx * dx + dz * dz > 0.4) {
                BlockState under = Deck.see(mc.level, Deck.under(m), m.getX(), m.getY() - 0.2, m.getZ(), new BlockPos.MutableBlockPos());
                if (!under.isAir()) dust(m, under, 2, true, m.tickCount / 2);
            }
        }
    }

    /** At a gallop, and after it until it has got its breath back. */
    private static void breathe(AbstractHorse m, Rider r) {
        if (--breath > 0 || m.is(net.minecraft.tags.EntityTypeTags.UNDEAD)) return;
        float wind = r.wind();
        boolean running = quick > 0.5f;
        if (!running && wind > 0.6f) { breath = 5; return; }
        breath = running ? wind < 0.3f ? 9 : wind < 0.6f ? 15 : 26 : wind < 0.3f ? 16 : 26;
        play(m, SoundEvents.HORSE_BREATHE, Mth.clamp(1.15f - wind, 0.2f, 1), (running ? 1.1f : 0.95f) + m.getRandom().nextFloat() * 0.1f);
    }

    /** How high the stride lifts the animal, its rider and the view at this moment. */
    static double sway(float partial) {
        AbstractHorse m = Rider.ME.mount();
        if (m == null || speed < 0.05f) return 0;
        float v = Mth.lerp(partial, speedWas, speed), q = Mth.lerp(partial, quickWas, quick);
        float canter = Mth.clamp((v - 0.72f) / 0.25f, 0, 1), trot = Mth.clamp(v / 0.6f, 0, 1) * (1 - canter);
        double turn = stride(m, partial) * 2 * Math.PI;
        return 0.03 * trot * Math.sin(turn * 2) + (0.055 * canter + 0.05 * q) * Math.sin(turn);
    }

    /** How much wider the view is, before the game's own setting for such effects. */
    public static float widen() { return Rider.ME.riding() ? 1 + 0.03f * Mth.clamp((speed - 0.72f) / 0.25f, 0, 1) + 0.17f * quick : 1; }

    /** The air going by. */
    private static final class Rush extends AbstractTickableSoundInstance {
        Rush() {
            super(SoundEvents.ELYTRA_FLYING, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.01f;
        }

        @Override public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            if (!Rider.ME.riding() || speed < 0.5f) { stop(); return; }
            volume = 0.01f + 0.06f * Mth.clamp((speed - 0.72f) / 0.25f, 0, 1) + 0.38f * quick * quick;
            pitch = 0.8f + 0.25f * quick;
        }
    }
}
