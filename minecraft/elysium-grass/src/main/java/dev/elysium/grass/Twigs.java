package dev.elysium.grass;

import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

/**
 * Leaves that a region's palette has bare at this time of the year (db/seasons/season_palettes.yaml) are drawn as thin
 * branches instead, growing away from the tree's wood, and those that hold on to dead leaves lose part of them. The atlas mod knows which those are.
 */
final class Twigs extends WrapperBlockStateModel {
    /** Blocks along the side of a cube whose twigs share their thickness and colour, about a crown. */
    private static final int CROWN = 9;
    private static final int WHITE = 0xFFF4F8FF, BARK = 0xFF726E6A;
    private static BiFunction<BlockState, Holder<Biome>, Float> bare;

    private final BlockState state;
    private final Material.Baked[] fans;

    Twigs(BlockStateModel wrapped, BlockState state, Material.Baked[] fans) {
        super(wrapped);
        this.state = state;
        this.fans = fans;
    }

    /** The share of a crown's leaves that is off the tree. */
    @SuppressWarnings("unchecked")
    static float bare(BlockState state, Holder<Biome> biome) {
        if (bare == null) bare = (BiFunction<BlockState, Holder<Biome>, Float>) FabricLoader.getInstance().getObjectShare().get("elysium_atlas:bare");
        return bare != null && biome != null && ElysiumGrass.settings.on ? bare.apply(state, biome) : 0F;
    }

    /** Chunks3 asks this for each block of leaves. The usual model where the tree is in leaf is faster, and gets its snow. */
    static BlockStateModel near(BlockStateModel model, Holder<Biome> biome) {
        return model instanceof Twigs twigs && bare(twigs.state, biome) <= 0F ? twigs.wrapped : model;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        Holder<Biome> biome = GrassModel.biome(level, pos);
        float gone = bare(state, biome);
        int crown = Math.floorDiv(pos.getX(), CROWN) * 31 + Math.floorDiv(pos.getY(), CROWN + 5), across = Math.floorDiv(pos.getZ(), CROWN);
        if (gone <= 0F) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        if (holds(pos, gone)) { // the faces between two such leaves are most of them, and never seen
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            super.emitQuads(out, level, pos, state, random, side -> side != null && (cull.test(side)
                    || level.getBlockState(at.setWithOffset(pos, side)).is(state.getBlock()) && holds(at, gone)));
            return;
        }
        int x = pos.getX() * 31 + pos.getY() * 17, z = pos.getZ();
        int distance = state.getValue(LeavesBlock.DISTANCE);
        boolean inside = true;
        for (Direction to : Direction.values()) inside &= level.getBlockState(pos.relative(to)).getBlock() instanceof LeavesBlock;
        // crowns differ in how dense they are, and all thin out towards the tips
        float keep = (inside ? 0.5F : 1F) * Meadow.lerp(0.15F, 0.27F, Meadow.hash(crown, across, 1500)) * (distance <= 2 ? 1F : Meadow.lerp(0.95F, 0.70F, Meadow.clamp((distance - 2) / 4F)));
        if (Meadow.hash(x, z, 1501) > keep) return;

        int tint = GrassModel.mix(BARK, Meadow.hash(crown, across, 1502) < 0.5F ? 0xFF45403C : 0xFF94908B, 0.45F * Meadow.hash(crown, across, 1503));
        float snow = Snow.depth(level, state, pos, biome, level.getBrightness(LightLayer.SKY, pos.above()));
        float frost = Meadow.clamp(snow / 25F) * Meadow.lerp(0.4F, 1F, Meadow.hash(x, z, 1504));
        int foot = GrassModel.mix(GrassModel.mix(tint, 0xFF2A2725, 0.25F), WHITE, 0.25F * frost), tip = GrassModel.mix(tint, WHITE, 0.75F * frost);

        Vector3f way = away(level, pos, distance);
        way.add(0.8F * (Meadow.hash(x, z, 1505) - 0.5F), 0.55F + 0.5F * (Meadow.hash(x, z, 1506) - 0.5F), 0.8F * (Meadow.hash(x, z, 1507) - 0.5F)).normalize();
        float turn = Meadow.hash(x, z, 1508) * (float) Math.PI, length = 2.3F + 0.9F * Meadow.hash(x, z, 1509);
        Vector3f side = Math.abs(way.y) < 0.95F ? new Vector3f(way).cross(0F, 1F, 0F).normalize() : new Vector3f(1F, 0F, 0F);
        side.rotateAxis(turn, way.x, way.y, way.z);
        int light = GrassModel.light(level, pos);
        for (int i = 0; i < (distance <= 2 ? 2 : 1); i++) { // the tips are flat sprays
            fan(out, fans[(int) (Meadow.hash(x, z, 1510 + i) * 3.999F)], way, side, length, foot, tip, light);
            side.rotateAxis((float) Math.PI / 2, way.x, way.y, way.z);
        }
    }

    /** Whether a leaf stays on over winter where the share {@code gone} falls: more on some trees than others, and in clumps. */
    private static boolean holds(BlockPos pos, float gone) {
        if (gone >= 1F) return false;
        float tree = Meadow.hash(Math.floorDiv(pos.getX(), CROWN) * 31 + Math.floorDiv(pos.getY(), CROWN + 5), Math.floorDiv(pos.getZ(), CROWN), 1498);
        return Meadow.hash((pos.getX() >> 1) * 31 + (pos.getY() >> 1) * 17, pos.getZ() >> 1, 1499) > gone + 0.5F * (tree - 0.5F);
    }

    /** Away from the wood: towards leaves that are further from a log, which each leaf block counts. */
    private static Vector3f away(BlockAndTintGetter level, BlockPos pos, int distance) {
        Vector3f way = new Vector3f();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction to : Direction.values()) {
            BlockState near = level.getBlockState(at.setWithOffset(pos, to));
            int step = near.getBlock() instanceof LeavesBlock ? near.getValue(LeavesBlock.DISTANCE) - distance : near.isAir() ? 1 : -1;
            way.add(to.getStepX() * step, to.getStepY() * step, to.getStepZ() * step);
        }
        return way.lengthSquared() < 0.01F ? way : way.normalize();
    }

    private static void fan(QuadEmitter out, Material.Baked fan, Vector3f way, Vector3f side, float length, int foot, int tip, int light) {
        float half = 0.5F * length, bx = 0.5F - way.x * 0.45F * length, by = 0.5F - way.y * 0.45F * length, bz = 0.5F - way.z * 0.45F * length;
        for (int face = -1; face <= 1; face += 2) { // both sides, since block faces are drawn from the front only
            for (int v = 0; v < 4; v++) {
                float s = (v < 2 ? -half : half) * face, up = v == 0 || v == 3 ? length : 0F;
                out.pos(v, bx + side.x * s + way.x * up, by + side.y * s + way.y * up, bz + side.z * s + way.z * up);
                out.uv(v, v < 2 ? 0F : 1F, up > 0F ? 0F : 1F).color(v, up > 0F ? tip : foot).lightmap(v, light).normal(v, 0F, 1F, 0F);
            }
            out.materialBake(fan, MutableQuadView.BAKE_NORMALIZED);
            out.cullFace(null).chunkLayer(ChunkSectionLayer.CUTOUT).tintIndex(-1).diffuseShade(false).ambientOcclusion(TriState.FALSE).emit();
        }
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return bare(state, GrassModel.biome(level, pos)) > 0F ? null : super.createGeometryKey(level, pos, state, random);
    }
}
