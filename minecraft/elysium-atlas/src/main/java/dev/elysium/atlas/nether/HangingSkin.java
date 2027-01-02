package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * What the hanging land is made of. Its shape is the real land's, its blocks never are: every part wears those of the Nether biome
 * it hangs in, and the mountains that hang lowest more of that biome's boldest one, so they still stand out from far below.
 */
final class HangingSkin {
    private HangingSkin() {}

    private static final Block ROSE = other("rose_quartz_block"), FLESH = other("flesh"), ORPIMENT = other("orpiment");

    private static Block other(String id) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("biomesoplenty", id)).orElse(Blocks.NETHERRACK);
    }

    /** From 0 at a mountain's foot to 1 at the height that hangs as a peak. */
    static double rise(int x, int z) {
        double down = (HangingRoof.COAST - HangingRoof.at(x, z)) / (double) HangingRoof.ROOM;
        return Math.clamp((down - 0.15) / 0.45, 0, 1);
    }

    /** Runs on the bare roof. Star caverns, spore fields and alpha islands paint theirs over it. */
    static void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        if (HangingCities.get().at(x, z) != null) return;
        int roof = HangingRoof.at(x, z);
        // deep enough to face the step up to the next column
        int next = Math.max(Math.max(HangingRoof.at(x - 1, z), HangingRoof.at(x + 1, z)), Math.max(HangingRoof.at(x, z - 1), HangingRoof.at(x, z + 1)));
        String biome = level.getBiome(p.set(x, roof, z)).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        double broad = 0.6 * NetherLand.noise(x / 23.0, z / 23.0, 322) + 0.4 * NetherLand.noise(x / 90.0, z / 90.0, 320), rise = HangingSkin.rise(x, z), bare = HangingRoof.bare(x, z);
        for (int y = roof; y <= Math.min(HangingRoof.TOP, Math.max(roof + 2, next)); y++) {
            double r = NetherLand.hash(x + 31 * y, z - 17 * y, 323);
            // bold where the noise is high, more so toward the peaks; the grain of single blocks breaks the border
            double v = 0.5 + 1.5 * (broad - 0.5) * (1 - 0.6 * bare) + 0.34 * rise + 0.3 * rise * bare + 0.16 * (r - 0.5);
            boolean peak = rise + 0.12 * (broad - 0.5) + 0.08 * (r - 0.5) > 0.66;
            if (!level.getBlockState(p.set(x, y, z)).isAir()) NetherRoof.set(level, p, (peak ? peak(biome) : of(biome, v, r, rise)).defaultBlockState());
        }
    }

    /** The cap of a mountain: one block throughout, the one that stands out most against the fog of its biome. */
    private static Block peak(String biome) {
        return switch (biome) {
            case "warped_forest", "folded_ground" -> Blocks.WARPED_WART_BLOCK;
            case "crystalline_chasm" -> ROSE;
            case "visceral_heap" -> FLESH;
            case "erupting_inferno" -> ORPIMENT;
            case "great_roots" -> GreatRootsBlocks.HEART;
            default -> Blocks.BONE_BLOCK;
        };
    }

    private static Block of(String biome, double v, double r, double rise) {
        return switch (biome) {
            case "crimson_forest" -> v > 0.56 ? Blocks.NETHER_WART_BLOCK : Blocks.NETHERRACK;
            case "warped_forest" -> v > 0.56 ? Blocks.WARPED_WART_BLOCK : Blocks.NETHERRACK;
            case "soul_sand_valley" -> v > 0.8 ? Blocks.BONE_BLOCK : v > 0.5 ? Blocks.SOUL_SAND : Blocks.SOUL_SOIL;
            case "basalt_deltas" -> v > 0.72 ? Blocks.SMOOTH_BASALT : v > 0.45 ? Blocks.BASALT : Blocks.BLACKSTONE;
            case "crystalline_chasm" -> v > 0.74 ? ROSE : v > 0.5 ? Blocks.NETHER_QUARTZ_ORE : Blocks.NETHERRACK;
            case "visceral_heap" -> v > 0.4 ? FLESH : Blocks.NETHERRACK;
            case "erupting_inferno" -> v > 0.5 ? r < 0.06 ? Blocks.MAGMA_BLOCK : ORPIMENT : Blocks.NETHERRACK;
            case "withered_abyss" -> v > 0.75 ? Blocks.GILDED_BLACKSTONE : Blocks.BLACKSTONE;
            case "undergrowth" -> v > 0.6 ? Blocks.NETHER_WART_BLOCK : v > 0.35 ? Blocks.NETHERRACK : Blocks.BLACKSTONE;
            case "slag_terraces" -> v > 0.72 ? r < 0.15 ? Blocks.MAGMA_BLOCK : Blocks.BASALT : Blocks.BLACKSTONE;
            case "great_roots" -> rise > 0.5 && v + 0.5 * (rise - 0.5) > 0.9 ? GreatRootsBlocks.HEART : v > 0.6 ? GreatRootsBlocks.ROOT : v > 0.42 ? Blocks.NETHERRACK : Blocks.SOUL_SOIL;
            case "folded_ground" -> v > 0.62 ? Blocks.WARPED_WART_BLOCK : v > 0.4 ? Blocks.NETHERRACK : Blocks.BLACKSTONE;
            case "ice_line" -> v > 0.5 ? Blocks.SOUL_SOIL : Blocks.BLACKSTONE;
            default -> v > 0.72 ? Blocks.BLACKSTONE : Blocks.NETHERRACK;
        };
    }
}
