package dev.elysium.grass;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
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
import net.minecraft.world.level.block.state.BlockState;

/** The grass block's own model, with tufts standing on it. Runs on the chunk building threads. */
final class GrassModel extends WrapperBlockStateModel {
    /** Average grey of the vanilla block top (147) over that of our blade textures (see tools/blades.py). */
    private static final float GROUND = 147F / 214F;

    private final Material.Baked[] blades;

    GrassModel(BlockStateModel wrapped, Material.Baked[] blades) {
        super(wrapped);
        this.blades = blades;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        super.emitQuads(out, level, pos, state, random, cull);
        float keep = Rings.keep(pos.getX(), pos.getY(), pos.getZ()) * ElysiumGrass.settings.density;
        if (keep <= 0F) return;
        BlockPos above = pos.above();
        BlockState over = level.getBlockState(above);
        // open air, or a plant that lets the ground show; not snow, slabs or water
        if (!over.isAir() && (!over.getFluidState().isEmpty() || !over.canBeReplaced() || !over.getCollisionShape(level, above).isEmpty()
                || over.is(net.minecraft.world.level.block.Blocks.SNOW))) return;

        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
        int tint = source == null ? 0xFF91BD59 : source.colorInWorld(state, level, pos);
        FabricBlockGetter biomes = (FabricBlockGetter) level;
        int biome = biomes.hasBiomes() ? biomes.getBiomeFabric(pos).unwrapKey().map(k -> k.identifier().hashCode()).orElse(0) : 0;
        int x = pos.getX(), z = pos.getZ();
        Meadow m = Meadow.at(x, z, tint, biome);

        // The block itself is solid, so its own light is 0. Use the air's.
        int light = LightCoordsUtil.pack(level.getBrightness(LightLayer.BLOCK, above), level.getBrightness(LightLayer.SKY, above));
        int most = (int) Math.ceil(m.cards());
        for (int i = 0; i < most; i++) {
            // the last card is there by chance; far away, each drops out at its own distance
            if (Meadow.hash(x, z, 100 + i) >= (m.cards() - i) || Meadow.hash(x, z, 200 + i) >= keep) continue;
            card(out, m, x, z, i, light, keep);
        }
        for (int i = 0; keep > 1F && i < (int) (most * (keep - 1F)); i++) card(out, m, x, z, 50 + i, light, 1F);
    }

    private void card(QuadEmitter out, Meadow m, int x, int z, int i, int light, float keep) {
        float a = Meadow.hash(x, z, 300 + i) * (float) Math.PI;
        // Stay off the block's axes, so the shader can tell a blade from a block face.
        float off = a % (float) (Math.PI / 2);
        if (off < 0.12F) a += 0.12F;
        else if (off > Math.PI / 2 - 0.12F) a -= 0.12F;
        float half = 0.5F * m.width() * (0.8F + 0.4F * Meadow.hash(x, z, 400 + i));
        float dx = (float) Math.cos(a) * half, dz = (float) Math.sin(a) * half;
        float cx = 0.15F + 0.7F * Meadow.hash(x, z, 500 + i), cz = 0.15F + 0.7F * Meadow.hash(x, z, 600 + i);
        // tufts sink into the ground as they thin out, so none pops in at full height
        float h = Math.min(1.35F, m.height() * (0.65F + 0.7F * Meadow.hash(x, z, 700 + i)) * (0.55F + 0.45F * Math.min(1F, keep)));
        float lx = (Meadow.hash(x, z, 800 + i) - 0.5F) * 2F * m.lean(), lz = (Meadow.hash(x, z, 900 + i) - 0.5F) * 2F * m.lean();

        float tip = 0.72F + 0.13F * Meadow.hash(x, z, 1000 + i) + 0.06F * m.bleach();
        int foot = grey(GROUND, 0F), top = grey(tip, 0.18F * m.bleach());
        Material.Baked blade = blades[m.sprite()];
        for (int side = 0; side < 2; side++) { // both sides, since block faces are drawn from the front only
            float s = side == 0 ? 1F : -1F;
            out.pos(0, cx - dx * s + lx, 1F + h, cz - dz * s + lz).uv(0, 0F, 0F).color(0, top);
            out.pos(1, cx - dx * s, 1F, cz - dz * s).uv(1, 0F, 1F).color(1, foot);
            out.pos(2, cx + dx * s, 1F, cz + dz * s).uv(2, 1F, 1F).color(2, foot);
            out.pos(3, cx + dx * s + lx, 1F + h, cz + dz * s + lz).uv(3, 1F, 0F).color(3, top);
            for (int v = 0; v < 4; v++) out.lightmap(v, light).normal(v, 0F, 1F, 0F);
            out.materialBake(blade, net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView.BAKE_NORMALIZED);
            out.cullFace(null).chunkLayer(ChunkSectionLayer.CUTOUT).tintIndex(0).diffuseShade(false).ambientOcclusion(TriState.FALSE).emit();
        }
    }

    /** Multiplied with the region's grass tint. Bleaching takes blue away, towards straw. */
    private static int grey(float v, float lessBlue) {
        int c = Math.clamp(Math.round(v * 255F), 0, 255);
        return 0xFF000000 | c << 16 | c << 8 | Math.round(c * (1F - lessBlue));
    }

    /** No shared geometry: every position is different. */
    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }
}
