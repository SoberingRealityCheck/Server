package dev.elysium.atlas.nether;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.stream.Stream;

/** elysium_atlas:nether. The delegate's biomes, except along the frozen transit line. */
public final class NetherBiomeSource extends BiomeSource {
    public static final MapCodec<NetherBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("delegate").forGetter(s -> s.delegate),
            Biome.CODEC.fieldOf("ice_line").forGetter(s -> s.iceLine)
    ).apply(i, NetherBiomeSource::new));

    private final BiomeSource delegate;
    private final Holder<Biome> iceLine;

    public NetherBiomeSource(BiomeSource delegate, Holder<Biome> iceLine) {
        this.delegate = delegate;
        this.iceLine = iceLine;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() { return CODEC; }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(delegate.possibleBiomes().stream(), Stream.of(iceLine));
    }

    @Override
    public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {
        // only below Y 64, so the roof keeps its own biomes
        if (qy < 16 && Atlas.active() && IceLine.get().nearest((qx << 2) + 2, (qz << 2) + 2) != null) return iceLine;
        return delegate.getNoiseBiome(qx, qy, qz, sampler);
    }
}
