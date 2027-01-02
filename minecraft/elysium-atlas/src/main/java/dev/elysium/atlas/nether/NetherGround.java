package dev.elysium.atlas.nether;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * elysium_atlas:nether_ground, wrapped around the Nether's final density. Bottom to top: ground or lava bed from the map, open
 * air, and the land above hanging upside down ({@link HangingRoof}). Off the map is solid rock. On worlds without a map it
 * returns the wrapped function unchanged.
 */
public record NetherGround(DensityFunction fallback) implements DensityFunction {
    public static final MapCodec<NetherGround> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.CODEC.fieldOf("fallback").forGetter(NetherGround::fallback)
    ).apply(i, NetherGround::new));
    public static final KeyDispatchDataCodec<NetherGround> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    @Override
    public double compute(FunctionContext ctx) {
        if (!NetherMap.active()) return fallback.compute(ctx);
        int x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
        NetherMap map = NetherMap.get();
        double g = map.ground(x, z);
        return g < 0 || y < map.floor(x, z, g) || y >= HangingRoof.at(x, z) ? 1.0 : -1.0;
    }

    @Override
    public void fillArray(double[] out, ContextProvider ctx) {
        if (!NetherMap.active()) fallback.fillArray(out, ctx);
        else ctx.fillAllDirectly(out, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {
        // vanilla's caverns are not used where there is a map, so the game need not work them out
        return NetherMap.active() ? this : new NetherGround(visitor.apply(fallback));
    }

    @Override public double minValue() { return Math.min(-1.0, fallback.minValue()); }
    @Override public double maxValue() { return Math.max(1.0, fallback.maxValue()); }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
