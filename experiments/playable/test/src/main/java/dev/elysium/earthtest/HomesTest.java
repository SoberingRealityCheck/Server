package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.gen.EarthGenerator;
import dev.elysium.earth.gen.Haunts;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * Homes of the machines that live out in the country: -Dearthtest.homes=x,z,reach[,kind];... counts the places of each kind
 * within reach blocks and goes to the nearest one of each. Its machine must come, once, and live there; a restart (run.py
 * --boots reload) must neither lose nor double it. With -Dearthtest.homes.none=true, for land people had seen before the
 * machines came: the same places must have none. Make that land first with -Dearthtest.homes.first=x,y,z;... and other mods.
 */
public final class HomesTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.homes");
    private static final boolean NONE = Boolean.getBoolean("earthtest.homes.none");
    /** x,y,z;... : only go there, before the machines come (run it with -Delysium.earth.machines=0). */
    private static final String FIRST = System.getProperty("earthtest.homes.first");
    private static final Path NOTES = Path.of("homes.txt");
    private static final Map<String, String> LIVES = Map.of("mast", "climber", "water", "dredger", "green", "gardener", "bridge", "lineman", "plain", "colossus");

    @Override boolean wanted() { return PLACES != null; }

    private EarthGenerator land() { return (EarthGenerator) Ground.LEVELS.get(level()); }

    private void enter() {
        player = join("Ranger");
        run("gamemode spectator");
        run("difficulty normal");
        run("gamerule spawn_mobs false");
    }

    private boolean visit(BlockPos pos) {
        goTo(pos.above(3));
        boolean there = until(1600, () -> cubes().readyAround(pos) && level().isPositionEntityTicking(pos));
        check("the place is ready", there, pos.toShortString());
        ticks(160);
        return there;
    }

    private List<Entity> machines(BlockPos at, String kind) {
        return on(() -> level().getEntitiesOfClass(Entity.class, new AABB(at).inflate(kind.equals("plain") ? 90 : 60), e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("elysium_robots:" + LIVES.get(kind))));
    }

    private String about(Entity e) {
        return on(() -> e.blockPosition().toShortString() + (e.isInWall() ? " IN A WALL" : "") + " standing in " + BuiltInRegistries.BLOCK.getKey(level().getBlockState(e.blockPosition()).getBlock()).getPath()
                + " " + e.saveAsPassenger(net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level().registryAccess())));
    }

    /** All places in the squares about a spot, waiting for the map. */
    private List<Haunts.Haunt> list(int x, int z, int reach, String only) {
        List<int[]> left = new ArrayList<>();
        for (int j = Math.floorDiv(z - reach, 2048); j <= Math.floorDiv(z + reach, 2048); j++) for (int i = Math.floorDiv(x - reach, 2048); i <= Math.floorDiv(x + reach, 2048); i++) left.add(new int[]{i, j});
        List<Haunts.Haunt> all = java.util.Collections.synchronizedList(new ArrayList<>());
        int squares = left.size();
        String[] why = {""};
        for (int tries = 0; tries < 60 && !left.isEmpty(); tries++) {
            List<int[]> late = java.util.Collections.synchronizedList(new ArrayList<>());
            left.parallelStream().forEach(b -> { try { all.addAll(land().haunts().find(b[0], b[1])); } catch (RuntimeException later) { why[0] = later.toString(); late.add(b); } });
            left = new ArrayList<>(late);
            if (!left.isEmpty()) ticks(40);
        }
        if (!left.isEmpty()) log("   " + left.size() + " of " + squares + " squares had no map: " + why[0]);
        TreeMap<String, Integer> kinds = new TreeMap<>();
        for (Haunts.Haunt h : all) kinds.merge(h.kind(), 1, Integer::sum);
        log("   " + squares + " squares of 2 km about " + x + " " + z + ": " + kinds);
        for (Haunts.Haunt h : all) log("   " + h);
        all.removeIf(h -> only != null && !only.equals(h.kind()));
        all.sort(Comparator.comparingDouble(h -> Math.hypot(h.x() - x, h.z() - z)));
        return all;
    }

    @Override void play() {
        section("spawn", this::enter);
        if (FIRST != null) {
            for (String place : FIRST.split(";")) section("somebody is at " + place, () -> {
                String[] w = place.split(",");
                visit(new BlockPos(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2])));
                ticks(100);
            });
            section("kept", () -> { run("save-all flush"); ticks(60); });
            return;
        }
        List<String> notes = new ArrayList<>();
        for (String place : PLACES.split(";")) {
            String[] w = place.split(",");
            List<Haunts.Haunt> all = new ArrayList<>();
            section("homes about " + place, () -> {
                goTo(new BlockPos(Integer.parseInt(w[0]), 3000, Integer.parseInt(w[1])));
                all.addAll(list(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]), w.length > 3 ? w[3] : null));
            });
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Haunts.Haunt h : all) if (seen.add(h.kind())) section("a home: " + h, () -> {
                BlockPos at = new BlockPos(h.x(), h.y(), h.z());
                visit(at);
                List<Entity> here = machines(at, h.kind());
                if (NONE) { check("no machine came to a place people knew", here.isEmpty(), here); return; }
                check("its " + LIVES.get(h.kind()) + " is there, once", here.size() == 1, here.size());
                for (Entity e : here) log("   " + about(e));
                ticks(200);
                here = machines(at, h.kind());
                check("it stays", here.size() == 1, here.size());
                for (Entity e : here) { log("   " + about(e)); notes.add(h.kind() + " " + h.x() + " " + h.y() + " " + h.z()); }
            });
        }
        section("things kept", () -> { run("save-all flush"); ticks(40); Files.write(NOTES, notes); log("   a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms"); });
    }

    @Override void reload() {
        if (NONE) { play(); return; }
        section("after a restart", () -> {
            enter();
            for (String n : Files.readAllLines(NOTES)) {
                String[] w = n.split(" ");
                BlockPos at = new BlockPos(Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3]));
                visit(at);
                List<Entity> here = machines(at, w[0]);
                check("the " + LIVES.get(w[0]) + " is neither gone nor doubled", here.size() == 1, here.size());
            }
        });
    }
}
