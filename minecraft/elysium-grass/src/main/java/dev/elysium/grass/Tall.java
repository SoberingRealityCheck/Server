package dev.elysium.grass;

import java.util.Set;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * A flower two blocks tall while it is out of bloom. It keeps its height, or a lilac someone planted would be gone from
 * sight: a shrub is a leafy bush or bare twigs, a soft plant a green stem or a dry stalk (tools/stems.py).
 */
final class Tall {
    /** The shrubs among them, which don't die back to the ground. */
    private static final Set<String> SHRUBS = Set.of("minecraft:lilac", "minecraft:rose_bush", "biomesoplenty:blue_hydrangea");
    /** The drawings, in the order {@link #draw} looks them up: by kind, two of each, top and bottom. */
    static final String[] KINDS = {"leafy", "twigs", "stem", "stalk"};

    private Tall() {}

    static boolean is(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && Bloom.flower(state);
    }

    static boolean shrub(BlockState state) {
        return SHRUBS.contains(Bloom.name(state.getBlock()));
    }

    /** One half of the plant, as two crossed cards that show from both sides. */
    static void draw(QuadEmitter out, Material.Baked[] drawings, BlockState state, BlockPos root, Bloom.Look look, boolean top) {
        int kind = (shrub(state) ? 0 : 2) + (look == Bloom.Look.LEAVES ? 0 : 1);
        boolean other = Meadow.hash(root.getX(), root.getZ(), 1501) < 0.5F, turned = Meadow.hash(root.getX(), root.getZ(), 1502) < 0.5F;
        Material.Baked drawing = drawings[kind * 4 + (other ? 2 : 0) + (top ? 0 : 1)];
        for (int card = 0; card < 4; card++) {
            // from one corner of the block to the one across, then the other two; 2 and 3 are their backs
            boolean back = card > 1, across = (card & 1) == 1;
            for (int v = 0; v < 4; v++) {
                float along = v < 2 == back ? 0.95F : 0.05F, up = v == 0 || v == 3 ? 1F : 0F;
                out.pos(v, along, up, across ? 1F - along : along);
                out.uv(v, along > 0.5F == turned ? 0F : 1F, 1F - up).color(v, 0xFFFFFFFF).normal(v, 0F, 1F, 0F);
            }
            out.materialBake(drawing, MutableQuadView.BAKE_NORMALIZED);
            out.cullFace(null).chunkLayer(ChunkSectionLayer.CUTOUT).tintIndex(-1).diffuseShade(false).ambientOcclusion(TriState.FALSE).emit();
        }
    }
}
