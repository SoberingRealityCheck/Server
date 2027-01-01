import dev.elysium.walkers.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Odd bodies for the solver, each facing south with its soles on y = at.y. Every builder gives back its connector. */
public final class Zoo {
    static final List<String> ALL = List.of("hopper", "biped", "turret", "insect", "ball", "arm");
    private final ServerLevel w; private BlockPos at;
    private Zoo(ServerLevel w, BlockPos at) { this.w = w; this.at = at; }

    static BlockState b(String n) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(n)).defaultBlockState(); }
    static final BlockState HULL = b("waxed_exposed_cut_copper"), PLATE = b("waxed_weathered_cut_copper"), IRON = b("iron_block"), LOG = b("stripped_spruce_log"), PLANK = b("spruce_planks"), DARK = b("polished_deepslate"), JOINT = ElysiumWalkers.JOINT.defaultBlockState();

    static BlockPos build(ServerLevel w, BlockPos at, String kind, long seed) {
        Zoo z = new Zoo(w, at);
        return switch (kind) { case "hopper" -> z.hopper(); case "biped" -> z.biped(0); case "longbiped" -> z.biped(4); case "turret" -> z.turret(); case "insect" -> z.insect(3); case "longinsect" -> z.insect(5); case "ball" -> z.ball(seed); default -> z.arm(); };
    }

    private void set(int x, int y, int z, BlockState s) { w.setBlock(at.offset(x, y, z), s, 3); }
    private BlockPos core(int x, int y, int z) { set(x, y, z, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH)); return at.offset(x, y, z); }
    private void seat(int x, int y, int z) { set(x, y, z, ElysiumWalkers.CONTROLS.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)); }
    private void foot(int x, int z, int size) { set(x, 0, z, ElysiumWalkers.FEET[size].defaultBlockState()); }
    /** A round slab or, with {@code tall}, a ball cut to those layers. */
    private void round(double r, int from, int to, double middle, double squash, BlockState s) {
        int n = (int) Math.ceil(r);
        for (int y = from; y <= to; y++) for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) if (x * x + z * z + (y - middle) * (y - middle) * squash <= r * r) set(x, y, z, s);
    }

    /** One springy leg under a round cabin. */
    private BlockPos hopper() {
        foot(0, 0, 2);
        set(0, 1, 0, IRON); set(0, 2, 0, LOG); set(0, 3, 0, JOINT); set(0, 4, 0, IRON); set(0, 5, 0, LOG); set(0, 6, 0, JOINT);
        round(1.5, 7, 7, 7, 0, PLANK); round(2.3, 8, 8, 8, 0, HULL);
        seat(0, 9, 1);
        for (int x = -1; x <= 1; x++) set(x, 9, -2, PLATE);
        return core(0, 9, -1);
    }

    /** Two legs, a round-shouldered body and two arms that hang and swing. */
    private BlockPos biped(int more) {
        for (int s = -2; s <= 2; s += 4) {
            foot(s, 0, 2);
            for (int y = 1; y <= more / 2; y++) set(s, y, 0, LOG);
            at = at.above(more / 2); set(s, 1, 0, LOG); set(s, 2, 0, IRON); set(s, 3, 0, JOINT); for (int y = 4; y < 4 + more / 2; y++) set(s, y, 0, LOG);
            at = at.above(more / 2); set(s, 4, 0, LOG); set(s, 5, 0, IRON); set(s, 6, 0, JOINT);
            int a = s * 2, shoulder = 9;
            set(s / 2 * 3, shoulder, 0, PLATE);
            set(a, shoulder, 0, JOINT); set(a, shoulder - 1, 0, LOG); set(a, shoulder - 2, 0, IRON); set(a, shoulder - 3, 0, JOINT); set(a, shoulder - 4, 0, LOG); set(a, shoulder - 5, 0, DARK);
            at = at.below(more / 2 * 2);
        }
        at = at.above(more / 2 * 2);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) { set(x, 6, z, PLANK); set(x, 7, z, HULL); }
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) if (Math.abs(x) < 2 || z == 0) set(x, 8, z, HULL);
        for (int x = -2; x <= 2; x++) set(x, 9, 0, HULL);
        seat(0, 9, 1);
        set(-1, 9, -1, PLATE); set(1, 9, -1, PLATE);
        for (int x = -1; x <= 1; x++) set(x, 10, -1, PLATE);
        return core(0, 9, -1);
    }

    /** Three legs, and a gun that turns on top. */
    private BlockPos turret() {
        int[][] hip = {{0, 3}, {3, -2}, {-3, -2}};
        round(2.5, 6, 6, 6, 0, PLANK); round(2.9, 7, 7, 7, 0, HULL);
        for (int[] h : hip) {
            int x = h[0], z = h[1];
            foot(x, z, 1);
            set(x, 1, z, LOG); set(x, 2, z, IRON); set(x, 3, z, JOINT); set(x, 4, z, LOG); set(x, 5, z, IRON); set(x, 6, z, JOINT);
        }
        set(1, 7, -2, HULL); set(-1, 7, -2, HULL); set(2, 6, -2, PLANK); set(-2, 6, -2, PLANK); set(2, 7, -2, HULL); set(-2, 7, -2, HULL);
        seat(0, 8, -2);
        set(0, 8, 0, JOINT);
        for (int x = -1; x <= 1; x++) set(x, 9, 0, PLATE);
        set(0, 9, -1, IRON);
        for (int z = 1; z <= 4; z++) set(0, 9, z, z == 4 ? DARK : IRON);
        return core(1, 8, 0);
    }

    /** Six legs that go out and up to a high knee, then down. */
    private BlockPos insect(int apart) {
        for (int z = -2 - apart; z <= 1 + apart; z++) { double r = z < -1 ? 2.2 - Math.abs(z + apart) * 0.5 : 1.3; for (int x = -2; x <= 2; x++) if (Math.abs(x) <= r) { set(x, 3, z, z < -1 ? PLATE : HULL); if (Math.abs(x) <= r - 0.7) set(x, 4, z, z < -1 ? HULL : PLATE); } }
        for (int s = -1; s <= 1; s += 2) for (int i = -1; i <= 1; i++) {
            int z = i * apart;
            BlockState bar = IRON;
            if (Math.abs(z) == apart) set(s, 3, z, HULL);
            if (z == -apart) { set(s * 2, 3, z, PLATE); }
            int x0 = z == -apart ? 3 : 2;
            set(s * x0, 3, z, JOINT);
            set(s * (x0 + 1), 3, z, bar); set(s * (x0 + 1), 4, z, LOG); set(s * (x0 + 1), 5, z, LOG); set(s * (x0 + 2), 5, z, bar);
            set(s * (x0 + 3), 5, z, JOINT);
            for (int y = 4; y >= 1; y--) set(s * (x0 + 3), y, z, y % 2 == 0 ? LOG : bar);
            set(s * (x0 + 3), 0, z, ElysiumWalkers.FEET[3].defaultBlockState());
        }
        seat(0, 5, 1);
        return core(0, 5, -1);
    }

    /** A ball with ten legs anywhere on it: each its own height, reach and length. */
    private BlockPos ball(long seed) {
        Random r = new Random(seed);
        round(2.6, 4, 9, 6.5, 1, HULL);
        List<int[]> taken = new ArrayList<>();
        for (int tries = 0; tries < 4000 && taken.size() < 10; tries++) {
            double way = r.nextDouble() * Math.PI * 2, out = 3 + r.nextDouble() * 4.5;
            int x = (int) Math.round(Math.cos(way) * out), z = (int) Math.round(Math.sin(way) * out), hip = 5 + r.nextInt(4), low = r.nextInt(4) == 0 ? 1 : 0;
            if (taken.stream().anyMatch(t -> Math.max(Math.abs(t[0] - x), Math.abs(t[1] - z)) < 2)) continue;
            // a spar from the ball to the hip
            List<int[]> spar = new ArrayList<>();
            double n = Math.hypot(x, z);
            int px = 0, pz = 0; boolean clear = true;
            while (px != x || pz != z) {
                if (Math.abs(x - px) * Math.abs(z) >= Math.abs(z - pz) * Math.abs(x) && px != x) px += Integer.signum(x - px); else if (pz != z) pz += Integer.signum(z - pz); else px += Integer.signum(x - px);
                int fx = px, fz = pz;
                if ((px != x || pz != z) && taken.stream().anyMatch(t -> Math.abs(t[0] - fx) + Math.abs(t[1] - fz) < 2)) clear = false;
                spar.add(new int[]{px, pz});
            }
            for (int[] s : spar) for (int d = 0; d < 4; d++) for (int y = 0; y < 9; y++) if (Math.hypot(s[0], s[1]) > 3 && w.getBlockState(at.offset(s[0], y, s[1]).relative(Direction.from2DDataValue(d))) == LOG) clear = false;
            if (!clear || Math.hypot(x, z) < 2.9) continue;
            taken.add(new int[]{x, z});
            for (int[] s : spar) if ((s[0] != x || s[1] != z) && w.getBlockState(at.offset(s[0], hip, s[1])).isAir()) set(s[0], hip, s[1], PLATE);
            int knee = low + 2 + r.nextInt(Math.max(1, hip - low - 3));
            for (int y = low + 1; y < hip; y++) set(x, y, z, LOG);
            set(x, hip, z, JOINT); set(x, knee, z, JOINT);
            set(x, low, z, ElysiumWalkers.FEET[r.nextInt(2)].defaultBlockState());
        }
        seat(0, 10, 0);
        return core(0, 9, 0);
    }

    /** A block with one long arm, and nothing to stand on but its belly. */
    private BlockPos arm() {
        // A block higher than it will lie, or the land would count as part of it.
        round(2.3, 1, 1, 1, 0, PLANK); round(1.9, 2, 2, 2, 0, HULL);
        seat(0, 3, -1);
        set(0, 3, 1, JOINT);
        set(0, 4, 1, IRON); set(0, 5, 1, LOG); set(0, 6, 1, LOG); set(0, 7, 1, JOINT);
        set(0, 7, 2, LOG); set(0, 7, 3, IRON); set(0, 7, 4, LOG); set(0, 7, 5, DARK);
        return core(0, 2, 0);
    }
}
