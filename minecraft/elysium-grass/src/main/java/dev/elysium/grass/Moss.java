package dev.elysium.grass;

import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** A carpet of moss, with snow over it where snow lies on the ground, ending as softly as on the grass beside it. */
final class Moss extends WrapperBlockStateModel {
    /** The mosses, each with the average colour of its texture. */
    private static final Map<String, Integer> MOSSES = Map.of("minecraft:moss_carpet", 0xFF596E2D, "elysium_atlas:tinted_moss_carpet", 0xFF909090);
    private static final float THICK = 1F / 16F;

    private final Material.Baked snow;
    private final int colour;

    Moss(BlockStateModel wrapped, BlockState state, Material.Baked snow) {
        super(wrapped);
        this.snow = snow;
        colour = MOSSES.get(Bloom.name(state.getBlock()));
    }

    static boolean is(BlockState state) {
        return MOSSES.containsKey(Bloom.name(state.getBlock()));
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        BlockPos ground = pos.below();
        float[] white = ElysiumGrass.settings.grows() ? GrassModel.white(level, level.getBlockState(ground), ground) : null;
        if (white == null) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
        int moss = source == null ? colour : Blossom.times(colour, source.colorInWorld(state, level, pos));
        // deep in snow its shaded edges would draw a grey outline on the white ground
        boolean edges = Math.min(Math.min(white[0], white[1]), Math.min(white[2], white[3])) < 0.99F;
        for (Direction side : Direction.values()) {
            if (side == Direction.DOWN || side != Direction.UP && !edges) continue;
            if (side == Direction.UP) out.square(side, 0F, 0F, 1F, 1F, 1F - THICK);
            else out.square(side, 0F, 0F, 1F, THICK, 0F);
            for (int v = 0; v < 4; v++) out.color(v, GrassModel.mix(moss, 0xFFFFFFFF, GrassModel.corner(white, out.x(v), out.z(v))));
            out.materialBake(snow, MutableQuadView.BAKE_LOCK_UV).tintIndex(-1).cullFace(null).emit();
        }
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null; // drawn by place
    }
}
