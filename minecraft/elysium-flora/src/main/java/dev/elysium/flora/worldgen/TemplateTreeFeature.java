package dev.elysium.flora.worldgen;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.elysium.flora.mixin.StructureTemplateAccessor;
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
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;

/**
 * Places one tree from a weighted list of structure templates, turned at random. The trunk stands at the centre of
 * the template's footprint (tools/build_trees.py writes them that way), so the footprint must be odd.
 *
 * Unlike minecraft:template it treats the model as a tree: the trunk column must be free, wood and leaves only
 * replace what trees may replace, so terrain and other trees stay whole, and roots reach down to the ground on slopes.
 */
public class TemplateTreeFeature extends Feature<TemplateTreeFeature.Config> {
    public record Config(WeightedList<Identifier> templates) implements FeatureConfiguration {
        public static final Codec<Config> CODEC =
                WeightedList.codec(Identifier.CODEC).fieldOf("templates").xmap(Config::new, Config::templates).codec();
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Identifier> MISSING = ConcurrentHashMap.newKeySet();
    /** How far a root block is continued down over falling ground. */
    private static final int ROOT_DEPTH = 5;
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

        if (origin.getY() + size.getY() > level.getMaxY()) return false;
        for (StructureTemplate.StructureBlockInfo b : blocks) {
            if (b.pos().getX() == centre.getX() && b.pos().getZ() == centre.getZ() && b.state().is(BlockTags.LOGS)
                    && !free(level.getBlockState(origin.above(b.pos().getY())))) return false;
        }

        for (StructureTemplate.StructureBlockInfo b : blocks) {
            BlockPos pos = origin.offset(StructureTemplate.transform(b.pos().subtract(centre), Mirror.NONE, rotation, BlockPos.ZERO));
            if (!level.ensureCanWrite(pos)) continue;
            BlockState state = b.state().rotate(rotation);
            boolean wood = state.is(BlockTags.LOGS);
            BlockState old = level.getBlockState(pos);
            // Wood may grow through leaves. Leaves only fill space, so neighbouring crowns meet instead of overwriting.
            if (!free(old) || (!wood && old.is(BlockTags.LEAVES))) continue;
            level.setBlock(pos, state, FLAGS);
            if (wood && b.pos().getY() == 0) root(level, pos, state);
        }
        return true;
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

    private static boolean free(BlockState state) {
        return state.isAir() || state.is(BlockTags.REPLACEABLE_BY_TREES);
    }
}
