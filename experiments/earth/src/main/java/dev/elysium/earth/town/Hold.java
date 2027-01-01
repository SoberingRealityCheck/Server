package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A tower that the after age held: the tallest of its city, so anyone can look up which. Its lower storeys were cleared and
 * vaulted into one stone hall, with aisles and a gallery between the old posts, a round end with a cold hearth, a great
 * door under a rose window, buttresses in the street and a battlement where the bare frame goes on up. Everything is
 * measured along the hall (p, towards the door) and across it (q) and follows from the tower's own posts, so no two are alike.
 */
final class Hold {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    /** Lower ones are nothing to look up. */
    static final int LEAST = 60;
    /** No taller tower stands within this many metres. */
    static final int APART = 10_000;

    private record Stone(BlockState[] wall, BlockState worn, BlockState trim, BlockState rubble) {}
    private static Stone stone(String wall, String worn, String trim, String rubble) {
        return new Stone(java.util.Arrays.stream(wall.split(" ")).map(Palette::block).toArray(BlockState[]::new), Palette.block(worn), Palette.block(trim), Palette.block(rubble));
    }
    private static final Stone[] DRY = {stone("smooth_sandstone cut_sandstone sandstone", "sandstone", "chiseled_sandstone", "sandstone"), stone("mud_bricks mud_bricks packed_mud", "packed_mud", "smooth_sandstone", "packed_mud")},
            WET = {stone("stone_bricks stone_bricks andesite", "mossy_stone_bricks", "polished_andesite", "mossy_cobblestone"), stone("tuff_bricks tuff_bricks polished_tuff", "tuff", "polished_tuff", "tuff")},
            FAIR = {stone("stone_bricks stone_bricks stone", "cracked_stone_bricks", "polished_andesite", "cobblestone"), stone("calcite polished_diorite calcite", "diorite", "smooth_stone", "diorite"),
                    stone("bricks bricks granite", "granite", "polished_andesite", "cobblestone")};
    private static final Stone BLACK = stone("deepslate_bricks deepslate_bricks polished_blackstone_bricks", "cracked_deepslate_bricks", "polished_deepslate", "cobbled_deepslate");
    private static final String[][] CLOTHS = {{"red_wool", "red"}, {"blue_wool", "blue"}, {"green_wool", "green"}, {"brown_wool", "orange"}, {"purple_wool", "purple"}, {"cyan_wool", "cyan"}, {"white_wool", "white"}};
    private static final BlockState GILT = Palette.block("gilded_blackstone"), INLAY = Palette.block("polished_blackstone"), GOLD = Palette.block("yellow_wool"), CHAIN = Rooms.CHAIN,
            HEARTH = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), BEAM = Palette.block("dark_oak_planks"), PLANKS = Palette.block("spruce_planks"),
            BOARD = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), CANDLE = Blocks.CANDLE.defaultBlockState();

    final Building tower;
    private final Noise noise;
    private final long key;
    /** Whether the hall runs along v, and which way its door is. */
    private final boolean along;
    private final int door;
    /** Half the hall's length and width, half its nave, and the middle of its round end. */
    final double halfP, halfQ, nave, round;
    private final double midP, midQ, bay;
    /** Storeys of hall, and up to the gallery; the same in blocks. */
    final int storeys, high, gallery;
    private final double spring, rise, low, lowRise;
    private final Stone stone;
    final BlockState cloth, glass;
    private final java.util.function.DoubleSupplier dark;
    private double gloom = -1;

    /** Whose hall it was, or null. */
    final dev.elysium.earth.gen.Kingdom kingdom;

    Hold(Building b, Noise noise, java.util.function.DoubleSupplier dark, dev.elysium.earth.gen.Kingdom kingdom) {
        this.kingdom = kingdom;
        tower = b; this.noise = noise; this.dark = dark; key = b.key; bay = b.bay;
        along = b.alongV > b.alongU;
        // The door is in the broader end where one is broader.
        double lean = b.alongV > b.alongU ? b.midV : b.midU;
        door = Math.abs(lean) > 2 ? lean > 0 ? -1 : 1 : b.roll(220) < 0.5 ? -1 : 1;
        halfP = Math.max(b.alongU, b.alongV) / 2; halfQ = Math.min(b.alongU, b.alongV) / 2;
        midP = door * (along ? b.midV : b.midU); midQ = along ? b.midU : b.midV;
        // The nave took out one row of posts, or three where the tower is broad.
        nave = bay * (halfQ > 3.4 * bay ? 2 : 1);
        round = midP - halfP + (0.8 + 0.5 * b.roll(221)) * bay + nave;
        int s = b.storey;
        storeys = Math.clamp((int) Math.ceil(((1.7 + 0.5 * b.roll(222)) * nave + 11) / s), 4, Math.max(4, b.storeys * 11 / 20));
        high = storeys * s;
        gallery = Math.max(2, (int) Math.round(storeys * (0.36 + 0.1 * b.roll(223)))) * s;
        rise = Math.min((1.1 + 0.4 * b.roll(224)) * nave, 0.55 * high);
        spring = high - 2 - rise;
        low = 0.45 * gallery; lowRise = gallery - 2 - low;
        Stone[] of = b.decay.dust() > 0.45 ? DRY : b.decay.green() > 0.6 ? WET : FAIR;
        if (kingdom == null) stone = of[(int) (b.roll(225) * of.length)];
        else { BlockState[][] own = kingdom.stone(b.roll(225)); stone = new Stone(own[0], own[1][0], own[1][1], own[1][2]); }
        String[] colour = CLOTHS[(int) (b.roll(226) * CLOTHS.length)];
        String dyed = kingdom == null ? null : kingdom.cloth();
        cloth = Palette.block(dyed == null ? colour[0] : dyed + "_wool"); glass = Palette.block((dyed == null ? colour[1] : dyed) + "_stained_glass");
    }

    /** Whether a building can be one: broad enough for a nave between aisles, and of one piece. */
    static boolean fits(Building b) {
        return b.whole == b && b.height >= LEAST && b.wide >= 26 && b.long_ < 170 && b.area > 0.55 * b.alongU * b.alongV && b.storeys >= 12;
    }

    /** What became of it: faded and overgrown, 0, to black and lost, 1. The nearer a gate, the darker. */
    double gloom() {
        if (gloom < 0) gloom = Math.clamp(0.75 * tower.roll(227) + 0.6 * dark.getAsDouble() - 0.05, 0, 1);
        return gloom;
    }

    double mid() { return midP; }
    double p(double u, double v) { return door * (along ? v : u); }
    double q(double u, double v) { return along ? u : v; }
    /** Back to the world's x and z. */
    int[] at(double p, double q) {
        double u = along ? q : door * p, v = along ? door * p : q;
        return new int[]{(int) Math.floor(tower.cx + u * tower.cos - v * tower.sin), (int) Math.floor(tower.cz + v * tower.cos + u * tower.sin)};
    }

    /** Metres out from the line of pillars between nave and aisles; the round end closes it on one side. */
    double out(double p, double q) { return p < round ? Math.hypot(p - round, q) - nave : Math.abs(q) - nave; }

    /** A pointed arch: its height, 1 at the crown, for a place 0 in the middle to 1 at the foot. */
    private static double arch(double t) {
        if (t >= 1) return 0;
        t = Math.max(t, 0) + 0.6;
        return Math.sqrt(2.56 - t * t) / Math.sqrt(2.2);
    }

    /** Half the width of the great door. */
    private double gate() { return Math.min(3.6, nave * 0.45); }

    /** 0 in the middle of a bay to 1 at its posts. */
    private double inBay(double w) { return 2 * Math.abs(w / bay - Math.floor(w / bay) - 0.5); }

    /** What a wall here has of the dark, of wear and of what grows. */
    BlockState wall(int x, int y, int z) {
        Stone s = of(x, y, z);
        double q = 0.65 * noise.even(x + 0.6 * z, y, 5, 230) + 0.35 * noise.hash(x + 611L * y, z, 231);
        if (q < 0.2) return s.worn;
        if (q > 0.86) return s.rubble;
        return s.wall[(int) (noise.hash(x * 7L + y, z, 232) * s.wall.length)];
    }
    BlockState trim(int x, int y, int z) { return of(x, y, z).trim; }
    private Stone of(int x, int y, int z) { return 0.8 * noise.even(x + 0.5 * z, y * 0.7, 19, 233) + 0.1 < gloom() ? BLACK : stone; }

    /** What a column of the hall is, worked out once for all its heights. */
    final class Column {
        final int x, z;
        /** Blocks in from the outer face, and where the roof is over this part of the tower. */
        final double in;
        final int top;
        final double p, q, out;
        private final boolean front, end;
        /** Along the face of an outer wall, in bays from the middle of the nearest; and whether it is a corner. */
        final double face;
        final boolean corner;
        private final boolean nave, pillar, shaft, fallen, steel;
        /** Over the door a loft joins the galleries on either side. */
        private final boolean loft;
        private final double ceiling, upper, arcade, triforium, heap;
        private final boolean rib;

        /** @param facing 0 not near an outer wall, 1 it faces along u, 2 along v, 3 both */
        Column(int x, int z, double u, double v, double in, int roof, int facing, boolean post) {
            this.x = x; this.z = z; this.in = in;
            top = Math.min(high, roof);
            p = p(u, v); q = q(u, v); out = out(p, q);
            boolean faceU = (facing & 1) != 0;
            corner = facing == 3;
            double run = faceU ? v : u;
            face = (run / bay - Math.floor(run / bay) - 0.5) * bay;
            front = (facing == 1) != along && facing != 0 && facing != 3 && p > midP && Math.abs(q) < nave() + 1.5;
            end = p < round;
            steel = post;
            double np = Math.rint(p / bay) * bay, nq = Math.rint(q / bay) * bay, node = out(np, nq), d = Math.hypot(p - np, q - nq);
            boolean stands = node > -1;
            double thick = Math.abs(node) < 1 ? 1.75 : 1.15;
            shaft = stands && d < thick;
            pillar = stands && d < thick + 0.75;
            nave = out < 0;
            loft = !end && p > midP && in < 9;
            // Round the end the bays are counted along the curve.
            double turn = Math.atan2(q, round - p) * nave() / bay, tp = end ? inBay(turn * bay) : inBay(p), tq = inBay(q);
            double t = end ? 1 + out / nave() : Math.abs(q) / nave(), across = arch(t), length = 0.9 * arch(tp);
            ceiling = spring + rise * (end ? across : Math.max(across, length));
            double groin = Math.max(arch(inBay(p)), arch(tq));
            upper = groin;
            rib = nave ? tp > 1 - 1.5 / bay || !end && Math.abs(across - length) * rise < 0.7 : Math.max(inBay(p), tq) > 1 - 1.4 / bay;
            double half = bay / 2 - 1.5, a = tp * bay / 2;
            arcade = a < half ? low + (gallery - 2.5 - low) * arch(a / half) : 0;
            // Two small arches to a bay over the gallery's rail.
            double b = Math.abs(a - bay / 4), small = bay / 4 - 0.6, crown = gallery + 0.7 * (high - gallery);
            triforium = b < small ? crown - 0.55 * small * 2 * (1 - arch(b / small)) : 0;
            // Where the vault has come down, daylight and rain come in from the open floors above.
            double hole = noise.even(p + (key & 1023), q, 11, 235) + 0.12 * noise.at(x, z, 2.5, 236);
            fallen = hole < 0.14 + 0.2 * tower.wear && in > 3 && !shaft && out < -1.2;
            double under = noise.even(p + (key & 1023), q, 11, 235);
            // Someone kept a way clear down the middle.
            heap = nave && p > round + 4 && p < midP + halfP - 9 ? (5 * (0.2 + 0.2 * tower.wear - under) / 0.3 + 1.2 * noise.at(x, z, 3, 237)) * Math.clamp(Math.abs(q) / 2.5 - 0.5, 0, 1) : 0;
        }
        private double nave() { return Hold.this.nave; }

        /** The block at a height over the ground floor, from 1 to the top of the hall; air where it is open. */
        BlockState at(int r, int y, Building b) {
            if (r == top) return fallen && top == high ? AIR : in < 3 || noise.even(x, z, 6, 238) < 0.8 ? paving(y) : of(x, y, z).rubble;
            if (r == top - 1 && !fallen) return wall(x, y, z);
            if (in < 2.6) return outer(r, y);
            // Along the gallery's rail a passage goes through every pillar.
            if (r > gallery && r < gallery + 4 && out > 0.9 && out < 3) return AIR;
            // The old post still shows where its stone has dropped off.
            if (steel && shaft) return noise.even(x + z, r, 6, 239) < 0.3 ? b.palette.frame() : trim(x, y, z);
            if (shaft) return r % 9 == 4 ? trim(x, y, z) : noise.even(x + 0.7 * z, r, 5, 240) < 0.09 + 0.1 * tower.wear && steel(1.2) ? AIR : wall(x, y, z);
            if (pillar && (r <= 1 || r == (int) low || Math.abs(out) < 3 && r == (int) spring || r == gallery + 1)) return trim(x, y, z);
            if (Math.abs(out) < 0.95) return screen(r, y);
            if (nave) return nave(r, y);
            return aisle(r, y);
        }
        private boolean steel(double least) { return Math.hypot(p - Math.rint(p / bay) * bay, q - Math.rint(q / bay) * bay) > least; }

        private BlockState paving(int y) { return noise.hash(x, z, 241) < 0.25 ? of(x, y, z).worn : trim(x, y, z); }

        /** The floor: big flags, and down the nave a dark line with a little gold in it, to the hearth. */
        BlockState floor(int y) {
            if (nave && p > round && Math.abs(q) < 1) return Math.abs(q) < 0.5 && noise.hash((long) Math.floor(p / 3), key, 242) < 0.3 ? GILT : INLAY;
            if (end && out < -1 && Math.abs(Math.hypot(p - round, q) - Hold.this.nave + 2.2) < 0.5) return INLAY;
            double w = noise.even(x, z, 6, 243);
            if (w < 0.32 * tower.growth && !shaft) return tower.flora.turf();
            return Math.floorMod((int) Math.floor(p / 2) + (int) Math.floor(q / 2), 2) == 0 ? trim(x, y, z) : wall(x, y, z);
        }

        /** The wall between nave and aisles: great arches, and small ones over the gallery's rail. */
        private BlockState screen(int r, int y) {
            if (r < arcade || loft && r > gallery && r < gallery + 4) return AIR;
            if (r > gallery + 1 && r < triforium) return AIR;
            if (r == gallery || r == gallery + 1 || r == gallery - 1) return trim(x, y, z);
            return wall(x, y, z);
        }

        private BlockState nave(int r, int y) {
            double c = ceiling - (rib ? 1 : 0);
            if (r >= Math.min(c, top - 1)) return fallen && !(rib && r < c + 1.5) ? AIR : rib && r < c + 1.5 ? trim(x, y, z) : wall(x, y, z);
            if (end) {
                // Steps in rings up to a cold hearth.
                double d = Math.hypot(p - round, q), w = Hold.this.nave;
                int step = d < w - 4.2 ? 3 : d < w - 3 ? 2 : d < w - 1.9 ? 1 : 0;
                if (r <= step) return r == step && (d < 1.5 || step == 3 && d > w - 5.2) ? r == step && d < 1.5 && d > 0.7 ? GILT : trim(x, y, z) : wall(x, y, z);
                if (r == step + 1 && d < 0.7) return HEARTH;
            }
            if (loft && r <= gallery + 1 && r > gallery - 2) return r == gallery ? paving(y) : in >= 8 || r < gallery ? trim(x, y, z) : AIR;
            if (r <= heap) return r > heap - 1 && noise.even(x, z, 5, 244) < 0.7 * tower.growth * (1 - gloom()) ? tower.flora.turf() : noise.hash(x + 3L * r, z, 245) < 0.4 ? of(x, y, z).rubble : wall(x, y, z);
            // Cloth hangs from the pillars on either side, torn off lower on some.
            if (out > -2.75 && out <= -1.75 && !end && Math.abs(p - Math.rint(p / bay) * bay) < 1) {
                double long_ = 0.62 * spring * noise.hash((long) Math.rint(p / bay), q > 0 ? 1 : 2, 246) + 1.2 * noise.at(x, z, 1.5, 247);
                if (r < spring && r >= spring - long_ && r > 3) return cloth;
            }
            // A ring of beams on a chain in some bays.
            double cp = (Math.floor(p / bay) + 0.5) * bay, d = Math.hypot(p - cp, q);
            int hangs = gallery + 1;
            if (!end && d < 3.4 && noise.hash((long) Math.floor(p / bay), key, 248) < 0.6 && cp < midP + halfP - 13) {
                if (d < 0.7 && r >= hangs) return CHAIN;
                if (r == hangs && (d > 2.3 || Math.min(Math.abs(p - cp), Math.abs(q)) < 0.6)) return BEAM;
                if (r == hangs + 1 && d > 2.3 && noise.hash(x, z, 249) < 0.35) return CANDLE;
            }
            // What is left of the long tables.
            double board = Hold.this.nave * 0.5;
            if (!end && r == 1 && Math.abs(Math.abs(q) - board) < 1 && p > round + 3 && p < midP + halfP - 8 && noise.even(p, q > 0 ? 40 : 0, 7, 250) > 0.48) return Math.floorMod((int) Math.floor(p), 5) == 0 ? PLANKS : BOARD;
            return AIR;
        }

        private BlockState aisle(int r, int y) {
            if (r < gallery) {
                double c = low + lowRise * upper - (rib ? 1 : 0);
                return r >= Math.min(c, top - 1) ? r < c + 1 && rib ? trim(x, y, z) : wall(x, y, z) : AIR;
            }
            if (r == gallery) return noise.even(x, z, 6, 251) < 0.1 ? of(x, y, z).rubble : paving(y);
            double foot = gallery + 0.35 * (high - gallery), c = foot + (high - 2 - foot) * upper - (rib ? 1 : 0);
            return r >= Math.min(c, top - 1) ? r < c + 1 && rib ? trim(x, y, z) : wall(x, y, z) : AIR;
        }

        /** The outer wall: tall windows between the old posts, a rose over the door. */
        private BlockState outer(int r, int y) {
            int depth = (int) in;
            // Each course of an opening stands a little inside the one before it.
            double set = depth == 0 ? 0.8 : depth == 1 ? 0 : 0.5;
            if (front) {
                double half = gate() + set, a = Math.abs(q);
                if (a < half && r < 5 + 6 * arch(a / half) + set) return AIR;
                double rose = Math.min(Hold.this.nave - 2, (high - 15) / 2.0), up = r - (high - 3 - rose), d = Math.hypot(a, up);
                if (rose >= 2.5 && d < rose + set) {
                    if (depth != 1) return AIR;
                    double turn = Math.atan2(up, q) / Math.PI * 6;
                    if (d < 1 || Math.abs(d - rose * 0.55) < 0.5 || d > 1 && Math.abs(turn - Math.rint(turn)) * d * Math.PI / 6 < 0.45) return trim(x, y, z);
                    return pane(r, 0.5);
                }
                if (a < half + 1 || d < rose + 1.3) return trim(x, y, z);
                return wall(x, y, z);
            }
            if (corner || face == 0) return wall(x, y, z);
            double half = Math.max(1.1, bay / 2 - 1.8) + set, a = Math.abs(face);
            boolean lower = r < gallery;
            double foot = lower ? 3 : gallery + 2, crown = (lower ? gallery - 2 : top - 3) + (depth == 0 ? 0.5 : 0), tall = 1.1 * half;
            if (crown - foot < 3 || top <= gallery && !lower) return wall(x, y, z);
            double to = crown - tall + tall * arch(a / half);
            if (a < half && r >= foot - (depth == 0 ? 1 : 0) && r < to) {
                if (depth != 1) return AIR;
                // One post and a head of two small arches in it.
                if (a < 0.5 && r < crown - tall + 0.5 || r >= crown - tall - 0.5 && r < crown - tall + 0.8 && a > half - 1.2) return trim(x, y, z);
                return pane(r, lower ? 0.36 : 0.42);
            }
            return a < half + 1 && r >= foot - 1 && r < to + 1.2 && depth == 0 ? trim(x, y, z) : wall(x, y, z);
        }

        private BlockState pane(int r, double left) { return noise.even(x + z, r, 3.2, 252) < left * (1.1 - tower.wear) ? noise.hash(x + z, r, 253) < 0.7 ? glass : tower.palette.glass() : AIR; }
    }

    /**
     * Outside the wall, some metres off it: buttresses in steps, and a battlement that stands out over the street.
     * Null where there is nothing. @param run along the wall @param roof of the part of the tower behind
     */
    BlockState outside(int x, int y, int z, int r, double away, double run, int roof, int facing, double u, double v) {
        boolean corner = facing == 3, front = !corner && (facing == 1) != along && p(u, v) > midP;
        int top = Math.min(high, roof);
        double post = Math.abs(run / bay - Math.rint(run / bay)) * bay;
        if (r <= top + 3 && r >= top - 2 && away <= 2.1) {
            boolean lost = noise.even(run, 7 * tower.roll(228), 7, 254) < 0.12 + 0.2 * tower.wear;
            boolean lip = away > 1.05;
            if (r == top - 2) return !lip && Math.floorMod((int) Math.floor(run), 3) == 0 ? trim(x, y, z) : null;
            if (r == top - 1) return !lip || Math.floorMod((int) Math.floor(run), 3) == 0 ? wall(x, y, z) : null;
            if (r == top) return trim(x, y, z);
            if (!lip || lost) return null;
            if (r == top + 1 || Math.floorMod((int) Math.floor(run), 4) < 2) return wall(x, y, z);
            return null;
        }
        if (front && Math.abs(q(u, v)) < nave + 1) {
            // Before the door a porch: a gable on two stout posts, with steps between them.
            double a = Math.abs(q(u, v)), half = gate(), over = 5 + 6 * arch(a / half), gable = 15 - 1.1 * a;
            if (away > 4 || a > half + 2.2) return null;
            if (r < over && a < half) return null;
            if (r < gable && r > 0) return r > gable - 1.5 || away > 3 && r < over + 1 ? trim(x, y, z) : wall(x, y, z);
            return r > 0 && r < 9 && a >= half ? wall(x, y, z) : null;
        }
        if (corner || post > 1.05) return null;
        // Three steps out at the foot, one near the top.
        double reach = r < 0.38 * top ? 3.6 : r < 0.7 * top ? 2.4 : 1.2, next = r < 0.38 * top ? 0.38 * top : 0.7 * top;
        if (r > top - 2 || away > reach) return null;
        return r > next - 2 && away > reach - 1.3 && reach > 2 ? trim(x, y, z) : wall(x, y, z);
    }

    /** Long cloths on the bare frame above the hall, a sun of the after age in the middle of each. Null where there is none. */
    BlockState banner(int r, double run, int side, int storeysLeft) {
        int s = tower.storey, panel = (int) Math.floor(run / bay), from = high + s + 1;
        double in = run / bay - panel;
        if (noise.hash(key + 7L * panel, side, 255) > 0.42 || Math.abs(in - 0.5) * bay > 0.32 * bay) return null;
        int upTo = Math.min(high + s * (4 + (int) (5 * noise.hash(key + panel, side, 256))), storeysLeft * s);
        double torn = from + (upTo - from) * 0.45 * noise.hash(key + panel, side, 257) + 3 * noise.at(run, side * 9, 1.6, 258);
        if (r > upTo || r < torn || upTo - from < 8) return null;
        double sun = Math.hypot((in - 0.5) * bay, r - upTo + 5);
        return sun < 1 || sun > 1.7 && sun < 2.6 ? GOLD : cloth;
    }

    /** From afar: stone up to the battlement, with rows of windows in it. */
    BlockState afar(int x, int y, int z, int r, int cell) { return noise.hash(cell, r / 8, 259) < 0.28 ? null : wall(x, y, z); }
}
