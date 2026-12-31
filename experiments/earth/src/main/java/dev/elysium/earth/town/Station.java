package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * An underground station: a vaulted hall round two tracks, platforms level with the floor of a carriage, one or two ticket
 * halls that hang in it as decks, and rooms off to the sides. The ways up to the street are {@link Exits}'.
 *
 * It is drawn in its own frame: u along the tracks, v across, h above the bed; the middle of a block is at u + 0.5 and v.
 * Trains stand on track at h 1, platforms are walked at h 4 and ticket halls at h 11.
 */
final class Station {
    static final int PLATFORM = 4, DECK = 11;
    /** Where the great vault leaves the walls: a ticket hall can be walked right up to them. */
    private static final double SPRING = 9.8;

    /** A ticket hall from u {@code a} to {@code b}; tickets were checked at the lines, and the stairs lie between them. */
    record Deck(int a, int b, int[] lines, int[] flights) {
        /** Whether one had paid at a place. */
        boolean paid(double u) {
            if (lines.length == 2) return u > lines[0] && u < lines[1];
            return a < 0 ? u > lines[0] : u < lines[0];
        }
        boolean over(int u) { return u >= a && u <= b; }
    }
    private record Room(double u, double v, double a, double b, int floor, int use) {}

    final int id, x, z, axis, bed, half, line, spread, depth;
    final boolean island;
    final List<Deck> decks = new ArrayList<>();
    final Look look;
    final BlockState colour, accent;
    private final Noise noise;
    private final double wide, high, shape;
    private final int bay, phase;
    private final int pillars;
    private final List<Room> rooms = new ArrayList<>();
    private Drawing d;
    private Decay decay;
    private Towns.Land land;
    final List<Finds.Kept> kept = new ArrayList<>();

    Station(Noise noise, int id, int line, int x, int z, int axis, int bed, int half, int depth) {
        this.noise = noise; this.id = id; this.line = line; this.x = x; this.z = z; this.axis = axis; this.bed = bed; this.half = half; this.depth = depth;
        look = Look.of(noise, line, id);
        colour = Look.colour(line);
        accent = Look.colour(line + 1 + (int) (roll(1) * 10));
        island = half >= 34 && roll(2) < 0.4;
        spread = island ? 5 : 0;
        wide = 13.2 + 1.8 * roll(3);
        high = Math.min(depth - 3.5, 14.5 + 2.5 * roll(4));
        shape = 4 + 4 * roll(5);
        bay = 6 + (int) (roll(6) * 3);
        phase = bay / 2 + (roll(7) < 0.5 ? 0 : -(bay / 2));
        pillars = island ? 4 : 7;
        if (half >= 36 && roll(8) < 0.5) {
            decks.add(new Deck(-half + 3, -10, new int[]{-22}, new int[]{-11, -1}));
            decks.add(new Deck(10, half - 4, new int[]{21}, new int[]{10, 1}));
        } else {
            int w = Math.min(20, half - 6), f = w - 7;
            decks.add(new Deck(-w, w - 1, new int[]{-f, f - 1}, new int[]{-10, 1, 9, -1}));
        }
    }

    double roll(int salt) { return noise.hash(id * 31L + salt, line, 520); }
    private double grain(int u, int v, int h, int salt) { return noise.hash(u * 73L + id, v * 131L + h * 17L, 530 + salt); }

    int wx(int u, int v) { return axis == 0 ? x + u : x + v; }
    int wz(int u, int v) { return axis == 0 ? z + v : z + u; }
    int u(int wx, int wz) { return axis == 0 ? wx - x : wz - z; }
    int v(int wx, int wz) { return axis == 0 ? wz - z : wx - x; }
    Direction along(int sign) { return axis == 0 ? sign > 0 ? Direction.EAST : Direction.WEST : sign > 0 ? Direction.SOUTH : Direction.NORTH; }
    Direction across(int sign) { return axis == 0 ? sign > 0 ? Direction.SOUTH : Direction.NORTH : sign > 0 ? Direction.EAST : Direction.WEST; }

