package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * What the after age built along the top of something older, a dam or a bridge: a street between two gatehouses, with
 * houses in a row. Measured along the street (s) and across it (n).
 */
abstract class Perched extends Ruin {
    /** Which house it was, by what stands in it. */
    protected enum Craft { HOME, SMITH, FISHER, WEAVER, BREWER, GUARD, STORE, INN, TOLL, SADDLER }
    protected record House(double from, double wide, double deep, int storeys, double whole, double door, Craft craft) {}

    protected static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState(), LOG = Blocks.DARK_OAK_WOOD.defaultBlockState(), TILE = Blocks.DEEPSLATE_TILES.defaultBlockState(), TILE_WORN = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(),
            PANE = named("light_gray_stained_glass"), BARS = Blocks.IRON_BARS.defaultBlockState(), BOARD = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), HEARTH = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false);
    /** Blocks of clear way along the street, and the clear height of its gates. */
    protected static final double WAY = 4.4;

    /** The middle of the street, how far along its gates stand, and how each of their towers has fared. */
    protected double road;
    protected double[] gates;
    protected double gateRadius;
    protected int gateTop;
    protected final boolean[] gateRoofed = new boolean[4];
    protected final double[] gateLoss = new double[4];

    Perched(int x, int z, int wide, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) { super(x, z, wide, seed, gloom, noise, decay, land); }

    /** Where a place along and across lies in the world, x and z first. */
    protected abstract double[] point(double s, double n);

    /** One house of the row: stone below, timber and plaster above, its gable to the street and another over the drop. */
    protected void house(Masonry pile, House h, int px, int pz, double u, double v, double deep, int deck) {
        BlockState infill = decay.dust() > 0.45 ? Blocks.PACKED_MUD.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
        double off = h.wide() / 2 - Math.abs(u - h.wide() / 2);
        int eaves = 4 * h.storeys() + 1;
        double roof = eaves + off * 1.35, ridge = eaves + h.wide() / 2 * 1.35, stands = ridge * (h.whole() * 1.5 - 0.05 + 0.75 * (noise.even(px, pz, 8, 710) - 0.35)) + noise.at(px, pz, 2, 711);
        boolean party = off < 1, front = v < 1.05, back = v > deep - 1.05;
        for (int k = 1; k <= roof + 1; k++) {
            int y = deck + k;
            BlockState state = AIR;
            boolean over = k > 4 && Math.floorMod(k, 4) == 0 || k == 4;
            if (front || back || party && k <= eaves) {
                boolean post = off < 1.6 || Math.abs(u - h.wide() / 2) < 0.5 && k > eaves;
                state = k <= 4 ? wall(px, y, pz, 4) : over || post ? LOG : infill;
                if (!party && k <= eaves) {
                    int in = Math.floorMod(k, 4);
                    if ((in == 2 || in == 3) && Math.abs(Math.abs(u - h.wide() / 2) - h.wide() / 4) < 0.9) state = AIR;
                }
                if (front && Math.abs(u - h.door()) < 1.05 && k <= 3) state = AIR;
            } else if (over && k < eaves && noise.even(px, pz, 5, 433) < 0.35 + 0.6 * h.whole()) state = PLANKS;
            if (k > roof - 0.4 && k <= roof + 1) state = noise.even(px, pz, 6, 713) < h.whole() * 1.1 - 0.15 ? noise.hash(px * 5 + y, pz, 414) < 0.2 ? TILE_WORN : TILE : front || back ? state : AIR;
            if (k > stands && k > 1) state = AIR;
            pile.put(px, y, pz, state);
        }
        if (k1(front, back, party) && h.whole() < 0.35 && noise.even(px, pz, 3, 434) > 0.62) pile.put(px, deck + 1, pz, worn(px, deck + 1, pz));
    }
    protected static boolean k1(boolean front, boolean back, boolean party) { return !front && !back && !party; }

    /** A stair that winds up against the inside of a round wall, a storey to each turn: what is there, or null. @param h over the lowest tread */
    protected BlockState winding(int px, int y, int pz, double d, double turn, double inner, int rise, int h) {
        if (d <= inner - 2.2 || h < 0) return null;
        double mine = turn / (2 * Math.PI) * rise, at = mine + Math.floor((h - mine + 1) / rise) * rise;
        if (h != Math.floor(at)) return null;
        return at - Math.floor(at) >= 0.5 ? trim(px, y, pz) : slab(px, y, pz);
    }
    protected static double turned(double angle) { return Math.floorMod((long) (angle * 100000), 628318L) / 100000.0; }

    /** Two round towers and an arch between them, across the way at one end. */
    protected void gate(Masonry pile, int g, int px, int pz, double s, double n, int deck, int ground) {
        double ds = s - gates[g];
        for (int k = 0; k < 2; k++) {
            double dn = n - road - (k == 0 ? -1 : 1) * (WAY / 2 + gateRadius - 0.6), d = Math.hypot(ds, dn);
            if (d > gateRadius + 2.4) continue;
            int id = 2 * g + k, roof = deck + gateTop + (id * 5 & 3), cone = (int) (gateRadius * 2.2), slot = Math.floorMod((int) Math.floor((Math.atan2(dn, ds) + Math.PI) * gateRadius), 5);
            double cut = gateLoss[id] == 0 ? 1e9 : roof + 3 - gateLoss[id] * (1 + 0.8 * ds / gateRadius) + 2 * noise.at(px, pz, 3, 412);
            for (int y = Math.max(ground, deck - 60); y <= roof + cone && y <= cut; y++) {
                int up = y - roof;
                BlockState state = null;
                if (up <= 0) {
                    double face = gateRadius + (up > -4 ? 1.2 : Math.clamp((deck - 2 - y) * 0.12, 0, 1.6));
                    if (d <= face) {
                        state = up == 0 || up == -4 ? trim(px, y, pz) : wall(px, y, pz, 2);
                        // A guard's room at the way's level, one over it, and slits.
                        int h = y - deck;
                        if (d < gateRadius - 1.5 && h > 0 && up < 0 && Math.floorMod(h, 5) != 0) state = AIR;
                        if (k == 0 ? dn > 0 : dn < 0) if (Math.abs(ds) < 1.1 && h > 0 && h <= 3 && d > gateRadius - 2) state = AIR;
                        if (h > 5 && up < -5 && Math.floorMod(h, 5) > 1 && d > gateRadius - 2 && Math.abs(Math.sin(2 * Math.atan2(dn, ds))) * d < 0.7) state = AIR;
                    }
                } else if (gateRoofed[id]) {
                    double out = (gateRadius + 1.7) * (1 - (up - 1.0) / cone);
                    if (d <= out && d > out - 1.6) state = noise.hash(px * 5 + y, pz, 414) < 0.2 ? TILE_WORN : TILE;
                } else if (up <= 3 && d > gateRadius - 0.3 && d <= gateRadius + 1.2 && (up == 1 || slot < 3)) state = up == 3 ? trim(px, y, pz) : wall(px, y, pz, 1);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
        double w = Math.abs(n - road);
        if (Math.abs(ds) > 2.6 || w > WAY / 2 + 1.5) return;
        for (int k = 1; k <= 12; k++) {
            boolean open = w < WAY / 2 && k < 4 + 3.5 * Math.pow(1 - w / (WAY / 2), 0.55);
            if (k > 9 && (Math.abs(ds) < 1.6 || k > 10 && Math.floorMod((int) Math.floor(n), 3) == 0)) continue;
            pile.put(px, deck + k, pz, open ? Math.abs(ds) < 0.6 && k > 4 ? BARS : AIR : k == 9 ? trim(px, deck + k, pz) : wall(px, deck + k, pz, 3));
        }
    }

    protected static double pointed(double t) { return t >= 1 ? 0 : (Math.sqrt(2.56 - (t + 0.6) * (t + 0.6))) / Math.sqrt(2.2); }


    /** Sets something down on a floor at a place along and out, where there is room for it. */
    protected boolean set(Masonry pile, double s, double n, int y, BlockState state) {
        double[] p = point(s, n);
        int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
        BlockState there = pile.get(px, y, pz);
        if (there == null || !there.isAir() || !pile.solid(px, y - 1, pz)) return false;
        pile.put(px, y, pz, state);
        return true;
    }

    /** What stood in a house. */
    protected static BlockState[] goods(Craft craft) {
        return switch (craft) {
            case HOME -> new BlockState[]{HEARTH, Blocks.CRAFTING_TABLE.defaultBlockState(), BOARD, Blocks.FLOWER_POT.defaultBlockState()};
            case SMITH -> new BlockState[]{Blocks.DAMAGED_ANVIL.defaultBlockState(), Blocks.BLAST_FURNACE.defaultBlockState(), Blocks.CAULDRON.defaultBlockState(), Blocks.SMITHING_TABLE.defaultBlockState()};
            case FISHER -> new BlockState[]{Blocks.BARREL.defaultBlockState(), Blocks.BARREL.defaultBlockState(), Blocks.SMOKER.defaultBlockState(), BOARD};
            case WEAVER -> new BlockState[]{Blocks.LOOM.defaultBlockState(), named("white_wool"), named("brown_wool"), BOARD};
            case BREWER -> new BlockState[]{Blocks.CAULDRON.defaultBlockState(), Blocks.CAULDRON.defaultBlockState(), Blocks.BARREL.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState()};
            case GUARD -> new BlockState[]{Blocks.TARGET.defaultBlockState(), Blocks.FLETCHING_TABLE.defaultBlockState(), HEARTH, BOARD};
            case INN -> new BlockState[]{HEARTH, Blocks.BARREL.defaultBlockState(), BOARD, Blocks.SMOKER.defaultBlockState(), Blocks.BARREL.defaultBlockState()};
            case TOLL -> new BlockState[]{Blocks.LECTERN.defaultBlockState(), Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), Blocks.BARREL.defaultBlockState(), Blocks.IRON_BARS.defaultBlockState()};
            case SADDLER -> new BlockState[]{Blocks.CAULDRON.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState(), named("brown_wool"), Blocks.CRAFTING_TABLE.defaultBlockState()};
            case STORE -> new BlockState[]{Blocks.HAY_BLOCK.defaultBlockState(), Blocks.BARREL.defaultBlockState(), Blocks.COMPOSTER.defaultBlockState(), Blocks.BARREL.defaultBlockState()};
        };
    }
}
