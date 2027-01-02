package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import io.github.pirut.chunks3.gen.Built;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What stands in a column of a town, and what lies under it. Everything is a function of the position and of the
 * buildings' own numbers, so any cube, and any far voxel, can be made alone and agrees with its neighbours.
 */
final class Ruins {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(), MOSS = Blocks.MOSS_BLOCK.defaultBlockState(),
            GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), DIRT = Blocks.COARSE_DIRT.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(),
            COBBLE = Blocks.COBBLESTONE.defaultBlockState(), MOSSY = Blocks.MOSSY_COBBLESTONE.defaultBlockState(), BRICK = Blocks.STONE_BRICKS.defaultBlockState(),
            MOSSY_BRICK = Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), CRACKED = Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(),
            SMOOTH = Blocks.SMOOTH_STONE.defaultBlockState(), SHORT_GRASS = Blocks.SHORT_GRASS.defaultBlockState(), CARPET = Blocks.MOSS_CARPET.defaultBlockState(),
            STEEL = Palette.block("polished_deepslate"), SHADE = Palette.block("deepslate_tiles"), TUFF = Palette.block("tuff"), MUD = Blocks.MUD.defaultBlockState(), SAND = Blocks.SAND.defaultBlockState(),
            BARS = Palette.block("iron_bars"), PARAPET = Palette.block("andesite_wall"), PLANKS = Palette.block("spruce_planks"),
            LICHEN = Palette.block("pale_moss_block"), DEAD = Blocks.DEAD_BUSH.defaultBlockState(), ROOTED = Palette.block("rooted_dirt"), TRUNK = Palette.block("jungle_wood"), TANGLE = Palette.block("mangrove_roots"),
            KELP = Palette.block("dried_kelp_block"), BARNACLE = Palette.block("dead_brain_coral_block"), WEEDY = Palette.block("prismarine"),
            CROWN = leaves("jungle_leaves");
    private static final BlockState[] RUST = {Palette.block("brown_terracotta"), Palette.block("granite"), Palette.block("terracotta"), Palette.block("brown_terracotta")},
            SOOT = {Palette.block("polished_blackstone_bricks"), Palette.block("deepslate_tiles"), Palette.block("black_terracotta")},
            CORAL = {Palette.block("brain_coral_block"), Palette.block("horn_coral_block"), Palette.block("tube_coral_block"), Palette.block("fire_coral_block")},
            SCOURED = {Palette.block("smooth_sandstone"), Palette.block("sandstone"), Palette.block("packed_mud")};
    private static BlockState leaves(String name) { return Palette.block(name).setValue(LeavesBlock.PERSISTENT, true); }
    /** The atlas mod's asphalt, as on the old highways; plain stones where that mod is older. */
    private static final BlockState[] ASPHALT = {asphalt("dark", "gray_concrete"), asphalt("worn", "tuff"), asphalt("bleached", "andesite")};
    private static BlockState asphalt(String shade, String plain) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("elysium_atlas", shade + "_asphalt")).map(Block::defaultBlockState).orElseGet(() -> Palette.block(plain));
    }
    private static final BlockState[] FLAGS = {SMOOTH, Palette.block("andesite"), STONE, Palette.block("polished_andesite"), BRICK};
    private static final int NOTHING = Built.NOTHING;

    private final Towns towns;
    private final Towns.Land land;
    private final Noise noise;
    private final Rooms rooms;

    Ruins(Towns towns, Towns.Land land, Noise noise) { this.towns = towns; this.land = land; this.noise = noise; rooms = new Rooms(noise); }

    // Heights ------------------------------------------------------------------------------------

    /** No lower than anything {@link #column} puts here above the ground. */
    int top(Tile t, int at) {
        int top = NOTHING;
        Building b = t.building(at);
        if (b != null) top = b.base + 3 + switch (b.state) {
            case FOOTINGS -> 1;
            case WALLS -> (int) Math.min(b.height, 12);
            case SHELL -> (int) b.height + 6;
            case FRAME -> (b.whole.stump > 0 ? Math.min(b.storeys, b.whole.stump + 3) : b.storeys) * b.storey + 2;
        };
        else if (t.edge != null && t.edge[at] != -128) {
            Building n = t.buildings[t.near[at] - 1];
            top = n.base + 9;
            if (n.whole.hold != null && t.edge[at] >= -8) top = Math.max(top, n.base + n.whole.hold.high + 5);
            // Creepers reach out one block from a wall.
            if (t.edge[at] >= -3) top = Math.max(top, n.base + 3 + (int) n.height + 6);
        }
        Wreck k = t.wreck(at);
        if (k != null) {
            int px = 1 << 2 * t.level, half = px / 2;
            double x = t.x0 + at % Tile.SIZE * px + half + 0.5, z = t.z0 + at / Tile.SIZE * px + half + 0.5;
            top = Math.max(top, (int) land.ground(Math.max(1, t.level), x, z) + 10);
            for (Wreck.Length l : k.lengths) { double[] in = l.span(x, z, 3); if (in != null) top = Math.max(top, (int) in[1] + 1); }
        }
        if (t.deck != null && t.deck[at] != Short.MIN_VALUE) top = Math.max(top, t.deck[at] + (t.span[at] >> Towns.HIGH) + 3);
        return top;
    }

    // Weather ------------------------------------------------------------------------------------

    /** What grows on a floor, a street or a heap here: moss where it is damp, turf, lichen in the cold, bare earth where it is dry. */
    private static BlockState green(Decay d, Flora f, double q) {
        // Moss makes ground of its own only where it is wet all year; elsewhere the region's turf and earth do.
        double moss = d.moss() * d.moss(), lichen = 0.9 * d.cold() + 0.08 * d.frost(), turf = d.plants() * (1 - 0.5 * moss), roots = 0.35 * d.roots(), bare = 0.12 + 0.5 * (1 - d.plants());
        q *= moss + lichen + turf + roots + bare;
        return (q -= moss) < 0 ? MOSS : (q -= turf) < 0 ? f.turf() : (q -= lichen) < 0 ? LICHEN : (q -= roots) < 0 ? ROOTED : f.earth();
    }

    int ground(int x, int z) { return land.surfaceY(x, z); }
    boolean wet(int x, int z) { return land.waterY(x, z) != Integer.MIN_VALUE; }

    /** What a greened wall looks like from far away. */
    private static BlockState mantle(Building b) { BlockState leaf = b.flora.leaf(b); return leaf != null ? leaf : b.flora.grassy() ? GRASS : MOSS; }

    /** A block of a wall or a frame after its climate has been at it; null where it has burst off. */
    private BlockState weather(BlockState s, Building b, int x, int y, int z) {
        Decay d = b.decay;
        int r = y - b.base, a = x + z;
        if (b.tide != Integer.MIN_VALUE && y <= b.tide + 3) {
            // The sea's marks: weed and barnacles between the tides, and growth of its own below, coral where it is never cold.
            double line = y - b.tide - 1.6 * noise.at(x, z, 9, 185), q = noise.even(a, y, 4, 186);
            if (line > 0) return line < 2.2 && q < 0.6 ? q < 0.35 ? KELP : BARNACLE : s;
            if (d.roots() > 0.3 && q < 0.3 * d.roots()) return CORAL[(int) (noise.even(a, y, 7, 187) * CORAL.length)];
            return q < 0.45 ? noise.hash(a, y, 188) < 0.5 ? WEEDY : MOSSY : q < 0.62 ? BARNACLE : s;
        }
        if (b.burnt && noise.even(a, y, 5, 160) < 0.62) return SOOT[(int) (noise.hash(a, y, 161) * SOOT.length)];
        // Rust runs down: narrow and long.
        if (d.salt() > 0.03 && noise.even(a, y / 5.0, 2.4, 162) < 0.42 * d.salt()) return RUST[(int) (noise.hash(a >> 1, y >> 2, 163) * RUST.length)];
        if (b.soil != null && d.dust() > 0.2 && noise.even(a, y, 6, 164) < d.dust() * (0.08 + 0.55 * Math.max(0, 1 - r / 7.0))) return SCOURED[(int) (noise.hash(a, y, 165) * SCOURED.length)];
        if (d.frost() > 0.1) {
            double split = noise.even(a, y, 3, 166);
            if (split < 0.09 * d.frost() && r > 1) return null;
            if (split < 0.22 * d.frost()) return CRACKED;
        }
        if (d.cold() > 0.05 && noise.even(a, y, 4, 167) < 0.3 * d.cold()) return LICHEN;
        // Moss climbs from the ground and seldom gets far.
        if (d.moss() > 0.05) {
            double damp = noise.even(a, y, 6, 168) / (0.55 * Math.max(0.12, 1 - r / 26.0));
            if (damp < 0.5 * d.moss()) return MOSS;
            if (damp < d.moss()) return noise.hash(a, y, 169) < 0.5 ? MOSSY_BRICK : MOSSY;
        }
        return s;
    }

    /** 1 on the side of a building the wind blows from, -1 in its lee. The wind keeps its direction over tens of kilometres. */
    private double windward(Building b, double x, double z) {
        Building w = b.whole;
        double turn = 2 * Math.PI * noise.at(w.cx, w.cz, 60_000, 170), dx = x - w.cx, dz = z - w.cz, l = Math.hypot(dx, dz) + 1;
        return (dx * Math.cos(turn) + dz * Math.sin(turn)) / l;
    }

    /** Height of the sand that has blown in through the ground floor. */
    private double dune(Building b, double x, double z) {
        if (b.soil == null || b.decay.dust() < 0.1) return 0;
        return b.decay.dust() * (3.6 * noise.even(x, z, 9, 171) - 0.9 + 1.4 * windward(b, x, z));
    }

    // Columns ------------------------------------------------------------------------------------

    /** Sixteen blocks of a column from y0 up: null where the land is left alone, air where it is dug out. */
    void column(Tile t, int x, int z, int y0, BlockState[] out) { column(t, x, z, y0, 1, out); }

    /** For voxels {@code wide} blocks across, thin things are drawn that wide so that they do not flicker in and out. */
    private void column(Tile t, int x, int z, int y0, int wide, BlockState[] out) {
        int at = t.at(x, z);
        Building b = t.building(at);
        if (b != null) {
            if (y0 <= top(t, at) && y0 + 15 >= b.base - b.whole.cellars * b.storey - 1) {
                if (b.whole.state == Building.State.FRAME) frame(t, at, b, x, z, y0, wide, out); else low(t, at, b, x, z, y0, wide, out);
            }
        } else if (t.edge != null && t.edge[at] != -128) beside(t, at, x, z, y0, wide, out);
        if (t.wreck(at) != null) wreck(t.wreck(at), b, x, z, y0, wide, out);
        if (t.deck != null && t.deck[at] != Short.MIN_VALUE) deck(t, at, x, z, y0, out);
        if (wide == 1 && t.under != null) under(t, at, x, z, y0, out);
        if (wide == 1) towns.subways.column(x, z, y0, out);
    }

    private static boolean same(Tile t, int col, int row, Building b) {
        if (col < 0 || row < 0 || col >= Tile.SIZE || row >= Tile.SIZE) return true;
        Building n = t.building(row * Tile.SIZE + col);
        return n != null && n.key == b.key;
    }

    /** Above which height over the ground floor a column faces the open: 0 on an outer wall, the lower neighbour's roof where a tower steps up. */
    private static double open(Tile t, int at, Building b, int wide) {
        if (t.edge != null && t.edge[at] < Math.max(1, wide)) return 0;
        double open = 1e9;
        int col = at % Tile.SIZE, row = at / Tile.SIZE;
        for (int n = 0; n < 4; n++) {
            int c = col + (n == 0 ? wide : n == 1 ? -wide : 0), r = row + (n == 2 ? wide : n == 3 ? -wide : 0);
            if (c < 0 || r < 0 || c >= Tile.SIZE || r >= Tile.SIZE) continue;
            Building o = t.building(r * Tile.SIZE + c);
            if (o == null) return 0;
            if (o != b && o.height < b.height - 1) open = Math.min(open, o.storeys * o.storey);
        }
        return open;
    }

    /** Whether the wall here runs along v, so that its openings are counted along v. */
    private static boolean alongV(Tile t, int at, Building b) {
        int col = at % Tile.SIZE, row = at / Tile.SIZE, dx = (int) Math.round(2 * b.cos), dz = (int) Math.round(2 * b.sin);
        return !same(t, col + dx, row + dz, b) || !same(t, col - dx, row - dz, b);
    }

    /** The column of a held tower's hall. */
    private Hold.Column hold(Tile t, int at, Building b, int x, int z, double u, double v, boolean post) {
        double in = t.edge == null ? 9 : t.edge[at] / 2.0;
        return b.whole.hold.new Column(x, z, u, v, in, b.storeys * b.storey, in < 3 ? facing(t, at, b, u, v, 4) : 0, post);
    }

    /** Which way the nearest outer wall faces, within some blocks: 1 along u, 2 along v, 3 at a corner, 0 where there is none. */
    private static int facing(Tile t, int at, Building b, double u, double v, int reach) {
        Building w = b.whole;
        // Square buildings go by their box. The outline of one that stands at an angle goes in steps, and each would pass for a corner.
        if (w.area > 0.8 * w.alongU * w.alongV) {
            double toU = w.alongU / 2 - Math.abs(u - w.midU), toV = w.alongV / 2 - Math.abs(v - w.midV);
            if (Math.min(toU, toV) <= reach) return Math.max(toU, toV) <= 3 ? 3 : toU <= toV ? 1 : 2;
        }
        int col = at % Tile.SIZE, row = at / Tile.SIZE, du = reach + 1, dv = reach + 1;
        boolean is = same(t, col, row, b);
        for (int d = reach; d > 0; d--) {
            int ux = (int) Math.round(d * b.cos), uz = (int) Math.round(d * b.sin);
            if (same(t, col + ux, row + uz, b) != is || same(t, col - ux, row - uz, b) != is) du = d;
            if (same(t, col - uz, row + ux, b) != is || same(t, col + uz, row - ux, b) != is) dv = d;
        }
        return du > reach && dv > reach ? 0 : du <= dv ? 1 : 2;
    }

    private void frame(Tile t, int at, Building b, int x, int z, int y0, int wide, BlockState[] out) {
        Palette p = b.palette;
        double px = x + 0.5, pz = z + 0.5, u = b.u(px, pz), v = b.v(px, pz), line = Math.max(b.line, wide) / 2;
        int i = (int) Math.floor(u / b.bay), j = (int) Math.floor(v / b.bay), ni = (int) Math.rint(u / b.bay), nj = (int) Math.rint(v / b.bay);
        boolean onU = Math.abs(u - ni * b.bay) <= line, onV = Math.abs(v - nj * b.bay) <= line;
        int a = b.post(i, j), c = b.post(i + 1, j), d = b.post(i, j + 1), e = b.post(i + 1, j + 1);
        int bayTop = Math.min(Math.min(a, c), Math.min(d, e)), nodeTop = b.post(ni, nj);
        int lineTop = onU ? Math.min(b.post(ni, j), b.post(ni, j + 1)) : onV ? Math.min(b.post(i, nj), b.post(i + 1, nj)) : -1;
        double open = open(t, at, b, wide);
        int s = b.storey;
        // Outer walls carry posts and beams of their own at the bay lines.
        // One that runs along such a line is no post itself, or it would be a blind wall from top to bottom.
        boolean rim = open == 0, alongV = open < 1e8 && alongV(t, at, b), post = onU && onV || rim && (alongV ? onV : onU);
        int postTop = onU && onV ? nodeTop : Math.max(lineTop, 0), beamTop = Math.max(lineTop, rim ? bayTop : -1);
        double along = alongV ? v : u;
        int panel = (int) Math.floor(along / b.bay), side = alongV ? u > 0 ? 1 : 2 : v > 0 ? 3 : 4;
        double inPanel = along - panel * b.bay;

        // Stairs in the building's heart, where there is room for them.
        Building w = b.whole;
        int sx = x - w.coreX + (s + 2) / 2, sz = z - w.coreZ + 1;
        boolean core = w.coreRoom >= 4 && b.storeys > 1 && sx >= 0 && sx <= s + 1 && sz >= 0 && sz <= 3;
        int coreTop = core ? Math.max(1, (int) (w.storeys * (1 - 0.6 * w.slump)) - 1) : 0;
        if (core) coreTop = Math.min(coreTop, Math.max(1, b.post((int) Math.rint(b.u(w.coreX, w.coreZ) / b.bay), (int) Math.rint(b.v(w.coreX, w.coreZ) / b.bay))));
        // A lift behind them in tall buildings.
        boolean lift = w.storeys >= 10 && w.coreRoom >= 6 && b.storeys > 1 && sx >= 0 && sx <= 3 && sz >= -3 && sz <= -1;
        if (lift) coreTop = Math.max(1, (int) (w.storeys * (1 - 0.6 * w.slump)) - 1);
        if (lift) coreTop = Math.min(coreTop, Math.max(1, b.post((int) Math.rint(b.u(w.coreX, w.coreZ) / b.bay), (int) Math.rint(b.v(w.coreX, w.coreZ) / b.bay))));
        Hold hold = w.hold;
        if (hold != null) lift = false;
        Hold.Column hall = hold == null || y0 > b.base + hold.high || y0 + 15 < b.base ? null : hold(t, at, b, x, z, u, v, onU && onV);
        // In the hall the stairs climb inside a turret, with doors on the floor, the gallery and the roof.
        boolean turret = hall != null && !core && w.coreRoom >= 4 && sx >= -1 && sx <= s + 2 && sz >= -1 && sz <= 4;
        boolean wet = w.cellars > 0 && land.waterY(x, z) != Integer.MIN_VALUE;
        int cellars = wet ? 0 : w.cellars;
        double damp = noise.even(x, z, 13, 30), mound = b.slumped ? mound(b, x, z) : 0;

        for (int n = 0; n < 16; n++) {
            int y = y0 + n, r = y - b.base;
            if (r < -cellars * s - 1 || r > b.storeys * s + 1) continue;
            int k = Math.floorDiv(r, s), m = r - k * s;
            if (core && k < coreTop + 1 && r <= coreTop * s + 1) {
                BlockState step = stairs(w, sx, sz, k, m, s, r, coreTop, cellars, p);
                if (step != null) { out[n] = step; continue; }
            }
            if (lift && k < coreTop + 1) {
                BlockState shaft = rooms.lift(w, sx, sz, k, m, r, coreTop, cellars, p.frame(), !gone(w, sx, 0, k));
                if (shaft != null) { out[n] = shaft; continue; }
            }
            if (r < 0) { out[n] = cellar(b, rim, onU && onV, x, y, z, r, m, s, cellars, damp); continue; }
            if (b.slumped && r > 0 && r <= mound) { out[n] = r > mound - 1 && noise.even(x, z, 6, 32) < b.growth ? green(b.decay, b.flora, noise.hash(x, z, 33)) : debris(b, x, r, z); continue; }
            if (hall != null && r <= hall.top) {
                if (r == 0) { out[n] = hall.floor(y); continue; }
                boolean way = (sx == -1 || sx == s + 2) && sz >= 1 && sz <= 2 && m >= 1 && m <= 3 && (k == 0 || k == hold.gallery / s);
                if (turret && r < hall.top) { out[n] = way ? AIR : hold.wall(x, y, z); continue; }
                // A way in and out of the turret past any pillar.
                if (r < hall.top && w.coreRoom >= 4 && (sx >= -4 && sx < -1 || sx > s + 2 && sx <= s + 5) && sz >= 1 && sz <= 2 && m >= 1 && m <= 3 && (k == 0 || k == hold.gallery / s) && hall.in >= 2.6) continue;
                BlockState is = r > open && !rim ? hold.wall(x, y, z) : hall.at(r, y, b);
                out[n] = is.isAir() ? null : is;
                continue;
            }
            // The first floors over the hall stand open to the battlement.
            boolean loggia = hold != null && k < hold.storeys + 2;
            if (r == 0) { out[n] = rim || post ? p.trim() : groundFloor(b, x, z, i, j, cellars > 0); continue; }
            if (post && r <= postTop * s) { out[n] = rim && !p.curtain() ? wall(p, x, y, z, b) : beam(b, x, y, z); continue; }
            if (m == 0) {
                if (beamTop >= k) { out[n] = beam(b, x, y, z); continue; }
                if (bayTop < k) continue;
                int whole = b.slab(i, j, k);
                if (whole == 0 || whole == 1 && noise.even(u, v + 57 * k, 4, 31) < 0.45) continue;
                boolean bare = bayTop == k;
                double green = b.growth * (bare ? 0.75 : 0.18);
                out[n] = noise.even(x, z + 31 * k, 6, 32) < green ? green(b.decay, b.flora, noise.hash(x, z, 33)) : noise.hash(x + 7L * y, z, 34) < 0.2 ? p.worn() : p.slab();
                continue;
            }
            if (m == 1 && !rim && bayTop == k - 0 && k > 0 && wide == 1 && b.slab(i, j, k) == 2 && noise.even(x, z + 31 * k, 6, 32) < b.growth * 0.6 && noise.hash(x, z, 35) < 0.45) {
                BlockState under = green(b.decay, b.flora, noise.hash(x, z, 33));
                out[n] = under == GRASS ? SHORT_GRASS : under == MOSS ? CARPET : b.soil != null && under == b.flora.earth() ? DEAD : null;
                continue;
            }
            // Trees seed themselves on tropical roofs.
            if (b.decay.roots() > 0.1 && bayTop < k + 1 && bayTop >= k && m <= 3 && noise.even(x, z, 7, 172) < (0.42 - 0.1 * m) * b.decay.roots()) { BlockState leaf = b.flora.leaf(b); out[n] = leaf == null ? CROWN : leaf; continue; }
            if (r > open && !loggia) {
                BlockState skin = facade(b, x, y, z, k, m, panel, side, inPanel, Math.max(bayTop, lineTop), wide);
                if (skin != null) { out[n] = skin; continue; }
            }
            if (k == 0) {
                BlockState heap = heap(b, x, z, r, i, j);
                if (heap != null) { out[n] = heap; continue; }
            }
            if (wide > 1 || rim || bayTop <= k || k > 0 && b.slab(i, j, k) != 2) continue;
            boolean across = Math.abs(u - (i + 0.5) * b.bay) < b.line / 2;
            if ((across || onV) && rooms.walled(b, i, j, k)) {
                // Rooms: walls with doorways, broken down here and there.
                if (noise.even(u + 9 * k, v, 5, 37) > 0.2 && !(Math.floorMod((int) Math.floor(onV ? u : v), 5) == 2 && m < 3)) out[n] = noise.hash(x, 31L * y + z, 38) < 0.8 ? p.wall()[0] : p.worn();
                continue;
            }
            out[n] = rooms.remains(b, b.bay, u, v, i, j, k, m, x, y, z, b.slab(i, j, k + 1) == 2);
        }
    }

    /** A switchback flight in every storey, with the shaft's two walls. Some steps are gone. */
    private BlockState stairs(Building w, int sx, int sz, int k, int m, int s, int r, int coreTop, int cellars, Palette p) {
        if (r > coreTop * s && !(sz == 0 || sz == 3)) return null;
        if (r < -cellars * s) return null;
        if (sz == 0 || sz == 3) {
            if (r <= 0 && m == 0) return p.frame();
            // Openings at both ends, a gap where the wall has fallen in.
            if (r > coreTop * s || sx == 0 || sx == s + 1) return r > coreTop * s ? null : m == 0 ? p.frame() : AIR;
            return gone(w, sx, sz, k) && r > 0 ? AIR : p.frame();
        }
        if (r == -cellars * s) return BRICK;
        if (sx == 0 || sx == s + 1) return m == 0 ? r >= coreTop * s && k > coreTop ? null : p.slab() : AIR;
        // Each flight fills one lane; its last step is level with the next floor.
        for (int f = k - 1; f <= k; f++) {
            if (f >= coreTop || f < -cellars) continue;
            boolean east = Math.floorMod(f, 2) == 0;
            int lane = east ? 1 : 2, j = east ? sx : s + 1 - sx;
            if (sz != lane || r != f * s + j) continue;
            if (!upkeep(w, k) && noise.hash(w.key + 5L * f, sx, 41) < 0.10 * w.wear) return AIR;
            return Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, east ? Direction.EAST : Direction.WEST);
        }
        return AIR;
    }

    /** Whether a storey's stairs were mended by those who held the tower: from the cellar to the battlement they are whole. */
    private static boolean upkeep(Building w, int k) { return w.hold != null && k <= w.hold.storeys + 1; }

    /** Whether a stretch of the stairs' walls has fallen in. */
    private boolean gone(Building w, int sx, int sz, int k) { return k >= 0 && !upkeep(w, k) && noise.hash(w.key + sx / 2, 7L * k + sz, 39) < 0.12 * (1 + w.wear); }

    private BlockState cellar(Building b, boolean rim, boolean post, int x, int y, int z, int r, int m, int s, int cellars, double damp) {
        if (rim || r <= -cellars * s - 1) return r < -cellars * s - 1 ? null : noise.hash(x, 31L * y + z, 42) < 0.2 ? CRACKED : damp < 0.32 * Math.max(b.decay.moss(), 0.7 * b.decay.plants()) ? MOSSY_BRICK : BRICK;
        if (r == -cellars * s) return damp < 0.35 ? b.decay.dust() > 0.5 ? b.flora.earth() : MUD : noise.hash(x, z, 43) < 0.25 ? COBBLE : BRICK;
        if (post) return BRICK;
        // Water stands in some of the lowest floors.
        if (b.whole.roll(44) < 0.24 * (1 - b.decay.dust()) && r == -cellars * s + 1) return WATER;
        if (m == 0) return b.whole.hold == null && noise.even(x, z + r, 7, 45) < 0.2 ? AIR : SMOOTH;
        return r == -cellars * s + 1 && noise.hash(x, z, 46) < 0.05 ? COBBLE : AIR;
    }

    private BlockState groundFloor(Building b, int x, int z, int i, int j, boolean hollow) {
        // Holes down into the cellar, seldom but enough to find a way in.
        if (hollow && noise.even(x, z, 5, 47) < 0.05 + 0.05 * b.wear) return AIR;
        double g = noise.even(x, z, 6, 48), q = noise.hash(x, z, 49);
        if (!hollow && g < 0.25 + 0.5 * b.growth) return b.soil != null && q < b.decay.dust() ? b.soil : green(b.decay, b.flora, q);
        if (hollow && g < 0.35 * b.growth) return green(b.decay, b.flora, q);
        return q < 0.15 ? b.palette.worn() : q < 0.25 ? GRAVEL : b.palette.slab();
    }

    /** What has fallen from above, on a frame's ground floor. */
    private BlockState heap(Building b, int x, int z, int r, int i, int j) {
        double h = 3.4 * noise.at(x, z, 7, 50) - 0.6 + (b.slab(i, j, 1) == 0 ? 1.4 : 0);
        if (r <= Math.min(dune(b, x, z), b.storey - 1)) return b.soil;
        return r > h ? null : debris(b, x, r, z);
    }

    private BlockState debris(Building b, int x, int y, int z) {
        double q = noise.hash(x + 911L * y, z, 51);
        return q < 0.3 ? COBBLE : q < 0.3 + 0.3 * b.decay.moss() ? MOSSY : b.burnt && q > 0.88 ? SOOT[0] : q < 0.7 ? b.palette.wall()[0] : q < 0.85 ? GRAVEL : b.palette.worn();
    }

    private BlockState wall(Palette p, int x, int y, int z, Building b) {
        // Patches rather than speckle: one block mostly, its neighbours in stains.
        double q = 0.7 * noise.even(x + 0.6 * z, y, 5, 52) + 0.3 * noise.hash(x + 611L * y, z, 53);
        BlockState[] w = p.wall();
        return weather(w[Math.min(w.length - 1, (int) (q * w.length))], b, x, y, z);
    }

    private BlockState beam(Building b, int x, int y, int z) {
        BlockState s = weather(b.palette.frame(), b, x, y, z);
        // What carries the building does not burst away.
        return s == null ? CRACKED : s;
    }

    private static double along(int panel, double in, Building b) { return panel * b.bay + in; }

    private BlockState facade(Building b, int x, int y, int z, int k, int m, int panel, int side, double in, int top, int wide) {
        Palette p = b.palette;
        if (k >= top) return null;
        double low = 1 - (double) k / Math.max(2, b.storeys);
        double keep = (p.curtain() ? 0.16 : 0.8) * (1.12 - b.skin) * (0.65 + 0.6 * low) + 0.22 * noise.at(panel + 90 * side + (b.key & 255), 0.8 * k, 8, 184);
        // Whole stretches have come off together, with single panels hanging on.
        double held = 0.62 * noise.even(panel + 40 * side + (b.key & 255), k * 0.8, 3.1, 54) + 0.38 * noise.hash(b.key + 17L * panel + side, k, 55);
        if (held > keep + 0.12) return null;
        if (held > keep && noise.hash(x + 31L * z, y, 56) < 0.5) return null;
        int s = b.storey, a = (int) Math.floor(in);
        if (k == 0 && m < 4 && a >= 1 && a < 3 && Math.floorMod(panel + side, 3) == 0) return null;
        boolean window;
        int style = (int) (b.whole.roll(57) * 3);
        if (p.curtain()) window = a != 0 && m > 0;
        else if (b.kind == Building.WORKS) window = m >= 3 && a >= 1;
        else if (k == 0 && (b.kind == Building.SHOP || b.kind == Building.OFFICE)) window = m < s - 1 && a >= 1;
        else if (style == 0 || b.kind == Building.FLATS) window = m >= 2 && m < s && (a & 3) >= 1 && (a & 3) <= 2;
        else if (style == 1) window = m >= 2 && a >= 1;
        else window = m >= 1 && m < s && (a & 1) == 1;
        // Voxels are too coarse for a window pattern: sampling it would give blind walls or none.
        if (wide > 1) window = noise.hash(b.key + (long) Math.floor(along(panel, in, b) / wide), Math.floorDiv(y, wide) + 97L * side, 58) < (p.curtain() ? 0.8 : 0.5);
        if (!window) return wall(p, x, y, z, b);
        return noise.hash(b.key + 3L * panel + side, 5L * k + a / 2, 59) < 0.07 ? p.glass() : null;
    }

    // Houses, shops and other small buildings ----------------------------------------------------

    private void low(Tile t, int at, Building b, int x, int z, int y0, int wide, BlockState[] out) {
        Palette p = b.palette;
        Building w = b.whole;
        double u = b.u(x + 0.5, z + 0.5), v = b.v(x + 0.5, z + 0.5), in = t.edge == null ? 0 : t.edge[at] / 2.0;
        double open = open(t, at, b, wide);
        boolean rim = open == 0;
        int s = b.storey, eaves = Math.max(3, (int) Math.round(b.height * (b.height < 9 ? 0.72 : 0.85)));
        double worn = noise.even(x, z, 6, 60), ragged = noise.at(x, z, 3.3, 61);
        boolean alongV = rim && alongV(t, at, b);
        double along = alongV ? v : u;
        // How high the walls stand here.
        double stands = switch (b.state) {
            case FOOTINGS -> worn < 0.55 ? 0 : 1;
            case WALLS -> Math.min(12, eaves * Math.clamp(1.25 * worn - 0.15 + 0.2 * ragged, 0.05, 1));
            default -> eaves * (worn < 0.12 + 0.2 * b.wear ? 0.35 + 0.3 * ragged : 1);
        };
        // Fire leaves the stone and the chimney of a house.
        if (b.burnt && b.kind == Building.HOUSE) stands = Math.min(stands, 1 + 5 * Math.max(0, worn - 0.6));
        double dune = dune(b, x, z);
        // A chimney is often the last thing left.
        double cu = (b.roll(62) - 0.5) * b.wide * 0.5, cv = (b.roll(63) - 0.5) * b.wide * 0.5;
        boolean chimney = b.kind == Building.HOUSE && (b.burnt || b.roll(64) < 0.5) && b.state != Building.State.FOOTINGS && Math.abs(u - cu) < 0.9 && Math.abs(v - cv) < 0.9;
        boolean flat = b.kind == Building.SHOP || b.kind == Building.WORKS || b.kind == Building.OFFICE || b.roofShape == 1 || b.desert() && b.roll(65) < 0.6;
        double pitch = b.kind == Building.CHURCH ? 1.4 : 0.8;
        int roof = flat ? eaves : eaves + (int) Math.round(Math.min(5, in * pitch));
        boolean roofed = b.state == Building.State.SHELL && !b.burnt && noise.even(x, z, 7, 66) > 0.30 + 0.45 * b.wear + 0.3 * b.decay.frost();
        int cellars = w.cellars > 0 && land.waterY(x, z) == Integer.MIN_VALUE ? w.cellars : 0;
        // A ladder from the cellar to the last floor, against a post of its own near the middle.
        int floors = b.state == Building.State.SHELL ? Math.max(0, (eaves - 2) / s) : 0, lx = (int) Math.floor(w.cx), lz = (int) Math.floor(w.cz);
        boolean climb = floors + cellars > 0 && wide == 1 && !rim && x == lx && (z == lz || z == lz + 1);
        boolean rooms = wide == 1 && !rim && b.area > 45 && (b.state == Building.State.SHELL || b.state == Building.State.WALLS);
        double wallU = (b.roll(150) - 0.5) * b.wide * 0.3, wallV = (b.roll(151) - 0.5) * b.long_ * 0.3;
        boolean onU = Math.abs(u - wallU) < b.line / 2, onV = Math.abs(v - wallV) < b.line / 2;
        for (int n = 0; n < 16; n++) {
            int y = y0 + n, r = y - b.base;
            if (r < -cellars * s - 1 || r > eaves + 8) continue;
            if (climb && r > -cellars * s && r <= floors * s) { out[n] = z == lz ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH) : p.trim(); continue; }
            if (r < 0) { out[n] = cellar(b, rim, false, x, y, z, r, Math.floorMod(r, s), s, cellars, worn); continue; }
            if (r == 0) {
                double q = noise.hash(x, z, 67);
                out[n] = rim ? p.trim() : cellars > 0 && noise.even(x, z, 4, 47) < 0.12 ? AIR
                        : worn < 0.35 + 0.55 * b.growth && cellars == 0 ? b.soil != null && q < 0.75 ? b.soil : green(b.decay, b.flora, q) : b.kind == Building.HOUSE && !b.burnt && q < 0.8 ? PLANKS : p.slab();
                continue;
            }
            if (chimney && r <= eaves + 3) { out[n] = Blocks.BRICKS.defaultBlockState(); continue; }
            if (rim && r <= stands) {
                int a = Math.floorMod((int) Math.floor(along + b.roll(68) * 5), 5), m = Math.floorMod(r, s);
                boolean door = r < 3 && a == 1 && noise.hash(b.key, (long) Math.floor(along / 5), 69) < 0.25;
                boolean window = r > 1 && m == 2 % s && (a == 3 || a == 4) && r < eaves - 0;
                if (!door && !window) out[n] = r <= 1 && b.kind == Building.HOUSE ? p.trim() : wall(p, x, y, z, b);
                else if (window && noise.hash(b.key + a / 2, (long) Math.floor(along / 5) + r, 70) < 0.07) out[n] = p.glass();
                continue;
            }
            if (!rim && r <= dune && r < eaves) { out[n] = b.soil; continue; }
            if (roofed && (r == roof || !flat && r == roof - 1 && in > 0.4)) { out[n] = noise.hash(x, z, 71) < 0.12 * b.growth + 0.4 * b.decay.moss() ? green(b.decay, b.flora, 0.6 * noise.hash(x, z, 173)) : p.roof()[noise.hash(x + 5L * y, z, 72) < 0.75 ? 0 : p.roof().length - 1]; continue; }
            if (b.state == Building.State.SHELL && !b.burnt && r % s == 0 && r < eaves - 1 && noise.even(x, z + r, 6, 73) > 0.35 + 0.4 * b.wear) { out[n] = b.kind == Building.HOUSE ? PLANKS : p.slab(); continue; }
            if (r <= 2 && !rim && b.state != Building.State.SHELL && r <= 2.6 * noise.at(x, z, 4, 74)) { out[n] = debris(b, x, r, z); continue; }
            if (!rooms || r >= eaves || r % s == 0) continue;
            int k = r / s, m = r - k * s;
            if (k > floors || k > 0 && noise.even(x, z + k * s, 6, 73) <= 0.35 + 0.4 * b.wear) continue;
            if ((onU || onV) && b.kind != Building.WORKS && b.kind != Building.CHURCH && b.kind != Building.SHED) {
                double left = b.state == Building.State.SHELL ? 1.4 - 1.2 * b.inside : stands / eaves;
                if (noise.even(x, z + 40 * k, 5, 152) < left && (b.state == Building.State.SHELL || r <= stands) && !(m < 3 && Math.floorMod((int) Math.floor(onU ? v : u), 4) == 1)) out[n] = p.wall()[0];
                continue;
            }
            if (b.state == Building.State.SHELL || b.inside < 0.5) out[n] = this.rooms.remains(b, 5, u, v, (int) Math.floor(u / 5), (int) Math.floor(v / 5), k, m, x, y, z, false);
        }
    }

    // Beside a building --------------------------------------------------------------------------

    private void beside(Tile t, int at, int x, int z, int y0, int wide, BlockState[] out) {
        Building b = t.buildings[t.near[at] - 1];
        double away = -t.edge[at] / 2.0;
        boolean tall = b.whole.state == Building.State.FRAME;
        double reach = b.slumped ? 11 : tall ? 3 + Math.min(5, b.height / 14) : 2.5;
        if (b.soil != null && b.decay.dust() > 0.1 && y0 <= b.base + 9 && y0 + 15 >= b.base - 6) {
            // Drifts lean on the side the wind comes from and trail off over ten metres.
            double side = windward(b, x, z), h = b.decay.dust() * ((tall ? 3.2 : 2.2) + 2.6 * side) * (1 - away / 11) + 1.3 * noise.at(x, z, 8, 183) - 0.7;
            int ground = h >= 0.5 ? land.surfaceY(x, z) : 0;
            if (h >= 0.5 && Math.abs(ground - b.base) <= 4 && land.waterY(x, z) == Integer.MIN_VALUE) for (int y = ground + 1; y <= ground + Math.min(5, Math.round(h)); y++) if (y >= y0 && y < y0 + 16) out[y - y0] = b.soil;
        }
        if (away <= reach && y0 <= b.base + 9 && y0 + 15 >= b.base - 6) {
            double high = b.slumped ? 4.5 + 2 * noise.even(x, z, 14, 212) : (tall ? 1 + Math.min(3, b.height / 25) : 1.6) * b.wear * 1.3, h = high * (1 - away / reach) + 1.6 * noise.at(x, z, 5, 75) - 0.9;
            if (t.way != null && t.way[at] == Tile.ROADWAY) h -= 0.8;
            if (h >= 0.5) {
                int ground = land.surfaceY(x, z);
                if (Math.abs(ground - b.base) <= 4 && land.waterY(x, z) == Integer.MIN_VALUE)
                    for (int y = ground + 1; y <= ground + Math.min(b.slumped ? 7 : 4, Math.round(h)); y++) if (y >= y0 && y < y0 + 16) out[y - y0] = debris(b, x, y, z);
            }
        }
        if (b.whole.hold != null && away <= 4 && b.state == Building.State.FRAME) {
            Hold hold = b.whole.hold;
            double u = b.u(x + 0.5, z + 0.5), v = b.v(x + 0.5, z + 0.5);
            int facing = facing(t, at, b, u, v, 4), roof = b.storeys * b.storey, ground = y0 <= b.base + 8 ? land.surfaceY(x, z) : Integer.MIN_VALUE, bare = b.storeys;
            boolean alongV = facing == 1;
            double run = alongV ? v : u;
            if (away < 1.1 && facing != 3) bare = b.post(alongV ? (int) Math.rint(u / b.bay) : (int) Math.floor(u / b.bay), alongV ? (int) Math.floor(v / b.bay) : (int) Math.rint(v / b.bay));
            for (int n = 0; n < 16; n++) {
                int y = y0 + n, r = y - b.base;
                if (y <= ground || out[n] != null && !out[n].isAir()) continue;
                BlockState is = r <= hold.high + 3 ? hold.outside(x, y, z, r, away, run, roof, facing, u, v) : away < 1.1 && facing != 3 ? hold.banner(r, run, alongV ? u > 0 ? 1 : 2 : v > 0 ? 3 : 4, bare - 1) : null;
                if (is != null) out[n] = is;
            }
        }
        // Creepers hang on the outer wall where plants grow well: vines, whole walls of leaves, roots in the tropics.
        if (wide > 1 || away > 1.6 || y0 > b.base + b.height + 4 || y0 + 15 <= b.base) return;
        Decay d = b.decay;
        boolean root = d.roots() > 0.1 && noise.even(x + 0.3 * z, z - 0.3 * x, 1.7, 179) < 0.13 * d.roots();
        if (!root && noise.even(x + 0.5 * z, z, 9, 76) > creep(b)) return;
        int col = at % Tile.SIZE, row = at / Tile.SIZE, ground = land.surfaceY(x, z);
        for (Direction way : new Direction[]{Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH}) {
            int c = col + way.getStepX(), r = row + way.getStepZ();
            if (c < 0 || r < 0 || c >= Tile.SIZE || r >= Tile.SIZE || t.who[r * Tile.SIZE + c] == 0) continue;
            BlockState[] wall = new BlockState[16];
            column(t, x + way.getStepX(), z + way.getStepZ(), y0, 1, wall);
            BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(way), true);
            // Roots come down from a crown somewhere on the wall, all the way to the ground.
            BlockState leaf = b.flora.leaf(b);
            double from = b.base + Math.min(26, b.height * (0.4 + 0.6 * noise.hash(x >> 2, z >> 2, 180)));
            for (int n = 0; n < 16; n++) {
                int y = y0 + n;
                if (out[n] != null || y <= ground) continue;
                if (root && y <= from) { out[n] = noise.hash(x + 3L * y, z, 181) < 0.7 ? TRUNK : TANGLE; continue; }
                if (y <= b.base + 1 || wall[n] == null || wall[n] == b.palette.frame() || !wall[n].canOcclude() || noise.even(x + z, y, 7, 77) >= 0.75) continue;
                out[n] = noise.even(x + z, y, 5, 182) < 0.55 * d.climbers() && leaf != null ? leaf : vine;
            }
            return;
        }
    }

    // Failed towers ------------------------------------------------------------------------------

    /** What a tower that leans, hangs or lies puts over a column, and what it did to the buildings it struck. */
    private void wreck(Wreck k, Building b, int x, int z, int y0, int wide, BlockState[] out) {
        double px = x + 0.5, pz = z + 0.5, dent = Math.max(0, 5.5 * noise.even(x, z, 6, 205) - 1), low = 1e9; // where it is 0 the two touch, and hold each other
        int ground = land.surfaceY(x, z);
        boolean own = b != null && k.is(b), swept = k.swept();
        if (own && k.stump == 0) for (int n = 0; n < 16; n++) if (y0 + n > b.base) out[n] = null;
        if (b != null && !own) for (Wreck.Length l : k.lengths) {
            double[] in = l.span(px, pz, dent);
            if (in != null) for (int n = 0; n < 16; n++) if (y0 + n > Math.max(b.base, in[0]) && (swept || y0 + n <= in[1])) out[n] = null;
        }
        int clear = 0;
        for (Wreck.Length l : k.lengths) {
            double[] in = l.span(px, pz, 3);
            if (in == null) continue;
            low = Math.min(low, in[0]);
            for (int n = Math.max(0, (int) Math.floor(in[0] - 0.5 - y0)); n < 16 && y0 + n + 0.5 <= in[1]; n++) {
                int y = y0 + n;
                if (y <= ground) continue;
                double f = l.f(px, y + 0.5, pz), s = l.s(px, y + 0.5, pz), h = l.h(px, y + 0.5, pz), up = l.front - f;
                // Two posts through its middle have bent but not parted. They carry the rest, and cross beams set them down on what it hit.
                if (k.stump > 0 && h >= l.from - 4 && h <= l.to && Math.abs(Math.abs(s) - Math.max(3, 0.4 * l.side)) < 0.9) {
                    double beam = (h - l.from) % 14;
                    if (h > l.from && Math.abs(f) < 0.9 || h <= l.from + 1 && up >= 0 && up < 1.8 || h > l.from && beam < 1.8 && up >= 0 && f > 0) { out[n] = beam(k.tower, x, y, z); continue; }
                }
                // Its torn end reaches down into what it broke from, and still hangs on there.
                if (h < l.from - (k.stump > 0 ? 2.5 - 2.5 * noise.at(f, s, 5, 206) : 0) || h > l.to + 1.5 * noise.at(f, s, 5, 207)) continue;
                if (up > k.left(f, s, h, l, noise)) continue;
                // The shaft in its middle is a way through one that lies down.
                if (k.how == Wreck.How.FELL && Math.abs(s) < 2 && up >= 1 && up < 4.6) { out[n] = null; clear |= 1 << n; continue; }
                BlockState is = k.block(f, s, h, l, wide, (at, cube) -> upright(k, at, wide, cube));
                if (is == null || is.isAir()) continue;
                // What only stands or grows on a level floor has slid away.
                if (!is.canOcclude() && !(is.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock)) continue;
                out[n] = is;
            }
        }
        // Its own stump holds it by the same two posts.
        if (low < 1e9 && own && k.stump > 0) {
            Wreck.Length l = k.lengths[0];
            double s = l.s(px, low + 1, pz), h = l.h(px, low + 1, pz);
            if (h <= l.from + 1 && Math.abs(Math.abs(s) - Math.max(3, 0.4 * l.side)) < 0.9)
                for (int n = Math.max(0, b.base + (k.stump - 4) * b.storey - y0); n < 16 && y0 + n <= low + 2; n++) if (y0 + n > b.base && (out[n] == null || out[n].isAir())) out[n] = beam(b, x, y0 + n, z);
        }
        // What it came to rest on: the posts of a building underneath still stand, up into it.
        if (low < 1e9 && b != null && !own && b.whole.state == Building.State.FRAME) {
            double u = b.u(px, pz), v = b.v(px, pz), line = Math.max(b.line, wide) / 2;
            if (Math.abs(u - Math.rint(u / b.bay) * b.bay) <= line && Math.abs(v - Math.rint(v / b.bay) * b.bay) <= line)
                for (int n = Math.max(0, b.base + 1 - y0); n < 16 && y0 + n <= Math.min(low + 5, b.base + b.storeys * b.storey); n++) if (out[n] == null || out[n].isAir()) out[n] = beam(b, x, y0 + n, z);
        }
        // Rubble under and beside what came down to the ground.
        double[] near = null;
        for (Wreck.Length l : k.lengths) { double[] in = l.span(px, pz, Wreck.SPILL); if (in != null && (near == null || in[0] < near[0])) near = in; }
        if (near == null || near[0] > ground + 2 || k.stump == 0 && low == 1e9 && b != null || y0 > ground + 9 || y0 + 15 <= ground) return;
        double heap = (low < ground + 5 ? 5.5 : 3.8) * noise.even(x, z, 8, 208) - 0.8 * noise.hash(x, z, 209);
        if (land.waterY(x, z) != Integer.MIN_VALUE) heap *= 0.5;
        for (int n = Math.max(0, ground + 1 - y0); n < 16 && y0 + n <= ground + heap; n++) if ((clear >> n & 1) == 0 && (out[n] == null || out[n].isAir())) out[n] = debris(k.tower, x, y0 + n, z);
    }

    /** A cube of the tower as it stood, from its ground floor up. */
    private void upright(Wreck k, int[] at, int wide, BlockState[] cube) {
        BlockState[] c = new BlockState[16];
        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            int x = (at[0] << 4) + lx, z = (at[2] << 4) + lz;
            Tile t = towns.tile(0, x, z);
            if (t.level < 0) continue;
            int i = t.at(x, z);
            Building b = t.building(i);
            if (b == null || !k.is(b)) continue;
            Arrays.fill(c, null);
            frame(t, i, k.upright, x, z, k.upright.base + (at[1] << 4), wide, c);
            for (int n = 0; n < 16; n++) cube[(n << 4 | lz) << 4 | lx] = c[n];
        }
    }

    /** The mound that a slumped building's floors have made, in metres over its ground floor. */
    private double mound(Building b, int x, int z) {
        double u = 2 * b.u(x + 0.5, z + 0.5) / b.whole.alongU, v = 2 * b.v(x + 0.5, z + 0.5) / b.whole.alongV, middle = Math.max(0, 1 - 0.6 * (u * u + v * v));
        return Math.min(b.whole.height * 0.2, 22) * middle * (0.55 + 0.7 * noise.even(x, z, 13, 210)) + 2.5 * noise.at(x, z, 4, 211);
    }

    // Bridges ------------------------------------------------------------------------------------

    private void deck(Tile t, int at, int x, int z, int y0, BlockState[] out) {
        int y = t.deck[at], bits = t.span[at], high = bits >> Towns.HIGH, phase = bits >> Towns.PHASE & 7;
        if (y0 > y + high + 2) return;
        int ground = land.surfaceY(x, z);
        // Where the land comes up to it the road lies on the ground.
        if (ground >= y) return;
        boolean steel = (bits & Towns.STEEL) != 0, gap = (bits & Towns.GAP) != 0, edge = (bits & Towns.EDGE) != 0, leg = (bits & Towns.LEG) != 0;
        double salt = t.decay.salt();
        BlockState body = salt > 0.03 && noise.even(x, z, 5, 175) < (steel ? 0.75 : 0.3) * salt ? RUST[(int) (noise.hash(x, z, 176) * RUST.length)] : steel ? STEEL : SMOOTH;
        double worn = noise.even(x, z, 6, 80);
        for (int n = 0; n < 16; n++) {
            int h = y0 + n, r = h - y;
            BlockState s = null;
            if (h <= ground) continue;
            if (r < -1 && !leg && edge && r >= -Towns.GIRDER && (bits & Towns.CABLE) != 0) {
                // The girder that stiffens a hanging deck: two rails and a zigzag between them.
                if (r == -Towns.GIRDER || (bits & Towns.RIB) != 0 || r == -1 - Math.min(phase, 8 - phase)) s = body;
            } else if (r < -1) { if ((bits & Towns.PIER) != 0 || leg) s = noise.hash(x + 3L * h, z, 81) < 0.15 ? CRACKED : leg && steel ? body : BRICK; }
            else if (leg && r <= high) s = body;
            else if (r > 0 && high > 0 && (bits & Towns.CABLE) != 0) { if (r == high && (high > 6 || noise.even(x, z, 20, 82) > 0.2)) s = body; else if (r < high && (bits & Towns.RIB) != 0 && r > (noise.hash(x >> 2, z >> 2, 83) < 0.6 ? 0 : high * noise.hash(x >> 2, z >> 2, 87))) s = Rooms.CHAIN; else if (r == 1 && worn > 0.35) s = PARAPET; }
            else if (r > 0 && (bits & Towns.TRUSS) != 0) { if (r <= high && noise.even(x, z, 11, 88) > 0.12 && (r == high || (bits & Towns.RIB) != 0 || r == Math.min(phase, 8 - phase) + 1)) s = STEEL; }
            else if (r > 6 && high > 0 && (r >= high - 2 || Math.floorMod(r, Math.max(12, high / 4)) < 2)) s = body;
            else if (!gap) {
                if (r == -1) s = edge || worn > 0.2 ? body : null;
                else if (r == 0) s = (bits & Towns.TRACK) != 0 ? worn < 0.4 * t.decay.green() ? green(t.decay, t.flora, noise.hash(x, z, 174)) : worn < 0.8 ? GRAVEL : PLANKS : worn < 0.03 && !steel ? AIR : surface(x, z, t);
                else if (r == 1 && edge && worn > 0.3) s = steel ? BARS : PARAPET;
            }
            if (s != null) out[n] = s;
        }
    }

    // Under the streets --------------------------------------------------------------------------

    private void under(Tile t, int at, int x, int z, int y0, BlockState[] out) {
        int what = t.under[at], col = at % Tile.SIZE, row = at / Tile.SIZE, f = 0, beside = 0;
        if (what == 0) {
            for (int n = 0; n < 4 && beside == 0; n++) {
                int c = col + (n == 0 ? 1 : n == 1 ? -1 : 0), r = row + (n == 2 ? 1 : n == 3 ? -1 : 0);
                if (c < 0 || r < 0 || c >= Tile.SIZE || r >= Tile.SIZE) continue;
                beside = t.under[r * Tile.SIZE + c];
                f = t.floor[r * Tile.SIZE + c];
            }
            if (beside == 0) return;
        } else f = t.floor[at];
        int kind = what == 0 ? beside : what, high = kind == Tile.HALL ? 7 : kind == Tile.DRAIN ? 3 : 5;
        if (y0 + 15 < f || y0 > f + 90) return;
        int ground = land.surfaceY(x, z);
        boolean wet = land.waterY(x, z) != Integer.MIN_VALUE;
        // Never dig out of a slope or into a river bed.
        if (kind != Tile.STAIRS && f + high >= ground - (wet ? 2 : 0)) return;
        if (kind == Tile.STAIRS && wet) return;
        boolean shaft = !wet && what == Tile.DRAIN && row > 0 && t.under[at - Tile.SIZE] == 0 && (t.who == null || t.who[at] == 0) && noise.hash(x, z, 84) < 0.012;
        int roof = what == Tile.STAIRS && f + high >= ground - 1 ? ground + 3 : f + high;
        for (int n = 0; n < 16; n++) {
            int y = y0 + n, r = y - f;
            if (r < 0 || shaft && y > ground || !shaft && y > roof) continue;
            double q = noise.hash(x + 7L * y, z, 85);
            BlockState lining = q < 0.14 ? CRACKED : q < 0.14 + 0.24 * t.decay.green() ? MOSSY_BRICK : BRICK;
            if (what == 0) { if (y <= ground && (kind != Tile.STAIRS || y <= ground)) out[n] = lining; continue; }
            if (what == Tile.STAIRS) {
                if (r == 0) out[n] = q < 0.05 ? COBBLE : Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
                else if (y <= ground || out[n] != null) out[n] = roof == f + high && r == high ? lining : AIR;
                continue;
            }
            if (shaft && r > 0) { out[n] = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH); continue; }
            if (r == high) { out[n] = lining; continue; }
            if (r == 0) { out[n] = kind == Tile.DRAIN ? t.decay.dust() > 0.5 ? q < 0.6 ? GRAVEL : t.flora.earth() : q < 0.4 ? MUD : MOSSY : kind == Tile.HALL ? q < 0.3 ? COBBLE : SMOOTH : q < 0.75 ? GRAVEL : DIRT; continue; }
            boolean pillar = kind == Tile.HALL && Math.floorMod(x, 9) == 0 && Math.floorMod(z, 9) == 0;
            boolean fallen = kind == Tile.BORE && noise.at(x, z, 9, 86) > 0.72 && r < 3 + 2 * q;
            out[n] = pillar ? BRICK : fallen ? COBBLE : AIR;
        }
    }

    // Ground -------------------------------------------------------------------------------------

    /** What covers the ground of a town: streets, walks, tracks, yards. Null leaves it to the land. */
    BlockState cover(Tile t, int x, int z, int voxel, boolean drowned) {
        if (t.level < 0) return null;
        Decay decay = drowned ? Decay.DROWNED : t.decay;
        int at = t.at(x, z);
        if (t.who != null && t.who[at] != 0) return voxel > 1 ? t.building(at).state == Building.State.FOOTINGS ? COBBLE : null : null;
        Wreck k = t.wreck(at);
        if (k != null) for (Wreck.Length l : k.lengths) {
            // Little light reaches the ground under what lies on it.
            double[] in = l.span(x + 0.5, z + 0.5, 1);
            if (in != null && in[0] < land.ground(1, x, z) + 5) return noise.hash(x, z, 203) < 0.35 ? GRAVEL : noise.hash(x, z, 203) < 0.6 ? k.tower.flora.earth() : COBBLE;
        }
        int way = t.way == null ? 0 : t.way[at];
        if (way == 0 && t.deck != null && t.deck[at] != Short.MIN_VALUE && t.deck[at] <= land.ground(1, x, z) + 0.6) way = Tile.ROADWAY;
        if (way == 0) {
            return yard(x, z, towns.roofs(x, z), decay);
        }
        double holds = t.paving == null ? 0.6 : (t.paving[at] & 255) / 255.0;
        if (way == Tile.RAIL) {
            double g = noise.even(x, z, 9, 92);
            return g > holds + 0.25 ? null : noise.hash(x, z, 93) < 0.7 ? GRAVEL : null;
        }
        return pave(x, z, holds, way, decay);
    }

    /**
     * Between buildings: broken paving and rubble in the middle of town, mostly gone back to the land further out, and none
     * where few roofs were. In patches of a few blocks, with single stones at their edges.
     */
    BlockState yard(int x, int z, double roofs, Decay d) {
        if (roofs < 0.08) return null;
        double r = 0.75 * noise.even(x, z, 3.5, 90) + 0.25 * noise.hash(x, z, 90), w = noise.even(x, z, 6, 91);
        if (w > Math.min(0.7, 1.1 * roofs)) return null;
        // The wind covers a dry town's yards and frost breaks up a cold one's; null leaves the land's own earth or turf.
        if (d.dust() > 0.1 && noise.even(x, z, 17, 177) < 0.75 * d.dust()) return null;
        if (r < 0.14) return null;
        if (r < 0.36 + 0.2 * d.frost()) return GRAVEL;
        if (r < 0.5 + 0.2 * d.frost()) return COBBLE;
        double q = (r - 0.5) * 2;
        return q < 0.45 * d.moss() ? MOSSY : q < 0.45 * d.moss() + 0.1 ? GRAVEL : null;
    }

    /** Paving of a deck, which must not leave a hole. */
    private BlockState surface(int x, int z, Tile t) { BlockState s = pave(x, z, 0.75, Tile.ROADWAY, t.decay); return s != null ? s : t.decay.green() > 0.3 ? t.flora.turf() : GRAVEL; }

    /**
     * What is left of a street here, or null for the land's own ground. Everything comes in sheets, plates and lines with
     * clean outlines: paving that changes from block to block reads as rubble.
     */
    private BlockState pave(int x, int z, double holds, int way, Decay d) {
        double neglect = 0.65 * noise.even(x, z, 48, 95) + 0.35 * noise.even(x, z, 13, 96), green = d.green();
        // Sand lies in long drifts that all point one way, thickest where nobody ever swept.
        if (d.dust() > 0.1) {
            double wind = 0.9 * noise.hash(0, 0, 73) - 0.45, u = x * Math.cos(wind) + z * Math.sin(wind), v = z * Math.cos(wind) - x * Math.sin(wind);
            if (0.5 + 0.8 * noise.at(u / 3, v, 14, 178) + 0.12 * noise.at(x, z, 5, 179) < d.dust() * (0.3 + 0.5 * neglect)) return null;
        }
        // Turf creeps in from the kerbs, and takes the least used streets whole.
        double turf = (0.12 + (1 - holds) * 0.75 + 0.6 * Math.max(0, neglect - 0.4)) * (0.3 + 0.7 * green);
        if (0.6 * noise.even(x, z, 17, 100) + 0.4 * noise.even(x, z, 5, 101) < turf) return null;
        // The rest has broken into plates some five blocks wide. A few are gone, in groups; the joints fill with weeds and grit.
        double size = 5.5, first = 99, next = 99, lost = 1;
        int ci = (int) Math.floor(x / size), cj = (int) Math.floor(z / size);
        for (int i = ci - 1; i <= ci + 1; i++) for (int j = cj - 1; j <= cj + 1; j++) {
            double r = Math.hypot((i + 0.15 + 0.7 * noise.hash(i, j, 75)) * size - x - 0.5, (j + 0.15 + 0.7 * noise.hash(i, j, 76)) * size - z - 0.5);
            if (r < first) { next = first; first = r; lost = 0.4 * noise.hash(i, j, 77) + 0.6 * noise.even(i * size, j * size, 38, 78); }
            else if (r < next) next = r;
        }
        double broken = Math.clamp(0.25 + 0.6 * neglect + 0.4 * d.frost(), 0, 1);
        if (lost < 0.42 * broken) return green > 0.25 && lost < 0.27 * broken ? null : GRAVEL;
        if (next - first < 0.9 && noise.even(x, z, 30, 85) < 1.1 * broken - 0.25) return noise.even(x, z, 12, 87) < 1.3 * green ? null : GRAVEL;
        double shade = 0.7 * noise.even(x, z, 130, 65) + 0.3 * noise.even(x, z, 11, 66) + 0.35 * d.dust() - 0.12 * green;
        if (way == Tile.SIDEWALK || way == Tile.PLAZA) return FLAGS[Math.clamp((int) (shade * FLAGS.length), 0, FLAGS.length - 1)];
        return ASPHALT[shade < 0.24 ? 0 : shade < 0.7 ? 1 : 2];
    }

    // The far view -------------------------------------------------------------------------------

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level;
        if (v > 64) return;
        if (v <= 4) { near(v, x0, y0, z0, height, out); return; }
        Tile t = towns.tile(v == 8 ? 1 : 2, x0, z0);
        if (t.level < 0 || t.who == null && t.deck == null && t.wreck == null) return;
        int px = 1 << 2 * t.level;
        if (t.deck != null) spans(t, v, x0, y0, z0, height, out);
        if (t.wreck != null) for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
            double x = x0 + (vx + 0.5) * v, z = z0 + (vz + 0.5) * v;
            Wreck k = t.wreck(t.at((int) x, (int) z));
            if (k != null) for (Wreck.Length l : k.lengths) {
                double[] in = l.span(x, z, 0);
                if (in == null) continue;
                Palette p = k.tower.palette;
                for (int vy = Math.max(0, Math.floorDiv((int) Math.max(in[0], k.tower.base - 20) - y0 + v / 2, v)); vy < height; vy++) {
                    double y = y0 + (vy + 0.5) * v;
                    if (y > in[1]) break;
                    double f = l.f(x, y, z), s = l.s(x, y, z), h = l.h(x, y, z), q = noise.hash(x0 + vx + 31L * vy, z0 + vz, 197);
                    if (l.front - f > k.left(f, s, h, l, noise)) continue;
                    // Bands of floors, which show which way it has turned.
                    boolean band = Math.floorMod((int) Math.floor(h / Math.max(v, 4)), 2) == 0;
                    if (q > 0.97 || !band && q > 0.8) continue;
                    out.set(vx, vy, vz, band ? !p.curtain() && k.tower.skin < 0.6 ? p.wall()[0] : p.frame() : SHADE);
                }
            }
        }
        if (t.who == null) return;
        // The tallest thing within a voxel stands for it, where buildings cover at least half. One voxel more on each side.
        Building[] stand = new Building[18 * 18];
        for (int gz = 0; gz < 18; gz++) for (int gx = 0; gx < 18; gx++) {
            Building b = null;
            int found = 0, n = 0;
            for (int dz = px / 2; dz < Math.max(v, px / 2 + 1); dz += px) for (int dx = px / 2; dx < Math.max(v, px / 2 + 1); dx += px) {
                int cx = x0 + (gx - 1) * v + dx - t.x0, cz = z0 + (gz - 1) * v + dz - t.z0;
                n++;
                if (cx < 0 || cz < 0 || cx >= Tile.SIZE * px || cz >= Tile.SIZE * px) continue;
                Building one = t.building(cz / px * Tile.SIZE + cx / px);
                if (one != null) { found++; if (b == null || one.height > b.height) b = one; }
            }
            if (found * 2 >= n) stand[gz * 18 + gx] = b;
        }
        for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
            int at = (vz + 1) * 18 + vx + 1;
            Building b = stand[at];
            if (b == null || b.state != Building.State.FRAME && v > 8 || b.state == Building.State.FOOTINGS) continue;
            int gx = Math.floorDiv(x0, v) + vx, gz = Math.floorDiv(z0, v) + vz;
            double x = x0 + (vx + 0.5) * v, z = z0 + (vz + 0.5) * v, u = b.u(x, z), w = b.v(x, z);
            boolean frame = b.whole.state == Building.State.FRAME;
            double tall = frame ? b.post((int) Math.rint(u / b.bay), (int) Math.rint(w / b.bay)) * b.storey : b.height * (b.state == Building.State.WALLS ? 0.4 : 0.9);
            if (b.slumped) tall = Math.max(tall, mound(b, (int) x, (int) z));
            Wreck k = t.wreck(t.at((int) x, (int) z));
            if (k != null && k.swept() && !k.is(b)) for (Wreck.Length l : k.lengths) { double[] in = l.span(x, z, 2); if (in != null) tall = Math.min(tall, in[0] - b.base); }
            if (tall < v * 0.5) continue;
            int bottom = Math.floorDiv(b.base + 1 - y0, v), last = Math.floorDiv(b.base + (int) (tall - 0.5 * v) - y0, v);
            // Which way the outer wall faces here, and how far up a lower neighbour hides it.
            double sideX = Math.min(roof(stand[at - 1], b), roof(stand[at + 1], b)), sideZ = Math.min(roof(stand[at - 18], b), roof(stand[at + 18], b));
            int along = sideX <= sideZ ? gz : gx, style = (int) (b.whole.roll(57) * 3);
            boolean corner = sideX < tall && sideZ < tall, green = creeps(b, x, z);
            BlockState mantle = green ? mantle(b) : null;
            Palette p = b.palette;
            for (int vy = Math.max(0, bottom); vy <= Math.min(height - 1, last); vy++) {
                int gy = Math.floorDiv(y0, v) + vy;
                double q = noise.hash(b.key + gx * 31L, 57L * gz + gy, 110), r = (vy + 0.5) * v + y0 - b.base, up = Math.min(1, r / tall), thin = 0.3 * b.wear + 0.5 * up * up;
                BlockState s;
                if (b.whole.hold != null && r <= b.whole.hold.high) { s = b.whole.hold.afar((int) x, (int) (r + b.base), (int) z, (int) r, along); out.set(vx, vy, vz, s == null ? SHADE : s); continue; }
                if (!frame) s = q < 0.12 ? null : q > 0.8 ? p.worn() : p.wall()[0];
                else if (r < Math.min(sideX, sideZ)) s = q < 0.15 + thin ? null : SHADE;
                else {
                    // Piers and bands of wall with dark floors between them, as the windows of this building run; daylight shows
                    // through more and more towards the top.
                    double held = noise.hash(b.key + (along >> 2), gy >> 1, 113);
                    boolean solid = corner || (p.curtain() ? (along & 1) == 0 : style == 0 ? noise.hash(b.key + along, gy, 114) < 0.5 : style == 1 ? (gy & 1) == 0 : (along & 1) == 0);
                    boolean skin = !p.curtain() && held < 0.95 * (1.12 - b.skin);
                    if (solid) s = q > 0.98 - 0.25 * up * up * up ? null : skin ? p.wall()[0] : p.frame();
                    else s = q < 0.2 + thin ? null : skin && q > 0.8 ? p.worn() : SHADE;
                    if (s != null && green && noise.even(x + z, r, 14, 77) < 0.6) s = mantle;
                }
                if (s != null && s != SHADE && s != mantle) { s = weather(s, b, (int) x, (int) (r + b.base), (int) z); if (s == null) s = CRACKED; }
                if (s != null) out.set(vx, vy, vz, s);
            }
        }
    }

    /** How high a neighbour hides a building's wall. */
    private static double roof(Building o, Building b) { return o == null ? 0 : o == b || o.height >= b.height - 1 ? 1e9 : o.height; }

    /** Whether creepers hang on an outer wall here. */
    private boolean creeps(Building b, double x, double z) { return noise.even(x + 0.5 * z, z, 9, 76) <= creep(b); }

    /** Share of an outer wall under creepers. */
    private static double creep(Building b) { return b.growth * (0.05 + 0.5 * b.decay.climbers()); }

    /** Bridges from afar. Decks and cables are thinner than a voxel and would be lost, so they are drawn as lines. */
    private void spans(Tile t, int v, int x0, int y0, int z0, int height, Built.Voxels out) {
        int px = 1 << 2 * t.level, half = px / 2;
        for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
            int deck = Short.MIN_VALUE, rope = Short.MIN_VALUE, leg = Short.MIN_VALUE, whole = 0, n = 0, foot = 0;
            boolean steel = false;
            for (int dz = half; dz < Math.max(v, half + 1); dz += px) for (int dx = half; dx < Math.max(v, half + 1); dx += px) {
                int at = t.at(x0 + vx * v + dx, z0 + vz * v + dz), y = t.deck[at];
                n++;
                if (y == Short.MIN_VALUE) continue;
                int bits = t.span[at], top = y + (bits >> Towns.HIGH);
                if ((bits & Towns.GAP) == 0) { whole++; deck = Math.max(deck, y); }
                if ((bits & Towns.CABLE) != 0) rope = Math.max(rope, top);
                if ((bits & Towns.LEG) != 0) { leg = Math.max(leg, top); foot = y; }
                steel |= (bits & Towns.STEEL) != 0;
            }
            if (deck == Short.MIN_VALUE && rope == Short.MIN_VALUE && leg == Short.MIN_VALUE) continue;
            int x = x0 + vx * v + v / 2, z = z0 + vz * v + v / 2, ground = (int) Math.floor(land.ground(Math.max(1, t.level), x, z));
            BlockState body = steel ? STEEL : SMOOTH;
            if (whole * 4 >= n && deck > ground) put(out, vx, Math.floorDiv(deck - y0, v), vz, height, body);
            if (rope != Short.MIN_VALUE && v <= 8) put(out, vx, Math.floorDiv(rope - y0, v), vz, height, body);
            if (leg != Short.MIN_VALUE && leg - foot > v) for (int vy = Math.max(0, Math.floorDiv(ground + 1 - y0, v)); vy <= Math.floorDiv(leg - y0, v); vy++) put(out, vx, vy, vz, height, body);
        }
    }

    private static void put(Built.Voxels out, int vx, int vy, int vz, int height, BlockState s) { if (vy >= 0 && vy < height) out.set(vx, vy, vz, s); }

    private void near(int v, int x0, int y0, int z0, int height, Built.Voxels out) {
        Tile t = towns.tile(0, x0, z0);
        if (t.level < 0 || t.who == null && t.deck == null && t.wreck == null) return;
        if (t.deck != null) spans(t, v, x0, y0, z0, height, out);
        BlockState[] column = new BlockState[16];
        for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
            int x = x0 + vx * v + v / 2, z = z0 + vz * v + v / 2, at = t.at(x, z), top = top(t, at);
            if (top == NOTHING) continue;
            Building b = t.building(at);
            boolean green = b != null && t.edge != null && t.edge[at] >= 0 && t.edge[at] < 2 * v && creeps(b, x, z);
            Wreck over = t.wreck(at);
            int low = t.deck != null && t.deck[at] != Short.MIN_VALUE ? y0 : over != null ? over.tower.base - 40 : (b != null ? b.base : t.buildings[t.near[at] - 1].base) - 4;
            for (int c = Math.max(0, Math.floorDiv(low - y0, 16)); c <= Math.floorDiv(top - y0, 16) && c * 16 < height * v; c++) {
                Arrays.fill(column, null);
                column(t, x, z, y0 + c * 16, v, column);
                for (int k = 0; k < 16 / v; k++) {
                    BlockState best = null;
                    int solid = 0;
                    for (int n = k * v; n < k * v + v; n++) if (column[n] != null && !column[n].isAir()) {
                        solid++;
                        if (best == null || column[n].canOcclude()) best = column[n];
                    }
                    // At 4 m a voxel holds a whole storey: a lone floor fills it only here and there, as shade, or frames turn into blocks.
                    if (green && best != null && best != b.palette.frame() && noise.even(x + z, y0 + c * 16 + k * v, 7, 77) < 0.75) best = mantle(b);
                    if (best != null && best.canOcclude() && (b == null || y0 + c * 16 + k * v + v - 1 > b.base) && (solid * 2 > v || v < 4 || noise.hash(x + 31L * (y0 + c * 16 + k * v), z, 111) < 0.45)) out.set(vx, c * 16 / v + k, vz, b != null && v >= 4 && solid * 2 <= v && best != MOSS ? SHADE : best);
                }
            }
        }
    }
}
