package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.gen.EarthGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Old radio towers: -Dearthtest.masts=x,z,reach looks at up to three whose place is within reach blocks, among them any
 * that -Delysium.earth.masts puts there. Each must be dead, stay as it is while nobody touches it, and come on the air once
 * its mast is whole, its tubes are new and its shaft turns. Needs Create and elysium_radio.
 *
 * <p>A restart with another -Dchunks3.edition (run.py --boots reload) is an update of the game: the tower must stay.
 *
 * <p>With -Dearthtest.masts.bare=true and x,z where a tower would be: visits the place in a pack without elysium_radio, and
 * after a restart with it (run.py --boots reload) finds the land as it was, with no tower.
 */
public final class MastTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.masts");
    private static final boolean BARE = Boolean.getBoolean("earthtest.masts.bare");
    private static final Path NOTES = Path.of("masts.txt");

    @Override boolean wanted() { return PLACE != null; }

    private EarthGenerator land() { return (EarthGenerator) Ground.LEVELS.get(level()); }
    private static String name(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
    private boolean has(BlockPos at, String what) { return on(() -> level().getBlockState(at)).toString().contains(what); }

    private void enter() {
        player = join("Rigger");
        run("gamemode spectator");
        run("difficulty peaceful");
    }

    private void visit(BlockPos pos) {
        goTo(pos.above(3));
        check("the place is ready", until(1200, () -> cubes().readyAround(pos) && level().isPositionEntityTicking(pos)), pos.toShortString());
        ticks(40);
    }

    private List<BlockPos> about(int x, int z, int reach) {
        for (int tries = 0; tries < 90; tries++) {
            try { return new ArrayList<>(land().masts().about(x - reach, z - reach, x + reach, z + reach)); } catch (RuntimeException later) { ticks(20); }
        }
        return new ArrayList<>();
    }

    /** The names of all blocks about a place, from the bottom up, once all of it is loaded. */
    private List<String> all(BlockPos at, int out, int down, int up) {
        List<String> all = read(at, out, down, up);
        for (int tries = 0; tries < 60 && all.contains("minecraft:void_air"); tries++) { ticks(20); all = read(at, out, down, up); }
        if (all.contains("minecraft:void_air")) throw new IllegalStateException("the land about " + at.toShortString() + " never loaded");
        return all;
    }

    private List<String> read(BlockPos at, int out, int down, int up) {
        return on(() -> {
            List<String> all = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-out, -down, -out), at.offset(out, up, out))) all.add(name(level().getBlockState(p)));
            return all;
        });
    }

    /** What changed between two such lists: how many blocks, and the first of them. */
    private static List<String> changed(List<String> was, List<String> now, int out, int down) {
        List<String> found = new ArrayList<>();
        int side = 2 * out + 1;
        for (int n = 0; n < was.size(); n++) if (!was.get(n).equals(now.get(n)))
            found.add((n % side - out) + "," + (n / side % (was.size() / side / side) - down) + "," + (n / side / (was.size() / side / side) - out) + " " + was.get(n) + ">" + now.get(n));
        return found;
    }
    private static String told(List<String> changed) { return changed.size() + " changed " + changed.subList(0, Math.min(12, changed.size())); }

    private void use(String item, BlockPos at) {
        on(() -> level().getBlockState(at).useItemOn(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item))), level(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false)));
    }
    private String holds(BlockPos at) { return on(() -> { var e = level().getBlockEntity(at); return e == null ? "nothing" : e.saveWithoutMetadata(level().registryAccess()).toString(); }); }

    @Override void play() {
        section("spawn", this::enter);
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim());
        List<String> notes = new ArrayList<>();
        if (BARE) section("a place without a tower", () -> {
            goTo(new BlockPos(x, 3000, z));
            BlockPos ground = new BlockPos(x, land().surfaceY(x, z), z);
            visit(ground);
            check("no tower stands there", !has(ground.above(2), "elysium_radio"), name(at(ground.above(2))));
            notes.add(ground.getX() + " " + ground.getY() + " " + ground.getZ() + " " + String.join(",", all(ground, 40, 8, 60)));
        });
        else {
            int reach = Integer.parseInt(at[2].trim());
            List<BlockPos> towers = about(x, z, reach);
            towers.sort(java.util.Comparator.comparingDouble(s -> s.distSqr(new BlockPos(x, s.getY(), z))));
            check("there are towers", !towers.isEmpty(), towers.size() + " within " + reach + ": " + towers.stream().map(BlockPos::toShortString).toList());
            for (BlockPos t : towers.subList(0, Math.min(3, towers.size()))) section("tower at " + t.toShortString(), () -> tower(t, notes));
        }
        section("things kept", () -> { run("save-all flush"); ticks(40); Files.write(NOTES, notes); });
        log("   a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms");
    }

    private void tower(BlockPos t, List<String> notes) {
        visit(t);
        check("a dead transmitter stands in its hut", has(t, "elysium_radio:transmitter") && has(t, "lit=false") && has(t, "tubes=false"), on(() -> level().getBlockState(t)));
        List<BlockPos> gaps = on(() -> land().masts().gaps(t));
        check("part of its mast is gone", !gaps.isEmpty() && has(t.above(), "rusted_antenna_mast") && gaps.stream().allMatch(g -> on(() -> level().getBlockState(g).isAir())), gaps.size() + " of it");
        BlockPos barrel = on(() -> { for (BlockPos p : BlockPos.betweenClosed(t.offset(-3, -2, -3), t.offset(3, 1, 3))) if (name(level().getBlockState(p)).endsWith(":barrel")) return p.immutable(); return null; });
        check("a barrel stands by it", barrel != null && holds(barrel).contains("elysium_radio:chests/tower"), barrel == null ? on(() -> { List<String> all = new ArrayList<>(); for (BlockPos p : BlockPos.betweenClosed(t.offset(-3, -1, -3), t.offset(3, -1, 3))) all.add(name(level().getBlockState(p)).replace("minecraft:", "")); return all; }) : holds(barrel));
        List<String> before = all(t, 30, 6, 60);
        ticks(200);
        int loose = on(() -> level().getEntitiesOfClass(ItemEntity.class, new AABB(t).inflate(32, 110, 32)).size());
        List<String> moved = changed(before, all(t, 30, 6, 60), 30, 6);
        check("nothing falls apart by itself", moved.isEmpty() && loose == 0, loose + " loose, " + told(moved));
        // Up from the foot, each segment goes to the lowest gap.
        for (int n = 0; n < gaps.size(); n++) use("elysium_radio:antenna_mast", t.above());
        check("the mast can be mended from its foot", gaps.stream().allMatch(g -> has(g, "antenna_mast")), gaps.size());
        use("create:electron_tube", t);
        check("so can its tubes", has(t, "tubes=true"), "");
        ticks(60);
        check("it stays off while nothing turns it", has(t, "lit=false"), "");
        Direction door = on(() -> level().getBlockState(t).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING));
        BlockPos behind = t.relative(door.getOpposite());
        run("setblock " + behind.getX() + " " + behind.getY() + " " + behind.getZ() + " create:creative_motor[facing=" + door.getName() + "]{ScrollValue:32}");
        check("turned, it goes on the air", until(300, () -> level().getBlockState(t).toString().contains("lit=true")), holds(t));
        check("it knows the height of the land about it", until(400, () -> holds(t).contains("Around")), holds(t));
        notes.add(t.getX() + " " + t.getY() + " " + t.getZ() + " " + String.join(",", all(t, 30, 6, 60)));
    }

    @Override void reload() {
        section("spawn", this::enter);
        section("after the restart", () -> {
            for (String note : Files.readAllLines(NOTES)) {
                String[] w = note.split(" ");
                BlockPos s = new BlockPos(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                visit(s);
                if (!BARE) {
                    check("the tower is still on the air", has(s, "lit=true"), s.toShortString());
                    check("the generator still knows it", about(s.getX(), s.getZ(), 200).contains(s), about(s.getX(), s.getZ(), 200));
                    log("   " + told(changed(List.of(w[3].split(",")), all(s, 30, 6, 60), 30, 6))); continue; }
                check("the mod is here now", BuiltInRegistries.BLOCK.containsKey(Identifier.parse("elysium_radio:transmitter")), "");
                List<BlockPos> come = about(s.getX(), s.getZ(), 200);
                List<String> now = all(s, 40, 8, 60);
                check("no tower has come to visited land", come.isEmpty() && now.stream().noneMatch(n -> n.startsWith("elysium_radio")), come);
                List<String> moved = changed(List.of(w[3].split(",")), now, 40, 8);
                check("the land is as it was", moved.isEmpty(), told(moved));
            }
        });
    }
}
