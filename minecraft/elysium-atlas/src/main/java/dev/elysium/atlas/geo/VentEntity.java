package dev.elysium.atlas.geo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class VentEntity extends BlockEntity {
    /** Ticks an eruption lasts. */
    private static final int ERUPTION = 400;

    public VentEntity(BlockPos pos, BlockState state) { super(Vents.TYPE, pos, state); }

    public static void clientTick(Level level, BlockPos pos, BlockState state, VentEntity vent) {
        RandomSource r = level.getRandom();
        BlockPos.MutableBlockPos p = pos.mutable().move(0, 1, 0);
        while (p.getY() < pos.getY() + 8 && !level.getFluidState(p).isEmpty()) p.move(0, 1, 0);
        double top = p.getY() + 0.1, x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        if (r.nextInt(7) == 0)
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x + r.nextGaussian(), top, z + r.nextGaussian(), 0.004, 0.035, 0);

        VentBlock.Geyser g = state.getValue(VentBlock.GEYSER);
        if (g == VentBlock.Geyser.NONE) return;
        long t = level.getGameTime() % (g.everySeconds * 20L);
        if (t >= ERUPTION) return;
        double grow = Math.min(1, Math.min(t / 60.0, (ERUPTION - t) / 100.0));
        double height = g.height * grow * (0.85 + 0.15 * Math.sin(t * 0.35));
        for (int i = 0; i < 10; i++) {
            double f = r.nextDouble(), spread = 0.15 + f * f * 2.2;
            level.addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, x + r.nextGaussian() * spread * 0.5, top + f * height, z + r.nextGaussian() * spread * 0.5, 0.02 * f, 0.05, 0);
        }
        for (int i = 0; i < 6; i++)
            level.addParticle(ParticleTypes.SPLASH, x + r.nextGaussian() * 1.5, top + r.nextDouble() * height * 0.6, z + r.nextGaussian() * 1.5, 0, 0, 0);
        if (r.nextInt(4) == 0)
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, top + height, z, 0.015, 0.05, 0);
        if (t % 20 == 0)
            level.playLocalSound(x, top, z, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.5f, 0.5f + r.nextFloat() * 0.2f, false);
    }
}
