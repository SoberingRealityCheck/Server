package dev.elysium.grass;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The grass block's own model, with tufts standing on it. Runs on the chunk building threads. */
final class GrassModel extends WrapperBlockStateModel {
    /** Average grey of the vanilla block top (147) over that of our blade textures (see tools/blades.py). */
    private static final float GROUND = 147F / 214F;

    private static final float STRAW_R = 0.86F, STRAW_G = 0.72F, STRAW_B = 0.42F;

    private final Material.Baked[] blades;
    private final Material.Baked hanging;

    GrassModel(BlockStateModel wrapped, Material.Baked[] blades, Material.Baked hanging) {
        super(wrapped);
        this.blades = blades;
        this.hanging = hanging;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        super.emitQuads(out, level, pos, state, random, cull);
        if (ElysiumGrass.settings.density <= 0F) return;
        BlockPos above = pos.above();
        BlockState over = level.getBlockState(above);
        // open air, or a plant that lets the ground show; not snow, slabs or water
        if (!open(level, above, over) || over.is(Blocks.SNOW)) return;

        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
        int tint = source == null ? 0xFF91BD59 : source.colorInWorld(state, level, pos);
        int x = pos.getX(), z = pos.getZ();
        if (ElysiumGrass.settings.steps) {
            for (Direction side : Direction.Plane.HORIZONTAL) hang(out, level, pos, side, tint);
        }

        float keep = Rings.keep(x, pos.getY(), z) * ElysiumGrass.settings.density;
        if (keep <= 0F) return;
        FabricBlockGetter biomes = (FabricBlockGetter) level;
        Region region = biomes.hasBiomes() ? biomes.getBiomeFabric(pos).unwrapKey().map(k -> Region.of(k.identifier())).orElse(Region.PLAIN) : Region.PLAIN;
        Meadow m = Meadow.at(x, z, tint, region);
        int light = light(level, above);
        int most = (int) Math.ceil(m.cards());
        for (int i = 0; i < most; i++) {
            // the last card is there by chance; far away, each drops out at its own distance
            if (Meadow.hash(x, z, 100 + i) >= (m.cards() - i) || Meadow.hash(x, z, 200 + i) >= keep) continue;
            card(out, m, x, z, i, light, tint, keep);
        }
        for (int i = 0; keep > 1F && i < (int) (most * (keep - 1F)); i++) card(out, m, x, z, 50 + i, light, tint, 1F);
    }

    private static boolean open(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return state.isAir() || state.getFluidState().isEmpty() && state.canBeReplaced() && state.getCollisionShape(level, pos).isEmpty();
    }

    /** The grass block is solid, so its own light is 0. Use the air's beside it. */
    private static int light(BlockAndTintGetter level, BlockPos air) {
        return LightCoordsUtil.pack(level.getBrightness(LightLayer.BLOCK, air), level.getBrightness(LightLayer.SKY, air));
    }

    /**
     * Grass hanging over an open side, so a one-block step reads as a slope and
     * not as a dark wall. One card a side, at any distance, since steps are few
     * and show from far away.
     */
    private void hang(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, Direction side, int tint) {
        BlockPos beside = pos.relative(side);
        if (!open(level, beside, level.getBlockState(beside))) return;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        // On a single step even the shortest blades reach the ground, and the
        // rest goes under it. On a cliff or a bank it is only a fringe.
        boolean step = level.getBlockState(beside.below()).is(Blocks.GRASS_BLOCK);
        float drop = step ? 1.7F : Meadow.lerp(0.45F, 0.85F, Meadow.hash(x + y * 7, z, 1100 + side.get2DDataValue()));
        float nx = side.getStepX(), nz = side.getStepZ(), rx = nz, rz = -nx; // r: to the right, seen from outside
        int light = light(level, beside);
        int foot = shade(tint, GROUND, 0F, 0F), tip = shade(tint, GROUND * 0.90F, 0F, 0F);
        for (int v = 0; v < 4; v++) {
            boolean low = v == 0 || v == 3;
            float r = v < 2 ? -0.5F : 0.5F;
            // Neighbours share their corners, so no gap opens between them. Every
            // other corner stands out, which turns each card a little off the
            // block's axis: the shader tells it from a block face by that.
            int cx = Math.round(x + 0.5F + nx * 0.5F + rx * r), cz = Math.round(z + 0.5F + nz * 0.5F + rz * r);
            float o = 0.502F + ((cx + cz & 1) == 0 ? 0F : 0.06F) + (low ? drop * 0.25F + 0.02F * Meadow.hash(cx, cz, 1110) : 0F);
            // the texture's solid end (v = 1) is at the top edge of the block
            int corner = low ? (v == 0 ? 1 : 2) : (v == 1 ? 0 : 3);
            // round an outer corner of the ground, reach out to the next side's card
            Direction along = r < 0F ? side.getClockWise() : side.getCounterClockWise();
            if (low && open(level, pos.relative(along), level.getBlockState(pos.relative(along)))) r *= 1F + 0.5F * drop;
            out.pos(corner, 0.5F + nx * o + rx * r, low ? 1F - drop : 1F, 0.5F + nz * o + rz * r);
            out.uv(corner, v < 2 ? 0F : 1F, low ? 0F : 1F).color(corner, low ? tip : foot).lightmap(corner, light).normal(corner, 0F, 1F, 0F);
        }
        finish(out, hanging);
    }

