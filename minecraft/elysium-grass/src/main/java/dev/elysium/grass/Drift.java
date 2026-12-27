package dev.elysium.grass;

import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Snow around one small plant: it stands sunk into it and bent over, its green frosted. Every amount is
 * picked by the plant's place, and both halves of a tall plant get the same.
 */
record Drift(int x, int z, float sunk, float press, float leanX, float leanZ, float frost, boolean buried) {
    /** Snow depth from which plants are in it as far as they go. At the edge of a patch they are only dusted. */
    private static final float DEEP = 12F;
    /** Share of the grasses and ferns that are wholly under the snow where it is {@link #COVERS} deep, on the region's scale of 0 to 100. */
    private static final float BURIED = 0.45F, COVERS = 35F;

    /** Plants whose colour is in the texture itself, each with the textures it has and ours with snow on them (tools/frost.py). */
    static final Map<String, Map<String, String>> FROSTED = Map.of("elysium_flora:sagebrush",
            Map.of("elysium_flora:block/sagebrush_0", "elysium_grass:block/frost_sagebrush_0", "elysium_flora:block/sagebrush_1", "elysium_grass:block/frost_sagebrush_1"));

    /** A texture and the one that takes its place in snow. */
    record Frosted(TextureAtlasSprite plain, TextureAtlasSprite snowy) {
        /** Shows the snowy texture if the quad shows the plain one. */
        boolean swap(MutableQuadView quad) {
            float u = 0F, v = 0F;
            for (int i = 0; i < 4; i++) {
                u += quad.u(i) / 4F;
                v += quad.v(i) / 4F;
            }
            if (u < plain.getU0() || u > plain.getU1() || v < plain.getV0() || v > plain.getV1()) return false;
            float across = (snowy.getU1() - snowy.getU0()) / (plain.getU1() - plain.getU0()), down = (snowy.getV1() - snowy.getV0()) / (plain.getV1() - plain.getV0());
            for (int i = 0; i < 4; i++) quad.uv(i, snowy.getU0() + (quad.u(i) - plain.getU0()) * across, snowy.getV0() + (quad.v(i) - plain.getV0()) * down);
            return true;
        }
    }

    /** Or null where the ground under the plant has no snow. */
    static Drift at(BlockAndTintGetter level, BlockPos root) {
        BlockPos ground = root.below();
        if (!ElysiumGrass.settings.grows()) return null;
        float depth = Snow.depth(level, level.getBlockState(ground), ground, GrassModel.biome(level, ground), level.getBrightness(LightLayer.SKY, root));
        if (depth <= 0F) return null;
        float in = Meadow.lerp(0.4F, 1F, Meadow.clamp(depth / DEEP));
        int x = root.getX(), z = root.getZ();
        double way = 2 * Math.PI * Meadow.hash(x, z, 1400);
        float lean = in * Meadow.lerp(0.06F, 0.30F, Meadow.hash(x, z, 1401));
        return new Drift(x, z, in * Meadow.lerp(0.10F, 0.34F, Meadow.hash(x, z, 1402)), in * Meadow.lerp(0.15F, 0.50F, Meadow.hash(x, z, 1404)), lean * (float) Math.cos(way), lean * (float) Math.sin(way), in * Meadow.lerp(0.55F, 0.95F, Meadow.hash(x, z, 1403)),
                Meadow.hash(x, z, 1405) < BURIED * Meadow.clamp(depth / COVERS));
    }

    /** Whether nothing of the plant shows. Only soft green ones, not twigs and dry stalks. */
    boolean hides(BlockState state) {
        return buried && Minecraft.getInstance().getBlockColors().getTintSource(state, 0) != null;
    }

    /** Moves one of the plant's quads into the snow, presses soft green ones down, and whitens it towards the top, as far as its texture is a grey one to be tinted. */
    boolean settle(MutableQuadView quad, BlockState state, BlockAndTintGetter level, BlockPos pos, float floor, List<Frosted> frosted) {
        for (Frosted one : frosted) if (one.swap(quad)) break;
        BlockTintSource source = quad.tintIndex() < 0 ? null : Minecraft.getInstance().getBlockColors().getTintSource(state, quad.tintIndex());
        int tint = source == null ? 0xFFFFFF : source.colorInWorld(state, level, pos);
        for (int v = 0; v < 4; v++) {
            float height = floor + quad.y(v);
            if (source != null) {
                int colour = GrassModel.mix(0xFF000000 | tint, 0xFFF4F8FF, frost * Meadow.clamp(0.35F + height));
                quad.color(v, quad.color(v) & 0xFF000000 | colour & 0xFFFFFF);
            }
            quad.pos(v, quad.x(v) + leanX * height, quad.y(v) - sunk - (source == null ? 0F : press * height), quad.z(v) + leanZ * height);
        }
        if (source != null) quad.tintIndex(-1);
        return true;
    }
}
