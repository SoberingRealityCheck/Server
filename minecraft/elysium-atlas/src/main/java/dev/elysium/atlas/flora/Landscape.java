package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

/**
 * Large zones over the land (variants/db "landscape": open ground, scattered growth, woods), shared by every layer of an
 * ecoregion through one noise key, so that trees, shrubs, grass and flowers change together over tens to hundreds of
 * blocks. Zone k covers its share of the ground and grows the layer at its own density, optionally in small patches
 * (Clump) of its own. Densities are relative to the layer's densest spot (1); the placement count is raised to that
 * peak by elysium_atlas:scaled_count. `creek` is the density along rivers, streams and lake shores.
 */
public record Landscape(float size, List<Zone> zones, float creek, String key) {
    public record Zone(float share, float density, Optional<Clump> patch) {
        public static final Codec<Zone> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("share").forGetter(Zone::share),
                Codec.FLOAT.fieldOf("density").forGetter(Zone::density),
                Clump.CODEC.optionalFieldOf("patch").forGetter(Zone::patch)).apply(i, Zone::new));
    }

    public static final Codec<Landscape> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("size").forGetter(Landscape::size),
            Zone.CODEC.listOf().fieldOf("zones").forGetter(Landscape::zones),
            Codec.FLOAT.optionalFieldOf("creek", 0f).forGetter(Landscape::creek),
            Codec.STRING.fieldOf("key").forGetter(Landscape::key)).apply(i, Landscape::new));

    /**
     * Density at a spot, 0..1. nearWater is 1 at a bank and 0 away from water. The zone noise is Clump's, so zone edges
     * are soft and ragged and each share holds at any size.
     */
    public double presence(long worldSeed, int x, int z, double nearWater) {
        double v = Clump.noise(worldSeed ^ Clump.mix(key.hashCode()), x / (double) size, z / (double) size);
        double d = 0, above = 1, cum = 0;           // above: membership of "this zone or a later one"
        for (int k = 0; k < zones.size(); k++) {
            Zone zone = zones.get(k);
            cum += zone.share();
            double next = k == zones.size() - 1 ? 0 : NicheSelectorFeature.smooth((v - Clump.quantile(cum)) / Clump.EDGE + 0.5);
            double m = above - next;
            above = next;
            if (m <= 0) continue;
            double p = zone.density();
            if (zone.patch().isPresent()) p *= zone.patch().get().presence(worldSeed, x, z);
            d += m * p;
        }
        if (creek > 0 && nearWater > 0) d = Math.max(d, creek * NicheSelectorFeature.smooth(nearWater * 2));
        return Math.min(1, d);
    }
}