    private void card(QuadEmitter out, Meadow m, int x, int z, int i, int light, int tint, float keep) {
        float a = Meadow.hash(x, z, 300 + i) * (float) Math.PI;
        // Stay off the block's axes, so the shader can tell a blade from a block face.
        float off = a % (float) (Math.PI / 2);
        if (off < 0.12F) a += 0.12F;
        else if (off > Math.PI / 2 - 0.12F) a -= 0.12F;
        float half = 0.5F * m.width() * (0.8F + 0.4F * Meadow.hash(x, z, 400 + i));
        float dx = (float) Math.cos(a) * half, dz = (float) Math.sin(a) * half;
        float cx = 0.15F + 0.7F * Meadow.hash(x, z, 500 + i), cz = 0.15F + 0.7F * Meadow.hash(x, z, 600 + i);
        // tufts sink into the ground as they thin out, so none pops in at full height
        float h = Math.min(1.6F, m.height() * (0.65F + 0.7F * Meadow.hash(x, z, 700 + i)) * (0.55F + 0.45F * Math.min(1F, keep)));
        float lx = (Meadow.hash(x, z, 800 + i) - 0.5F) * 2F * m.lean(), lz = (Meadow.hash(x, z, 900 + i) - 0.5F) * 2F * m.lean();

        float bright = 0.72F + 0.13F * Meadow.hash(x, z, 1000 + i) + 0.06F * m.bleach();
        float straw = Meadow.clamp(m.straw() * 2F * Meadow.hash(x, z, 1050 + i)); // some tufts are dead, some green
        int foot = shade(tint, GROUND, 0F, 0.3F * straw), top = shade(tint, bright, 0.18F * m.bleach(), straw);
        for (int side = 0; side < 2; side++) { // both sides, since block faces are drawn from the front only
            float s = side == 0 ? 1F : -1F;
            out.pos(0, cx - dx * s + lx, 1F + h, cz - dz * s + lz).uv(0, 0F, 0F).color(0, top);
            out.pos(1, cx - dx * s, 1F, cz - dz * s).uv(1, 0F, 1F).color(1, foot);
            out.pos(2, cx + dx * s, 1F, cz + dz * s).uv(2, 1F, 1F).color(2, foot);
            out.pos(3, cx + dx * s + lx, 1F + h, cz + dz * s + lz).uv(3, 1F, 0F).color(3, top);
            for (int v = 0; v < 4; v++) out.lightmap(v, light).normal(v, 0F, 1F, 0F);
            finish(out, blades[m.sprite()]);
        }
    }

    private static void finish(QuadEmitter out, Material.Baked sprite) {
        out.materialBake(sprite, MutableQuadView.BAKE_NORMALIZED);
        out.cullFace(null).chunkLayer(ChunkSectionLayer.CUTOUT).tintIndex(-1).diffuseShade(false).ambientOcclusion(TriState.FALSE).emit();
    }

    /**
     * The region's grass tint at a brightness. Bleaching takes blue away; straw
     * swaps the hue for dead grass of the same brightness, so it doesn't glare.
     */
    private static int shade(int tint, float v, float lessBlue, float straw) {
        float r = (tint >> 16 & 255) / 255F, g = (tint >> 8 & 255) / 255F, b = (tint & 255) / 255F;
        float same = (0.3F * r + 0.6F * g + 0.1F * b) / (0.3F * STRAW_R + 0.6F * STRAW_G + 0.1F * STRAW_B);
        r = Meadow.lerp(r, STRAW_R * same, straw);
        g = Meadow.lerp(g, STRAW_G * same, straw);
        b = Meadow.lerp(b, STRAW_B * same, straw) * (1F - lessBlue);
        return 0xFF000000 | channel(r * v) << 16 | channel(g * v) << 8 | channel(b * v);
    }

    private static int channel(float c) {
        return Math.clamp(Math.round(c * 255F), 0, 255);
    }

    /** No shared geometry: every position is different. */
    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }
}
