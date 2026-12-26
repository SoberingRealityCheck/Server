package dev.elysium.earthtest;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * -Dearthtest.machines=true: Create's machines on the 1:1 ground, making Matcha's metals. Needs Create, elysium_gear and
 * the create-matcha datapack; the airship section also needs Create Aeronautics.
 */
public final class MachineTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") != null && Boolean.getBoolean("earthtest.machines")) start(this::play);
    }

    private BlockPos pad;

    private String p(double x, double y, double z) { return (pad.getX() + x) + " " + (pad.getY() + y) + " " + (pad.getZ() + z); }
    private String b(int x, int y, int z) { return (pad.getX() + x) + " " + (pad.getY() + y) + " " + (pad.getZ() + z); }
    private void put(int x, int y, int z, String block) { run("setblock " + b(x, y, z) + " " + block); }
    private void drop(int x, double y, int z, String item, int count) {
        run("summon item " + p(x + 0.5, y, z + 0.5) + " {Item:{id:\"" + item + "\",count:" + count + "}}");
    }

    /** What a block holds, as text. */
    private String holds(int x, int y, int z) {
        return on(() -> {
            var entity = level().getBlockEntity(pad.offset(x, y, z));
            return entity == null ? "nothing there: " + level().getBlockState(pad.offset(x, y, z)) : entity.saveWithoutMetadata(level().registryAccess()).toString();
        });
    }

    private void makes(String what, int seconds, int x, int y, int z, String item) {
        boolean made = false;
        for (int i = 0; i < seconds && !(made = holds(x, y, z).contains("id:\"" + item + "\"")); i++) ticks(20);
        String seen = holds(x, y, z);
        check(what, made, made ? item : seen.substring(0, Math.min(500, seen.length())));
    }

    private void crafts(String what, int x, String slots, String item) {
        put(x, 0, 8, "minecraft:crafter[orientation=up_south]{Items:[" + slots + "]}");
        put(x + 1, 0, 8, "minecraft:redstone_block");
        AABB near = new AABB(pad.offset(x, 0, 8)).inflate(2);
        var wanted = BuiltInRegistries.ITEM.getValue(Identifier.parse(item));
        boolean made = until(60, () -> level().getEntitiesOfClass(ItemEntity.class, near).stream().anyMatch(e -> e.getItem().is(wanted)));
        check(what, made, on(() -> level().getEntitiesOfClass(ItemEntity.class, near).stream().map(e -> e.getItem().toString()).toList()));
        run("kill @e[type=item]");
    }

    /** A deck under a balloon of 9 by 9 by 6, with a lit burner. */
    private void balloon(BlockPos dock) {
        on(() -> {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level().setBlock(dock.offset(x, 0, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            for (int y = 1; y <= 3; y++) for (int x : new int[]{-1, 1}) level().setBlock(dock.offset(x, y, 1), Blocks.OAK_FENCE.defaultBlockState(), 2);
            var cloth = BuiltInRegistries.BLOCK.getValue(Identifier.parse("aeronautics:red_envelope")).defaultBlockState();
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = 4; y <= 9; y++)
                if (Math.abs(x) == 4 || Math.abs(z) == 4 || y == 9) level().setBlock(dock.offset(x, y, z), cloth, 2);
            // The posts reach the cloth along two arms.
            for (int x : new int[]{-1, 1}) for (int z = 1; z <= 3; z++) level().setBlock(dock.offset(x, 4, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            return null;
        });
        run("setblock " + dock.getX() + " " + (dock.getY() + 1) + " " + dock.getZ() + " aeronautics:adjustable_burner");
        run("setblock " + (dock.getX() + 1) + " " + (dock.getY() + 1) + " " + dock.getZ() + " minecraft:redstone_block");
        ticks(10);
    }

    /**
     * Sable's ships, looked up by name so that this builds without it. Method handles, because plain reflection resolves
     * every overload, and one of them takes a client class.
     */
    private List<?> ships() {
        return on(() -> {
            Class<?> container = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
            var find = MethodHandles.publicLookup();
            try {
                Object all = find.findStatic(container, "getContainer", MethodType.methodType(container, Level.class)).invoke((Level) level());
                return (List<?>) find.findVirtual(container, "getAllSubLevels", MethodType.methodType(List.class)).invoke(all);
            } catch (Throwable broken) { throw new IllegalStateException(broken); }
        });
    }

    private double height() {
        if (ships().isEmpty()) return Double.NaN;
        try {
            Class<?> pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3d");
            Object at = MethodHandles.publicLookup().findVirtual(Class.forName("dev.ryanhcode.sable.sublevel.SubLevel"), "logicalPose", MethodType.methodType(pose)).invoke((Object) ships().getFirst());
            return ((org.joml.Vector3dc) pose.getMethod("position").invoke(at)).y();
        } catch (Throwable broken) { throw new IllegalStateException(broken); }
    }

    @Override void play() {
        section("spawn", () -> {
            player = join("Tinkerer");
            run("gamemode creative");
            run("difficulty peaceful");
            ticks(40);
            BlockPos base = on(player::blockPosition).offset(24, 0, 0);
            pad = on(() -> { cubes().loadAround(base); return base.atY(level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ()) + 1); });
            goTo(pad);
            pad(pad, 14, 12);
            log("     at " + pad.toShortString());
        });
        section("presses and mixers", () -> {
            String motor = "create:creative_motor[facing=north]{ScrollValue:128}", up = "create:creative_motor[facing=up]{ScrollValue:128}";
            for (int x : new int[]{-10, -6}) {
                put(x, 0, 0, "create:depot"); put(x, 2, 0, "create:mechanical_press[facing=north]"); put(x, 2, 1, motor);
            }
            for (int x : new int[]{-2, 2, 6}) {
                put(x, -1, 0, x == -2 ? "minecraft:stone" : "create:blaze_burner[blaze=seething]{isCreative:1b,fuelLevel:2,burnTimeRemaining:10000}");
                put(x, 0, 0, "create:basin"); put(x, 2, 0, "create:mechanical_mixer"); put(x, 2, 1, "create:cogwheel[axis=y]"); put(x, 1, 1, up);
            }
            ticks(20);
            drop(-10, 1, 0, "minecraft:phantom_membrane", 1);
            drop(-6, 1, 0, "minecraft:resin_brick", 1);
            drop(-2, 0.8, 0, "minecraft:resin_brick", 1); drop(-2, 0.8, 0, "minecraft:cobblestone", 2);
            drop(2, 0.8, 0, "minecraft:copper_block", 4); drop(2, 0.8, 0, "minecraft:gold_block", 2);
            drop(6, 0.8, 0, "minecraft:gold_ingot", 4); drop(6, 0.8, 0, "minecraft:prismarine_crystals", 4); drop(6, 0.8, 0, "minecraft:turtle_scute", 1);
            makes("Hepatizon presses into sheets", 20, -10, 0, 0, "create:brass_sheet");
            makes("Steel presses into sheets", 20, -6, 0, 0, "create:iron_sheet");
            makes("cold mixer makes Machine Steel", 30, -2, 0, 0, "create:andesite_alloy");
            makes("hot mixer makes Shakudo", 30, 2, 0, 0, "minecraft:shulker_shell");
            makes("hot mixer makes Electrum", 30, 6, 0, 0, "minecraft:heart_of_the_sea");
        });
        section("precision mechanism", () -> {
            put(10, 0, 0, "create:depot"); put(10, 2, 0, "create:deployer[facing=down,axis_along_first=false]"); put(10, 2, 1, "create:creative_motor[facing=north]{ScrollValue:128}");
            ticks(20);
            drop(10, 1, 0, "elysium_gear:thinking_machine", 1);
            ticks(20);
            put(9, 2, 0, "minecraft:hopper[facing=east]{Items:[{Slot:0b,id:\"minecraft:shulker_shell\",count:1},{Slot:1b,id:\"create:cogwheel\",count:1},{Slot:2b,id:\"create:large_cogwheel\",count:1},{Slot:3b,id:\"create:electron_tube\",count:1}]}");
            until(400, () -> !holds(9, 2, 0).contains("id:\"create"));
            ticks(60);
            put(10, 2, 0, "create:mechanical_press[facing=north]");
            makes("a thinking machine becomes precision mechanisms", 20, 10, 0, 0, "create:precision_mechanism");
        });
        section("turning by water", () -> {
            put(-10, 1, -8, "create:water_wheel[facing=north]");
            put(-10, 1, -7, "create:shaft[axis=z]");
            put(-10, 1, -6, "create:mechanical_drill[facing=south]");
            put(-10, 1, -5, "minecraft:cobblestone");
            put(-11, 3, -8, "minecraft:water");
            check("a water wheel turns a drill that breaks stone", until(800, () -> level().getBlockState(pad.offset(-10, 1, -5)).isAir()), at(pad.offset(-10, 1, -5)) + " " + holds(-10, 1, -8));
        });
        section("hand recipes", () -> {
            String steel = "id:\"minecraft:resin_brick\",count:1";
            crafts("Machine Steel", -10, "{Slot:0b," + steel + "},{Slot:1b,id:\"minecraft:tuff\",count:1},{Slot:2b,id:\"minecraft:cobblestone\",count:1},{Slot:3b,id:\"minecraft:andesite\",count:1}", "create:andesite_alloy");
            crafts("Electrum Tubes", -6, "{Slot:0b,id:\"minecraft:glass\",count:1},{Slot:3b,id:\"minecraft:prismarine_crystals\",count:1},{Slot:6b,id:\"create:iron_sheet\",count:1}", "create:electron_tube");
            crafts("a propeller bearing", -2, "{Slot:1b,id:\"minecraft:oak_slab\",count:1},{Slot:4b,id:\"create:iron_sheet\",count:1},{Slot:7b,id:\"create:brass_casing\",count:1}", "aeronautics:propeller_bearing");
        });
        section("airship", () -> {
            BlockPos dock = pad.offset(0, 40, 40);
            goTo(dock.offset(0, 2, -10));
            balloon(dock);
            run("sable assemble connected " + dock.getX() + " " + dock.getY() + " " + dock.getZ() + " 100000");
            ticks(20);
            check("a balloon becomes a ship", ships().size() == 1, ships());
            double from = height();
            run("gamemode spectator");
            boolean rose = until(1200, () -> height() > from + 12);
            check("hot air lifts it", rose, String.format("%.1f to %.1f", from, on(this::height)));
            run("sable remove @e");
        });
        // For pictures: -Dearthtest.display=FUNCTION is built on a floor of its own, for look.py to visit afterwards.
        if (System.getProperty("earthtest.display") != null) section("things to look at", () -> {
            BlockPos stage = pad.offset(0, 0, -60);
            goTo(stage);
            pad(stage, 22, 14);
            for (String function : System.getProperty("earthtest.display").split(",")) run("function " + function);
            ticks(100);
            log("     stage at " + stage.toShortString());
            run("save-all flush");
        });
        section("things after", () -> check("the player is fine", on(player::isAlive), on(player::blockPosition).toShortString()));
    }
}
