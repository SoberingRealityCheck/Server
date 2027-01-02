package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Slim;
import io.github.pirut.chunks3.gen.Built;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One wind turbine of the old world, as the ages left it: standing with what blades it has, headless, folded over where its
 * tower buckled, broken in two, or lying in the grass from its footing up. All of it follows from the seed and its place.
 */
final class Turbine {
    enum Fate { STANDING, HEADLESS, FOLDED, SNAPPED, TOPPLED, GONE }
    interface Ground { double at(double x, double z); }

    private static final BlockState AIR = Masonry.AIR, WHITE = Ruin.named("white_concrete"), GREY = Ruin.named("light_gray_concrete"), CHALK = Blocks.CALCITE.defaultBlockState(),
            DUSTY = Blocks.DIORITE.defaultBlockState(), RUST = Ruin.named("brown_terracotta"), OLD_RUST = Blocks.TERRACOTTA.defaultBlockState(), STEEL = Ruin.named("gray_concrete"),
            WORKS = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), PLINTH = Blocks.SMOOTH_STONE.defaultBlockState(), CRACKED = Blocks.COBBLESTONE.defaultBlockState(),
            LADDER = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH), BARREL = Blocks.BARREL.defaultBlockState();

    final int x, z, hub;
    final double rotor;
    final Fate fate;
    private final long key;
    private final Noise noise;
    private final Decay decay;
    /** Which way the rotor looks and which way it fell, in radians; the tower's radius at its foot and head. */
    private final double yaw, fall, foot, head;

    Turbine(int x, int z, int hub, int rotor, double worn, double wind, Noise noise, Decay decay) {
        this.x = x; this.z = z; this.noise = noise; this.decay = decay;
        key = x * 31L + z;
        // Where the map does not say: machines of one farm were bought together, so what is guessed is the same all over it.
        double size = noise.hash(Math.floorDiv(x, 9000), Math.floorDiv(z, 9000), 501);
        double d = rotor > 0 ? rotor : hub > 0 ? 1.1 * hub : 80 + 45 * size;
        this.hub = (int) Math.max(hub > 0 ? hub : 0.72 * d + 14, d / 2 + 6);
        this.rotor = d;
        yaw = wind + 0.5 * (roll(1) - 0.5);
        // Storms bring most down one way.
        fall = wind + Math.PI + 1.6 * (roll(2) - 0.5) * (1 + roll(3));
        foot = Math.clamp(this.hub / 38.0, 1.6, 2.7); head = Math.max(1.5, 0.66 * foot);
        double r = 0.72 * roll(4) + 0.38 * worn + 0.45 * decay.toll();
        fate = r < 0.40 ? Fate.STANDING : r < 0.50 ? Fate.HEADLESS : r < 0.62 ? Fate.FOLDED : r < 0.74 ? Fate.SNAPPED : r < 0.93 ? Fate.TOPPLED : Fate.GONE;
    }

    private double roll(int n) { return noise.hash(key, n, 502); }
    /** How far from its foot any of it may lie. */
    int wide() { return (int) (hub + rotor / 2 + 16); }
    /** How far it reaches above its foot. */
    int high() { return (int) (hub + rotor / 2 + 6); }
    String plan() { return String.format(java.util.Locale.ROOT, "%s, hub %d, rotor %.0f, looks %.0f and falls %.0f", fate, hub, rotor, Math.toDegrees(yaw), Math.toDegrees(fall)); }

    // Drawing ------------------------------------------------------------------------------------

    private Masonry pile;
    private Ground ground;

    /** @param water the surface of the water it stands in, or NaN. Heights come from a coarser map for the far view */
    synchronized Masonry build(Ground ground, double water, boolean near) {
        this.ground = ground;
        int base = (int) Math.round(ground.at(x, z)), stand = Double.isNaN(water) ? base : (int) Math.round(water);
        pile = new Masonry(base);
        double top = stand + hub;
        plinth(base);
        double bx = x + 0.5, bz = z + 0.5;
        Fate end = Double.isNaN(water) || fate == Fate.STANDING || fate == Fate.HEADLESS ? fate : fate == Fate.FOLDED ? Fate.FOLDED : Fate.HEADLESS;
        switch (end) {
            case STANDING -> { tower(base, top, 1); nacelle(bx, top, bz, yaw, 0, true); for (int k = 0; k < 3; k++) blade(k, bx, top, bz); lost(base); }
            case HEADLESS -> { tower(base, top - 2 - 6 * roll(5), 1); if (Double.isNaN(water)) { wreck(9 + 8 * roll(6), fall); lost(base); } }
            case FOLDED -> {
                double at = 0.28 + 0.2 * roll(7), bend = stand + at * hub, rest = hub - at * hub;
                tower(base, bend, at);
                // What is above the kink hangs down from it, or leans out to the ground.
                double drop = bend - ground.at(bx + 0.7 * rest * Math.cos(fall), bz + 0.7 * rest * Math.sin(fall));
                double out = rest > drop + 4 ? Math.sqrt(rest * rest - drop * drop) : foot + 2, down = rest > drop + 4 ? drop : rest;
                double ex = bx + out * Math.cos(fall), ez = bz + out * Math.sin(fall), ey = bend - down + 1;
                tube(bx, bend - 1, bz, ex, ey, ez, radius(at), head, at);
                if (down == drop) nacelle(ex, ground.at(ex, ez) + 2.5, ez, fall, 0.2, false);
                if (Double.isNaN(water)) blades(ex, ez, out > 20 ? 12 : 6);
            }
            case SNAPPED -> {
                double at = 0.2 + 0.5 * roll(7);
                tower(base, stand + at * hub, at);
                double from = foot + 3 + 9 * roll(8), rest = hub * (1 - at);
                lie(bx + from * Math.cos(fall), bz + from * Math.sin(fall), fall, rest, at);
                wreck(from + rest + 2, fall);
            }
            case TOPPLED -> {
                // The footing tore loose, or the bolts did and a ring of the tower stands yet.
                double stub = roll(9) < 0.6 ? 2 + 4 * roll(10) : 0;
                if (stub > 0) tower(base, base + stub, stub / hub);
                lie(bx + (foot + 1) * Math.cos(fall), bz + (foot + 1) * Math.sin(fall), fall, hub - stub, stub / hub);
                wreck(hub + 3, fall);
            }
            case GONE -> { if (roll(11) < 0.5) tower(base, base + 1 + 4 * roll(10), 0.05); if (roll(12) < 0.5) grounded(bx + 14 * Math.cos(fall), bz + 14 * Math.sin(fall), fall + 3 * roll(13), rotor * (0.2 + 0.25 * roll(14))); }
        }
        if (near) vines(base);
        Masonry made = pile;
        pile = null; this.ground = null;
        made.sweep((px, pz) -> (int) Math.round(ground.at(px, pz)));
        return made.sorted();
    }

    /**
     * What of it shows from too far off for blocks, by what {@link #build} does: a standing tower, whole or in part, and the
     * blades it has. What lies on the ground doesn't show.
     *
     * @param stand the ground or water it stands in
     * @param sunk how far the tower goes on below that, as the land it is seen on is coarser than the true one
     */
    void slim(int stand, boolean wet, int sunk, Slim.Out out) {
        double tall = switch (fate) {
            case STANDING -> hub + 3 + rotor / 55;
            case FOLDED -> (0.28 + 0.2 * roll(7)) * hub;
            case SNAPPED -> wet ? hub - 2 - 6 * roll(5) : (0.2 + 0.5 * roll(7)) * hub;
            case HEADLESS -> hub - 2 - 6 * roll(5);
            case TOPPLED, GONE -> wet ? hub - 2 - 6 * roll(5) : 0;
        };
        if (tall == 0) return;
        out.add(Slim.post(x, stand - sunk, z, foot + head, tall + sunk, roll(30) < 0.5 ? CHALK : roll(30) < 0.8 ? WHITE : GREY));
        if (fate != Fate.STANDING) return;
        for (int k = 0; k < 3; k++) if (left(k) > 0.1) out.add(Slim.blade(x, (int) Math.round(stand + hub + 3.1 + rotor / 110), z, yaw, 2 * Math.PI * (roll(18) + k / 3.0), rotor / 2 * left(k), WHITE));
    }

    /** Whether any of its tower does. */
    boolean stands(boolean wet) { return wet || fate != Fate.TOPPLED && fate != Fate.GONE; }

    private double radius(double share) { return foot + (head - foot) * share; }

    /** White paint: chalking all over, rust running down from the joints. */
    private BlockState skin(double px, double y, double pz, double along) {
        double streak = noise.hash((long) Math.floor(px) * 7, (long) Math.floor(pz), 503), down = (along / 22 - Math.floor(along / 22)) * 22;
        if (down > 21) return roll((int) along) < 0.5 ? STEEL : GREY;
        if (streak > 0.62 && down > 21 - 26 * (streak - 0.62)) return streak > 0.88 ? RUST : OLD_RUST;
        double q = noise.even(px + 0.7 * pz, y, 6, 504), speck = noise.hash((long) Math.floor(px * 3 + y * 17), (long) Math.floor(pz), 505);
        if (q < 0.07 + 0.25 * decay.salt()) return speck < 0.4 ? OLD_RUST : GREY;
        if (q < 0.42) return speck < 0.6 ? GREY : DUSTY;
        return speck < 0.25 ? CHALK : WHITE;
    }

    private void plinth(int base) {
        int r = (int) Math.ceil(foot) + 2;
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            if (Math.hypot(dx, dz) > r + 0.2) continue;
            int g = (int) Math.round(ground.at(x + dx, z + dz));
            if (noise.hash(x + dx, z + dz, 506) < 0.16) continue;
            for (int y = Math.min(g, base) - 1; y <= base; y++) pile.put(x + dx, y, z + dz, noise.hash(x + dx, 31L * y + z + dz, 507) < 0.25 ? CRACKED : PLINTH);
        }
    }

    /** What stands of the tower: a shell with a ladder up its middle and a door at its foot. */
    private void tower(int base, double top, double share) {
        int r = (int) Math.ceil(foot);
        int door = roll(20) < 0.5 ? 1 : -1;
        for (int y = base + 1; y <= top + 2; y++) {
            double a = Math.clamp((y - base) / Math.max(1, (double) hub), 0, 1), wide = radius(a) + 0.35;
            for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
                double d = Math.hypot(dx, dz);
                if (d > wide) continue;
                // Its broken edge is ragged.
                if (y > top + (share < 1 ? 2.5 * noise.at(x + dx, z + dz, 2, 508) : 0)) continue;
                BlockState is;
                if (dx == 0 && dz == 0) is = LADDER;
                else if (dx == 0 && dz == -1) is = STEEL;
                else if (d < wide - 1.1 && d < 1.5) is = AIR;
                else is = skin(x + dx, y, z + dz, y - base);
                if (dz == 0 && dx * door > 0 && y <= base + 2) is = AIR;
                pile.put(x + dx, y, z + dz, is);
            }
        }
    }

    /** A length of tower between two points, hollow. @param from where along the whole tower it begins, 0 to 1 */
    private void tube(double ax, double ay, double az, double bx, double by, double bz, double ra, double rb, double from) {
        double lx = bx - ax, ly = by - ay, lz = bz - az, len = Math.max(0.1, Math.sqrt(lx * lx + ly * ly + lz * lz)), r = Math.max(ra, rb) + 1;
        for (int py = (int) Math.floor(Math.min(ay, by) - r); py <= Math.max(ay, by) + r; py++) for (int pz = (int) Math.floor(Math.min(az, bz) - r); pz <= Math.max(az, bz) + r; pz++)
            for (int px = (int) Math.floor(Math.min(ax, bx) - r); px <= Math.max(ax, bx) + r; px++) {
                double ux = px + 0.5 - ax, uy = py + 0.5 - ay, uz = pz + 0.5 - az, t = (ux * lx + uy * ly + uz * lz) / len;
                if (t < 0 || t > len) continue;
                double d = Math.sqrt(Math.max(0, ux * ux + uy * uy + uz * uz - t * t)), wide = ra + (rb - ra) * t / len + 0.3;
                if (d > wide) continue;
                BlockState there = pile.get(px, py, pz);
                if (there != null && !there.isAir()) continue;
                // Plates have rusted through.
                boolean hole = uy - t * ly / len > 0.2 && noise.even(px + 0.4 * pz, py + 0.4 * pz, 4, 509) < 0.12;
                pile.put(px, py, pz, d < wide - 1.15 || hole ? AIR : skin(px, py, pz, from * hub + t));
            }
    }

    /** A fallen length of tower: its sections broke apart at the joints and each lies on the ground its own way. */
    private void lie(double ax, double az, double way, double length, double from) {
        double done = 0;
        for (int k = 0; done < length - 2; k++) {
            double len = Math.min(length - done, 17 + 9 * roll(30 + k)), turn = way + 0.22 * (roll(40 + k) - 0.5), r0 = radius(from + done / hub), r1 = radius(Math.min(1, from + (done + len) / hub));
            double bx = ax + len * Math.cos(turn), bz = az + len * Math.sin(turn), sunk = 0.15 + 0.55 * roll(50 + k);
            tube(ax, ground.at(ax, az) + 1 + r0 * (1 - sunk), az, bx, ground.at(bx, bz) + 1 + r1 * (1 - sunk), bz, r0, r1, from + done / hub);
            double gap = roll(60 + k) < 0.4 ? 1 + 3 * roll(70 + k) : 0, side = 2.2 * (roll(80 + k) - 0.5);
            ax = bx + gap * Math.cos(way) - side * Math.sin(way); az = bz + gap * Math.sin(way) + side * Math.cos(way);
            done += len;
        }
    }

    /** The housing behind the rotor, rounded, with the shaft and gearbox in it. @param tilt how far its nose points down */
    private void nacelle(double cx, double cy, double cz, double way, double tilt, boolean aloft) {
        double fx = Math.cos(way), fz = Math.sin(way), long_ = 5 + rotor / 22, half = 1.6 + rotor / 110, drop = Math.tan(tilt);
        int r = (int) (long_ + 5);
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) for (int dy = -4; dy <= 6; dy++) {
            double s = dx * fx + dz * fz, w = Math.abs(dz * fx - dx * fz), h = dy - 1 - half + drop * s;
            int px = (int) Math.floor(cx + dx), py = (int) Math.floor(cy + dy), pz = (int) Math.floor(cz + dz);
            // The hub is a blunt nose in front.
            double nose = s - 3.6, ball = Math.sqrt(nose * nose + w * w + h * h);
            if (nose > -0.6 && ball < 2.1) { pile.put(px, py, pz, ball < 1.2 ? WORKS : skin(px, py, pz, 3)); continue; }
            if (s > 3.2 || s < -long_) continue;
            double tail = s < -long_ + 2 ? 0.6 : 0, side = Math.pow(w / (half - tail), 4) + Math.pow(h / (half - tail), 4);
            if (side > 1.25) continue;
            boolean shell = Math.pow(w / (half - tail - 0.95), 4) + Math.pow(h / (half - tail - 0.95), 4) > 1 || s < -long_ + 1 || s > 2.3;
            if (!shell) { if (aloft && dx == 0 && dz == 0 && h < 0.5) pile.put(px, py, pz, h < 0 ? LADDER : AIR); else pile.put(px, py, pz, w < 0.6 && s > 0.8 && Math.abs(h) < 0.7 ? WORKS : AIR); continue; }
            // The ladder comes up through its floor, and part of the roof has blown off.
            if (aloft && dx == 0 && dz == 0 && h < 0) { pile.put(px, py, pz, LADDER); continue; }
            if (h > half - 1.2 && s < 0 && noise.even(px, pz, 4, 510) < 0.25 + 0.35 * roll(15)) { pile.put(px, py, pz, AIR); continue; }
            pile.put(px, py, pz, skin(px, py, pz, 9 + s));
        }
        if (aloft && roll(16) < 0.16) {
            int bx = (int) Math.floor(cx - 2.4 * fx), bz = (int) Math.floor(cz - 2.4 * fz);
            for (int y = (int) Math.floor(cy - 3); y < cy + 5; y++) if (pile.get(bx, y, bz) != null && pile.get(bx, y, bz).isAir() && pile.solid(bx, y - 1, bz)) {
                pile.put(bx, y, bz, BARREL);
                CompoundTag tag = new CompoundTag();
                tag.putString("id", "minecraft:barrel");
                tag.putString("LootTable", LOOT);
                tag.putLong("LootTableSeed", (long) (roll(17) * (1L << 53)));
                pile.tag(bx, y, bz, tag);
                break;
            }
        }
    }
    static final String LOOT = "elysium_atlas:chests/city/industrial_hidden";

    /** How much of a blade is left, 0 to 1. */
    private double left(int k) { double r = roll(90 + k); return r < 0.5 ? 1 : r < 0.72 ? 0.25 + 0.6 * roll(93 + k) : 0.04; }

    /** One blade on the hub, at the angle the rotor stopped at. */
    private void blade(int k, double cx, double cy, double cz) {
        double fx = Math.cos(yaw), fz = Math.sin(yaw), turn = 2 * Math.PI * (roll(18) + k / 3.0), half = 1.6 + rotor / 110;
        double hx = cx + 3.9 * fx, hy = cy + 1.5 + half, hz = cz + 3.9 * fz;
        // Along the blade, and across it in the plane of the rotor.
        double ux = -fz * Math.cos(turn), uy = Math.sin(turn), uz = fx * Math.cos(turn), wx = fz * Math.sin(turn), wy = Math.cos(turn), wz = -fx * Math.sin(turn);
        sweepBlade(rotor / 2 * left(k), 1, k, (s, c, t) -> new double[]{hx + s * ux + c * wx + t * fx, hy + s * uy + c * wy, hz + s * uz + c * wz + t * fz});
    }

    private interface Along { double[] at(double s, double c, double thick); }

    /** Narrow at the root, broadest at a fifth, fine at the tip; ragged where it broke. */
    private void sweepBlade(double upTo, double from, int k, Along place) {
        double full = rotor / 2, broad = 1.6 + rotor / 48;
        for (double s = from; s < upTo + 2; s += 0.3) {
            double a = s / full, chord = a < 0.2 ? 1.6 + (broad - 1.6) * a / 0.2 : broad + (0.9 - broad) * (a - 0.2) / 0.8;
            for (double c = -0.3 * chord; c <= 0.7 * chord; c += 0.3) {
                if (upTo < 0.98 * full && s > upTo + 2 * noise.at(c * 3, k * 9 + key % 97, 1.5, 511)) continue;
                double[] p = place.at(s, c, 0);
                int px = (int) Math.floor(p[0]), py = (int) Math.floor(p[1]), pz = (int) Math.floor(p[2]);
                BlockState there = pile.get(px, py, pz);
                if (there != null && !there.isAir()) continue;
                double q = noise.hash(px * 5L + py, pz * 3L + py, 512);
                pile.put(px, py, pz, a > 0.9 ? noise.hash(k, (long) (s / 3), 513) < 0.5 ? OLD_RUST : GREY : q < 0.12 ? GREY : q < 0.3 ? CHALK : WHITE);
            }
        }
    }

    /** A blade or part of one lying on the ground. */
    private void grounded(double ax, double az, double way, double length) {
        double ex = ax + length * Math.cos(way), ez = az + length * Math.sin(way), g0 = ground.at(ax, az), g1 = ground.at(ex, ez), sunk = 0.6 * roll(19);
        sweepBlade(length, 0, (int) (way * 7), (s, c, t) -> {
            double q = s / length, px = ax + s * Math.cos(way) - c * Math.sin(way), pz = az + s * Math.sin(way) + c * Math.cos(way);
            return new double[]{px, Math.max(g0 + (g1 - g0) * q, ground.at(px, pz)) + 1.2 - sunk, pz};
        });
    }

    /** The head on the ground at the end of the fallen tower, and blades about it. */
    private void wreck(double out, double way) {
        double cx = x + 0.5 + out * Math.cos(way), cz = z + 0.5 + out * Math.sin(way);
        nacelle(cx, ground.at(cx, cz) - 0.5 - 1.5 * roll(21), cz, way + 1.4 * (roll(22) - 0.5), 0.12 * roll(23), false);
        blades(cx + 5 * Math.cos(way), cz + 5 * Math.sin(way), 5);
    }

    private void blades(double cx, double cz, double apart) {
        for (int k = 0; k < 3; k++) {
            double part = left(k + 3), way = 2 * Math.PI * (roll(24) + (k + 0.6 * roll(25 + k)) / 3);
            if (part > 0.1) grounded(cx + apart * Math.cos(way), cz + apart * Math.sin(way), way, rotor / 2 * part);
        }
    }

    /** What a tower that still stands has let go of lies below it. */
    private void lost(int base) {
        for (int k = 0; k < 3; k++) {
            double gone = 1 - left(k), way = fall + 2.4 * (roll(100 + k) - 0.5), out = foot + 6 + 22 * roll(103 + k);
            if (gone > 0.2 && roll(106 + k) < 0.7) grounded(x + out * Math.cos(way), z + out * Math.sin(way), way + 5 * roll(109 + k), rotor / 2 * gone * (0.4 + 0.5 * roll(112 + k)));
        }
    }

    /** Creepers up the foot of the tower, as far as the climate lets them. */
    private void vines(int base) {
        double share = Math.clamp(decay.climbers() + 0.3 * decay.green() - 0.6 * decay.dust(), 0, 1);
        if (share < 0.15) return;
        java.util.List<int[]> on = new java.util.ArrayList<>();
        pile.each((px, y, pz, state) -> {
            if (!state.isSolidRender() || y > base + 45 * share * noise.even(px * 3, pz * 3, 5, 514)) return;
            for (Direction d : Direction.Plane.HORIZONTAL) if (pile.get(px + d.getStepX(), y, pz + d.getStepZ()) == null && noise.even(px + pz, y, 5, 515) < share) on.add(new int[]{px + d.getStepX(), y, pz + d.getStepZ(), d.getOpposite().get3DDataValue()});
        });
        for (int[] v : on) if (v[1] > Math.round(ground.at(v[0], v[2]))) pile.put(v[0], v[1], v[2], Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(Direction.from3DDataValue(v[3])), true));
    }
}
