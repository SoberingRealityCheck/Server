package dev.elysium.atlas.nether;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * elysium_atlas:nether. The delegate's biomes, except along the frozen line, under the hanging cities, and wherever the land
 * or sea above calls for one of our own ({@link NetherLand}). Also alpha islands.
 */
public final class NetherBiomeSource extends BiomeSource {
    public static final MapCodec<NetherBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("delegate").forGetter(s -> s.delegate),
            Biome.CODEC.fieldOf("ice_line").forGetter(s -> s.iceLine),
            Biome.CODEC.fieldOf("hanging_city").forGetter(s -> s.hangingCity),
            Biome.CODEC.fieldOf("star_cavern").forGetter(s -> s.starCavern),
            Biome.CODEC.fieldOf("spore_field").forGetter(s -> s.sporeField),
            Biome.CODEC.fieldOf("great_roots").forGetter(s -> s.greatRoots),
            Biome.CODEC.fieldOf("folded_ground").forGetter(s -> s.foldedGround),
            Biome.CODEC.fieldOf("alpha_islands").forGetter(s -> s.alphaIslands),
            Biome.CODEC.fieldOf("slag_terraces").forGetter(s -> s.slag),
            RegistryOps.retrieveGetter(Registries.BIOME)
    ).apply(i, NetherBiomeSource::new));

    /**
     * Biomes O' Plenty's Nether biomes. Its TerraBlender regions never reach a world that also runs Biolith, so
     * they are placed here. Absent when the mod is.
     */
    private static final List<String> BOP = List.of("crystalline_chasm", "erupting_inferno", "undergrowth", "visceral_heap", "withered_abyss");
    /** Patch size in Nether blocks, and the share of patches that are Biomes O' Plenty's. */
    private static final int PATCH = 220;
    private static final double BOP_SHARE = 0.4;

    private final BiomeSource delegate;
    private final Holder<Biome> iceLine, hangingCity, starCavern, sporeField, greatRoots, foldedGround, alphaIslands, slag;

    private final List<Holder<Biome>> extra;
    /** Vanilla's soul sand valley, which lies under deserts here. */
    private final Holder<Biome> soulSand;

    public NetherBiomeSource(BiomeSource delegate, Holder<Biome> iceLine, Holder<Biome> hangingCity, Holder<Biome> starCavern, Holder<Biome> sporeField, Holder<Biome> greatRoots, Holder<Biome> foldedGround, Holder<Biome> alphaIslands, Holder<Biome> slag, HolderGetter<Biome> biomes) {
        this.extra = BOP.stream()
                .map(n -> biomes.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("biomesoplenty", n))))
                .flatMap(Optional::stream).<Holder<Biome>>map(h -> h).toList();
        this.soulSand = biomes.get(net.minecraft.world.level.biome.Biomes.SOUL_SAND_VALLEY).<Holder<Biome>>map(h -> h).orElse(null);
        this.delegate = delegate;
        this.iceLine = iceLine;
        this.hangingCity = hangingCity;
        this.starCavern = starCavern;
        this.sporeField = sporeField;
        this.greatRoots = greatRoots;
        this.foldedGround = foldedGround;
        this.alphaIslands = alphaIslands;
        this.slag = slag;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() { return CODEC; }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(delegate.possibleBiomes().stream(), Stream.concat(Stream.of(iceLine, hangingCity, starCavern, sporeField, greatRoots, foldedGround, alphaIslands, slag), Stream.concat(Stream.ofNullable(soulSand), extra.stream()))).distinct();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {
        // only below Y 64, so the roof keeps its own biomes
        if (qy < 16 && NetherMap.active() && IceLine.get().nearest((qx << 2) + 2, (qz << 2) + 2) != null) return iceLine;
        if (NetherMap.active()) {
            int x = (qx << 2) + 2, z = (qz << 2) + 2;
            boolean city = HangingCities.get().at(x, z) != null;
            // a work's air reaches the roof, except where a city hangs there
            if ((qy < 16 || !city) && SlagFields.get().at(x, z) != null) return slag;
            if (city) return hangingCity;
            NetherLand.Kind kind = NetherLand.get().at(x, z);
            switch (kind) {
                case STAR: return starCavern;
                case SPORE: return sporeField;
                case SLAG: return slag;
                case SAND: if (soulSand != null) return soulSand; break;
                default:
            }
            // a root or a patch may reach a little past the edge of its country, and takes its air along
            if (GreatRoots.get().at(x, z) != null) return greatRoots;
            if (kind == NetherLand.Kind.FOLD || FoldedGrounds.get().at(x, z) != null) return foldedGround;
            if (kind == NetherLand.Kind.ROOTS) return greatRoots;
        }
        if (NetherMap.active() && AlphaIslands.get().at((qx << 2) + 2, (qz << 2) + 2) != null) return alphaIslands;
        if (NetherMap.active() && !extra.isEmpty()) {
            Holder<Biome> patch = patch((qx << 2) + 2, (qz << 2) + 2);
            if (patch != null) return patch;
        }
        return delegate.getNoiseBiome(qx, qy, qz, sampler);
    }

    /** Jittered-grid patches with wavy edges; null where the delegate decides. */
    private Holder<Biome> patch(int x, int z) {
        double wx = x + 28 * Math.sin(z / 47.0) + 11 * Math.sin((x + z) / 17.0);
        double wz = z + 28 * Math.sin(x / 53.0) + 11 * Math.sin((x - z) / 19.0);
        int gx = (int) Math.floor(wx / PATCH), gz = (int) Math.floor(wz / PATCH);
        double best = Double.MAX_VALUE;
        long pick = 0;
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                long h = mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL);
                double px = (i + (h & 0xffff) / 65536.0) * PATCH, pz = (j + (h >>> 16 & 0xffff) / 65536.0) * PATCH;
                double d = (wx - px) * (wx - px) + (wz - pz) * (wz - pz);
                if (d < best) { best = d; pick = h; }
            }
        if ((pick >>> 32 & 0xffff) / 65536.0 >= BOP_SHARE) return null;
        return extra.get((int) ((pick >>> 48) % extra.size()));
    }

    private static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
