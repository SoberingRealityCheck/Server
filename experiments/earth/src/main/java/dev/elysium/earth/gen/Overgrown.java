package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What damp and plants make of something tall the old world left: its paint gone in streaks, dark at the water, turf and moss
 * wherever it lies open to the sky, brush on its head, and vines, Spanish moss and torn cables that hang from it.
 */
final class Overgrown {
    interface Free { boolean at(int x, int z); }

    static final BlockState TUFF = Blocks.TUFF.defaultBlockState(), ANDESITE = Blocks.ANDESITE.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(), MOSSY = Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
            MUD = Blocks.MUD.defaultBlockState(), SAND = Blocks.SAND.defaultBlockState(), MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), TURF = Blocks.GRASS_BLOCK.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(),
            CABLE = Ruin.named("iron_chain");
    /** Spanish moss where the mod that has it is there, its strand and its end; null without. */
    private static final BlockState BEARD = other("spanish_moss_plant"), BEARD_END = ripe(other("spanish_moss"));

    private static BlockState other(String name) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("biomesoplenty", name)).map(net.minecraft.world.level.block.Block::defaultBlockState).orElse(null);
    }
    /** Full grown, so it stays as long as it was made. */
    private static BlockState ripe(BlockState s) {
        var age = net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_25;
        return s != null && s.hasProperty(age) ? s.setValue(age, 25) : s;
    }

    /** Damp takes the paint off: dark to the height the tide and spray reach, then grey in patches and long streaks. Null where the paint holds. */
    BlockState weathered(double px, double y, double pz) {
        long ix = (long) Math.floor(px), iz = (long) Math.floor(pz), iy = (long) Math.floor(y);
        double one = noise.hash(ix * 31 + iy, iz * 17 - iy, 550);
        double over = y - water + 2.5 * (noise.even(px + 3 * pz, y, 4, 551) - 0.5);
        if (over < 1.2) return one < 0.42 ? MOSSY : one < 0.8 ? TUFF : Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        if (over < 4.5) return one < 0.6 ? TUFF : ANDESITE;
        double streak = noise.even(px * 2.3 + pz * 1.7, y / 11, 2.2, 552), patch = noise.even(px + 0.7 * pz, y, 7, 553);
        if (streak < 0.36 * lush) return one < 0.7 ? TUFF : ANDESITE;
        if (patch < 0.72 * lush) return one < 0.14 * (decay.moss() + decay.climbers()) + 0.06 ? MOSSY : one < 0.45 ? ANDESITE : one < 0.7 ? STONE : Blocks.DIORITE.defaultBlockState();
        return null;
    }

    private final Noise noise;
    private final Decay decay;
    /** How green, 0 to 1; the water it stands in, or NaN; which way the wind bends things. */
    private final double lush, water, fall;
    private final long key;

    Overgrown(Noise noise, Decay decay, double lush, double water, double fall, long key) { this.noise = noise; this.decay = decay; this.lush = lush; this.water = water; this.fall = fall; this.key = key; }
    private double roll(int n) { return noise.hash(key, n, 502); }

    /**
     * Whatever lies open to the sky catches dust, then seed: turf and moss along the blades, brush on the head, and strands that hang from both.
     *
     * @param free where strands may hang
     * @param rooted which of its tops brush may grow on; the highest gets it
     */
    void green(Masonry pile, int stand, boolean near, Free free, java.util.function.Predicate<int[]> rooted) {
        java.util.List<int[]> tops = new java.util.ArrayList<>(), unders = new java.util.ArrayList<>();
        pile.each((px, y, pz, state) -> {
            if (y < stand + 3 || !state.isSolidRender()) return;
            if (pile.get(px, y + 1, pz) == null) tops.add(new int[]{px, y, pz});
            if (near && y > stand + 9 && free.at(px, pz) && pile.get(px, y - 1, pz) == null) unders.add(new int[]{px, y, pz});
        });
        // In one order whatever the map gives.
        java.util.Comparator<int[]> order = java.util.Comparator.<int[]>comparingInt(p -> p[0]).thenComparingInt(p -> p[2]).thenComparingInt(p -> p[1]);
        tops.sort(order); unders.sort(order);
        double damp = Math.clamp(0.25 + 0.5 * decay.moss() + 0.5 * decay.climbers(), 0, 1);
        int[] best = null;
        for (int[] p : tops) {
            if ((best == null || p[1] > best[1]) && rooted.test(p)) best = p;
            if (noise.even(p[0] + 0.6 * p[1], p[2] - 0.6 * p[1], 9, 560) > 0.2 + 0.75 * lush || noise.hash(p[0], p[2] * 31L + p[1], 561) > 0.5 + 0.5 * lush) continue;
            boolean moss = noise.even(p[0], p[2] + p[1], 5, 562) < damp;
            pile.put(p[0], p[1], p[2], moss ? MOSS : TURF);
            if (!near) continue;
            double q = noise.hash(p[0] * 7L + p[1], p[2], 563);
            BlockState plant = q < 0.30 ? Blocks.SHORT_GRASS.defaultBlockState() : q < 0.30 + 0.12 * damp ? Blocks.FERN.defaultBlockState() : q < 0.43 && q > 0.41 ? Blocks.OXEYE_DAISY.defaultBlockState()
                    : q > 1 - 0.07 * lush ? LEAF : null;
            if (plant != null) pile.put(p[0], p[1] + 1, p[2], plant);
        }
        if (best != null && roll(150) < 0.15 + 0.6 * lush) bush(pile, best, 1.3 + 2.1 * roll(151) * (0.5 + 0.5 * lush));
        for (int[] p : unders) strand(pile, p, stand);
        // The lightning conductors ran down inside the blades, and the wind has pulled them out.
        for (int k = 0; near && k < 3 && !unders.isEmpty(); k++) if (roll(153 + k) < 0.5) {
            int[] p = unders.get((int) (roll(156 + k) * unders.size()));
            for (int n = 1, l = 3 + (int) (13 * roll(159 + k)); n <= l && p[1] - n > stand + 4 && pile.get(p[0], p[1] - n, p[2]) == null; n++) pile.put(p[0], p[1] - n, p[2], CABLE);
        }
    }

    private static final BlockState LEAF = Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);

    /** Brush that rooted where a bird left it, bent away from the wind. */
    private void bush(Masonry pile, int[] p, double r) {
        int tall = (int) Math.round(r * 0.8), h = (int) Math.ceil(r + 1);
        for (int y = 1; y <= tall; y++) pile.put(p[0], p[1] + y, p[2], Blocks.OAK_LOG.defaultBlockState());
        for (int dy = -1; dy <= h; dy++) for (int dz = -h; dz <= h; dz++) for (int dx = -h; dx <= h; dx++) {
            int px = p[0] + dx, y = p[1] + tall + dy, pz = p[2] + dz;
            double bend = 0.35 * dy, d = Math.hypot(Math.hypot(dx - bend * Math.cos(fall), dz - bend * Math.sin(fall)), 1.4 * dy) + 0.9 * noise.at(px + y, pz, 2, 564);
            if (d < r && y > p[1] && pile.get(px, y, pz) == null) pile.put(px, y, pz, LEAF);
        }
    }

    /** Vines or Spanish moss from the underside of a blade, in clumps, a few of them very long. */
    private void strand(Masonry pile, int[] p, int stand) {
        double clump = noise.even(p[0] + 0.5 * p[1], p[2] + 0.5 * p[1], 6, 565), q = noise.hash(p[0] * 3L + p[1], p[2], 566);
        if (clump > 0.25 + 0.5 * lush || q > 0.10 + 0.34 * lush) return;
        double l = noise.hash(p[0], p[2] * 5L + p[1], 567);
        int length = (int) Math.min(2 + 5 * l + 20 * lush * Math.pow(l, 5), p[1] - stand - 4);
        if (BEARD != null && BEARD_END != null && noise.even(p[0], p[2], 14, 568) < 1.1 * decay.climbers()) {
            // It holds to leaves and bark alone, so a tuft of leaves comes first.
            int n = 1;
            while (n <= length + 1 && pile.get(p[0], p[1] - n, p[2]) == null) n++;
            if (n < 3) return;
            pile.put(p[0], p[1] - 1, p[2], LEAF);
            for (int k = 2; k < n; k++) pile.put(p[0], p[1] - k, p[2], k == n - 1 ? BEARD_END : BEARD);
            return;
        }
        Direction d = Direction.from2DDataValue((int) (4 * noise.hash(p[0], p[2] + 9L * p[1], 569)));
        int px = p[0] + d.getStepX(), pz = p[2] + d.getStepZ();
        BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(d.getOpposite()), true);
        for (int n = 0; n <= length && pile.get(px, p[1] - n, pz) == null; n++) pile.put(px, p[1] - n, pz, vine);
    }

    /** Everything hollow or soft below the water is full of it. */
    static void flood(Masonry made, int level) {
        java.util.List<int[]> wet = new java.util.ArrayList<>();
        made.each((px, y, pz, state) -> { if (y <= level && !state.isSolidRender()) wet.add(new int[]{px, y, pz}); });
        for (int[] p : wet) { BlockState s = made.get(p[0], p[1], p[2]); made.put(p[0], p[1], p[2], s.is(Blocks.LADDER) ? s.setValue(LadderBlock.WATERLOGGED, true) : WATER); }
    }
}
