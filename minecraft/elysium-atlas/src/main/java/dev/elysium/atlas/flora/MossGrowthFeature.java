package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.TintedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * elysium_atlas:moss_growth. Flowers and greenery on the mossy blocks of ruins: our baked cities and any structure
 * mod's. Runs once per chunk in the last generation step, after structures. Plants come from the region's own
 * ground and flower lists (elysium:flora/&lt;ecoregion&gt;/..., from variants/db), so a desert ruin grows desert
 * plants. Growth is patchy and seeded: patch size, how much of an area is patched, and the flower share all vary
 * from place to place. Sections without a mossy block are skipped from their palette, so most chunks cost nothing.
 */
public final class MossGrowthFeature extends Feature<NoneFeatureConfiguration> {
    public MossGrowthFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** One species: what it places, its share of the layer, and its own drifts (may be null). */
    private record Species(SimpleBlockConfiguration block, double weight, Clump clump) {}

    /** A region's two layers. arid: much of its ground cover is dry grass or dead brush. */
    private record Palette(List<Species> ground, List<Species> flowers, boolean arid) {}

    private static boolean mossy(BlockState s) {
        return s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.MOSSY_STONE_BRICKS) || s.is(Blocks.INFESTED_MOSSY_STONE_BRICKS)
                || s.is(Blocks.MOSS_BLOCK) || s.is(TintedBlocks.MOSS_BLOCK);
    }

    private static boolean dry(BlockState s) {
        return s.is(Blocks.SHORT_DRY_GRASS) || s.is(Blocks.TALL_DRY_GRASS) || s.is(Blocks.DEAD_BUSH);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        int bx = ctx.origin().getX() & ~15, bz = ctx.origin().getZ() & ~15;
        ChunkAccess chunk = level.getChunk(bx >> 4, bz >> 4);
        Palette palette = null;
        boolean any = false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            if (sections[i].hasOnlyAir() || !sections[i].maybeHas(MossGrowthFeature::mossy)) continue;
            int y0 = level.getMinY() + i * 16;
            for (int y = y0; y < y0 + 16; y++)
                for (int z = bz; z < bz + 16; z++)
                    for (int x = bx; x < bx + 16; x++) {
                        if (!mossy(sections[i].getBlockState(x & 15, y & 15, z & 15))) continue;
                        if (palette == null) palette = palette(level, bx + 8, bz + 8);
                        any |= top(level, p, ctx.random(), palette, x, y + 1, z);
                        if (!palette.arid) any |= vine(level, p, x, y, z);
                    }
        }
        return any;
    }

    /** A plant on top of a mossy block, at (x, y, z). */
    private static boolean top(WorldGenLevel level, BlockPos.MutableBlockPos p, RandomSource random, Palette pal, int x, int y, int z) {
        long seed = level.getSeed();
        BlockState there = level.getBlockState(p.set(x, y, z));
        // the city builder and the ruins themselves already have green tufts: dry country turns most of them to dry
        // grass, and elsewhere some inside a patch turn to flowers
        boolean tuft = there.is(Blocks.SHORT_GRASS) || there.is(Blocks.FERN) || there.is(Blocks.TALL_GRASS) || there.is(Blocks.BUSH);
        if (!there.isAir() && !tuft) return false;
        // open to the sky, under a thin roof or overhang (shade plants only), or indoors (nothing)
        int above = 0, roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int h = y + 1; h < roof && above <= 2; h++)
            if (level.getBlockState(p.set(x, h, z)).blocksMotion()) above++;
        if (above > 2) return false;
        // patches 3-8 blocks wide; how much ground they cover drifts between districts
        double zone = Clump.field(seed ^ 0x6D6F7373L, x, z, 40, 90);
        float share = (float) Math.max(0.12, Math.min(0.7, 0.4 + (zone - 0.5) * 1.2));
        double inside = new Clump(3, 8, share, 0, "moss_growth").membership(seed, x, z);
        double chance = tuft ? (pal.arid ? 0.8 : above > 0 || pal.flowers.isEmpty() ? 0 : 0.4 * inside)
                : (0.05 + 0.7 * inside) * (pal.arid ? 0.4 : 1);
        if (hash(seed, x, y, z, 1) > chance) return false;
        BlockState b;
        if (tuft) {
            b = pal.arid ? (hash(seed, x, y, z, 2) < 0.75 ? Blocks.SHORT_DRY_GRASS : Blocks.TALL_DRY_GRASS).defaultBlockState()
                    : pick(level, pal.flowers, seed, random, p.set(x, y, z), hash(seed, x, y, z, 3));
        } else if (above > 0) {
            double r = hash(seed, x, y, z, 2);
            if (pal.arid) return false;
            b = (r < 0.45 ? Blocks.FERN : r < 0.75 ? Blocks.MOSS_CARPET : Blocks.SHORT_GRASS).defaultBlockState();
        } else {
            double flowers = 0.15 + 0.5 * Clump.field(seed ^ 0x666C7772L, x, z, 14, 35);
            double r = hash(seed, x, y, z, 2);
            if (!pal.arid && r < 0.1) b = Blocks.MOSS_CARPET.defaultBlockState();
            else {
                List<Species> layer = !pal.flowers.isEmpty() && (r < 0.1 + flowers || pal.ground.isEmpty()) ? pal.flowers : pal.ground;
                b = pick(level, layer, seed, random, p.set(x, y, z), hash(seed, x, y, z, 3));
            }
        }
        if (b == null) return false;
        p.set(x, y, z);
        if (!b.canSurvive(level, p)) return false;
        boolean twoTall = there.is(Blocks.TALL_GRASS);
        if (twoTall) level.setBlock(p.set(x, y + 1, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        p.set(x, y, z);
        if (b.getBlock() instanceof DoublePlantBlock) {
            if (!twoTall && !level.getBlockState(p.set(x, y + 1, z)).isAir()) return false;
            DoublePlantBlock.placeAt(level, b, p.set(x, y, z), Block.UPDATE_CLIENTS);
        } else level.setBlock(p, b, Block.UPDATE_CLIENTS);
        return true;
    }

    /** A short vine down an open wall face of the mossy block at (x, y, z). */
    private static boolean vine(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int y, int z) {
        long seed = level.getSeed();
        if (hash(seed, x, y, z, 4) > 0.09 * Clump.field(seed ^ 0x76696E65L, x + y * 3, z - y * 2, 4, 12)) return false;
        Direction side = Direction.from2DDataValue((int) (hash(seed, x, y, z, 5) * 4));
        int vx = x + side.getStepX(), vz = z + side.getStepZ();
        if (y + 1 < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, vx, vz)) return false;   // outer walls only
        BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(side.getOpposite()), true);
        int length = 1 + (int) (hash(seed, x, y, z, 6) * 4), placed = 0;
        for (int d = 0; d < length && level.getBlockState(p.set(vx, y - d, vz)).isAir(); d++, placed++)
            level.setBlock(p, vine, Block.UPDATE_CLIENTS);
        return placed > 0;
    }

    private static BlockState pick(WorldGenLevel level, List<Species> layer, long seed, RandomSource random, BlockPos at, double roll) {
        if (layer.isEmpty()) return null;
        double[] w = new double[layer.size()];
        double total = 0;
        for (int i = 0; i < w.length; i++) {
            Species s = layer.get(i);
            w[i] = s.weight * (s.clump == null ? 1 : 0.05 + s.clump.membership(seed, at.getX(), at.getZ()) / s.clump.mean());
            total += w[i];
        }
        double r = roll * total;
        int i = 0;
        while (i < w.length - 1 && (r -= w[i]) > 0) i++;
        return layer.get(i).block.toPlace().getState(level, random, at);
    }

    private static Palette palette(WorldGenLevel level, int x, int z) {
        String unit = Atlas.active() && Atlas.get().regions != null ? Atlas.get().regions.name(Atlas.get().regions.at(x, z)) : null;
        String eco = unit != null && unit.startsWith("eco:") ? unit.substring(4).split(":")[0] : null;
        List<Species> ground = layer(level, eco, "ground"), flowers = layer(level, eco, "flowers");
        if (ground.isEmpty() && flowers.isEmpty()) {       // no atlas, or a region without its own plants: temperate
            ground = List.of(simple(Blocks.SHORT_GRASS, 3), simple(Blocks.FERN, 1), simple(Blocks.BUSH, 0.3));
            flowers = List.of(simple(Blocks.DANDELION, 2), simple(Blocks.OXEYE_DAISY, 1), simple(Blocks.AZURE_BLUET, 1), simple(Blocks.POPPY, 0.5));
        }
        // dry country if much of the ground layer is dry grass or dead brush (providers are weighted mixes: sample them)
        double all = 0, parched = 0;
        RandomSource sample = RandomSource.create(1);
        for (Species s : ground)
            for (int i = 0; i < 8; i++) {
                all += s.weight;
                if (dry(s.block.toPlace().getState(level, sample, new BlockPos(x, 0, z)))) parched += s.weight;
            }
        return new Palette(ground, flowers, all > 0 && parched / all > 0.3);
    }

    private static Species simple(Block b, double weight) {
        return new Species(new SimpleBlockConfiguration(net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider.simple(b)), weight, null);
    }

    private static List<Species> layer(WorldGenLevel level, String eco, String name) {
        List<Species> out = new ArrayList<>();
        if (eco == null) return out;
        var key = ResourceKey.create(Registries.CONFIGURED_FEATURE, Identifier.fromNamespaceAndPath("elysium", "flora/" + eco + "/" + name));
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).getValue(key);
        if (feature == null || !(feature.config() instanceof NicheSelectorFeature.Config config)) return out;
        for (NicheSelectorFeature.Entry e : config.entries())
            if (e.feature().value().feature().value().config() instanceof SimpleBlockConfiguration block)
                out.add(new Species(block, e.weight(), e.clump().orElse(null)));
        return out;
    }

    private static double hash(long seed, int x, int y, int z, int salt) {
        long h = seed ^ x * 3129871L ^ z * 116129781L ^ y * 0x9E3779B97F4A7C15L ^ salt * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 33)) * 0xff51afd7ed558ccdL; h = (h ^ (h >>> 33)) * 0xc4ceb9fe1a85ec53L; h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }
}
