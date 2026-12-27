package dev.elysium.earthtest;

import dev.elysium.atlas.orbit.Station;
import dev.elysium.atlas.orbit.StationGen;
import dev.elysium.earth.gen.TourPlaces;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Walks the tour's camera through the computer and the station without a game, and says where it would meet a wall. Arguments: seed x z. */
final class TourCheck {
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = Long.parseLong(args[0]);
        TourPlaces.Computer c = TourPlaces.computer(Integer.parseInt(args[1]), 0, Integer.parseInt(args[2]), seed);
        SurvivalTest.log("rooms " + c.rooms());
        SurvivalTest.log("projectors " + c.projectors());
        walk(TourShots.computer(c, t -> null), p -> !c.stands(p.getX() - c.x(), p.getY(), p.getZ() - c.z()) && !c.stands(p.getX() - c.x(), p.getY() - 1, p.getZ() - c.z()) && !c.stands(p.getX() - c.x(), p.getY() + 1, p.getZ() - c.z()));
        StationGen s = Station.of(seed);
        walk(TourShots.station(seed), p -> TourShots.stationBlocks(s, p.getX(), p.getY() + 1 - Station.BASE, p.getZ()));
    }

    private static void walk(List<TourShots.Shot> all, java.util.function.Predicate<BlockPos> bad) {
        for (TourShots.Shot s : all) {
            int met = 0;
            Vec3 first = s.feet().apply(0), at = first;
            double way = 0;
            for (double t = 0; t <= s.seconds(); t += 0.1) {
                Vec3 p = s.feet().apply(t);
                way += p.distanceTo(at);
                at = p;
                s.look().apply(t);
                if (bad.test(BlockPos.containing(p))) met++;
            }
            SurvivalTest.log(String.format("%s: %.0f s, %.0f blocks, from %s to %s, %d of %d in a wall", s.name(), s.seconds(), way, first, at, met, (int) (s.seconds() * 10)));
        }
    }
}
