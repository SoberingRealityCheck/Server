package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.gen.EarthGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Workshops of the after age: -Dearthtest.shops=x,z,reach looks at every one whose place is within reach blocks, among
 * them any that -Delysium.earth.workshops puts there. Each must hold its machine and what it was making, stay as it is
 * while nobody touches it, and be a real recipe. A press that is turned again must finish its sheet. Needs Create and the
 * create-matcha datapack.
 */
public final class WorkshopTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.shops");
    private static final Path NOTES = Path.of("workshops.txt");

    @Override boolean wanted() { return PLACE != null; }

    private EarthGenerator land() { return (EarthGenerator) Ground.LEVELS.get(level()); }
    private static String name(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }

    private void enter() {
        player = join("Tinkerer");
        run("gamemode spectator");
        run("difficulty peaceful");
    }

    private void visit(BlockPos pos) {
        goTo(pos.above(3));
        check("the place is ready", until(1200, () -> cubes().readyAround(pos) && level().isPositionEntityTicking(pos)), pos.toShortString());
        ticks(40);
    }

    /** How many of each of Create's blocks stand about a machine. */
    private TreeMap<String, Integer> made(BlockPos at) {
        return on(() -> {
            TreeMap<String, Integer> n = new TreeMap<>();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-30, -8, -30), at.offset(30, 24, 30))) {
                BlockState s = level().getBlockState(p);
                if (name(s).startsWith("create:")) n.merge(name(s).substring(7), 1, Integer::sum);
            }
            return n;
        });
    }

    private String holds(BlockPos at) {
        return on(() -> { var e = level().getBlockEntity(at); return e == null ? "nothing" : e.saveWithoutMetadata(level().registryAccess()).toString(); });
    }

    /** All that lies on tables, belts and in machines close by. */
    private String goods(BlockPos at) {
        return on(() -> {
            StringBuilder all = new StringBuilder();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 2, 6))) {
                var e = level().getBlockEntity(p);
                if (e != null && name(e.getBlockState()).startsWith("create:")) all.append(e.saveWithoutMetadata(level().registryAccess()));
            }
            for (ItemEntity e : level().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8))) all.append('"').append(BuiltInRegistries.ITEM.getKey(e.getItem().getItem())).append('"');
            return all.toString();
        });
    }

    private int loose(BlockPos at) { return on(() -> level().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(32)).size()); }

    /** Whether some recipe of the pack, from Create or beside it, gives one thing for the other: compared by their written form. */
    private boolean recipe(String type, String in, String out) {
        return on(() -> server.getRecipeManager().getRecipes().stream().anyMatch(r -> {
            var kind = BuiltInRegistries.RECIPE_TYPE.getKey(r.value().getType());
            if (kind == null || !kind.toString().equals(type)) return false;
            var json = net.minecraft.world.item.crafting.Recipe.CODEC.encodeStart(level().registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), r.value());
            String text = json.result().map(Object::toString).orElse("");
            if (!text.contains("\"" + out + "\"")) return false;
            if (text.contains("\"" + in + "\"")) return true;
            var item = BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(in));
            return new net.minecraft.world.item.ItemStack(item).tags().anyMatch(t -> text.contains("\"#" + t.location() + "\""));
        }));
    }

    @Override void play() {
        List<String> notes = new ArrayList<>();
        section("spawn", this::enter);
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim()), reach = Integer.parseInt(at[2].trim());
        List<BlockPos> shops = new ArrayList<>();
        section("where they are", () -> {
            for (int tries = 0; tries < 90 && shops.isEmpty(); tries++) {
                try { shops.addAll(land().workshops().about(x - reach, z - reach, x + reach, z + reach)); } catch (RuntimeException later) { ticks(20); }
            }
            shops.sort(java.util.Comparator.comparingDouble(s -> s.distSqr(new BlockPos(x, s.getY(), z))));
            check("there are workshops", !shops.isEmpty(), shops.size() + " within " + reach);
        });
        for (BlockPos s : shops) {
            String[] what = land().workshops().what(s).split(";");
            section(what[0] + " at " + s.toShortString(), () -> {
                visit(s);
                check("the machine stands", name(at(s)).equals("create:" + what[0]), name(at(s)));
                var before = made(s);
                String goods = goods(s);
                List<String> in = List.of(what[1].replaceAll("[\\[\\] ]", "").split(",")), out = List.of(what[2].replaceAll("[\\[\\] ]", "").split(","));
                check("what went in and what came out lie there", in.stream().allMatch(i -> goods.contains("\"" + i + "\"")) && goods.contains("\"" + out.getFirst() + "\""), in + " " + out);
                String type = switch (what[0]) { case "mechanical_press" -> "create:pressing"; case "mechanical_mixer" -> "create:mixing"; case "millstone" -> "create:milling"; case "crushing_wheel" -> "create:crushing";
                    case "mechanical_saw" -> "create:cutting"; case "encased_fan" -> "create:splashing"; case "deployer" -> "create:deploying"; default -> "create:filling"; };
                // Create saws logs by rules of its own, with no recipe written down.
                if (in.stream().noneMatch(i -> i.endsWith("_log"))) check("it is a recipe", in.stream().allMatch(i -> recipe(type, i, out.getFirst())), type + " " + in + " > " + out);
                ticks(200);
                var after = made(s);
                check("nothing falls apart by itself", before.equals(after) && loose(s) == 0, before.equals(after) ? before + ", loose " + on(() -> level().getEntitiesOfClass(ItemEntity.class, new AABB(s).inflate(32)).stream().map(e -> e.getItem() + " at " + e.blockPosition().toShortString()).toList()) : before + " became " + after);
                // A tank's gauge has a Speed of its own.
                check("nothing turns", !holds(s).replaceAll("Tanks:\\[.*?\\]", "").matches("(?s).*Speed:-?(0\\.0*[1-9]|[1-9]).*"), holds(s));
                notes.add(s.getX() + " " + s.getY() + " " + s.getZ() + " " + what[0]);
                if (!what[0].equals("mechanical_press")) return;
                // A motor on the press's free side.
                BlockPos table = s.below(2);
                Direction side = on(() -> { for (Direction d : Direction.Plane.HORIZONTAL) if (level().getBlockState(s).toString().contains("facing=" + d.getName())) return d; return Direction.NORTH; });
                BlockPos motor = s.relative(side);
                int sheets = goods(s).split("\"" + out.getFirst() + "\"", -1).length;
                run("setblock " + motor.getX() + " " + motor.getY() + " " + motor.getZ() + " create:creative_motor[facing=" + side.getOpposite().getName() + "]{ScrollValue:128}");
                // A belt has to run as well before the press lets go of what lies on it.
                on(() -> {
                    for (BlockPos p : BlockPos.betweenClosed(s.offset(-6, -2, -6), s.offset(6, -2, 6))) {
                        if (!level().getBlockState(p).toString().contains("part=start")) continue;
                        Direction across = side.getClockWise();
                        for (Direction d : new Direction[]{across, across.getOpposite(), side, side.getOpposite()}) {
                            BlockState belt = level().getBlockState(p);
                            if (belt.toString().contains("facing=" + d.getName()) || belt.toString().contains("facing=" + d.getOpposite().getName())) continue;
                            run("setblock " + p.relative(d).toShortString().replace(",", "") + " create:creative_motor[facing=" + d.getOpposite().getName() + "]{ScrollValue:32}");
                            return true;
                        }
                    }
                    return false;
                });
                boolean done = until(400, () -> goods(s).split("\"" + out.getFirst() + "\"", -1).length > sheets);
                check("turned again, the press finishes its sheet", done, name(at(table)) + " " + holds(s));
            });
        }
        section("things kept", () -> { run("save-all flush"); ticks(40); Files.write(NOTES, notes); });
        log("   a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms");
    }

    @Override void reload() {
        section("spawn", this::enter);
        section("after the restart", () -> {
            for (String note : Files.readAllLines(NOTES)) {
                String[] w = note.split(" ");
                BlockPos s = new BlockPos(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                visit(s);
                check("the " + w[3] + " still stands", name(at(s)).equals("create:" + w[3]) && !goods(s).isEmpty(), s.toShortString());
            }
        });
    }
}
