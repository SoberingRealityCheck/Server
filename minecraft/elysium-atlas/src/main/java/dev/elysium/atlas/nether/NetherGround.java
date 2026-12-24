package dev.elysium.atlas.nether;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.atlas.Atlas;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * elysium_atlas:nether_ground, wrapped around the Nether's final density. Bottom to top: ground or lava bed
 * from the map, open air to Y 56, a blend, then vanilla's own caverns and roof from Y 80. Off the map is solid
 * rock. On worlds without the atlas it returns the wrapped function unchanged.
 */
public record NetherGround(DensityFunction fallback) implements DensityFunction {
    private static final int OPEN_TOP = 56, VANILLA_FROM = 80;

    public static final MapCodec<NetherGround> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.CODEC.fieldOf("fallback").forGetter(NetherGround::fallback)
    ).apply(i, NetherGround::new));
    public static final KeyDispatchDataCodec<NetherGround> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    @Override
    public double compute(FunctionContext ctx) {
        if (!Atlas.active()) return fallback.compute(ctx);
        int x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
        if (y >= VANILLA_FROM) return fallback.compute(ctx);
        NetherMap map = NetherMap.get();
        double g = map.ground(x, z);
        if (g < 0) return 1.0;
        if (y < map.floor(x, z, g)) return 1.0;
        if (y < OPEN_TOP) return -1.0;
        double t = (y - OPEN_TOP) / (double) (VANILLA_FROM - OPEN_TOP);
        return -0.5 * (1 - t) + fallback.compute(ctx) * t;
    }

    @Override
    public void fillArray(double[] out, ContextProvider ctx) {
        if (!Atlas.active()) fallback.fillArray(out, ctx);
        else ctx.fillAllDirectly(out, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {
        return new NetherGround(visitor.apply(fallback));
    }

    @Override public double minValue() { return Math.min(-1.0, fallback.minValue()); }
    @Override public double maxValue() { return Math.max(1.0, fallback.maxValue()); }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
