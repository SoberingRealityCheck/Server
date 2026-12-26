package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.site.Sites;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * elysium_atlas:transit_halt. Beneath each warp station a halt stands in the Nether: an island with a dark portal frame.
 * Lit, it opens a short walk from the station. On a true-scale Earth this is how a station can be reached at all: the
 * way through the Nether is 200 times shorter. In a world with gates every gate has its halt, and the tear in it, instead.
 */
public final class TransitHalts extends Feature<NoneFeatureConfiguration> {
    public TransitHalts(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** Blocks from a station's middle: outside its walls and arms, well within sight. */
    private static final double CLEAR = 130;

    /** The halt of a station: the Nether block nearest to it whose portal opens clear of the building. */
    private static Sites.Spot halt(Sites.Spot station) {
        int nx = (int) Math.floor(station.x() / NetherMap.SCALE), nz = (int) Math.floor(station.z() / NetherMap.SCALE);
        Sites.Spot best = null;
        double least = Double.MAX_VALUE;
        for (int z = nz - 1; z <= nz + 2; z++) for (int x = nx - 1; x <= nx + 2; x++) {
            double d = Math.hypot(x * NetherMap.SCALE - station.x(), z * NetherMap.SCALE - station.z());
            if (d >= CLEAR && d < least) { least = d; best = new Sites.Spot(x, z); }
        }
        return best;
    }

    public static List<Sites.Spot> all() { return Sites.spots().stream().map(TransitHalts::halt).toList(); }

    public static Sites.Spot nearest(double x, double z) {
        Gates.World gates = Gates.world();
        return (gates == null ? all() : gates.besideStations().stream().map(g -> new Sites.Spot(g.haltX(), g.haltZ())).toList()).stream().min(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x() - x, s.z() - z))).orElse(null);
    }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        int cx = ctx.origin().getX() >> 4, cz = ctx.origin().getZ() >> 4;
        Gates.World gates = Gates.world();
        if (gates != null) {
            boolean any = false;
            for (Gates.Gate g : gates.halts(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
                Station.buildHalt(ctx.level(), new BlockPos(g.haltX(), 0, g.haltZ()), Gates.isAwake(g));
                any = true;
            }
            return any;
        }
        for (Sites.Spot s : all()) {
            if (s.x() >> 4 != cx || s.z() >> 4 != cz) continue;
            Station.build(ctx.level(), new BlockPos(s.x(), 0, s.z()), Direction.Axis.X, false);
            return true;
        }
        return false;
    }
}
