package dev.elysium.flora.worldgen;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.flora.mixin.StructureTemplateAccessor;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;

/**
 * Places one tree from a weighted list of structure templates, turned at random. The trunk stands at the centre of
 * the template's footprint (tools/build_trees.py writes them that way), so the footprint must be odd.
 *
 * Unlike minecraft:template it treats the model as a tree: the trunk column must be free, wood and leaves only
 * replace what trees may replace, so terrain and other trees stay whole, and roots reach down to the ground on slopes. The ground under the crown can
 * get its own soil and litter, so a forest floor follows the trees and stops at the wood's edge.
 */
public class TemplateTreeFeature extends Feature<TemplateTreeFeature.Config> {
    /** What the tree leaves on `chance` of the ground under its crown. */
    public record Floor(BlockStateProvider block, float chance) {
        public static final Codec<Floor> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockStateProvider.CODEC.fieldOf("block").forGetter(Floor::block),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Floor::chance)).apply(i, Floor::new));
    }

    /** soil replaces the ground block (podzol under fir), litter lies on it (beech leaves). */
    public record Config(WeightedList<Identifier> templates, Optional<Floor> soil, Optional<Floor> litter) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
                WeightedList.codec(Identifier.CODEC).fieldOf("templates").forGetter(Config::templates),
                Floor.CODEC.optionalFieldOf("soil").forGetter(Config::soil),
                Floor.CODEC.optionalFieldOf("litter").forGetter(Config::litter)).apply(i, Config::new));
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Identifier> MISSING = ConcurrentHashMap.newKeySet();
    /** How far a root block is continued down over falling ground. */
    private static final int ROOT_DEPTH = 5;
    private static final int FLOOR_REACH = 8;
    /** Send to clients and keep the template's own shapes (thin-log arms, leaf distances). */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public TemplateTreeFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        Optional<Identifier> id = context.config().templates().getRandom(context.random());
        if (id.isEmpty()) return false;
        Optional<StructureTemplate> template = level.getLevel().getStructureManager().get(id.get());
        if (template.isEmpty()) {
            if (MISSING.add(id.get())) LOGGER.warn("template_tree: no structure template {}", id.get());
            return false;
        }
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) template.get()).elysiumFlora$palettes();
        if (palettes.isEmpty()) return false;
        List<StructureTemplate.StructureBlockInfo> blocks = palettes.get(0).blocks();
        Vec3i size = template.get().getSize();
        BlockPos centre = new BlockPos(size.getX() / 2, 0, size.getZ() / 2);
        Rotation rotation = Rotation.getRandom(context.random());

        // not getMaxY: on Chunks3's cubes that is only the empty carrier's
        if (!level.getLevel().isInWorldBounds(origin.above(size.getY()))) return false;
        for (StructureTemplate.StructureBlockInfo b : blocks) {
            if (b.pos().getX() == centre.getX() && b.pos().getZ() == centre.getZ() && b.state().is(BlockTags.LOGS)
                    && !free(level.getBlockState(origin.above(b.pos().getY())))) return false;
        }

        Set<BlockPos> crown = new LinkedHashSet<>();     // columns under the crown, in template order
        for (StructureTemplate.StructureBlockInfo b : blocks) {
            BlockPos pos = origin.offset(StructureTemplate.transform(b.pos().subtract(centre), Mirror.NONE, rotation, BlockPos.ZERO));
            if (!level.ensureCanWrite(pos)) continue;
            BlockState state = b.state().rotate(rotation);
            if (state.is(BlockTags.LEAVES)) crown.add(new BlockPos(pos.getX(), 0, pos.getZ()));
            boolean wood = state.is(BlockTags.LOGS);
            BlockState old = level.getBlockState(pos);
            // Wood may grow through leaves. Leaves only fill space, so neighbouring crowns meet instead of overwriting.
            if (!free(old) || (!wood && old.is(BlockTags.LEAVES))) continue;
            // standing in water: blocks that can hold it do, or each thin limb leaves an air pocket
            if (state.hasProperty(BlockStateProperties.WATERLOGGED) && old.getFluidState().is(Fluids.WATER)
                    && old.getFluidState().isSource()) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
            level.setBlock(pos, state, FLAGS);
            if (wood && b.pos().getY() == 0) root(level, pos, state);
        }
        if (context.config().soil().isPresent() || context.config().litter().isPresent()) {
            for (BlockPos column : crown) floor(context, column);
        }
        return true;
    }

    /** Only near the trunk's own height, so a crown over a cliff does not litter the valley below. */
    private static void floor(FeaturePlaceContext<Config> context, BlockPos column) {
        WorldGenLevel level = context.level();
        // Down from the top through crown, limbs and plants: the heightmap alone stops on the limbs.
        BlockPos.MutableBlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below().mutable();
        int lowest = context.origin().getY() - 1 - FLOOR_REACH;
        while (ground.getY() > lowest && open(level.getBlockState(ground))) ground.move(0, -1, 0);
        if (ground.getY() > context.origin().getY() - 1 + FLOOR_REACH) return;
        BlockPos pos = ground.above();
        if (!level.getBlockState(ground).is(BlockTags.DIRT) && !level.getBlockState(ground).is(Blocks.GRASS_BLOCK)) return;
        Optional<Floor> soil = context.config().soil(), litter = context.config().litter();
        if (soil.isPresent() && context.random().nextFloat() < soil.get().chance()) {
            level.setBlock(ground, soil.get().block().getState(level, context.random(), ground), FLAGS);
        }
        BlockState old = level.getBlockState(pos);
        if (litter.isPresent() && free(old) && old.getFluidState().isEmpty() && !tall(old)
                && context.random().nextFloat() < litter.get().chance()) {
            level.setBlock(pos, litter.get().block().getState(level, context.random(), pos), FLAGS);
        }
    }

    /** Half of a two-block plant: replacing it would leave the other half floating. */
    private static boolean tall(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
    }

    private static void root(WorldGenLevel level, BlockPos pos, BlockState state) {
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int i = 0; i < ROOT_DEPTH; i++) {
            BlockState below = level.getBlockState(p.move(0, -1, 0));
            if (below.is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.DIRT.defaultBlockState(), FLAGS);
            if (!free(below)) return;
            level.setBlock(p, state, FLAGS);
        }
    }

    private static boolean open(BlockState state) {
        return free(state) || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
    }

    private static boolean free(BlockState state) {
        return state.isAir() || state.is(BlockTags.REPLACEABLE_BY_TREES);
    }
}
