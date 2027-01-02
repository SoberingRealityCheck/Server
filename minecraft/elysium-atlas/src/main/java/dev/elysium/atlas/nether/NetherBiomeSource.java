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
    private static final List<net.minecraft.resources.ResourceKey<Biome>> VANILLA = List.of(net.minecraft.world.level.biome.Biomes.NETHER_WASTES,
            net.minecraft.world.level.biome.Biomes.CRIMSON_FOREST, net.minecraft.world.level.biome.Biomes.WARPED_FOREST, net.minecraft.world.level.biome.Biomes.BASALT_DELTAS);
    /** Size of a patch of these in Nether blocks. */
    private static final double PATCH = 645;

    private final BiomeSource delegate;
    private final Holder<Biome> iceLine, hangingCity, starCavern, sporeField, greatRoots, foldedGround, alphaIslands, slag;

    private final List<Holder<Biome>> extra;
    /** Vanilla's soul sand valley, which lies under deserts here. */
    private final Holder<Biome> soulSand;

    public NetherBiomeSource(BiomeSource delegate, Holder<Biome> iceLine, Holder<Biome> hangingCity, Holder<Biome> starCavern, Holder<Biome> sporeField, Holder<Biome> greatRoots, Holder<Biome> foldedGround, Holder<Biome> alphaIslands, Holder<Biome> slag, HolderGetter<Biome> biomes) {
        this.extra = Stream.concat(VANILLA.stream(), BOP.stream().map(n -> ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("biomesoplenty", n))))
                .map(biomes::get)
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
            if (city) return hangingCity;
            NetherLand.Kind kind = NetherLand.get().at(x, z);
            switch (kind) {
                case STAR: return starCavern;
                case SPORE: return sporeField;
                case SLAG: return slag;
                case ROOTS: return greatRoots;
                case FOLD: return foldedGround;
                case SAND: if (soulSand != null) return soulSand; break;
                default:
            }
        }
        if (NetherMap.active() && AlphaIslands.get().at((qx << 2) + 2, (qz << 2) + 2) != null) return alphaIslands;
        if (NetherMap.active() && !extra.isEmpty()) return patch((qx << 2) + 2, (qz << 2) + 2);
        return delegate.getNoiseBiome(qx, qy, qz, sampler);
    }

    /** What fills the plain parts of the tangle: patches of the other biomes, as bent and ragged as ours. */
    private Holder<Biome> patch(int x, int z) {
        double wx = x + 585 * (NetherLand.noise(x / 480.0, z / 480.0, 30) - 0.5) + 160 * (NetherLand.noise(x / 130.0, z / 130.0, 31) - 0.5) + 36 * (NetherLand.noise(x / 40.0, z / 40.0, 36) - 0.5) + 12 * (NetherLand.noise(x / 11.0, z / 11.0, 32) - 0.5);
        double wz = z + 585 * (NetherLand.noise(x / 480.0, z / 480.0, 33) - 0.5) + 160 * (NetherLand.noise(x / 130.0, z / 130.0, 34) - 0.5) + 36 * (NetherLand.noise(x / 40.0, z / 40.0, 37) - 0.5) + 12 * (NetherLand.noise(x / 11.0, z / 11.0, 35) - 0.5);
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
        return extra.get((int) ((pick >>> 48) % extra.size()));
    }

    /**
     * Our features also run in the biomes that aren't ours, since a chunk only runs those of the biomes in and about it and
     * roots grow on under their neighbours. Each feature knows its own columns.
     */
    public static void spread() {
        java.util.Set<ResourceKey<Biome>> others = new java.util.HashSet<>(VANILLA);
        others.add(net.minecraft.world.level.biome.Biomes.SOUL_SAND_VALLEY);
        for (String n : BOP) others.add(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("biomesoplenty", n)));
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(c -> others.contains(c.getBiomeKey()),
                net.minecraft.world.level.levelgen.GenerationStep.Decoration.RAW_GENERATION,
                ResourceKey.create(Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("elysium_atlas", "loose_rock")));
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(c -> others.contains(c.getBiomeKey()),
                net.minecraft.world.level.levelgen.GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
                ResourceKey.create(Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("elysium_atlas", "loose_bits")));
        for (String n : List.of("folded_ground", "star_cavern", "spore_field", "slag_terraces", "great_roots"))
            net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(c -> others.contains(c.getBiomeKey()),
                    net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION,
                    ResourceKey.create(Registries.PLACED_FEATURE, Identifier.fromNamespaceAndPath("elysium_atlas", n)));
    }

    private static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
