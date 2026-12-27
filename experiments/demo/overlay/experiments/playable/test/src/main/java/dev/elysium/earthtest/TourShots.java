package dev.elysium.earthtest;

import dev.elysium.atlas.orbit.Station;
import dev.elysium.atlas.orbit.StationGen;
import dev.elysium.earth.gen.Mind;
import dev.elysium.earth.gen.TourPlaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The camera's moves for the {@link Tour}. */
final class TourShots {
    /** One move: how long, where the feet are and what is looked at after so many seconds. A cut starts without turning over. */
    record Shot(String name, double seconds, DoubleFunction<Vec3> feet, DoubleFunction<Vec3> look, boolean cut) {
        /** Whether a torch is carried. */
        boolean torch() { return name.equals("computer-beast") || name.equals("computer-halls"); }
    }

    static final double EYES = 1.62, PACE = 3.4;

    private TourShots() {}

    static double ease(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    static Shot hold(String name, double seconds, Vec3 feet, DoubleFunction<Vec3> look) { return new Shot(name, seconds, t -> feet, look, false); }

    static Shot walk(String name, TourPath path, DoubleFunction<Vec3> look) {
        double seconds = path.length() / PACE + 1;
        // Gathers pace and loses it again over a second.
        DoubleUnaryOperator far = t -> t < 1 ? PACE * t * t / 2 : t > seconds - 1 ? path.length() - PACE * (seconds - t) * (seconds - t) / 2 : PACE * (t - 0.5);
        return new Shot(name, seconds, t -> path.at(far.applyAsDouble(Math.min(t, seconds))),
                look != null ? look : t -> {
                    double d = far.applyAsDouble(Math.min(t, seconds)) + 6;
                    Vec3 ahead = path.at(d), last = path.at(path.length() - 1.5), end = path.at(path.length());
                    // Past the end, straight on.
                    if (d > path.length()) ahead = end.add(end.subtract(last).normalize().scale(d - path.length()));
                    return ahead.add(0, EYES - 0.2, 0);
                }, false);
    }

    // The fire --------------------------------------------------------------------------------------------------

    /** Up to a fire from the side away from the gate, round it, and a look the way its dust goes. */
    static List<Shot> fire(Vec3 fire, Vec3 gate, DoubleFunction<DoubleFunction<Double>> ground) {
        double away = Math.atan2(fire.z - gate.z, fire.x - gate.x);
        DoubleFunction<DoubleFunction<Vec3>> stand = turn -> r -> {
            double x = fire.x + Math.cos(turn) * r, z = fire.z + Math.sin(turn) * r;
            return new Vec3(x, ground.apply(x).apply(z), z);
        };
        Vec3 flame = fire.add(0, 0.7, 0);
        List<Shot> all = new ArrayList<>();
        all.add(new Shot("fire-approach", 12, t -> stand.apply(away).apply(13 - 10.2 * ease(t / 11)), t -> flame.add(0, 0.8 * (1 - ease(t / 11)), 0), true));
        all.add(hold("fire-close", 7, stand.apply(away).apply(2.8), t -> flame));
        all.add(new Shot("fire-round", 34, t -> stand.apply(away + 2 * Math.PI * ease(t / 34)).apply(2.8), t -> flame.add(0, 0.15, 0), false));
        all.add(hold("fire-gate", 10, stand.apply(away).apply(2.8), t -> flame.lerp(gate.add(0, 2, 0), ease((t - 1) / 4))));
        return all;
    }

    // The computer ----------------------------------------------------------------------------------------------

    /** Where on the way to the core a longlegs is put while one stands on the rim, and where something falls that it hears. */
    static Vec3[] lair(TourPlaces.Computer c) {
        Vec3[] both = new Vec3[2];
        for (int i = 0; i < 2; i++) both[i] = new Vec3(c.x(), c.floor(), c.z()).add(Vec3.atBottomCenterOf(TourPath.near(c::stands, c.radius() - (i == 0 ? 26 : 18), 1, 0, 4)));
        return both;
    }

    /** Along the chamber's rim under the core, then through the halls into a projector's light. {@code beast} is where a longlegs is, or null. */
    static List<Shot> computer(TourPlaces.Computer c, DoubleFunction<Vec3> beast) {
        TourPath.Footing on = c::stands;
        Vec3 origin = new Vec3(c.x(), c.floor(), c.z());
        // The room with a running projector that is the least far to walk, a control room for choice.
        Mind.Projector best = null;
        BlockPos entry = null;
        Vec3 way = null;
        TourPath halls = null;
        double least = Double.MAX_VALUE;
        BlockPos rim = TourPath.near(on, c.radius() - 9, 1, 0, 12);
        for (Mind.Projector p : c.projectors()) if (p.way() == null) for (String room : c.rooms()) {
            String[] r = room.split(" ");
            int rx = Integer.parseInt(r[1]), rz = Integer.parseInt(r[2]);
            if (Math.max(Math.abs(rx - p.x()), Math.abs(rz - p.z())) > 6) continue;
            Vec3 ahead = switch (r[3]) { case "north" -> new Vec3(0, 0, -1); case "south" -> new Vec3(0, 0, 1); case "west" -> new Vec3(-1, 0, 0); default -> new Vec3(1, 0, 0); };
            // It hangs five blocks short of the middle; the light is wide enough to stand in from eleven blocks on.
            BlockPos to = TourPath.near(on, (int) Math.round(p.x() + ahead.x * 11), 1, (int) Math.round(p.z() + ahead.z * 11), 3);
            if (to == null) continue;
            TourPath path = TourPath.find(on, rim, to, 200_000);
            if (path == null) continue;
            double cost = path.length() - (r[0].equals("CONTROL") ? 40 : 0);
            if (cost < least) { least = cost; best = p; entry = to; way = ahead; halls = path; }
        }
        if (best == null) throw new IllegalStateException("no projector room can be walked to");
        SurvivalTest.log("the tour's projector: " + best + ", " + (int) halls.length() + " blocks to walk");
        Vec3 heart = origin.add(0, c.mid(), 0), start = origin.add(Vec3.atBottomCenterOf(rim));
        // Round part of the rim first, looking up at the core.
        List<Shot> all = new ArrayList<>();
        BlockPos other = TourPath.near(on, (int) ((c.radius() - 9) * 0.7), 1, (int) ((c.radius() - 9) * 0.7), 12);
        TourPath round = other == null ? null : TourPath.find(on, other, rim, 200_000);
        if (round != null) all.add(new Shot("computer-core", 14, t -> origin.add(round.at(round.length() * ease(t / 14))), t -> heart.add(0, -10 + 14 * ease(t / 12), 0), true));
        else all.add(new Shot("computer-core", 10, t -> start, t -> heart.add(0, -10 + 14 * ease(t / 9), 0), true));
        // From the most open floor nearby, so that nothing hides it.
        BlockPos clear = null;
        for (int room = 3; room > 0 && clear == null; room--) {
            int wide = room;
            // On the floor itself, not down in the pool.
            clear = TourPath.near((x, y, z) -> {
                if (y != 1) return false;
                for (int i = -wide; i <= wide; i++) for (int j = -wide; j <= wide; j++) if (!c.stands(x + i, y, z + j)) return false;
                return true;
            }, c.radius() - 9, 1, 0, 6);
        }
        Vec3 watch = clear == null ? start : origin.add(Vec3.atBottomCenterOf(clear));
        SurvivalTest.log("the longlegs is watched from " + watch + (clear == null ? ", with something close by" : ""));
        all.add(new Shot("computer-beast", 15, t -> watch, t -> { Vec3 b = beast.apply(t); return b != null ? b : lair(c)[0]; }, true));
        double whole = halls.length() - 0.01;
        // The last of the way only: it is long and dark.
        TourPath moved = halls.from(Math.max(0, halls.length() - 46));
        Shot inside = walk("computer-halls", moved, null);
        all.add(new Shot(inside.name(), inside.seconds(), t -> origin.add(inside.feet().apply(t)), t -> origin.add(inside.look().apply(t)), moved.length() < whole));
        // In the light. The ring is thrown past one's shoulder onto the floor and wall ahead, and follows from side to side.
        Vec3 lens = origin.add(best.x() + 0.5, best.y() + 0.5, best.z() + 0.5), side = new Vec3(-way.z, 0, way.x), at = origin.add(moved.at(moved.length()));
        Vec3 ahead = way;
        DoubleFunction<Vec3> before = off -> at.add(side.scale(off * 1.25)).add(ahead.scale(4)).add(0, 1.1, 0);
        double left = reach(on, entry, side.scale(-1)), right = reach(on, entry, side);
        DoubleUnaryOperator sway = t -> { double s = Math.sin(2 * Math.PI * t / 12); return s * (s > 0 ? right : left); };
        all.add(hold("computer-light", 6, at, t -> before.apply(0)));
        all.add(new Shot("computer-follow", 24, t -> at.add(side.scale(sway.applyAsDouble(t))), t -> before.apply(sway.applyAsDouble(t)), false));
        return all;
    }

    private static double reach(TourPath.Footing on, BlockPos from, Vec3 way) {
        int n = 0;
        while (n < 5 && on.stands(from.getX() + (int) way.x * (n + 1), from.getY(), from.getZ() + (int) way.z * (n + 1))) n++;
        return Math.max(0, n - 0.4);
    }

    // The station -----------------------------------------------------------------------------------------------

    static boolean stationBlocks(StationGen gen, int x, int y, int z) {
        byte m = gen.get(x + StationGen.C, y, z + StationGen.C);
        return m != StationGen.AIR && m != StationGen.BEAM;
    }

    /** From where the beam sets one down through the first halls, then up the outside from the tip to the deck. */
    static List<Shot> station(long seed) {
        StationGen gen = Station.of(seed);
        Vec3 base = new Vec3(0, Station.BASE, 0);
        TourPath.Footing on = (x, y, z) -> stationBlocks(gen, x, y - 1, z) && !stationBlocks(gen, x, y, z) && !stationBlocks(gen, x, y + 1, z);
        List<Shot> all = new ArrayList<>();
        BlockPos from = new BlockPos(gen.arrival[0], StationGen.GALLERY + 1, gen.arrival[1]);
        Vec3 first = base.add(Vec3.atBottomCenterOf(from));
        all.add(new Shot("station-arrival", 10, t -> first, t -> first.add(-8, 1.6 + 6 * Math.sin(Math.PI * ease(t / 10)), 0), true));
        // The two halls with the longest ways through them, from the stair one comes up to the stair one leaves by.
        record Way(int y, TourPath path) {}
        List<Way> ways = new ArrayList<>();
        for (StationGen.Hall hall : gen.halls) {
            TourPath path = TourPath.find(on, new BlockPos(hall.landing()[0], hall.y() + 1, hall.landing()[1]), new BlockPos(hall.entry()[0], hall.y() + 1, hall.entry()[1]), 60_000);
            SurvivalTest.log("hall " + hall.kind() + " at " + hall.y() + ", " + hall.height() + " high, " + (path == null ? "no way" : (int) path.length() + " blocks"));
            if (path != null) ways.add(new Way(hall.y(), path));
        }
        ways.sort(Comparator.comparingDouble(w -> -w.path.length()));
        ways.stream().limit(2).sorted(Comparator.comparingInt(Way::y)).forEach(w -> {
            Shot inside = walk("station-hall-" + w.y, w.path.upTo(Math.min(w.path.length(), 18 * PACE)), null);
            all.add(new Shot(inside.name(), inside.seconds(), t -> base.add(inside.feet().apply(t)), t -> base.add(inside.look().apply(t)).add(0, 0.8, 0), true));
        });
        double seconds = 55, top = StationGen.DECK + 26;
        double open = Double.NaN;
        for (int i = 0; i < 24 && Double.isNaN(open); i++) if (clear(gen, climb(Math.PI * 2 * i / 24, top))) open = Math.PI * 2 * i / 24;
        DoubleFunction<Vec3> climb = climb(Double.isNaN(open) ? 0 : open, top);
        all.add(new Shot("station-climb", seconds, t -> base.add(climb.apply(ease(t / seconds))),
                t -> { double k = ease(t / seconds); return base.add(0, 30 + (StationGen.DECK - 20) * k, 0); }, true));
        // Down onto the open deck.
        Vec3 last = climb.apply(1.0);
        BlockPos deck = TourPath.near(on, (int) (last.x * 0.45), StationGen.DECK + 1, (int) (last.z * 0.45), 12);
        if (deck != null) {
            Vec3 land = Vec3.atBottomCenterOf(deck);
            all.add(new Shot("station-deck", 9, t -> base.add(last.lerp(land, ease(t / 8))), t -> base.add(0, StationGen.DECK + 12, 0), false));
            all.add(hold("station-end", 12, base.add(land), t -> base.add(0, StationGen.DECK + 12 + 10 * Math.sin(Math.PI * t / 12), 0)));
        }
        return all;
    }

    /** Half a turn round the spire, out past its arms, from below the tip to above the deck; 0 to 1. */
    private static DoubleFunction<Vec3> climb(double turn, double top) {
        return k -> {
            double r = 104 - 30 * k * k, a = turn + Math.PI * k;
            return new Vec3(Math.cos(a) * r, 12 + (top - 12) * k, Math.sin(a) * r);
        };
    }

    private static boolean clear(StationGen gen, DoubleFunction<Vec3> way) {
        for (int i = 0; i <= 400; i++) {
            BlockPos p = BlockPos.containing(way.apply(i / 400.0));
            for (int x = -4; x <= 4; x += 2) for (int y = -4; y <= 4; y += 2) for (int z = -4; z <= 4; z += 2)
                if (stationBlocks(gen, p.getX() + x, p.getY() + y, p.getZ() + z)) return false;
        }
        return true;
    }
}
