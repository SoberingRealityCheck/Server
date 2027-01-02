package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.fauna.ElysiumFauna;
import dev.elysium.fauna.Forms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

/**
 * -Dearthtest.birds="NAME,x,z;...": migration. At each place, in every solar term, lets birds of each kind be born and looks which
 * species they are: none may come out of its season (birds.yaml), and over the year all of the region's must. Then winter comes
 * over birds of summer: they must leave, but not one with a name, under a roof or aboard a ship, nor a crow before it has paid its debt. Last a flock passes over.
 */
public final class BirdTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.birds", "");
    private static final int EACH = 50;

    @Override public void onInitialize() { if (System.getProperty("earthtest") != null && !PLACES.isEmpty()) start(this::birds); }
    @Override boolean wanted() { return false; }

    private void birds() {
        player = join("Tester");
        run("gamemode creative");
        run("gamerule advance_time false");
        run("gamerule spawn_mobs false");
        run("weather clear");
        noon();
        run("tick rate 200");
        for (String place : PLACES.split(";")) {
            String[] p = place.split(",");
            section(p[0], () -> place(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
    }

    private void term(int term) {
        on(() -> { SolarDataManager year = SolarDataManager.get(level()); year.setSolarTermsDay(term * year.getSolarTermLastingDays() + year.getSolarTermLastingDays() / 2); return null; });
        ticks(45);
    }

    /** How much of a species the calendar has here today. */
    private static double here(String form) throws ReflectiveOperationException {
        Class<?> c = Class.forName("dev.elysium.fauna.Calendar");
        var day = c.getDeclaredField("day");
        var on = c.getDeclaredMethod("on", Forms.Form.class, double.class);
        day.setAccessible(true);
        on.setAccessible(true);
        return (double) on.invoke(null, Forms.get(form), day.get(null));
    }

    private Mob born(String kind, BlockPos at) {
        Entity e = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(kind)).orElseThrow().create(level(), EntitySpawnReason.NATURAL);
        e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        level().addFreshEntity(e);
        return (Mob) e;
    }

    private void place(String name, int x, int z) throws Exception {
        BlockPos at = new BlockPos(x, dev.elysium.earth.Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)) + 1, z);
        goTo(at);
        int region = on(() -> dev.elysium.guide.Regions.at(level(), x, z));
        pad(at, 12, 30);
        var of = Forms.class.getDeclaredMethod("of", int.class);
        of.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, List<Forms.Form>> all = (Map<String, List<Forms.Form>>) of.invoke(null, region);
        List<String> kinds = new TreeSet<>(all.keySet()).stream().filter(k -> k.startsWith("birdsandflocks:") || k.equals("naturalist:duck") || k.equals("naturalist:vulture")).toList();
        TreeSet<String> want = new TreeSet<>(), got = new TreeSet<>();
        for (String k : kinds) for (Forms.Form f : all.get(k)) want.add(f.id());
        List<String> wrong = new ArrayList<>();
        Map<String, StringBuilder> year = new TreeMap<>();
        for (int term = 0; term < 24; term++) {
            term(term);
            Map<String, Integer> came = on(() -> {
                Map<String, Integer> n = new HashMap<>();
                for (String k : kinds) for (int i = 0; i < EACH; i++) {
                    Mob m = born(k, at);
                    if (ElysiumFauna.form(m) != null) n.merge(ElysiumFauna.form(m), 1, Integer::sum);
                    m.discard();
                }
                return n;
            });
            got.addAll(came.keySet());
            for (String f : want) {
                double here = here(f);
                int n = came.getOrDefault(f, 0);
                boolean others = false;
                for (String k : kinds) for (Forms.Form o : all.get(k)) if (o.id().equals(f)) for (Forms.Form p : all.get(k)) others |= here(p.id()) > 0;
                if (here == 0 && n > 0 && others) wrong.add(f + " in term " + term);
                year.computeIfAbsent(f, i -> new StringBuilder()).append(here == 0 ? '.' : n == 0 ? '-' : n < EACH / 5 ? 'o' : 'O');
            }
        }
        year.forEach((f, y) -> log("   year " + name + " " + y + " " + f));
        want.removeAll(got);
        check(name + " (" + region + "): every bird came in some term", want.isEmpty(), want);
        check(name + ": none came out of season", wrong.isEmpty(), wrong);

        term(10);
        List<String> summer = new ArrayList<>();
        for (String f : year.keySet()) if (year.get(f).charAt(22) == '.' && here(f) == 1) summer.add(f);
        List<Mob> flock = new ArrayList<>();
        Mob[] kept = new Mob[2];
        on(() -> {
            for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) level().setBlock(at.offset(i - 8, 4, j), Blocks.STONE.defaultBlockState(), 2);
            for (int i = 0; i < 400 && (flock.size() < 20 || kept[1] == null); i++) {
                Mob m = born(kinds.get(i % kinds.size()), kept[1] == null && kept[0] != null ? at.offset(-8, 0, 0) : at.offset(i % 9 - 2, 0, i % 7 - 3));
                if (!summer.contains(ElysiumFauna.form(m)) || flock.size() >= 20) { m.discard(); continue; }
                if (kept[0] == null) { m.setCustomName(Component.literal("Pip")); kept[0] = m; }
                else if (kept[1] == null) { m.setNoAi(true); kept[1] = m; }
                else flock.add(m);
            }
            return null;
        });
        ticks(60);
        check(name + ": summer birds stay in summer", flock.stream().noneMatch(Entity::isRemoved) && !flock.isEmpty(), flock.size() + " of " + summer.size() + " species");
        term(22);
        // pulled back to the clearing, as some fly off under trees or out of the loaded land
        int[] seen = new int[1];
        for (int i = 0; i < 110 && !flock.stream().allMatch(Entity::isRemoved); i++) {
            on(() -> { for (Mob m : flock) if (!m.isRemoved() && m.blockPosition().distManhattan(at) > 9) m.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5); return null; });
            ticks(100);
            seen[0] = Math.max(seen[0], on(() -> level().getEntities(ElysiumFauna.PASSAGE, p -> p.leaving()).size()));
        }
        check(name + ": they leave before winter", flock.stream().allMatch(Entity::isRemoved), flock.stream().filter(m -> !m.isRemoved()).map(ElysiumFauna::form).toList());
        check(name + ": seen to fly off", seen[0] > 0, seen[0] + " in the air at once");
        check(name + ": a named bird and one under a roof stay", kept[0] != null && !kept[0].isRemoved() && kept[1] != null && !kept[1].isRemoved(), java.util.Arrays.toString(kept));
        on(() -> { for (Mob m : kept) if (m != null) m.discard(); return null; });
        section(name + " ship and crow", () -> held(name, at));
        for (int term : new int[]{4, 15}) {
            term(term);
            ticks(700);
            run("migration");
            var birds = on(() -> level().getEntities(ElysiumFauna.PASSAGE, p -> !p.leaving()));
            check(name + ": a flock passes in term " + term, !birds.isEmpty(), birds.stream().map(p -> p.birds() + " " + ElysiumFauna.form(p) + " from " + p.at(0, 0).subtract(player.position()) + " to " + p.at(0, 38).subtract(player.position())).toList());
            ticks(860);
            check(name + ": and is gone after", birds.stream().allMatch(Entity::isRemoved), "");
        }
    }

    /** Birds that are told to go: on a ship's deck, under its roof, beside it, and two crows, of which one owes a gift. Needs the whole pack. */
    @SuppressWarnings("unchecked") private void held(String name, BlockPos at) throws Exception {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sable") || !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("elysium_forage")) return;
        term(10);
        var field = Class.forName("dev.elysium.fauna.Migration").getDeclaredField("LEAVING");
        var known = Class.forName("dev.elysium.fauna.Migration").getDeclaredField("BIRDS");
        field.setAccessible(true);
        known.setAccessible(true);
        @SuppressWarnings("unchecked") Map<Mob, Long> leaving = (Map<Mob, Long>) field.get(null);
        BlockPos ship = at.offset(0, 1, 8);
        on(() -> {
            List<BlockPos> blocks = new ArrayList<>();
            for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) { blocks.add(ship.offset(i, 0, j)); if (i < 0) blocks.add(ship.offset(i, 4, j)); }
            for (int y = 1; y < 4; y++) blocks.add(ship.offset(-3, y, -3));
            for (BlockPos p : blocks) level().setBlock(p, Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            Class<?> box = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3i");
            Object bounds = box.getConstructor(int.class, int.class, int.class, int.class, int.class, int.class)
                    .newInstance(ship.getX() - 4, ship.getY() - 1, ship.getZ() - 4, ship.getX() + 4, ship.getY() + 5, ship.getZ() + 4);
            for (var m : Class.forName("dev.ryanhcode.sable.api.SubLevelAssemblyHelper").getMethods())
                if (m.getName().equals("assembleBlocks") && m.getParameterCount() == 4) m.invoke(null, level(), ship, blocks, bounds);
            return null;
        });
        ticks(60);
        check(name + ": the ship is no longer blocks of the world", on(() -> level().getBlockState(ship).isAir()), "");
        Map<String, Mob> birds = new java.util.LinkedHashMap<>();
        on(() -> {
            birds.put("on deck", born("birdsandflocks:sable_raven", ship.offset(2, 1, 0)));
            birds.put("under the ship's roof", born("birdsandflocks:sable_raven", ship.offset(-1, 1, 0)));
            birds.put("free", born("birdsandflocks:sable_raven", at.offset(-5, 0, -5)));
            birds.put("owing", born("birdsandflocks:sable_raven", at.offset(-5, 0, -5)));
            birds.values().forEach(m -> m.setNoAi(true));
            Class<?> goal = Class.forName("dev.elysium.forage.RavenGoal");
            var ravens = goal.getDeclaredField("RAVENS");
            var accept = goal.getDeclaredMethod("accept", java.util.UUID.class);
            ravens.setAccessible(true);
            accept.setAccessible(true);
            accept.invoke(((Map<?, ?>) ravens.get(null)).get(birds.get("owing")), player.getUUID());
            return null;
        });
        ticks(20);
        on(() -> { for (Mob m : birds.values()) { ((Map<Mob, Forms.Form>) known.get(null)).put(m, Forms.get(ElysiumFauna.form(m))); leaving.put(m, 0L); } return null; });
        ticks(400);
        check(name + ": told to go, a free crow does", birds.get("free").isRemoved(), "");
        for (String who : List.of("on deck", "under the ship's roof", "owing")) check(name + ": a crow " + who + " stays, though its way is open", (boolean) on(() -> open(birds.get(who))) && !birds.get(who).isRemoved() && leaving.containsKey(birds.get(who)), birds.get(who));
        on(() -> { birds.get("owing").setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY); return null; });
        ticks(400);
        check(name + ": and goes once it has paid", birds.get("owing").isRemoved(), "");
        on(() -> { birds.values().forEach(Entity::discard); return null; });
    }

    private Object open(Mob m) throws ReflectiveOperationException {
        var way = Class.forName("dev.elysium.fauna.Calendar").getDeclaredMethod("way", Forms.Form.class, double.class, double.class);
        var open = Class.forName("dev.elysium.fauna.Migration").getDeclaredMethod("open", net.minecraft.server.level.ServerLevel.class, Mob.class, double.class);
        way.setAccessible(true);
        open.setAccessible(true);
        return open.invoke(null, level(), m, (double) way.invoke(null, Forms.get(ElysiumFauna.form(m)), m.getX(), m.getZ()));
    }
}