    /** Half the hall's width: full in the middle, drawn in to the tunnels in a round sweep at both ends. */
    double wide(double u) { return 7.3 + (wide - 7.3) * sweep(u); }
    private double sweep(double u) { return Math.sqrt(Math.max(0, 1 - Math.pow(Math.abs(u) / (half + 1), shape))); }
    /** How far from the middle a track lies. */
    private double tracks(double u) {
        if (!island) return 3;
        double t = Math.clamp((half - 2 - Math.abs(u)) / 10, 0, 1);
        return 3 + spread * t * t * (3 - 2 * t);
    }
    int crown() { return (int) Math.ceil(high) + 1; }

    private int bay(int u) { return Math.floorMod(u + phase, bay); }
    /** 1 in the middle of a bay, 0 at the ribs either side. */
    private double arch(int u) { double e = Math.abs(bay(u) - bay / 2.0) / (bay / 2.0); return Math.sqrt(Math.max(0, 1 - e * e)); }

    /** The height of the great vault over a place, or -1 outside the hall. */
    private double vault(int u, int v) {
        double U = u + 0.5, w = wide(U), k = Math.abs(v) / w;
        if (k >= 1 || Math.abs(U) > half) return -1;
        double top = 8.2 + (high - 8.2) * sweep(U), foot = Math.min(SPRING, top * 0.6), main = foot + (top - foot) * Math.sqrt(1 - Math.pow(k, 2.8));
        // Ribs stand out from the vault, but lie flush in it where a ticket hall passes close below.
        if (bay(u) == 0) return main - (deck(u) == null ? 1 : Math.clamp((k - 0.5) * 4, 0, 1));
        double cross = foot + (top - foot) * 0.8 * arch(u);
        double c = Math.max(main, cross);
        // Coffers: sunk panels between a grid of ribs.
        if (look.coffers() && main > cross && Math.floorMod(u, 3) != 0 && Math.floorMod((int) Math.round(Math.asin(k) * w), 3) != 0) c += 1;
        return c;
    }

    /** The underside of a ticket hall: low vaults from pillar to pillar. */
    private double low(int u, int v) {
        double a = Math.abs(v), w = wide(u + 0.5), f = a <= pillars ? a / pillars : Math.abs(a - (pillars + w) / 2) / ((w - pillars) / 2);
        return Math.min(9, 6 + 3.2 * Math.max(Math.sqrt(Math.max(0, 1 - f * f)), arch(u)));
    }

    Deck deck(int u) { for (Deck k : decks) if (k.over(u)) return k; return null; }

    /** How far a platform reaches towards the track and away from it, or null where there is none. */
    private boolean platform(int u, int v, boolean lip) {
        double a = Math.abs(v), t = tracks(u + 0.5);
        if (Math.abs(u + 0.5) > half - 6) return false;
        return island ? a <= t - (lip ? 2 : 3) : a >= t + (lip ? 2 : 3);
    }

    // Drawing ------------------------------------------------------------------------------------

    void set(int u, int v, int h, BlockState s) { d.set(wx(u, v), bed + h, wz(u, v), s); }
    private void dig(int u, int v, int h) { set(u, v, h, Blocks.AIR.defaultBlockState()); }
    private BlockState get(int u, int v, int h) { return d.get(wx(u, v), bed + h, wz(u, v)); }
    private boolean open(int u, int v, int h) { BlockState s = get(u, v, h); return s != null && s.isAir(); }
    private boolean solid(int u, int v, int h) { return Held.solid(get(u, v, h)); }

    Drawing draw(Drawing on, Towns.Land land, Decay decay) {
        d = on; this.land = land; this.decay = decay;
        hall();
        for (Deck k : decks) deck(k);
        pillars();
        for (Deck k : decks) { flights(k); fare(k); booth(k); }
        rooms();
        furnish();
        falls();
        return d;
    }

