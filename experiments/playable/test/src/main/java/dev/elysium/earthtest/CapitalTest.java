package dev.elysium.earthtest;

import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A kingdom's capital on a server: -Dearthtest.capital=x,y,z names its middle. Wakes every trial spawner and lists who
 * comes, in what and on what; looks into the pen; drops a watcher off its ledge; and opens the mailbox to see a letter fly.
 */
public final class CapitalTest extends GearTest {
    private static final String PLACE = System.getProperty("earthtest.capital");

    @Override boolean wanted() { return PLACE != null; }
    @Override void reload() {}

    private static String kind(Entity e) { return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    private String worn(Mob mob) {
        StringBuilder all = new StringBuilder(kind(mob));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack it = mob.getItemBySlot(slot);
            if (!it.isEmpty()) all.append(' ').append(slot.getName()).append('=').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it.getItem()).getPath()).append(it.isEnchanted() ? "*" : "");
        }
        return all.append(mob.getVehicle() == null ? "" : " riding " + kind(mob.getVehicle())).append(mob.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING) ? " falls slowly" : "").append(" health ").append((int) mob.getMaxHealth()).toString();
    }

    private BlockPos beside(BlockPos spawner) {
        return on(() -> {
            for (int reach = 2; reach <= 6; reach++) for (BlockPos p : BlockPos.betweenClosed(spawner.offset(-reach, -2, -reach), spawner.offset(reach, 2, reach)))
                if (level().getBlockState(p).isAir() && level().getBlockState(p.above()).isAir() && level().getBlockState(p.below()).isSolid()) {
                    var hit = level().clip(new net.minecraft.world.level.ClipContext(Vec3.atBottomCenterOf(p).add(0, 1.62, 0), Vec3.atCenterOf(spawner), net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
                    if (hit.getBlockPos().equals(spawner)) return p.immutable();
                }
            return null;
        });
    }

    @Override void play() {
        String[] p = PLACE.split(",");
        BlockPos middle = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        player = join("Tester");
        run("gamemode spectator");
        run("difficulty normal");
        run("time set noon");
        Map<BlockPos, String> found = new TreeMap<>();
        String kind = on(() -> ((dev.elysium.earth.gen.EarthGenerator) cubes().generator()).capitals().spots(middle.getX(), middle.getZ(), 100)).stream().map(c -> c.kind()).findFirst().orElse("none");
        log("it is " + kind);
        if (kind.equals("none")) {
            // Towns and roads can move one from where the maps alone would put it.
            check("a capital stands there", false, "within 45 km: " + on(() -> ((dev.elysium.earth.gen.EarthGenerator) cubes().generator()).capitals().spots(middle.getX(), middle.getZ(), 45000)));
            return;
        }
        // A whole city is looked over from end to end.
        boolean city = kind.endsWith("City");
        int far = city ? 7 : 2, reach = city ? 340 : 110;
        // Three nations never fell: there it is people one meets, not the dead.
        boolean lives = Set.of("WagonCity", "HearthCity", "TwinCity").contains(kind);
        Set<BlockPos> beds = new HashSet<>(), bells = new HashSet<>();
        for (int i = -far; i <= far; i++) for (int k = -far; k <= far; k++) {
            // A city is round: its corners are only land.
            if (city && Math.hypot(i, k) > 7.6) continue;
            BlockPos at = middle.offset(48 * i, 20, 48 * k);
            goTo(at);
            ticks(5);
            on(() -> { cubes().cubes().forEach(c -> c.blockEntities().forEach((pos, e) -> {
                String id = id(e.getBlockState().getBlock());
                if (id.endsWith("trial_spawner") || id.startsWith("envelope:")) found.putIfAbsent(pos.immutable(), id);
            }));
            // Beds and bells by the game's own list, which villagers go by.
            if (lives) for (var kindOf : List.of(PoiTypes.HOME, PoiTypes.MEETING)) level().getPoiManager().getInRange(b -> b.is(kindOf), at, 60, PoiManager.Occupancy.ANY).forEach(b -> (kindOf == PoiTypes.HOME ? beds : bells).add(b.getPos().immutable()));
            return null; });
        }
        log("found " + found);
        for (var b : on(() -> ((dev.elysium.earth.gen.EarthGenerator) cubes().generator()).buried(middle.getX(), middle.getZ(), city ? 350 : 130))) {
            BlockPos at = new BlockPos(b.x(), b.y(), b.z());
            goTo(at.above(3));
            check("a find of " + b.table() + " lies there", on(() -> id(level().getBlockState(at).getBlock())).contains("suspicious_gravel"), at.toShortString() + " " + on(() -> level().getBlockState(at)));
        }
        // Where nothing lives that carries a rider, as in the lowlands about Kigume, nobody rides.
        if (!Set.of("FlowerCity", "TwinCity", "HearthCity", "LeveeCity", "StarCity", "HollowCity", "VigilCity", "HavenCity", "MirrorCity").contains(kind)) section("the riders", () -> {
            Set<String> who = new HashSet<>();
            goTo(middle.above(40));
            boolean there = until(400, () -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(middle).inflate(reach))) if (m.getVehicle() != null) who.add(worn(m) + " at " + m.blockPosition().subtract(middle).toShortString()); return !who.isEmpty(); });
            check("someone rides on the path", there, who);
            // A wild horse would have thrown its rider by now.
            ticks(600);
            Set<String> still = new HashSet<>();
            on(() -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(middle).inflate(reach))) if (m.getVehicle() != null) still.add(worn(m)); return null; });
            check("and still does half a minute later", !still.isEmpty(), still);
        });
        List<BlockPos> spawners = found.entrySet().stream().filter(e -> e.getValue().endsWith("spawner") && e.getKey().getY() > middle.getY() - 40).map(Map.Entry::getKey).toList(), boxes = found.entrySet().stream().filter(e -> e.getValue().endsWith("mailbox")).map(Map.Entry::getKey).toList();
        if (lives) section("the living", () -> {
            Map<String, Integer> before = new TreeMap<>(), after = new TreeMap<>();
            Set<String> dressed = new HashSet<>();
            Set<UUID> met = new HashSet<>(), left = new HashSet<>();
            for (int round = 0; round < 2; round++) {
                Set<UUID> seen = round == 0 ? met : left;
                Map<String, Integer> count = round == 0 ? before : after;
                for (int i = -4; i <= 4; i++) for (int k = -4; k <= 4; k++) {
                    if (Math.hypot(i, k) > 4.6) continue;
                    goTo(middle.offset(75 * i, 25, 75 * k));
                    ticks(round == 0 ? 40 : 15);
                    on(() -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(60, 60, 60))) if (seen.add(m.getUUID())) {
                        count.merge(kind(m), 1, Integer::sum);
                        if (kind(m).startsWith("guardvillagers")) dressed.add(worn(m));
                        if (m instanceof Villager v && v.getBrain().getMemory(MemoryModuleType.HOME).isPresent()) count.merge("with a bed", 1, Integer::sum);
                        if (m instanceof Villager v && v.getBrain().getMemory(MemoryModuleType.MEETING_POINT).isPresent()) count.merge("who know the bell", 1, Integer::sum);
                    } return null; });
                }
                if (round == 0) { goTo(middle.above(20)); ticks(1200); }
            }
            log("   at first " + before);
            log("   later " + after);
            int folk = before.getOrDefault("minecraft:villager", 0), soldiers = before.getOrDefault("guardvillagers:guard", 0);
            check("people live there", folk >= 20, folk);
            check("with a bed for each", beds.size() >= folk, beds.size() + " beds");
            check("most have made one theirs", after.getOrDefault("with a bed", 0) >= folk / 2, after.getOrDefault("with a bed", 0) + " of " + folk);
            check("a bell to meet at", !bells.isEmpty() && after.getOrDefault("who know the bell", 0) > 0, bells + ", known to " + after.getOrDefault("who know the bell", 0));
            check("soldiers look after them", soldiers >= 6, soldiers);
            check("in the kingdom's colors", dressed.stream().anyMatch(d -> d.contains("chest=")), dressed.stream().limit(6).toList());
            check("golems too", before.getOrDefault("minecraft:iron_golem", 0) >= 2, before);
            check("and a minute later they are well", after.getOrDefault("minecraft:villager", 0) >= 0.9 * folk, after.getOrDefault("minecraft:villager", 0) + " of " + folk);
            check("none of the dead guard it", spawners.isEmpty(), spawners.size());
        });
        else check(city ? "spawners all over the city" : "five trial spawners", city ? spawners.size() >= 14 : spawners.size() == 5, spawners.size());
        if (kind.equals("Almenar")) check("two mailboxes", boxes.size() == 2, boxes);
        if (kind.equals("JarCity")) section("the ring", () -> {
            goTo(middle.above(8));
            Set<String> inward = new HashSet<>(), load = new HashSet<>();
            until(400, () -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(middle).inflate(110, 40, 110))) {
                if (m.isPersistenceRequired() && m.getVehicle() == null && kind(m).endsWith("husk")) inward.add(worn(m));
                if (m instanceof net.minecraft.world.entity.animal.equine.AbstractChestedHorse d && d.hasChest()) load.add(kind(m) + " ridden " + m.isVehicle());
            } return !inward.isEmpty() && !load.isEmpty(); });
            check("wardens stand in the court", !inward.isEmpty(), inward);
            check("a pack animal is on the road", !load.isEmpty(), load);
        });
        if (Set.of("FlowerCity", "HearthCity", "VigilCity", "MirrorCity").contains(kind)) section("the leash", () -> {
            goTo(middle.above(12));
            Set<String> led = new HashSet<>();
            boolean there = until(600, () -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(middle).inflate(130, 50, 130)))
                if (m.isLeashed()) led.add(kind(m) + " led by " + (m.getLeashHolder() instanceof Mob h ? worn(h) : "nobody") + " at " + m.blockPosition().subtract(middle).toShortString()); return led.stream().anyMatch(l -> l.startsWith((kind.equals("FlowerCity") ? "minecraft:armadillo" : kind.equals("VigilCity") ? "minecraft:fox" : kind.equals("MirrorCity") ? "naturalist:snake" : "minecraft:wolf") + (lives ? " led by guardvillagers" : " led by minecraft"))); });
            check("someone leads an animal", there, led);
        });
        if (Set.of("FlowerCity", "TwinCity", "FanCity", "LeveeCity", "StarCity", "HavenCity", "MirrorCity").contains(kind)) {
            section("the water", () -> {
                // Whatever was going to run has done so after a minute.
                Set<BlockPos> running = new HashSet<>();
                int[] still = {0}, late = {0};
                for (int i = -5; i <= 5; i++) for (int k = -5; k <= 5; k++) {
                    if (Math.hypot(i, k) > 6.4) continue;
                    BlockPos at = middle.offset(56 * i, 12, 56 * k);
                    goTo(at);
                    ticks(i % 5 == 0 && k == 0 ? 200 : 40);
                    // What has not arrived reads as dry.
                    if (!until(600, () -> { for (int x = -24; x <= 24; x += 16) for (int z = -24; z <= 24; z += 16) for (int y = -40; y < 60; y += 16) if (!cubes().isLoaded(at.offset(x, y - 12, z))) return false; return true; })) late[0]++;
                    on(() -> { for (int x = -28; x < 28; x++) for (int z = -28; z < 28; z++) for (int y = -40; y < 60; y++) {
                        BlockPos q = at.offset(x, y - 12, z);
                        var f = level().getFluidState(q);
                        if (f.isEmpty()) continue;
                        if (f.isSource()) still[0]++; else running.add(q.immutable());
                    } return null; });
                }
                check("all of it arrived", late[0] == 0, late[0]);
                check("pools and streams are full", still[0] > 500, still[0]);
                check("and little of it runs", running.size() < 400, running.size() + " " + running.stream().limit(12).map(q -> q.subtract(middle).toShortString()).toList());
            });
        }
        if (kind.equals("Almenar") && boxes.size() == 2) {
            boolean lower = boxes.get(0).getY() < boxes.get(1).getY();
            BlockPos camp = boxes.get(lower ? 0 : 1), lamp = boxes.get(lower ? 1 : 0);
            section("the camp", () -> {
                goTo(camp.above(6));
                ticks(1200);
                Map<String, Integer> who = new TreeMap<>();
                on(() -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(camp).inflate(24))) who.merge(kind(m) + " " + m.blockPosition().subtract(camp).toShortString() + (m.isPersistenceRequired() ? " kept" : "") + (m.isVehicle() ? " ridden" : ""), 1, Integer::sum); return null; });
                check("animals in the pen", who.keySet().stream().anyMatch(k -> k.contains("elk") && k.endsWith("kept")), who);
                log("   camp box " + on(() -> level().getBlockEntity(camp).saveWithoutMetadata(level().registryAccess())));
                log("   lamp box " + on(() -> level().getBlockState(lamp) + " " + (level().getBlockEntity(lamp) == null ? null : level().getBlockEntity(lamp).saveWithoutMetadata(level().registryAccess()))));
            });
            section("the letter", () -> {
                check("it waits in the box", on(() -> level().getBlockEntity(camp).saveWithoutMetadata(level().registryAccess()).toString().contains("sealed_letter")), "");
                on(() -> { ((net.minecraft.world.Container) level().getBlockEntity(camp)).setItem(1, new ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 2)); return null; });
                int[] flew = {0};
                boolean gone = until(3000, () -> on(() -> { for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(camp).inflate(40))) if (kind(m).equals("envelope:pigeon")) flew[0]++; return !level().getBlockEntity(camp).saveWithoutMetadata(level().registryAccess()).toString().contains("sealed_letter"); }));
                check("a pigeon takes it", gone, "pigeon seen for " + flew[0] + " ticks; " + on(() -> level().getBlockEntity(camp).saveWithoutMetadata(level().registryAccess())));
                goTo(lamp.above(3));
                boolean came = until(3000, () -> level().getBlockState(lamp).toString().contains("has_mail=true"));
                check("and brings it up", came, on(() -> level().getBlockEntity(lamp).saveWithoutMetadata(level().registryAccess())));
            });
        }
        // In a city, one of each sort of place is enough: the heart's, and some from all round.
        List<BlockPos> woken = !city ? spawners : java.util.stream.Stream.concat(spawners.stream().filter(s -> Math.hypot(s.getX() - middle.getX(), s.getZ() - middle.getZ()) < 60).limit(2),
                spawners.stream().filter(s -> Math.hypot(s.getX() - middle.getX(), s.getZ() - middle.getZ()) >= 60).limit(6)).toList();
        for (BlockPos spawner : woken) section("spawner " + spawner.toShortString(), () -> {
            goTo(spawner.above(3));
            until(400, () -> cubes().readyAround(spawner) && level().isPositionEntityTicking(spawner));
            BlockPos feet = beside(spawner);
            check("has a place beside it", feet != null, "");
            if (feet == null) return;
            goTo(feet);
            run("effect give @s minecraft:resistance 600 4 true");
            run("gamemode survival");
            Set<UUID> met = new HashSet<>();
            Map<String, Integer> who = new TreeMap<>();
            int[] fell = {0};
            boolean paid = until(1600, () -> {
                for (Mob m : level().getEntitiesOfClass(Mob.class, new AABB(spawner).inflate(16))) {
                    if (!(m instanceof net.minecraft.world.entity.monster.Enemy) || m.tickCount < 20 || !m.isAlive()) continue;
                    if (met.add(m.getUUID())) who.merge(worn(m) + (m.isOnFire() ? " BURNS" : ""), 1, Integer::sum);
                    // One of those with gliders is thrown out over the edge first.
                    if (m.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING) && fell[0]++ == 0) {
                        m.teleportTo(middle.getX() + 45, middle.getY() + 60, middle.getZ() + 0.5);
                        float health = m.getHealth();
                        double y = m.getY();
                        log("   a watcher goes over the edge at " + (int) y + " with " + health);
                        int[] n = {0};
                        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> { if (m.isAlive() && ++n[0] == 60) log("   after 3 s it fell " + (int) (y - m.getY()) + " blocks, health " + m.getHealth()); });
                        continue;
                    }
                    if (m.tickCount > 60) { if (m.getVehicle() != null) m.getVehicle().discard(); m.kill(level()); }
                }
                BlockState s = level().getBlockState(spawner);
                return s.hasProperty(TrialSpawnerBlock.STATE) && s.getValue(TrialSpawnerBlock.STATE) == TrialSpawnerState.COOLDOWN;
            });
            // Two stand close together in the court: the first one's check wakes, lists and ends the second one's keepers too.
            boolean shared = spawners.stream().limit(spawners.indexOf(spawner)).anyMatch(o -> o.closerThan(spawner, 16));
            check("keepers come out and it pays", paid && (shared || !who.isEmpty()), who + " state " + on(() -> level().getBlockState(spawner)));
            run("gamemode spectator");
        });
    }
}
