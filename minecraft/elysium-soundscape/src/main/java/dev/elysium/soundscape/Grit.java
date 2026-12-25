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
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Sand on the wind over dry country: every so often a gust front crosses near the player, lifting puffs of whatever
 * is underfoot (so red country blows red) with a short hiss that travels with it. Only in dry biomes, only under
 * open sky, never in rain.
 */
final class Grit {
    private static final SoundEvent HISS =
            SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("elysium_soundscape", "grit"));

    private final RandomSource random = RandomSource.create();
    private int wait = 200, left;
    private double x, z, dx, dz, heading = random.nextDouble() * Math.PI * 2, width;

    static boolean dry(String biome) {
        for (String word : new String[]{"desert", "badlands", "dunes", "dryland", "scrubland", "mesa"}) {
            if (biome.contains(word) && !biome.contains("lush") && !biome.contains("forest_from")) return true;
        }
        return false;
    }

    void reset() {
        left = 0;
        wait = 100 + random.nextInt(400);
    }

    void tick(Minecraft mc, ClientLevel level, LocalPlayer player, boolean here) {
        if (left > 0) { left--; blow(level, player); }
        if (!here || level.isRaining()) return;
        if (--wait > 0) return;
        wait = Soundscape.wait(random, 160, 700);
        if (level.getBrightness(LightLayer.SKY, player.blockPosition().above()) < 12) return;
        heading += random.nextGaussian() * 0.5;                    // the wind veers slowly from gust to gust
        dx = Math.cos(heading) * (0.25 + random.nextDouble() * 0.35);
        dz = Math.sin(heading) * (0.25 + random.nextDouble() * 0.35);
        left = 40 + random.nextInt(60);
        width = 4 + random.nextDouble() * 10;
        double side = random.nextGaussian() * 6;                    // passes beside the player, not always through
        x = player.getX() - dx * left / 2 - dz * side * 2;
        z = player.getZ() - dz * left / 2 + dx * side * 2;
        float volume = 0.35f + random.nextFloat() * 0.4f;
        mc.getSoundManager().play(new SimpleSoundInstance(HISS, SoundSource.AMBIENT, volume, 0.85f + random.nextFloat() * 0.3f,
                RandomSource.create(random.nextLong()), BlockPos.containing(player.getX() - dz * side, player.getY(), player.getZ() + dx * side)));
        if (Soundscape.TRACE) Soundscape.LOG.info("gust of {} ticks, volume {}", left, volume);
    }

    private void blow(ClientLevel level, LocalPlayer player) {
        x += dx;
        z += dz;
        for (int i = 0; i < 6; i++) {
            double across = (random.nextDouble() - 0.5) * width, along = random.nextGaussian() * 1.5;
            double px = x - Math.sin(heading) * across + Math.cos(heading) * along;
            double pz = z + Math.cos(heading) * across + Math.sin(heading) * along;
            int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            if (Math.abs(top - player.getY()) > 14) continue;
            BlockState ground = level.getBlockState(new BlockPos(bx, top - 1, bz));
            if (!ground.is(BlockTags.SAND) && !ground.is(BlockTags.TERRACOTTA) && !ground.is(BlockTags.DIRT)) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, ground),
                    px, top + 0.15 + random.nextDouble() * random.nextDouble() * 2.2, pz, 0, 0, 0);
        }
    }
}
