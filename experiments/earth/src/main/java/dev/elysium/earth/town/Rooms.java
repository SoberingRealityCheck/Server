package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * What is left inside: walls between rooms, the odd desk or shelf or tank, lift shafts, things hanging from ceilings.
 * Each bay of a building's grid either kept what stood in it or did not, so rooms with something in them come in groups
 * with bare floors between. Nothing here holds loot, glows, or needs a block entity.
 */
final class Rooms {
    static final BlockState CHAIN = Palette.block("iron_chain");
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WEB = Blocks.COBWEB.defaultBlockState(), ROOTS = Blocks.HANGING_ROOTS.defaultBlockState(),
            STEEL = Palette.block("polished_deepslate"), BARS = Palette.block("iron_bars"), BOARD = top("dark_oak_slab"), SHELF = top("spruce_slab"), BUNK = Palette.block("spruce_slab"),
            CHEST_OF_DRAWERS = Palette.block("stripped_dark_oak_wood"), WARDROBE = Palette.block("spruce_planks"), LEG = Palette.block("spruce_fence"), TOP = Palette.block("spruce_pressure_plate"),
            TUB = Palette.block("cauldron"), RUBBLE = Palette.block("cobblestone_slab"), FLOOR = Palette.block("stone_bricks");
    private static final BlockState[] TANK = {Palette.block("oxidized_copper"), Palette.block("weathered_copper"), Palette.block("oxidized_cut_copper")};

    private static BlockState top(String slab) { return Palette.block(slab).setValue(SlabBlock.TYPE, SlabType.TOP); }
    private static BlockState seat(String stairs, int way) { return Palette.block(stairs).setValue(StairBlock.FACING, Direction.from2DDataValue(way & 3)); }
    private static final BlockState[] CHAIRS = {seat("dark_oak_stairs", 0), seat("dark_oak_stairs", 1), seat("dark_oak_stairs", 2), seat("dark_oak_stairs", 3)};
    private static final BlockState[] PEWS = {seat("spruce_stairs", 0), seat("spruce_stairs", 1), seat("spruce_stairs", 2), seat("spruce_stairs", 3)};

    private final Noise noise;

    Rooms(Noise noise) { this.noise = noise; }

    /** Whether the walls round a bay still stand on a floor. Whole suites do, or none of their rooms. */
    boolean walled(Building b, int i, int j, int k) {
        if (b.kind == Building.WORKS || b.kind == Building.CHURCH || b.kind == Building.SHED) return false;
        double keep = 0.62 * (1 - 0.8 * b.wear) * (b.kind == Building.FLATS || b.kind == Building.HOUSE ? 1.35 : 1);
        return noise.even(i + (b.key & 1023), j + 3.7 * k + (b.key >> 10 & 1023), 2.2, 130) < keep;
    }

