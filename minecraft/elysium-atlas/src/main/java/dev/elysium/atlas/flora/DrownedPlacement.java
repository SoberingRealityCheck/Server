package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

import java.util.List;

/**
 * elysium_atlas:drowned {ecoregions, max_depth, reach, patch, share}: keeps a position on the floor of water 1..max_depth
 * deep, inside `share` of the noise patches about `patch` blocks across, where one of the ecoregions is at the column or
 * within `reach` blocks of it. Units only reach a few hundred blocks over the sea, so land the raised sea has taken is
 * found through its surviving neighbour.
 */
public final class DrownedPlacement extends PlacementFilter {
    public static final MapCodec<DrownedPlacement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.listOf().fieldOf("ecoregions").forGetter(p -> p.ecoregions),
            Codec.INT.fieldOf("max_depth").forGetter(p -> p.maxDepth),
            Codec.INT.fieldOf("reach").forGetter(p -> p.reach),
            Codec.INT.fieldOf("patch").forGetter(p -> p.patch),
            Codec.FLOAT.fieldOf("share").forGetter(p -> p.share)).apply(i, DrownedPlacement::new));
    public static PlacementModifierType<DrownedPlacement> TYPE;
    private static final int[][] AROUND = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private final List<String> ecoregions;
    private final int maxDepth, reach, patch;
    private final float share;

    public DrownedPlacement(List<String> ecoregions, int maxDepth, int reach, int patch, float share) {
        this.ecoregions = ecoregions; this.maxDepth = maxDepth; this.reach = reach; this.patch = patch; this.share = share;
    }

    @Override
    protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
        if (!Atlas.active() || Atlas.get().regions == null) return false;
        int depth = context.getHeight(Heightmap.Types.WORLD_SURFACE_WG, pos.getX(), pos.getZ())
                - context.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, pos.getX(), pos.getZ());
        if (depth < 1 || depth > maxDepth || noise(pos.getX() / (double) patch, pos.getZ() / (double) patch) >= share) return false;
        var regions = Atlas.get().regions;
        for (int r : new int[] {0, reach / 2, reach}) {
            for (int[] d : AROUND) {
                String unit = regions.name(regions.at(pos.getX() + d[0] * r, pos.getZ() + d[1] * r));
                if (unit == null) continue;
                String id = unit.substring(4);                     // "399" or "399:florida_peninsula"
                if (ecoregions.contains(id) || ecoregions.contains(id.split(":")[0])) return true;
            }
        }
        return false;
    }

    /** Value noise in [0, 1]: stands of drowned trees with open water between. */
    private static double noise(double x, double z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        double u = x - i, v = z - j;
        u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v);
        return (hash(i, j) * (1 - u) + hash(i + 1, j) * u) * (1 - v) + (hash(i, j + 1) * (1 - u) + hash(i + 1, j + 1) * u) * v;
    }

    private static double hash(int i, int j) {
        long h = i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
        return ((h >>> 40) & 0xFFFFFF) / (double) 0x1000000;
    }

    @Override
    public PlacementModifierType<?> type() { return TYPE; }
}
