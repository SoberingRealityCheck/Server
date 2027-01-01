package dev.elysium.earthtest;

import dev.elysium.earth.gen.EarthCastles;
import dev.elysium.earth.gen.EarthGenerator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A fallen domain on a server: -Dearthtest.domain=x,z names its castle (-Delysium.earth.castles=x,z,seed puts one there).
 * Times the arrival at each of its ruins against open country, opens every chest and barrel by hand, and fights one trial
 * spawner of each ruin until it pays out. -Dearthtest.hall=x,z does the same for the hall in a held tower,
 * -Dearthtest.haven=x,z looks at a village where people live, and at how they fare through a day and a night,
 * and -Dearthtest.keep=x,z for the keeps on dams and highway crossings within 600 blocks.
 */
public class DomainTest extends GearTest {
    private static final String KEEP = System.getProperty("earthtest.keep"), HALL = System.getProperty("earthtest.hall", KEEP), HAVEN = System.getProperty("earthtest.haven"), PLACE = System.getProperty("earthtest.domain", HAVEN != null ? HAVEN : HALL);
    /** How far a domain reaches from its castle. */
    private static final int AFIELD = 1200;

    @Override boolean wanted() { return PLACE != null; }

    record Find(EarthCastles.Spot ruin, String kind, String table) {}

    final Map<BlockPos, Find> boxes = new LinkedHashMap<>(), spawners = new LinkedHashMap<>();

