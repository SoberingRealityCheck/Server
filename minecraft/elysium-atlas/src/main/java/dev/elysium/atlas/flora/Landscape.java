package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

/**
 * Large zones over the land (variants/db "landscape": open ground, scattered growth, woods), shared by every layer of an
 * ecoregion through one noise key, so that trees, shrubs, grass and flowers change together. Nothing is a fixed number:
 *   zone widths    range from size to size_max, fine grained in some places and broad in others
 *   zone shares    drift over a few kilometres, so one stretch is more open and the next more wooded
 *   terrain        hollows lean toward growth, rises toward open ground
 *   water          `creek` is the density along rivers, streams and lake shores
 *   density        each zone's own amount ranges between density and density_max from stand to stand
 *   species        the mix shifts from stand to stand, so different woods have different dominant trees
 * Densities are relative to the layer's densest spot (1); elysium_atlas:scaled_count raises the attempts to that peak.
 */
public record Landscape(float size, float sizeMax, List<Zone> zones, float creek, String key) {
    public record Zone(float share, float density, float densityMax, Optional<Clump> patch) {
        public static final Codec<Zone> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("share").forGetter(Zone::share),
                Codec.FLOAT.fieldOf("density").forGetter(Zone::density),
                Codec.FLOAT.optionalFieldOf("density_max", 0f).forGetter(Zone::densityMax),
                Clump.CODEC.optionalFieldOf("patch").forGetter(Zone::patch)).apply(i, Zone::new));
    }

    public static final Codec<Landscape> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("size").forGetter(Landscape::size),
            Codec.FLOAT.optionalFieldOf("size_max", 0f).forGetter(Landscape::sizeMax),
            Zone.CODEC.listOf().fieldOf("zones").forGetter(Landscape::zones),
            Codec.FLOAT.optionalFieldOf("creek", 0f).forGetter(Landscape::creek),
            Codec.STRING.fieldOf("key").forGetter(Landscape::key)).apply(i, Landscape::new));

    private static final double DRIFT = 0.22, TERRAIN = 0.1, STAND = 160;

    private long seed(long worldSeed) { return worldSeed ^ Clump.mix(key.hashCode()); }

    /**
     * Density at a spot, 0..1. nearWater is 1 at a bank and 0 away from water; shelter is -1 on a rise, +1 in a hollow.
     */
    public double presence(long worldSeed, int x, int z, double nearWater, double shelter) {
        long s = seed(worldSeed);
        double v = Clump.field(s, x, z, size, Math.max(size, sizeMax));
        double wide = Math.max(size, sizeMax) * 7;
        v += DRIFT * (Clump.value(s ^ 0x3C6EF372L, x / wide, z / wide) - 0.5) + TERRAIN * shelter;
        double d = 0, above = 1, cum = 0;           // above: membership of "this zone or a later one"
        for (int k = 0; k < zones.size(); k++) {
            Zone zone = zones.get(k);
            cum += zone.share();
            double next = k == zones.size() - 1 ? 0 : NicheSelectorFeature.smooth((v - Clump.quantile(cum)) / Clump.EDGE + 0.5);
            double m = above - next;
            above = next;
            if (m <= 0) continue;
            double p = zone.density();
            if (zone.densityMax() > p) {
                double t = Clump.value(s ^ (0x9E3779B9L * (k + 1)), x / (size * 0.9), z / (size * 0.9));
                p += (zone.densityMax() - p) * Math.max(0, Math.min(1, (t - 0.5) * 1.8 + 0.5));
            }
            if (zone.patch().isPresent()) p *= zone.patch().get().presence(worldSeed, x, z);
            d += m * p;
        }
        if (creek > 0 && nearWater > 0) d = Math.max(d, creek * NicheSelectorFeature.smooth(nearWater * 2));
        return Math.min(1, d);
    }

    /** How much more or less common the layer's species number i is around this spot (about 0.4 to 2.5). */
    public double speciesShift(long worldSeed, int x, int z, int i) {
        double n = Clump.value(seed(worldSeed) ^ (0xBB67AE85L * (i + 1)), x / STAND, z / STAND);
        return Math.exp(2.0 * (n - 0.5));
    }
}