    private void hall() {
        for (int u = -half; u < half; u++) for (int v = -16; v <= 16; v++) {
            double top = vault(u, v);
            if (top < 0) continue;
            boolean deck = deck(u) != null;
            double low = deck ? low(u, v) : 99;
            for (int h = 1; h < top; h++) {
                if (deck && h >= low && h < DECK) set(u, v, h, h == DECK - 1 ? floor(u, v, true) : Look.pick(look.vault(), grain(u, v, h, 1)));
                else dig(u, v, h);
            }
            if (bay(u) == 0) for (int h = (int) Math.ceil(top); h < top + 1.2; h++) set(u, v, h, look.rib());
            set(u, v, 0, bed(u, v));
            if (platform(u, v, true)) set(u, v, PLATFORM - 1, platform(u, v, false) ? floor(u, v, false) : look.edge());
            if (platform(u, v, false)) for (int h = 1; h < PLATFORM - 1; h++) set(u, v, h, grain(u, v, h, 2) < 0.25 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
        }
        // Steps from the platforms' ends down to the track.
        for (int end = -1; end <= 1; end += 2) for (int v = -16; v <= 16; v++) {
            int last = end > 0 ? half - 7 : 6 - half;
            if (!platform(last, v, true) || !(island || Math.abs(v) <= 8)) continue;
            for (int k = 1; k <= 3; k++) {
                int u = last + end * k, h = PLATFORM - k;
                if (vault(u, v) < 0) continue;
                set(u, v, h, Look.step(look.stairs(), along(-end)));
                for (int b = 1; b < h; b++) set(u, v, b, Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
    }

    private BlockState bed(int u, int v) {
        double t = Math.abs(Math.abs(v) - tracks(u + 0.5));
        double r = grain(u, v, 0, 3);
        return t < 1.6 ? r < 0.7 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState() : r < 0.3 * decay.green() ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : r < 0.75 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
    }

    /** Floors have a pattern: fields between bands, rounds in the ticket halls. */
    private BlockState floor(int u, int v, boolean deck) {
        double r = grain(u, v, deck ? 1 : 0, 4);
        if (r < 0.07 + 0.08 * decay.green()) return r < 0.04 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
        if (!deck) return bay(u) == 0 ? look.trim() : (u + v & 1) == 0 && Math.abs(v) >= pillars ? look.tile() : look.floor();
        Deck k = deck(u);
        double e = Math.hypot(u + 0.5 - (k.a + k.b + 1) / 2.0, v), ring = e / 3.2;
        if (e < 10) return (int) ring == 1 ? colour : (int) ring == 2 && (u + v & 1) == 0 ? look.tile() : (int) ring == 0 ? look.trim() : look.floor();
        return (u + v & 1) == 0 ? look.tile() : look.floor();
    }

    /** The open ends of a ticket hall have a balustrade that looks over the tracks. */
    private void deck(Deck k) {
        for (int end = -1; end <= 1; end += 2) {
            int u = end < 0 ? k.a : k.b;
            for (int v = -16; v <= 16; v++) {
                if (vault(u, v) <= DECK || !open(u, v, DECK)) continue;
                set(u, v, DECK, look.rail());
                if (Math.floorMod(v, 5) == 0) set(u, v, DECK, look.trim());
                set(u, v, DECK - 1, look.trim());
                if (solid(u, v, DECK - 2)) set(u, v, DECK - 2, look.trim());
            }
        }
    }

    private void pillars() {
        for (int u = -half + 7; u < half - 7; u++) {
            if (bay(u) != 0) continue;
            for (int v = -pillars; v <= pillars; v += 2 * pillars) {
                if (!platform(u, v, false)) continue;
                int h = PLATFORM;
                for (; h < 24 && open(u, v, h); h++) set(u, v, h, look.pillar());
                ring(u, v, PLATFORM, false);
                ring(u, v, h - 1, true);
                if (solid(u, v, DECK - 1) && deck(u) != null) {
                    int from = DECK, top = DECK;
                    for (; top < 24 && open(u, v, top); top++) set(u, v, top, look.pillar());
                    if (top > from + 2) { ring(u, v, from, false); ring(u, v, top - 1, true); }
                }
            }
        }
    }

    /** The spread foot or head of a pillar. */
    private void ring(int u, int v, int h, boolean head) {
        for (int n = 0; n < 4; n++) {
            int a = n == 0 ? 1 : n == 1 ? -1 : 0, b = n == 2 ? 1 : n == 3 ? -1 : 0;
            if (!open(u + a, v + b, h)) continue;
            Direction to = a != 0 ? along(-a) : across(-b);
            set(u + a, v + b, h, head ? Look.under(look.stairs(), to) : Look.step(look.stairs(), to));
        }
    }

    /** Stairs from the platforms to a ticket hall, three wide, through an opening with a rail round it. */
    private void flights(Deck k) {
        for (int f = 0; f < k.flights.length; f += 2) {
            int from = k.flights[f], way = k.flights[f + 1];
            for (int side = -1; side <= 1; side += 2) {
                // Where one ticket hall has two flights, each platform gets one, at opposite ends.
                if (island ? side > 0 : k.flights.length == 4 && (f == 0) != (side > 0)) continue;
                int mid = island ? 0 : side * 10;
                for (int n = 0; n < 7; n++) for (int v = mid - 1; v <= mid + 1; v++) {
                    int u = from + way * n, h = PLATFORM + n;
                    for (int up = PLATFORM; up < DECK; up++) dig(u, v, up);
                    set(u, v, h, Look.step(look.stairs(), along(way)));
                    for (int b = h - 1; b >= Math.max(PLATFORM, h - 2); b--) set(u, v, b, look.trim());
                }
                for (int n = -1; n < 7; n++) for (int v = mid - 2; v <= mid + 2; v++) {
                    int u = from + way * n;
                    if (n >= 0 && Math.abs(v - mid) < 2 || !open(u, v, DECK) || !solid(u, v, DECK - 1)) continue;
                    set(u, v, DECK, look.rail());
                }
            }
        }
    }

    /** Posts and gates across the ticket hall. */
    private void fare(Deck k) {
        BlockState gate = Palette.block("dark_oak_fence_gate").setValue(BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, along(1));
        BlockState post = Palette.block("polished_blackstone_wall");
        for (int u : k.lines) for (int v = -16; v <= 16; v++) {
            if (!open(u, v, DECK)) continue;
            double r = grain(u, v, DECK, 5);
            boolean end = !open(u, v + 1, DECK) || !open(u, v - 1, DECK) && v < 0;
            if ((v & 1) == 0 || end) { if (r < 0.88) set(u, v, DECK, post); } else if (r < 0.5) set(u, v, DECK, gate);
        }
    }

    /** An eight-sided booth where tickets were sold. */
    private void booth(Deck k) {
        for (int line : k.lines) {
            if (k.lines.length == 2 && line > 0 && roll(20) < 0.6) continue;
            int c = line + (k.lines.length == 2 ? line < 0 ? -4 : 4 : k.a < 0 ? -5 : 5);
            if (island && Math.abs(c) < 2) continue;
            for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
                int e = Math.abs(a) + Math.abs(b), u = c + a, v = b;
                if (e == 4 || !open(u, v, DECK)) continue;
                boolean wall = Math.max(Math.abs(a), Math.abs(b)) == 2 || e == 3;
                boolean door = b == 0 && a == (c < line ? -2 : 2);
                if (wall && !door) {
                    set(u, v, DECK, Palette.block("dark_oak_planks"));
                    set(u, v, DECK + 1, grain(u, v, 1, 6) < 0.6 ? Palette.block("iron_bars") : Blocks.AIR.defaultBlockState());
                }
                set(u, v, DECK + 2, wall && !door ? Palette.block("stripped_dark_oak_wood") : Blocks.AIR.defaultBlockState());
                if (e < 4) set(u, v, DECK + 3, wall ? Palette.block("dark_oak_slab") : Palette.block("dark_oak_planks"));
            }
            set(c, 1, DECK, Palette.block("barrel"));
            set(c, -1, DECK, Look.step(Palette.block("dark_oak_stairs"), across(-1)));
        }
    }

    // Rooms --------------------------------------------------------------------------------------

    private static final int STAFF = 0, PUMPS = 1, POWER = 2, STORES = 3, SHELTER = 4, SHRINE = 5, GARDEN = 6, USES = 7;

    /** Round domed rooms behind the walls: off the platforms, or off a ticket hall where the tracks lie in between. */
    private void rooms() {
        int most = 2 + (int) (3 * roll(30)), n = 0;
        for (int tries = 0; tries < 24 && n < most; tries++) {
            double a = 4 + 2.6 * roll(40 + tries * 5), b = 3.4 + 1.8 * roll(41 + tries * 5);
            int side = roll(42 + tries * 5) < 0.5 ? -1 : 1, u, floor;
            if (!island) { u = (int) ((roll(43 + tries * 5) * 2 - 1) * (half - 13)); floor = PLATFORM; }
            else { Deck k = decks.get((int) (roll(43 + tries * 5) * decks.size())); u = (int) (k.a + (k.b - k.a) * roll(44 + tries * 5)); if (!k.paid(u) || Math.abs(u - k.a) < 6 || Math.abs(u - k.b) < 6) continue; floor = DECK; }
            double v = side * (wide(u + 0.5) + 1.6 + b);
            boolean clear = true;
            for (Room r : rooms) clear &= (r.v > 0) != (side > 0) || Math.abs(r.u - u) > r.a + a + 2;
            if (!clear) continue;
            Room r = new Room(u, v, a, b, floor, (int) (roll(45 + tries * 5) * USES));
            rooms.add(r);
            room(r, side);
            n++;
        }
    }

    /** How far out in a room, 1 at its wall. */
    private static double out(Room r, int u, int v) { return Math.hypot((u - r.u) / r.a, (v - r.v) / r.b); }

    private void room(Room r, int side) {
        for (int u = (int) (r.u - r.a) - 1; u <= r.u + r.a + 1; u++) for (int v = (int) (r.v - r.b) - 1; v <= r.v + r.b + 1; v++) {
            double e = out(r, u, v);
            if (e >= 1) continue;
            double top = r.floor + 2.2 + 2.6 * Math.sqrt(1 - e * e);
            for (int h = r.floor; h < top; h++) dig(u, v, h);
            set(u, v, r.floor - 1, grain(u, v, r.floor, 7) < 0.2 ? Blocks.COBBLESTONE.defaultBlockState() : e > 0.72 ? look.trim() : look.floor());
        }
        // The way in, under a round arch.
        int inner = (int) wide(r.u + 0.5) - 1, outer = (int) Math.abs(r.v);
        for (int a = inner; a <= outer; a++) for (int o = -1; o <= 1; o++) {
            int v = side * a, u = (int) r.u + o;
            if (a < outer && !open(u, v, r.floor - 1) && (get(u, v, r.floor - 1) == null)) set(u, v, r.floor - 1, look.trim());
            if (get(u, v, r.floor) == null || open(u, v, r.floor)) for (int h = r.floor; h < r.floor + (o == 0 ? 3 : 2); h++) dig(u, v, h);
        }
        fill(r, side);
    }

    /** What a room was for, and who came after. */
    private void fill(Room r, int side) {
        List<int[]> wall = new ArrayList<>(), floor = new ArrayList<>();
        for (int u = (int) (r.u - r.a); u <= r.u + r.a; u++) for (int v = (int) (r.v - r.b); v <= r.v + r.b; v++) {
            if (!open(u, v, r.floor) || Math.abs(u - r.u) < 2 && (v - r.v) * side < 1.2) continue;
            boolean edge = !open(u + 1, v, r.floor) || !open(u - 1, v, r.floor) || !open(u, v + 1, r.floor) || !open(u, v - 1, r.floor);
            (edge ? wall : floor).add(new int[]{u, v});
        }
        int h = r.floor, cu = (int) r.u, cv = (int) Math.round(r.v + side * 0.6);
        for (int[] p : wall) {
            int u = p[0], v = p[1];
            double q = grain(u, v, h, 8);
            Direction in = Math.abs(u - r.u) / r.a > Math.abs(v - r.v) / r.b ? along(u > r.u ? -1 : 1) : across(v > r.v ? -1 : 1);
            switch (r.use) {
                case STAFF -> { if (q < 0.3) stack(u, v, h, 1 + (int) (q * 8), "bookshelf", "chiseled_bookshelf"); else if (q < 0.45) set(u, v, h, Palette.block("barrel").setValue(BlockStateProperties.FACING, Direction.UP)); else if (q < 0.6) set(u, v, h, Look.step(Palette.block("spruce_stairs"), in.getOpposite())); }
                case PUMPS -> { if (q < 0.4) { for (int k = h; k < h + 4 && open(u, v, k); k++) set(u, v, k, Palette.block(q < 0.2 ? "oxidized_copper" : "weathered_cut_copper")); } else if (q < 0.55) set(u, v, h, Palette.block("cauldron")); }
                case POWER -> { if (q < 0.55) { set(u, v, h, Palette.block("polished_deepslate")); if (open(u, v, h + 1)) set(u, v, h + 1, Palette.block(q < 0.25 ? "oxidized_copper_grate" : "iron_bars")); if (q < 0.3 && open(u, v, h + 2)) set(u, v, h + 2, Palette.block("polished_deepslate")); } }
                case STORES -> { if (q < 0.6) stack(u, v, h, 1 + (int) (q * 5), "barrel", "spruce_planks"); }
                case SHELTER -> { if (q < 0.45) { set(u, v, h, Palette.block(q < 0.2 ? "gray_carpet" : q < 0.33 ? "brown_carpet" : "light_gray_carpet")); } else if (q < 0.55) set(u, v, h, Palette.block("decorated_pot")); else if (q < 0.6) set(u, v, h, Palette.block("barrel")); }
                case SHRINE -> { if (q < 0.35) set(u, v, h, Palette.block(q < 0.12 ? "white_candle" : q < 0.24 ? "candle" : "decorated_pot")); }
                default -> { if (q < 0.5) set(u, v, h - 1, Palette.block("moss_block")); if (q < 0.25) set(u, v, h, Palette.block(q < 0.15 ? "brown_mushroom" : "red_mushroom")); else if (q < 0.45) set(u, v, h, Palette.block("moss_carpet")); }
            }
        }
        if (!open(cu, cv, h)) return;
        switch (r.use) {
            case STAFF -> { set(cu, cv, h, Palette.block("dark_oak_fence")); set(cu, cv, h + 1, Palette.block("dark_oak_slab")); if (open(cu + 1, cv, h)) set(cu + 1, cv, h, Look.step(Palette.block("dark_oak_stairs"), along(1))); if (roll(61) < 0.5 && open(cu - 1, cv, h)) set(cu - 1, cv, h, Look.step(Palette.block("dark_oak_stairs"), along(-1))); }
            case PUMPS, POWER -> { for (int a = -1; a <= 1; a++) for (int k = 0; k < (a == 0 ? 3 : 2); k++) if (open(cu + a, cv, h + k)) set(cu + a, cv, h + k, Palette.block(r.use == POWER ? k == 1 ? "oxidized_copper_grate" : "polished_blackstone" : a == 0 ? "oxidized_cut_copper" : "polished_tuff")); }
            case SHELTER -> set(cu, cv, h, Palette.block("campfire").setValue(BlockStateProperties.LIT, false));
            case SHRINE -> { set(cu, cv, h, Palette.block("chiseled_stone_bricks")); set(cu, cv, h + 1, Palette.block("candle").setValue(BlockStateProperties.CANDLES, 3)); for (int a = -1; a <= 1; a += 2) if (open(cu + a, cv, h)) set(cu + a, cv, h, Look.step(Palette.block("stone_brick_stairs"), along(-a))); }
            case GARDEN -> { set(cu, cv, h - 1, Palette.block("moss_block")); set(cu, cv, h, Palette.block("azalea")); }
            default -> set(cu, cv, h, Palette.block("barrel").setValue(BlockStateProperties.FACING, Direction.UP));
        }
        // A find in about one station in ten.
        if (rooms.size() == 1 && roll(62) < 0.1 && !wall.isEmpty()) {
            int[] p = wall.get((int) (roll(63) * wall.size()));
            BlockPos at = new BlockPos(wx(p[0], p[1]), bed + h, wz(p[0], p[1]));
            BlockState chest = Palette.block("oxidized_copper_chest").setValue(BlockStateProperties.HORIZONTAL_FACING, across(-side));
            set(p[0], p[1], h, chest);
            CompoundTag tag = new CompoundTag();
            tag.putString("id", "minecraft:chest");
            tag.putInt("x", at.getX()); tag.putInt("y", at.getY()); tag.putInt("z", at.getZ());
            tag.putString("LootTable", "elysium_atlas:chests/city/industrial_hidden");
            tag.putLong("LootTableSeed", (long) (roll(64) * (1L << 53)));
            kept.add(new Finds.Kept(at, chest, tag));
        }
    }

    private void stack(int u, int v, int h, int high, String a, String b) {
        for (int k = 0; k < high && open(u, v, h + k); k++) set(u, v, h + k, Palette.block(grain(u, v, h + k, 9) < 0.7 ? a : b));
    }

    // Furniture ----------------------------------------------------------------------------------

    private void furnish() {
        for (int u = -half + 9; u < half - 9; u++) {
            int b = bay(u), n = Math.floorDiv(u + phase, bay);
            for (int side = -1; side <= 1; side += 2) {
                double r = noise.hash(id * 7L + n, side, 540);
                // Benches: along the walls, or back to back down the middle of an island.
                int v = island ? side : side * ((int) wide(u + 0.5));
                if (!island) while (Math.abs(v) > 8 && !open(u, v, PLATFORM)) v -= side;
                if (r < 0.5 && b >= 2 && b <= bay - 2 && open(u, v, PLATFORM) && solid(u, v, PLATFORM - 1) && Math.abs(v) < 16 && (island ? open(u, 0, PLATFORM) || solid(u, 0, PLATFORM) : !open(u, v + side, PLATFORM))
                        && grain(u, v, 0, 10) < 0.85) set(u, v, PLATFORM, Look.step(Palette.block("dark_oak_stairs"), across(island ? -side : side)));
            }
            // Boards that told the trains hang over the platform edge.
            if (b == bay / 2 && noise.hash(id, n, 541) < 0.4) for (int side = -1; side <= 1; side += 2) board(u, side * (island ? 5 : 6), n * 2 + side);
        }
    }

    private void board(int u, int v, int salt) {
        int top = PLATFORM + 4;
        while (top < 22 && open(u, v, top)) top++;
        if (!solid(u, v, top) && vault(u, v) > top) return;
        int h = Math.min(PLATFORM + 4, top - 2);
        if (h < PLATFORM + 3) return;
        // Thin sheets of glass, an end of some broken off.
        for (int a = -1; a <= 1; a++) if (open(u + a, v, h) && (a == 0 || noise.hash(id, salt, 542 + a) < 0.75)) set(u + a, v, h, a == 0 ? Look.glass(line) : Palette.block("black_stained_glass_pane"));
        BlockState chain = Palette.block("iron_chain").setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        for (int k = h + 1; k < top; k++) set(u, v, k, chain);
    }

    // What time did ------------------------------------------------------------------------------

    /** Places where the vault has come down on the tracks or a platform's end, never on the ways through. */
    private void falls() {
        int most = (int) (3.4 * noise.hash(id, line, 550));
        for (int n = 0; n < most; n++) {
            int u = (int) ((noise.hash(id, n, 551) * 2 - 1) * (half - 5)), v = (int) ((noise.hash(id, n, 552) * 2 - 1) * (wide(u) - 2));
            if (deck(u - 3) != null || deck(u + 3) != null) continue;
            double r = 2 + 2 * noise.hash(id, n, 553), top = vault(u, v);
            for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
                double e = Math.hypot(a, b) + 0.8 * grain(u + a, v + b, 0, 11), over = vault(u + a, v + b);
                if (over < 0) continue;
                if (e < r) for (int h = (int) over; h < over + (r - e) * 0.8 && bed + h < land.surfaceY(wx(u + a, v + b), wz(u + a, v + b)) - 3; h++) dig(u + a, v + b, h);
                int from = 1;
                while (from < 12 && !open(u + a, v + b, from)) from++;
                // Low enough to climb over, and a platform keeps a clear strip.
                for (int h = from; h < from + Math.min(2.6, (r + 1.6 - e) * 0.9); h++) if (open(u + a, v + b, h) && !(platform(u + a, v + b, true) && Math.abs(v + b) == (island ? 3 : 8))) set(u + a, v + b, h, rubble(u + a, v + b, h));
            }
        }
    }

    private BlockState rubble(int u, int v, int h) {
        double r = grain(u, v, h, 12);
        return r < 0.3 ? Blocks.COBBLESTONE.defaultBlockState() : r < 0.5 ? Blocks.GRAVEL.defaultBlockState() : r < 0.8 ? look.vault()[0] : Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    }

    /** What faces the earth around the hall and its rooms. */
    BlockState facing(int wx, int y, int wz) {
        int u = u(wx, wz), v = v(wx, wz), h = y - bed;
        double q = grain(u, v, h, 13), lost = 0.05 + 0.10 * decay.green();
        if (q < lost) return q < lost * 0.4 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.BRICKS.defaultBlockState();
        if (q > 1 - 0.13 * decay.green() && h < 7) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        double r = grain(u, v, h, 14);
        if (h < 1) return Blocks.STONE_BRICKS.defaultBlockState();
        if (Math.abs(u + 0.5) > half || Math.abs(v) > wide(u + 0.5) + 2.5) return h < PLATFORM ? Blocks.STONE_BRICKS.defaultBlockState() : Look.pick(look.wall(), r);
        boolean wall = Math.abs(v) >= wide(u + 0.5) - 1.6;
        if (bay(u) == 0 && wall) return look.rib();
        if (h < PLATFORM) return Blocks.STONE_BRICKS.defaultBlockState();
        for (int base = PLATFORM; base <= DECK; base += DECK - PLATFORM) {
            if (!wall || base == DECK && deck(u) == null) continue;
            int k = h - base;
            if (k == 0) return look.trim();
            if (k == 5 && base == PLATFORM) return colour;
            if (k >= 1 && k <= 4) {
                // Every other bay has a panel of coloured tile, the same on both sides of its middle, and of this station alone.
                int a = Math.abs(bay(u) - bay / 2), n = Math.floorDiv(u + phase, bay);
                if (a <= 2 && (n & 1) == 0) {
                    double p = noise.hash(id * 11L + a, k, 560);
                    return a == 2 || k == 4 || k == 1 ? look.trim() : p < 0.4 ? colour : p < 0.7 ? accent : look.edge();
                }
                return Look.pick(look.wall(), r);
            }
        }
        return Look.pick(wall && h < SPRING ? look.wall() : look.vault(), r);
    }
}