    /** Milliseconds until the cubes round a place are there, and the longest tick meanwhile. */
    long[] arrive(BlockPos pos) {
        worst = 0;
        long start = System.nanoTime();
        on(() -> player.teleportTo(level(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, Set.of(), 0, 0, true));
        boolean there = until(1200, () -> cubes().readyAround(pos));
        return new long[]{there ? (System.nanoTime() - start) / 1_000_000 : -1, worst};
    }

    /** Notes the boxes and trial spawners of a ruin that are loaded now. */
    void look(EarthCastles.Spot ruin) {
        on(() -> {
            cubes().cubes().forEach(cube -> cube.blockEntities().forEach((pos, entity) -> {
                if (Math.abs(pos.getX() - ruin.x()) > ruin.wide() || Math.abs(pos.getZ() - ruin.z()) > ruin.wide()) return;
                String id = id(entity.getBlockState().getBlock());
                boolean box = id.endsWith("chest") || id.endsWith("barrel");
                if (!box && !id.endsWith("trial_spawner")) return;
                String table = box ? entity.saveWithoutMetadata(level().registryAccess()).getStringOr("LootTable", "no table") : "";
                if (id.endsWith("barrel") && table.equals("no table")) return; // a cooper's or a brewer's own, empty
                (box ? boxes : spawners).putIfAbsent(pos.immutable(), new Find(ruin, id, table));
            }));
            return null;
        });
    }

    void open(BlockPos box, Map<String, int[]> kinds) {
        goTo(box);
        until(400, () -> cubes().readyAround(box) && level().isPositionEntityTicking(box));
        Find found = boxes.get(box);
        run("gamemode survival");
        // The pack swaps a chest for one with loot for each player, and a click may fall just then.
        for (int n = 0; n < 3 && on(() -> player.containerMenu == player.inventoryMenu); n++) { useOn(box); ticks(5); }
        int items = on(() -> player.containerMenu == player.inventoryMenu ? -1 : (int) player.containerMenu.slots.stream().limit(27).filter(s -> s.hasItem()).count());
        // Silver Bullion: 2 to 4 in a hoard the dead keep, one in some of the others.
        int silver = on(() -> player.containerMenu == player.inventoryMenu ? 0 : player.containerMenu.slots.stream().limit(27).map(s -> s.getItem()).filter(i -> i.is(net.minecraft.world.item.Items.PRISMARINE_CRYSTALS)).mapToInt(i -> i.getCount()).sum());
        on(() -> { player.closeContainer(); return null; });
        run("gamemode spectator");
        if (found.table.endsWith("/hoard") || found.table.endsWith("/quiet_hoard")) check(found.ruin.kind() + " " + found.table + " holds its silver", found.table.endsWith("quiet_hoard") ? silver <= 1 : silver >= 2 && silver <= 4, silver);
        else if (silver > 0) check(found.table + " holds no silver", false, silver);
        int[] sum = kinds.computeIfAbsent(found.ruin.kind() + ": " + found.kind + " " + found.table, k -> new int[4]);
        sum[0]++;
        if (items < 0) sum[1]++; else if (items == 0) sum[2]++; else sum[3] += items;
    }

    /** Whether nothing stands between a spawner and the eyes of someone there: it only wakes for who it sees. */
    private boolean sees(BlockPos feet, BlockPos spawner) {
        var hit = level().clip(new net.minecraft.world.level.ClipContext(net.minecraft.world.phys.Vec3.atBottomCenterOf(feet).add(0, 1.62, 0), net.minecraft.world.phys.Vec3.atCenterOf(spawner),
                net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getBlockPos().equals(spawner) || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** The blocks next to a place, layer by layer from below. */
    private String around(BlockPos at) {
        StringBuilder all = new StringBuilder();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 2, 2))) if (!level().getBlockState(p).isAir()) all.append(p.subtract(at).toShortString()).append(' ').append(id(level().getBlockState(p).getBlock())).append("; ");
        return all.toString();
    }

    /** Somewhere to stand within a few blocks of a spawner, in sight of it. */
    private BlockPos beside(BlockPos spawner) {
        return on(() -> {
            for (int reach = 2; reach <= 5; reach++) for (BlockPos p : BlockPos.betweenClosed(spawner.offset(-reach, -1, -reach), spawner.offset(reach, 1, reach)))
                if (level().getBlockState(p).isAir() && level().getBlockState(p.above()).isAir() && level().getBlockState(p.below()).isSolid()
                        && Math.max(Math.abs(p.getX() - spawner.getX()), Math.abs(p.getZ() - spawner.getZ())) == reach && sees(p, spawner)) return p.immutable();
            return null;
        });
    }

    private TrialSpawnerState state(BlockPos spawner) {
        BlockState there = level().getBlockState(spawner);
        return there.hasProperty(TrialSpawnerBlock.STATE) ? there.getValue(TrialSpawnerBlock.STATE) : null;
    }

    private void fight(BlockPos spawner) {
        String where = spawners.get(spawner).ruin.kind() + " spawner";
        goTo(spawner.above(3));
        until(400, () -> cubes().readyAround(spawner) && level().isPositionEntityTicking(spawner));
        BlockPos feet = beside(spawner);
        check(where + " has a place to stand beside it", feet != null, spawner.toShortString());
        if (feet == null) return;
        goTo(feet);
        run("effect give @s minecraft:resistance 600 4 true");
        run("gamemode survival");
        boolean woke = until(300, () -> state(spawner) == TrialSpawnerState.ACTIVE);
        check(where + " wakes for a player", woke, on(() -> state(spawner)));
        if (!woke) log("   player at " + on(() -> player.position() + " " + player.gameMode() + " health " + player.getHealth() + ", about the spawner: " + around(spawner)));
        Set<String> kinds = new java.util.TreeSet<>();
        int[] fallen = {0};
        boolean paid = woke && until(1600, () -> {
            for (Mob mob : level().getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(spawner).inflate(14)))
                if (mob.isAlive() && mob.tickCount > 20) { kinds.add(mob.getType().toShortString()); fallen[0]++; mob.kill(level()); }
            return state(spawner) == TrialSpawnerState.COOLDOWN;
        });
        List<String> loot = on(() -> level().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(spawner).inflate(8)).stream().map(i -> i.getItem().toString()).distinct().toList());
        check(where + " sends its dead and pays out", paid && fallen[0] > 0, fallen[0] + " of " + kinds + ", on the floor or picked up: " + loot + ", state " + on(() -> state(spawner)));
        run("gamemode spectator");
    }

    /** Faces a player could see in the 128 blocks about a place, which is what drawing it costs, in thousands. */
    long faces(BlockPos middle) {
        BlockPos stop = middle.above(30);
        arrive(stop);
        until(600, () -> { for (int k = 0; k < 9; k++) if (!cubes().readyAround(middle.offset(56 * (k % 3 - 1), 0, 56 * (k / 3 - 1)))) return false; return true; });
        return on(() -> {
            long seen = 0;
            var at = new BlockPos.MutableBlockPos();
            for (int x = middle.getX() - 64; x < middle.getX() + 64; x++) for (int z = middle.getZ() - 64; z < middle.getZ() + 64; z++) {
                int ground = cubes().generator().surfaceY(x, z);
                for (int y = ground - 6; y < Math.max(ground + 40, middle.getY() + 90); y++) {
                    BlockState state = level().getBlockState(at.set(x, y, z));
                    if (state.isAir()) continue;
                    if (!state.isSolidRender() && state.getCollisionShape(level(), at).isEmpty()) { seen += 4; continue; }
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) { BlockState by = level().getBlockState(at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ())); if (!by.isSolidRender()) seen++; }
                }
            }
            return seen / 1000;
        });
    }

    private <T extends net.minecraft.world.entity.Entity> List<T> all(Class<T> kind, EarthCastles.Spot v, int out) {
        return level().getEntitiesOfClass(kind, new net.minecraft.world.phys.AABB(v.x() - out, v.y() - 60, v.z() - out, v.x() + out, v.y() + 90, v.z() + out), e -> e.isAlive());
    }

    /** Those who live in a village: whether they are there, find their work by day and their beds by night, trade, and live to see the morning. */
    private void people(EarthCastles.Spot v) {
        // Where each of the dead that walks inside the wall was first seen, and how it came there.
        Map<UUID, Integer> met = new HashMap<>();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> {
            for (var m : all(net.minecraft.world.entity.monster.Monster.class, v, 60)) {
                if (Math.hypot(m.getX() - v.x(), m.getZ() - v.z()) > 56 || m.getY() < v.y() - 3) continue;
                if (met.putIfAbsent(m.getUUID(), 0) == null) log("   met " + m.getType().toShortString() + " age " + m.tickCount + (m.isBaby() ? " child" : "") + " at " + m.blockPosition().toShortString()
                    + " ground " + cubes().generator().surfaceY(m.getBlockX(), m.getBlockZ()) + " light " + level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, m.blockPosition()) + " on " + id(level().getBlockState(m.blockPosition().below()).getBlock()));
            }
        });
        section("people live there", () -> {
            run("time set day");
            run("gamemode creative");
            BlockPos over = new BlockPos(v.x(), v.y() + 45, v.z());
            on(() -> { player.getAbilities().flying = true; player.onUpdateAbilities(); return null; });
            goTo(over);
            until(600, () -> { for (int k = 0; k < 9; k++) if (!cubes().readyAround(new BlockPos(v.x() + 70 * (k % 3 - 1), v.y(), v.z() + 70 * (k / 3 - 1)))) return false; return true; });
            ticks(100);
            var first = on(() -> all(net.minecraft.world.entity.npc.villager.Villager.class, v, 90));
            Map<String, Integer> work = new TreeMap<>();
            on(() -> { for (var one : first) work.merge(one.isBaby() ? "child" : one.getVillagerData().profession().getRegisteredName(), 1, Integer::sum); return null; });
            check("there are people", first.size() > 8, work);
            check("golems and cats", on(() -> !all(net.minecraft.world.entity.animal.golem.IronGolem.class, v, 90).isEmpty()), on(() -> all(net.minecraft.world.entity.animal.feline.Cat.class, v, 90).size()) + " cats");
            log("   animals in the fields: " + on(() -> { Map<String, Integer> kinds = new TreeMap<>(); for (var a : all(net.minecraft.world.entity.animal.Animal.class, v, 200)) kinds.merge(a.getType().toShortString(), 1, Integer::sum); return kinds; }));
            long workers = on(() -> first.stream().filter(o -> !o.isBaby() && !o.getVillagerData().profession().getRegisteredName().endsWith("none")).count());
            check("each has something to trade", on(() -> first.stream().filter(o -> !o.isBaby() && !o.getVillagerData().profession().getRegisteredName().endsWith("none")).allMatch(o -> !o.getOffers().isEmpty())), workers);
            ticks(1800);
            long at = on(() -> first.stream().filter(o -> o.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE)).count());
            check("most have found their work", at >= 0.7 * workers, at + " of " + workers + "; without: " + on(() -> first.stream().filter(o -> !o.isBaby() && !o.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE)).map(o -> o.getVillagerData().profession().getRegisteredName() + " " + o.blockPosition().toShortString()).toList()));
            log("   points of interest: " + on(() -> { Map<String, Integer> kinds = new TreeMap<>(); level().getPoiManager().getInRange(t -> true, new BlockPos(v.x(), v.y(), v.z()), 90, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY).forEach(p -> kinds.merge(p.getPoiType().getRegisteredName() + (p.hasSpace() ? "" : " taken"), 1, Integer::sum)); return kinds; }));
            for (var d : on(() -> { List<BlockPos> doors = new ArrayList<>(); for (int x = v.x() - 72; x <= v.x() + 72; x++) for (int z = v.z() - 72; z <= v.z() + 72; z++) if (Math.hypot(x - v.x(), z - v.z()) > 52) for (int y = v.y() - 4; y < v.y() + 8; y++) if (level().getBlockState(new BlockPos(x, y, z)).is(net.minecraft.tags.BlockTags.WOODEN_DOORS)) doors.add(new BlockPos(x, y, z)); return doors; })) log("   gate door " + d.toShortString());
            // Where the dead could rise: above ground, by who would notice.
            log("   places without lamplight inside the wall: " + on(() -> {
                Map<String, List<String>> where = new TreeMap<>();
                for (int x = v.x() - 60; x <= v.x() + 60; x++) for (int z = v.z() - 60; z <= v.z() + 60; z++) if (Math.hypot(x - v.x(), z - v.z()) < 50) {
                    int ground = cubes().generator().surfaceY(x, z);
                    for (int y = ground - 1; y < v.y() + 40; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (level().getBlockState(p).isAir() && level().getBlockState(p.below()).isFaceSturdy(level(), p.below(), net.minecraft.core.Direction.UP) && level().getBlockState(p.above()).isAir() && level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p) == 0)
                            where.computeIfAbsent((y <= ground + 2 ? "low " : "high ") + (level().canSeeSky(p) ? "outside" : "roofed"), k -> new ArrayList<>()).add(p.toShortString());
                    }
                }
                StringBuilder said = new StringBuilder();
                where.forEach((k, l) -> { said.append(k).append(' ').append(l.size()).append(" as"); for (int i = 0; i < 5; i++) said.append(" / ").append(l.get(i * l.size() / 5)); said.append("; "); });
                return said.toString();
            }));
            run("time set night");
            ticks(1500);
            long asleep = on(() -> first.stream().filter(o -> o.isSleeping()).count());
            check("most are in bed", asleep >= 0.6 * first.size(), asleep + " of " + first.size() + "; up: " + on(() -> first.stream().filter(o -> !o.isSleeping()).map(o -> o.getVillagerData().profession().getRegisteredName() + (o.isBaby() ? " child " : " ") + o.blockPosition().toShortString() + (o.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME) ? " has a bed" : "")).toList()));
            log("   at bedtime: " + on(() -> first.stream().map(o -> {
                var home = o.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME).orElse(null);
                if (home == null) return "no bed";
                BlockPos b = home.pos();
                var path = o.getNavigation().createPath(b, 1);
                return o.getBrain().getActiveNonCoreActivity().map(Object::toString).orElse("none") + " " + String.format("%.1f", Math.sqrt(o.distanceToSqr(b.getX() + 0.5, b.getY(), b.getZ() + 0.5)))
                    + (o.isSleeping() ? " asleep" : "") + " at " + o.blockPosition().toShortString() + " bed " + b.toShortString() + " " + level().getBlockState(b)
                    + " path " + (path == null ? null : path.canReach() + "/" + path.getNodeCount() + " to " + path.getEndNode().asBlockPos().toShortString())
                    + " walk " + o.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET).map(w -> w.getTarget().currentBlockPosition().toShortString()).orElse(null)
                    + " woken " + o.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LAST_WOKEN).map(w -> level().getGameTime() - w).orElse(null);
            }).collect(java.util.stream.Collectors.joining("\n      ", "\n      ", ""))));
            run("time set midnight");
            ticks(900);
            log("   monsters inside the wall at midnight: " + on(() -> all(net.minecraft.world.entity.monster.Monster.class, v, 55).stream().map(m -> m.getType().toShortString() + " " + m.blockPosition().toShortString()).toList()));
