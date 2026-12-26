package dev.elysium.grass;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Snow around one small plant: it stands sunk into it and bent over, its green frosted. Every amount is
 * picked by the plant's place, and both halves of a tall plant get the same.
 */
record Drift(int x, int z, float sunk, float leanX, float leanZ, float frost) {
    /** Snow depth from which plants are in it as far as they go. At the edge of a patch they are only dusted. */
    private static final float DEEP = 25F;

    /** Or null where the ground under the plant has no snow. */
    static Drift at(BlockAndTintGetter level, BlockPos root) {
        BlockPos ground = root.below();
        if (!ElysiumGrass.settings.grows()) return null;
        float depth = Snow.depth(level, level.getBlockState(ground), ground, GrassModel.biome(level, ground), level.getBrightness(LightLayer.SKY, root));
        if (depth <= 0F) return null;
        float in = Meadow.lerp(0.3F, 1F, Meadow.clamp(depth / DEEP));
        int x = root.getX(), z = root.getZ();
        double way = 2 * Math.PI * Meadow.hash(x, z, 1400);
        float lean = in * Meadow.lerp(0.06F, 0.30F, Meadow.hash(x, z, 1401));
        return new Drift(x, z, in * Meadow.lerp(0.10F, 0.34F, Meadow.hash(x, z, 1402)), lean * (float) Math.cos(way), lean * (float) Math.sin(way), in * Meadow.lerp(0.45F, 0.85F, Meadow.hash(x, z, 1403)));
    }

    /** Moves one of the plant's quads into the snow and whitens it towards the top, as far as its texture is a grey one to be tinted. */
    boolean settle(MutableQuadView quad, BlockState state, BlockAndTintGetter level, BlockPos pos, float floor) {
        BlockTintSource source = quad.tintIndex() < 0 ? null : Minecraft.getInstance().getBlockColors().getTintSource(state, quad.tintIndex());
        int tint = source == null ? 0xFFFFFF : source.colorInWorld(state, level, pos);
        for (int v = 0; v < 4; v++) {
            float height = floor + quad.y(v);
            if (source != null) {
                int colour = GrassModel.mix(0xFF000000 | tint, 0xFFF4F8FF, frost * Meadow.clamp(0.35F + height));
                quad.color(v, quad.color(v) & 0xFF000000 | colour & 0xFFFFFF);
            }
            quad.pos(v, quad.x(v) + leanX * height, quad.y(v) - sunk, quad.z(v) + leanZ * height);
        }
        if (source != null) quad.tintIndex(-1);
        return true;
    }
}