    /** One block of what stands or hangs in a bay of a storey, m over its floor; null for nothing. {@code ceiling} says that a whole floor spans it. */
    BlockState remains(Building b, double bay, double u, double v, int i, int j, int k, int m, int x, int y, int z, boolean ceiling) {
        int s = b.storey;
        if (ceiling && m >= s - 2) {
            double q = noise.hash(x, z + 131L * k, 131);
            if (q < 0.010 && (m == s - 1 || q < 0.005)) return CHAIN;
            if (m == s - 1 && q > 1 - 0.04 * b.growth) return ROOTS;
        }
        if (m > 4) return null;
        long bayKey = b.key + 389L * i + 8111L * j;
        if (noise.hash(bayKey, k, 132) > 0.62 * (1 - 0.6 * b.wear)) return m == 1 && noise.hash(x, z + 57L * k, 133) < 0.012 ? RUBBLE : null;
        // Turned halfway round in every other bay, so rows do not all face one way.
        boolean turned = noise.hash(bayKey, k, 134) < 0.5;
        double du = u - i * bay, dv = v - j * bay;
        int iu = (int) Math.floor(turned ? dv : du), iv = (int) Math.floor(turned ? du : dv), last = (int) bay - 1;
        double q = noise.hash(x, z + 57L * k, 135);
        if (iu < 1 || iv < 1 || iu > last || iv > last) return ceiling && m == s - 1 && q < 0.02 ? WEB : null;
        int way = (int) (noise.hash(bayKey, k, 136) * 4);
        switch (b.kind) {
            case Building.WORKS, Building.SHED -> {
                double r = Math.hypot(du - bay / 2, dv - bay / 2), size = 1.2 + 1.1 * noise.hash(bayKey, k, 137);
                if (way < 2 && b.kind == Building.WORKS) {
                    int high = 2 + (int) (3 * noise.hash(bayKey, k, 138));
                    return r < size && m <= Math.min(high, s - 1) && (m < high || r < size - 0.6) && q > 0.05 ? TANK[(int) (3 * noise.even(x + z, y, 3, 139))] : null;
                }
                // A machine's bed, or racking.
                if (way == 2) return iv == 2 && m == 1 && q < 0.9 ? STEEL : iv == 2 && m == 2 && q < 0.35 ? BARS : null;
                return iv % 3 == 1 && m <= 3 && q < 0.75 - 0.15 * m ? SHELF : null;
            }
            case Building.SHOP -> { return iv % 3 == 1 && m <= 2 && noise.hash(bayKey + iv, k, 140) < 0.7 && q < 0.95 - 0.25 * m ? SHELF : iv == last && m == 1 && q < 0.3 ? CHEST_OF_DRAWERS : null; }
            case Building.CHURCH -> { return iv % 2 == 0 && m == 1 && q < 0.75 ? PEWS[turned ? 1 : 0] : null; }
            case Building.HOUSE, Building.FLATS -> {
                if (way == 0) return iv == 1 && iu <= 2 && m == 1 ? BUNK : iv == last && iu == 1 && m <= 2 && q < 0.8 ? WARDROBE : null;
                if (way == 1) return iu == 2 && iv == 2 ? m == 1 ? LEG : m == 2 ? TOP : null : m == 1 && iu == 2 && (iv == 1 || iv == 3) && q < 0.6 ? CHAIRS[turned ? iv == 1 ? 3 : 1 : iv == 1 ? 2 : 0] : null;
                if (way == 2) return m == 1 && iv == 1 ? iu == 1 ? TUB : q < 0.6 ? CHEST_OF_DRAWERS : null : null;
                return m == 1 && iv == last && q < 0.4 ? CHAIRS[way] : null;
            }
            default -> {
                // Rows of desks, or a wall of cupboards.
                if (way < 3) return m != 1 ? null : iv % 3 == 2 && iu < last && q < 0.75 ? BOARD : iv % 3 == 0 && iu % 3 == 1 && q < 0.5 ? CHAIRS[turned ? 1 : 0] : null;
                return iv == 1 && m <= 2 && q < 0.85 - 0.2 * m ? CHEST_OF_DRAWERS : null;
            }
        }
    }

    /**
     * The lift shaft behind the stairs of a tall building: open from the lowest cellar to the last floor the stairs reach,
     * with a service ladder, a dangling cable and the car where it stopped. Null outside its walls.
     */
    BlockState lift(Building w, int sx, int sz, int k, int m, int r, int top, int cellars, BlockState wall, boolean backed) {
        int s = w.storey, from = -cellars * s;
        if (r < from || r > top * s) return null;
        if (r == from) return FLOOR;
        if (sz == -3 || sx == 0 || sx == 3) {
            boolean door = sz == -3 && (sx == 1 || sx == 2) && (m == 1 || m == 2);
            return !door ? wall : noise.hash(w.key + 3, k, 141) < 0.45 ? AIR : BARS;
        }
        int car = 1 + (int) (noise.hash(w.key, 5, 142) * (top - 1));
        if (k == car && (m == 0 || m == 3)) return sx == 2 && sz == -1 ? AIR : STEEL;
        if (sx == 2 && sz == -1) return backed && noise.hash(w.key + r, 6, 143) > 0.03 ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH) : AIR;
        return sx == 1 && sz == -2 && r > car * s + 3 ? CHAIN : AIR;
    }
}