long inside = on(() -> first.stream().filter(o -> !o.isAlive() && Math.hypot(o.getX() - v.x(), o.getZ() - v.z()) < 56).count());
            check("nobody inside the wall died in the night", inside == 0, inside + ", and outside " + on(() -> first.stream().filter(o -> !o.isAlive()).count() - inside));
        });
    }

    @Override void play() {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim());
        player = join("Tester");
        run("gamemode spectator");
        run("difficulty normal");
        List<EarthCastles.Spot> domain = on(() -> {
            EarthGenerator land = (EarthGenerator) cubes().generator();
            if (KEEP != null) {
                List<EarthCastles.Spot> keeps = new ArrayList<>();
                for (int[] k : land.dams().keeps(x - 600, z - 600, x + 600, z + 600)) keeps.add(new EarthCastles.Spot("Dam keep", k[0], k[1], k[2], k[3]));
                for (int[] k : land.crossings().holds(x - 600, z - 600, x + 600, z + 600)) keeps.add(new EarthCastles.Spot("Overpass", k[0], k[1], k[2], 2 * k[3]));
                return keeps;
            }
            int[] hall = HALL == null ? null : land.towns().hall(x, z);
            if (HAVEN != null) return land.castles().spots(x, z, 100).stream().filter(r -> r.kind().equals("WalledVillage")).toList();
            return HALL == null ? land.castles().spots(x, z, AFIELD) : hall == null ? List.of() : List.of(new EarthCastles.Spot("Hall", hall[0], hall[1], hall[2], hall[3]));
        });
        section("the domain is there", () -> {
            check("it has a castle, hall or keep", KEEP != null ? !domain.isEmpty() : domain.stream().anyMatch(r -> r.kind().equals(HAVEN != null ? "WalledVillage" : HALL == null ? "Castle" : "Hall")), domain);
            List<long[]> plain = new ArrayList<>();
            for (int[] by : new int[][]{{-3000, 0}, {3000, 0}, {0, -3000}, {0, 3000}}) plain.add(arrive(ground(x + by[0], z + by[1])));
            log("   open country: ms until there, longest tick " + plain.stream().map(java.util.Arrays::toString).toList());
            for (EarthCastles.Spot ruin : domain) {
                long[] took = arrive(new BlockPos(ruin.x(), ruin.y() + 2, ruin.z()));
                log("   " + ruin.kind() + ": ms until there, longest tick " + java.util.Arrays.toString(took));
                check(ruin.kind() + " arrives", took[0] >= 0, took[0] + " ms");
                int step = 64, out = ruin.wide() / step;
                for (int dy = -16; dy <= 48; dy += 64) for (int i = -out; i <= out; i++) for (int k = -out; k <= out; k++) {
                    arrive(new BlockPos(ruin.x() + i * step, ruin.y() + dy, ruin.z() + k * step));
                    ticks(4);
                    look(ruin);
                }
            }
            if (HALL != null && KEEP == null) for (EarthCastles.Spot hall : domain) for (BlockPos it : on(() -> ((EarthGenerator) cubes().generator()).towns().kept(hall.x(), hall.z()))) {
                arrive(it.above(2));
                look(hall);
                check("what was kept is there", boxes.containsKey(it) || spawners.containsKey(it), it.toShortString() + " " + on(() -> level().getBlockState(it) + " " + level().getBlockEntity(it)));
            }
            for (EarthCastles.Spot ruin : domain)
                log("   " + ruin.kind() + ": " + boxes.values().stream().filter(f -> f.ruin == ruin).count() + " boxes, " + spawners.values().stream().filter(f -> f.ruin == ruin).count() + " spawners");
        });
        if (HAVEN != null) { people(domain.stream().filter(r -> r.kind().equals("WalledVillage")).findFirst().orElseThrow()); }
        section("what it costs to draw", () -> {
            for (int[] by : new int[][]{{-3000, 0}, {3000, 0}, {0, -3000}, {0, 3000}}) log("   open country: " + faces(ground(x + by[0], z + by[1])) + " thousand faces");
            for (EarthCastles.Spot ruin : domain) log("   " + ruin.kind() + ": " + faces(new BlockPos(ruin.x(), ruin.y(), ruin.z())) + " thousand faces");
        });
        section("its chests open filled", () -> {
            check("there are chests or barrels", !boxes.isEmpty(), boxes.size());
            Map<String, int[]> kinds = new TreeMap<>();
            for (BlockPos box : boxes.keySet()) open(box, kinds);
            kinds.forEach((kind, n) -> check(kind, n[1] == 0 && n[2] < n[0], n[0] + " of them: " + n[1] + " did not open, " + n[2] + " empty, " + n[3] + " stacks in the others"));
        });
        if (HAVEN != null) return;
        section("its dead rise", () -> {
            check("there are spawners", !spawners.isEmpty(), spawners.size());
            Map<String, Integer> tried = new TreeMap<>();
            for (BlockPos spawner : spawners.keySet()) if (tried.merge(spawners.get(spawner).ruin.kind(), 1, Integer::sum) <= 2) fight(spawner);
        });
    }
}
