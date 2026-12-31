package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Patches of glow lichen on the walls and vaults of a station, the only light down there: enough to tell a platform's edge
 * and the ways up, with dark between them. Every station has its own number of patches, places and sizes. It grows last,
 * on whole blocks only, and never on a floor.
 */
final class Glow {
    private static final BlockState LICHEN = Blocks.GLOW_LICHEN.defaultBlockState();

    private final Drawing d;
    private final Station st;
    private final Noise noise;
    private int count;

    private Glow(Drawing d, Station st, Noise noise) { this.d = d; this.st = st; this.noise = noise; }

    static void grow(Drawing d, Station st, Exits exits, Noise noise) {
        Glow g = new Glow(d, st, noise);
        g.hall();
        exits.lit(g);
    }

    private double roll(int salt) { return noise.hash(st.id * 13L + count, salt, 590); }

    private void hall() {
        // How far apart along the platforms, and how much of it: some stations are nearly bare.
        double gap = 8 + 6 * roll(1), rich = 0.55 + 0.4 * roll(2);
        for (int side = -1; side <= 1; side += 2) for (double u = 8 - st.half + gap * roll(3 + side); u < st.half - 8; u += gap * (0.7 + 0.6 * roll(5))) {
            count++;
            if (roll(6) > rich) continue;
            from(st.wx((int) u, side * (st.island ? 3 : 9)), st.bed + Station.PLATFORM + 1 + (int) (3 * roll(7)), st.wz((int) u, side * (st.island ? 3 : 9)), roll(8) < 0.4 ? Direction.UP : st.across(side), 0.9);
        }
        for (Station.Deck k : st.decks) {
            // The stairs between platform and ticket hall can always be found.
            for (int f = 0; f < k.flights().length; f += 2) for (int side = -1; side <= 1; side += 2) {
                if (st.island ? side > 0 : k.flights().length == 4 && (f == 0) != (side > 0)) continue;
                int u = k.flights()[f] - 2 * k.flights()[f + 1], v = st.island ? 0 : side * 10;
                from(st.wx(u, v), st.bed + Station.PLATFORM + 1, st.wz(u, v), Direction.UP, 1);
            }
            for (int n = 0, most = 2 + (int) (3 * roll(9)); n < most; n++) {
                count++;
                int side = roll(10) < 0.5 ? -1 : 1, u = (int) (k.a() + 2 + (k.b() - k.a() - 4) * roll(11)), v = side * (2 + (int) (5 * roll(12)));
                from(st.wx(u, v), st.bed + Station.DECK + 1, st.wz(u, v), roll(13) < 0.4 ? Direction.UP : st.across(side), 1);
            }
        }
    }

    /** A patch where the wall or vault is met on a straight way from an open place; nothing where none is near. */
    void from(int x, int y, int z, Direction way, double thick) {
        count++;
        for (int n = 0; n < 16; n++, x += way.getStepX(), y += way.getStepY(), z += way.getStepZ()) {
            BlockState s = d.get(x, y, z);
            if (s == null) return;
            if (s.isSolidRender()) { patch(x - way.getStepX(), y - way.getStepY(), z - way.getStepZ(), 1.5 + 2 * roll(20), thick); return; }
        }
    }

    private void patch(int x, int y, int z, double r, double thick) {
        int n = (int) Math.ceil(r);
        for (int j = -n; j <= n; j++) for (int k = -n; k <= n; k++) for (int i = -n; i <= n; i++) {
            double e = Math.sqrt(i * i + j * j + k * k) / r;
            int a = x + i, b = y + j, c = z + k;
            if (e >= 1 || !d.open(a, b, c) || noise.hash(a * 31L + b, c, 591) > thick * (1.1 - e)) continue;
            BlockState s = LICHEN;
            boolean any = false;
            for (Direction to : Direction.values()) {
                BlockState on = to == Direction.DOWN ? null : d.get(a + to.getStepX(), b + to.getStepY(), c + to.getStepZ());
                if (on != null && on.isSolidRender()) { s = s.setValue(MultifaceBlock.getFaceProperty(to), true); any = true; }
            }
            if (any) d.set(a, b, c, s);
        }
    }
}
