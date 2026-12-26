package dev.elysium.earthtest;

import io.github.pirut.chunks3.CubeWorld;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Tries the pack's gear, machines and creatures at the Earth's real heights: -Dgeartest=true with the usual play and
 * reload boots, and the whole pack's mods. -Dearthtest.only picks sections as for {@link SurvivalTest}.
 */
public final class GearTest extends SurvivalTest {
    @Override boolean wanted() { return Boolean.getBoolean("geartest"); }

    private int hand;

    private static Item item(String id) { return BuiltInRegistries.ITEM.getValue(Identifier.parse(id)); }
    private static Block block(String id) { return BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)); }
    private static String id(Block block) { return BuiltInRegistries.BLOCK.getKey(block).toString(); }
    private static String id(Entity entity) { return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(); }
    private void hold(String item) { run("item replace entity @s weapon.mainhand with " + item); }

    /** Uses the held item looking a given way. */
    private void use(float yaw, float pitch) {
        on(() -> { player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, ++hand, yaw, pitch)); return null; });
    }

    /** Uses the held item on top of a block. */
    private void useOn(BlockPos floor) {
        on(() -> { player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false), ++hand)); return null; });
    }

    private boolean done(String advancement) {
        return on(() -> {
            var held = server.getAdvancements().get(Identifier.parse(advancement));
            return held != null && player.getAdvancements().getOrStartProgress(held).isDone();
        });
    }

    private static Method method(String type, String name) throws ClassNotFoundException {
        for (Method m : Class.forName(type).getMethods()) if (m.getName().equals(name)) return m;
        throw new IllegalStateException(type + "." + name);
    }

    /** Goes somewhere and waits until creatures there move, as a player who has just arrived would see. */
    @Override void goTo(BlockPos pos) {
        super.goTo(pos);
        long start = System.nanoTime(), from = tick;
        boolean live = until(1200, () -> level().isPositionEntityTicking(pos));
        long ms = (System.nanoTime() - start) / 1_000_000;
        if (ms > 500 || !live) log("   creatures at " + pos + (live ? " move after " : " still do not move after ") + ms + " ms, " + (tick - from) + " ticks, chunk there " + on(() -> level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null)
                + ", player at " + on(player::blockPosition) + " chunks waiting " + on(() -> level().getChunkSource().getPendingTasksCount()));
    }

    private BlockPos ground(int x, int z) {
        int y = Math.max(cubes().generator().surfaceY(x, z), cubes().generator().waterY(x, z));
        return new BlockPos(x, y + 1, z);
    }

    /** The highest ground within reach, found coarsely, then closer and closer. */
    private BlockPos summit(BlockPos from, int reach) {
        BlockPos best = ground(from.getX(), from.getZ());
        for (int step = 400; step >= 1; step /= 4, reach = step * 6) {
            BlockPos centre = best;
            for (int dx = -reach; dx <= reach; dx += step) for (int dz = -reach; dz <= reach; dz += step) {
                BlockPos at;
                try { at = ground(centre.getX() + dx, centre.getZ() + dz); } catch (RuntimeException offMap) { continue; }
                if (at.getY() > best.getY()) best = at;
            }
        }
        return best;
    }

    // Moving as a client does -----------------------------------------------------------------------

    private interface Pilot { Vec3 step(Vec3 at, int tick); }

    private record Trip(int ticks, int corrections, double worstLag, Vec3 end, boolean connected) {
        @Override public String toString() {
            return String.format("%d ticks, %d corrections, server at most %.1f blocks behind, ended at %s%s", ticks, corrections, worstLag, end, connected ? "" : ", KICKED");
        }
    }

    /** Whether the last step ran into something sideways. */
    private boolean blocked;

    /** Reports one move a tick from where the player is; the pilot gives each step, or null when it is over. */
    private Trip travel(boolean onGround, int limit, Pilot pilot) {
        int before = corrections;
        Vec3[] at = {on(player::position)};
        int[] step = {0, corrections};
        double[] lag = {0};
        CompletableFuture<Void> over = new CompletableFuture<>();
        moves = () -> {
            if (over.isDone()) return;
            if (step[1] != corrections) { step[1] = corrections; at[0] = player.position(); }
            lag[0] = Math.max(lag[0], at[0].distanceTo(player.position()));
            Vec3 by = step[0] >= limit || player.hasDisconnected() || !player.isAlive() ? null : pilot.step(at[0], step[0]);
            if (by == null) { over.complete(null); return; }
            // a client stops at blocks by itself
            Vec3 clear = onGround ? by : Entity.collideBoundingBox(player, by, player.getBoundingBox().move(at[0].subtract(player.position())), level(), List.of());
            blocked = Math.abs(clear.x - by.x) > 1e-6 || Math.abs(clear.z - by.z) > 1e-6;
            at[0] = at[0].add(clear);
            step[0]++;
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(at[0], onGround, false));
        };
        over.orTimeout(limit * 2L + 200, TimeUnit.SECONDS).join();
        moves = null;
        ticks(3);
        return new Trip(step[0], corrections - before, lag[0], on(player::position), !on(player::hasDisconnected));
    }

    // The checks ------------------------------------------------------------------------------------

    private BlockPos valley, top;

    @Override void play() {
        section("spawn", () -> {
            player = join("Tester");
            run("gamemode survival");
            run("difficulty peaceful");
            ticks(130);
            BlockPos feet = on(player::blockPosition);
            valley = feet.offset(24, 0, 0);
            top = summit(feet, 16000);
            log("valley " + valley + ", summit " + top);
        });
        section("advancements and guide", () -> {
            boolean high = done("elysium:field/trail/thin_air") || done("elysium:field/trail/thin_air_earth");
            check("standing in the valley earns nothing for height", !high, on(player::blockPosition));
            check("the Field Guide knows the region", until(200, () -> progress().contains("367")), on(this::progress));
            run("gamemode creative");
            goTo(top);
            run("gamemode survival");
            check("the summit earns Olympian", until(100, () -> done("elysium:field/trail/thin_air_earth")), on(player::blockPosition) + on(() -> " sees the sky " + level().canSeeSky(player.blockPosition()) + ", on the ground " + player.onGround() + ", light known " + cubes().lightReady(player.blockPosition()) + ", in " + level().getBlockState(player.blockPosition()).getBlock()
                    + ", listed " + (server.getAdvancements().get(Identifier.parse("elysium:field/trail/thin_air_earth")) != null) + ", ticks " + player.tickCount + ", at " + player.position()));
            if (!done("elysium:field/trail/thin_air_earth")) for (String part : new String[]{
                    "\"minecraft:location\":{\"position\":{\"y\":{\"min\":3650}}}", "\"minecraft:location\":{\"can_see_sky\":true}", "\"minecraft:flags\":{\"is_on_ground\":true}"})
                run("execute as Tester at @s if predicate {condition:\"minecraft:entity_properties\",entity:\"this\",predicate:{" + part + "}} run say holds: " + part.replace('"', ' '));
        });
        section("gliders", this::gliders);
        section("cores", this::cores);
        section("hook", this::hook);
        section("gear", this::gear);
        section("drones", this::drones);
        section("waystones", this::waystones);
        section("lootr", this::lootr);
        section("backpacks", this::backpacks);
        section("paths", this::paths);
        section("placing", this::placing);
        section("saplings", this::saplings);
        section("template trees", this::templates);
        section("creatures", this::creatures);
        section("flocks", this::flocks);
        section("waters", this::waters);
        section("things to find again", () -> {
            run("save-all flush");
            on(() -> { java.nio.file.Files.writeString(java.nio.file.Path.of("geartest.txt"), String.join("\n", kept)); return null; });
        });
        log("cubes: " + on(() -> cubes().describe()));
    }

    private final List<String> kept = new ArrayList<>();

    private String progress() {
        try {
            var type = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) Class.forName("dev.elysium.guide.ElysiumGuide").getField("PROGRESS").get(null);
            return String.valueOf(((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) player).getAttached(type));
        } catch (ReflectiveOperationException e) { return e.toString(); }
    }

    private boolean gliding() {
        try { return (boolean) method("com.evandev.reliable_gliders.api.GlidingState", "wasGliding").invoke(null, player); }
        catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    /** Off the summit and down to the valley, at the speeds elysium-thermal's Glide gives: a plain glider, then carbon. */
    private void gliders() {
        Vec3 out = Vec3.atLowerCornerOf(valley.subtract(top)).multiply(1, 0, 1).normalize();
        for (boolean carbon : new boolean[]{false, true}) {
            run("gamemode creative");
            goTo(top);
            run("gamemode survival");
            run("effect clear @s");
            hold("reliable_gliders:glider" + (carbon ? "[custom_data={elysium_carbon:1b}]" : ""));
            // a dive: top speed along a slope of about 1 in 2, level when the ground comes close
            double fast = carbon ? 2.13 : 1.07;
            boolean[] opened = {false};
            var health = on(player::getHealth);
            Trip trip = travel(false, 9000, (at, t) -> {
                opened[0] |= gliding();
                if (t < 20) return new Vec3(out.x * 0.4, t < 6 ? 0.35 : -0.05, out.z * 0.4);
                int under = Math.max(floor(at), floor(at.add(out.scale(fast * 12))));
                if (floor(at) + 1 >= at.y - 0.4) return null;
                if (blocked && t < 6000) return new Vec3(out.x * 0.2, 0.6, out.z * 0.2);      // over a tree or a ledge
                double sink = at.y - under > 30 ? 0.48 : at.y - under > 9 || t > 4000 || at.y < 2400 && Math.abs(floor(at) - under) < 3 ? 0.2 : 0.02;
                double flat = Math.sqrt(fast * fast - sink * sink);
                return new Vec3(out.x * flat, at.y - under < 6 && at.y > 2400 ? 0.25 : -sink, out.z * flat);
            });
            String name = carbon ? "carbon glider" : "glider";
            check(name + " opens off the summit", opened[0], "");
            check(name + " flies to the valley without a correction or a kick", trip.connected && trip.corrections == 0 && trip.end.y < top.getY() - 600, trip);
            travel(true, 3, (at, t) -> Vec3.ZERO);
            check(name + " lands unhurt", on(player::getHealth) >= health, on(player::getHealth) + ", " + on(() -> player.getMainHandItem().getDamageValue()) + " of " + on(() -> player.getMainHandItem().getMaxDamage()) + " wear");
        }
        check("a flight and a long flight are recorded", done("elysium:field/flight/first_flight") && done("elysium:field/flight/long_haul"), "");
    }

    /** Ground under a point, from the blocks once they are there. */
    private int floor(Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        var hit = level().clip(new ClipContext(at.add(0, 0.5, 0), at.add(0, -3, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        if (hit.getType() != HitResult.Type.MISS) return (int) Math.floor(hit.getLocation().y - 0.01);
        return ground(pos.getX(), pos.getZ()).getY() - 1;
    }

    private void cores() throws Exception {
        for (BlockPos place : new BlockPos[]{valley, top}) {
            String where = " at Y " + place.getY();
            run("gamemode creative");
            goTo(place);
            pad(place, 5, 60);
            run("gamemode survival");
            goTo(place);
            hold("elysium_thermal:unstable_core 8");
            use(0, 90);
            var in = method("dev.elysium.thermal.Columns", "in");
            check("a core opens a column" + where, until(60, () -> { try { return !((List<?>) in.invoke(null, level())).isEmpty(); } catch (ReflectiveOperationException e) { return false; } }), "");
            hold("reliable_gliders:glider");
            double from = on(player::getY);
            Trip up = travel(false, 45, (at, t) -> new Vec3(0, 0.85, 0));
            boolean open = on(this::gliding);
            check("rising on it is accepted" + where, up.connected && up.corrections == 0 && up.end.y > from + 30, up);
            check("the glider is open in it" + where, open, "");
            hold("air");
            float health = on(player::getHealth);
            double[] speed = {0};
            Trip down = travel(false, 200, (at, t) -> at.y <= place.getY() ? null : new Vec3(0, -Math.min(speed[0] += 0.08, at.y - place.getY()), 0));
            travel(true, 3, (at, t) -> Vec3.ZERO);
            check("falling back beside it does not hurt" + where, on(player::getHealth) >= health && down.connected, on(player::getHealth) + " " + down);
        }
        // Reliable Gliders' own updraft: a fire below
        goTo(valley);
        BlockPos fire = valley.offset(2, 0, 2);
        set(fire.below(), Blocks.NETHERRACK); set(fire, Blocks.CAMPFIRE);
        hold("reliable_gliders:glider");
        on(() -> { player.teleportTo(level(), fire.getX() + 0.5, fire.getY() + 12, fire.getZ() + 0.5, Set.of(), 0, 0, true); return null; });
        ticks(2);
        var updraft = method("com.evandev.reliable_gliders.item.GliderItem", "hasUpdraft");
        check("a campfire lifts a glider", (boolean) on(() -> updraft.invoke(null, player)), "");
        set(fire, Blocks.AIR);
    }

    private void hook() {
        run("gamemode creative");
        goTo(top);
        pad(top, 8, 24);
        BlockPos wall = top.offset(7, 0, 0);
        on(() -> { for (int y = 0; y < 18; y++) for (int z = -1; z <= 1; z++) level().setBlock(wall.offset(0, y, z), Blocks.STONE.defaultBlockState(), 2); return null; });
        run("gamemode survival");
        goTo(top.offset(-4, 0, 0));
        hold("elysium_gear:grappling_hook");
        Vec3 eye = on(player::getEyePosition), aim = Vec3.atCenterOf(wall.offset(0, 12, 0));
        float pitch = (float) -Math.toDegrees(Math.atan2(aim.y - eye.y, aim.x - eye.x));
        use(-90, pitch);
        ticks(6);
        List<? extends Entity> hooks = about(Entity.class, 40, e -> id(e).equals("elysium_gear:grapple_hook") || e.getClass().getSimpleName().equals("GrappleHook"));
        Vec3 anchor = hooks.isEmpty() ? null : on(() -> hooks.getFirst().position());
        check("the hook holds on rock at Y " + wall.getY(), anchor != null && anchor.distanceTo(aim) < 3, anchor);
        if (anchor == null) return;
        float health = on(player::getHealth);
        Trip pull = travel(false, 40, (at, t) -> { Vec3 gap = anchor.add(-0.6, -1.4, 0).subtract(at); return gap.length() < 0.3 ? Vec3.ZERO : gap.normalize().scale(Math.min(1.1, gap.length())); });
        check("the pull and hanging there are accepted", pull.connected && pull.corrections == 0 && pull.end.y > top.getY() + 7, pull);
        double[] speed = {0};
        Trip drop = travel(false, 100, (at, t) -> at.y <= top.getY() ? null : new Vec3(0, -Math.min(speed[0] += 0.08, at.y - top.getY()), 0));
        travel(true, 3, (at, t) -> Vec3.ZERO);
        check("letting go does not hurt", on(player::getHealth) >= health, on(player::getHealth) + " " + drop);
    }

    private void gear() {
        run("gamemode creative");
        goTo(top);
        pad(top, 8, 6);
        run("gamemode survival");
        goTo(top);
        run("effect clear @s");
        run("item replace entity @s armor.chest with minecraft:diamond_chestplate[enchantments={\"elysium_gear:force_shield\":1}]");
        run("difficulty normal");
        ticks(5);
        float full = on(player::getHealth);
        var pig = on(() -> net.minecraft.world.entity.EntityTypes.PIG.spawn(level(), top.offset(3, 0, 0), EntitySpawnReason.COMMAND));
        on(() -> player.hurtServer(level(), level().damageSources().mobAttack(pig), 6));
        float first = on(player::getHealth);
        ticks(45);
        on(() -> player.hurtServer(level(), level().damageSources().mobAttack(pig), 6));
        check("the force shield takes the first hit only", first == full && on(player::getHealth) < full, full + ", " + first + ", " + on(player::getHealth));
        double[] speeds = new double[2];
        for (int i = 0; i < 2; i++) {
            goTo(top);
            hold("minecraft:crossbow[" + (i == 1 ? "enchantments={\"elysium_gear:longshot\":1}," : "") + "charged_projectiles=[{id:\"minecraft:arrow\"}]]");
            speeds[i] = on(() -> {
                player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, ++hand, 0, -60));
                return level().getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(40)).stream().mapToDouble(a -> a.getDeltaMovement().length()).max().orElse(0);
            });
            run("kill @e[type=arrow]");
        }
        check("a longshot bolt flies faster", speeds[0] > 2 && speeds[1] > speeds[0] * 1.3, speeds[0] + " and " + speeds[1]);
        run("kill @e[type=!player]");
        goTo(top);
        hold("elysium_sentry:pet_drone");
        useOn(top.offset(2, -1, 0));
        ticks(5);
        List<Mob> pets = about(Mob.class, 32, m -> id(m).equals("elysium_sentry:pet_drone"));
        check("the pet drone comes out", pets.size() == 1, pets.size());
        if (pets.isEmpty()) return;
        run("gamemode creative");
        on(() -> { player.getAbilities().flying = true; return null; });
        Trip run = travel(false, 60, (at, t) -> new Vec3(0, t < 30 ? 1 : 0, 0.8));
        ticks(20);
        check("and keeps up at Y " + (int) run.end.y, on(() -> pets.getFirst().isAlive() && pets.getFirst().distanceTo(player) < 26 || holds("elysium_sentry:pet_drone")), on(() -> pets.getFirst().distanceTo(player) + " " + pets.getFirst().getRemovalReason() + " health " + pets.getFirst().getHealth() + " inventory " + player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList()) + " " + run);
        run("kill @e[type=elysium_sentry:pet_drone]");
    }

    private boolean holds(String item) { return player.getInventory().countItem(item(item)) > 0; }

    private void drones() {
        run("gamemode creative");
        run("difficulty hard");
        // above 2047, where a packed position no longer holds the height
        BlockPos site = ground(top.getX() + 60, top.getZ() + 60);
        goTo(site);
        pad(site, 16, 30);
        run("summon elysium_sentry:drone " + site.getX() + " " + (site.getY() + 16) + " " + site.getZ() + " {CustomName:\"Guard\"}");
        ticks(200);
        List<Mob> guards = about(Mob.class, 96, m -> id(m).equals("elysium_sentry:drone"));
        check("a drone patrols over its post", guards.size() == 1 && on(() -> guards.getFirst().getY() - site.getY()) > 3 && on(() -> guards.getFirst().getY() - site.getY()) < 60, on(() -> guards.stream().map(Mob::position).toList()));
        long start = System.nanoTime();
        run("summon elysium_sentry:drone " + site.getX() + " " + (site.getY() + 900) + " " + site.getZ() + " {CustomName:\"High\"}");
        ticks(5);
        check("a drone called up over deep air is no burden", on(() -> server.getAverageTickTimeNanos()) < 60_000_000, on(() -> server.getAverageTickTimeNanos() / 1e6) + " ms a tick, " + (System.nanoTime() - start) / 1_000_000 + " ms");
        run("gamemode survival");
        run("effect give @s minecraft:resistance 30 1 true");
        run("effect give @s minecraft:regeneration infinite 4 true");
        float health = on(player::getHealth);
        int before = corrections;
        check("it sees and shoots a player", until(400, () -> player.getHealth() < health || player.getLastHurtByMob() != null), on(player::getHealth) + ", target " + on(() -> guards.isEmpty() ? null : guards.getFirst().getTarget()));
        log("corrections while under fire: " + (corrections - before));
        run("gamemode creative");
        run("effect clear @s");
        run("difficulty normal");
        kept.add("drone " + site.getX() + " " + site.getY() + " " + site.getZ());
    }

    // Waystones, reached by reflection: the test does not compile against other mods.

    private Object waystoneAt(BlockPos pos) {
        return on(() -> ((Optional<?>) Class.forName("net.blay09.mods.waystones.api.WaystonesAPI").getMethod("getWaystoneAt", ServerLevel.class, BlockPos.class).invoke(null, level(), pos)).orElse(null));
    }

    private String warp(Object waystone) {
        CompletableFuture<?> trip = on(() -> {
            var api = Class.forName("net.blay09.mods.waystones.api.WaystonesAPI");
            var made = (com.mojang.datafixers.util.Either<?, ?>) method(api.getName(), "createUncheckedCustomTeleportContext").invoke(null, player, waystone);
            if (made.left().isEmpty()) return CompletableFuture.completedFuture(made);
            return (CompletableFuture<?>) method(api.getName(), "tryTeleportAsync").invoke(null, made.left().get());
        });
        return String.valueOf(trip.orTimeout(60, TimeUnit.SECONDS).join());
    }

    private void waystones() {
        run("gamemode creative");
        BlockPos[] spots = {valley.offset(0, 0, 40), top};
        for (int i = 0; i < 2; i++) {
            BlockPos ground = ground(spots[i].getX(), spots[i].getZ());
            goTo(ground);
            pad(ground, 4, 6);
            spots[i] = ground;
            goTo(ground);
            hold("waystones:waystone");
            BlockPos spot = ground.offset(2, 0, 0);
            useOn(spot.below());
            ticks(5);
            boolean placed = id(at(spot).getBlock()).matches("waystones:.*waystone");
            check("a waystone stands at Y " + spot.getY(), placed, at(spot));
            // without one, go on with one put there another way
            if (!placed) on(() -> method("net.blay09.mods.waystones.api.WaystonesAPI", "placeWaystone").invoke(null, level(), spot, Class.forName("net.blay09.mods.waystones.api.WaystoneTypes").getField("ANDESITE").get(null)));
            spots[i] = spot;
        }
        ticks(100);
        Object low, high = waystoneAt(spots[1]);
        goTo(spots[0].offset(-2, 0, 0));
        low = waystoneAt(spots[0]);
        check("both are known", low != null && high != null, low + " " + high);
        if (low == null || high == null) return;
        ticks(200);
        log("summit's cubes loaded now: " + on(() -> cubes().isLoaded(spots[1])));
        String up = warp(high);
        ticks(40);
        check("warps from the valley to the summit", on(() -> player.blockPosition().closerThan(spots[1], 4) && !player.isInWall()), on(player::blockPosition) + " " + up);
        ticks(200);
        String down = warp(low);
        ticks(40);
        check("and back", on(() -> player.blockPosition().closerThan(spots[0], 4) && !player.isInWall()), on(player::blockPosition) + " " + down);
        for (BlockPos s : spots) kept.add("waystone " + s.getX() + " " + s.getY() + " " + s.getZ());
    }

    private void lootr() throws Exception {
        run("gamemode creative");
        BlockPos site = ground(valley.getX() - 40, valley.getZ());
        goTo(site);
        pad(site, 4, 4);
        set(site, Blocks.CHEST);
        // as a generator leaves it: a table already in place when the cube loads
        var table = RandomizableContainerBlockEntity.class.getDeclaredField("lootTable");
        table.setAccessible(true);
        on(() -> { BlockEntity chest = level().getBlockEntity(site); table.set(chest, net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON); chest.setChanged(); return null; });
        goTo(site.offset(900, 300, 0));
        boolean left = until(1200, () -> !cubes().isLoaded(site));
        goTo(site.offset(2, 0, 0));
        ticks(60);
        String now = id(at(site).getBlock());
        check("a loot chest becomes Lootr's as its cube loads", now.startsWith("lootr:"), now + ", unloaded in between " + left);
        run("gamemode survival");
        useOn(site.above().below());
        ticks(5);
        if (!now.startsWith("lootr:")) { useOn(site); ticks(5); }
        check("and opens with loot", on(() -> player.containerMenu != player.inventoryMenu && player.containerMenu.slots.stream().limit(27).anyMatch(s -> s.hasItem())), on(() -> player.containerMenu.getClass().getSimpleName() + " on " + at(site)));
        on(() -> { player.closeContainer(); return null; });
    }

    private void backpacks() {
        for (BlockPos place : new BlockPos[]{valley.offset(-20, 0, 30), top.offset(20, 0, 0)}) {
            BlockPos site = ground(place.getX(), place.getZ());
            run("gamemode creative");
            goTo(site);
            pad(site, 9, 6);
            goTo(site);
            hold("travelersbackpack:standard");
            on(() -> { player.setShiftKeyDown(true); return null; });
            ticks(3);
            useOn(site.offset(2, -1, 0));
            ticks(3);
            on(() -> { player.setShiftKeyDown(false); return null; });
            check("a backpack can be set down at Y " + site.getY(), id(at(site.offset(2, 0, 0)).getBlock()).startsWith("travelersbackpack:"), at(site.offset(2, 0, 0)));
            set(site.offset(2, 0, 0), Blocks.AIR);
            run("clear @s");
            run("gamemode survival");
            run("gamerule keep_inventory false");
            on(() -> method("com.tiviacz.travelersbackpack.attachment.AttachmentUtils", "equipBackpack").invoke(null, player, new ItemStack(item("travelersbackpack:standard"))));
            ticks(3);
            die();
            run("gamemode creative");
            goTo(site);
            List<BlockPos> found = on(() -> BlockPos.betweenClosedStream(site.offset(-13, -8, -13), site.offset(13, 8, 13)).filter(p -> id(level().getBlockState(p).getBlock()).startsWith("travelersbackpack:")).map(BlockPos::immutable).toList());
            long dropped = on(() -> level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(site).inflate(16), e -> BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getNamespace().equals("travelersbackpack")).size());
            check("dying leaves the worn backpack standing there", found.size() == 1, found + ", dropped as an item " + dropped);
        }
    }

    private void paths() {
        run("gamemode creative");
        BlockPos site = ground(valley.getX(), valley.getZ() - 40);
        goTo(site);
        pad(site, 6, 4);
        on(() -> { for (int x = -3; x <= 3; x++) for (int z = -1; z <= 1; z++) level().setBlockAndUpdate(site.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState()); return null; });
        run("gamemode survival");
        goTo(site);
        // back and forth over the same few blocks; a sprint covers one in about four ticks
        Trip walk = travel(true, 2400, (at, t) -> id(level().getBlockState(site.below()).getBlock()).startsWith("trmt:") ? null : new Vec3((t / 16) % 2 == 0 ? 0.28 : -0.28, 0, 0));
        check("walking wears a path", id(at(site.below()).getBlock()).startsWith("trmt:"), at(site.below()) + " " + walk);
        run("gamemode creative");
    }

    /** Every block item, set down here and in the End: what only the End takes has a limit of its own. */
    private void placing() {
        run("gamemode creative");
        BlockPos site = ground(valley.getX() + 40, valley.getZ() - 40);
        goTo(site);
        pad(site, 4, 6);
        goTo(site.offset(3, 0, 3));
        ServerLevel end = server.getLevel(Level.END);
        BlockPos other = new BlockPos(504, 100, 504);
        on(() -> { for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) end.getChunk((other.getX() >> 4) + x, (other.getZ() >> 4) + z); return null; });
        Map<String, List<String>> worse = new TreeMap<>();
        int[] tried = {0, 0};
        List<BlockItem> items = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof BlockItem).map(i -> (BlockItem) i).toList();
        for (Block floor : new Block[]{Blocks.STONE, Blocks.GRASS_BLOCK}) for (int from = 0; from < items.size(); from += 100) {
            List<BlockItem> some = items.subList(from, Math.min(items.size(), from + 100));
            on(() -> {
                for (BlockItem i : some) {
                    boolean there = place(end, other, floor, i), here = place(level(), site, floor, i);
                    tried[0]++;
                    if (here) tried[1]++;
                    if (there && !here) worse.computeIfAbsent(BuiltInRegistries.ITEM.getKey(i).getNamespace(), n -> new ArrayList<>()).add(BuiltInRegistries.ITEM.getKey(i).getPath());
                }
                return null;
            });
            ticks(1);
        }
        run("kill @e[type=item]");
        check("blocks can be set down as elsewhere", worse.isEmpty(), tried[1] + " of " + tried[0] + " set down; not here but in the End: " + worse);
    }

    private boolean place(ServerLevel level, BlockPos at, Block floor, BlockItem item) {
        for (int y = 0; y < 4; y++) level.setBlock(at.above(y), Blocks.AIR.defaultBlockState(), 18);
        level.setBlock(at.below(), floor.defaultBlockState(), 18);
        try {
            item.place(new BlockPlaceContext(level, player, InteractionHand.MAIN_HAND, new ItemStack(item), new BlockHitResult(Vec3.atCenterOf(at).add(0, -0.5, 0), Direction.UP, at.below(), false)) {});
            return !level.getBlockState(at).isAir();
        } catch (RuntimeException broken) {
            return false;
        } finally {
            for (int y = 3; y >= 0; y--) level.setBlock(at.above(y), Blocks.AIR.defaultBlockState(), 18);
        }
    }

    /** Every sapling, grown here and in the End. */
    private void saplings() {
        run("gamemode creative");
        BlockPos site = ground(valley.getX() + 90, valley.getZ() - 90);
        goTo(site);
        pad(site, 14, 40);
        goTo(site.offset(0, 8, 13));
        ServerLevel end = server.getLevel(Level.END);
        BlockPos other = new BlockPos(504, 100, 504);
        on(() -> {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) end.getChunk((other.getX() >> 4) + x, (other.getZ() >> 4) + z);
            for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) end.setBlock(other.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 18);
            return null;
        });
        Set<String> worse = new TreeSet<>(), never = new TreeSet<>();
        int grew = 0;
        for (Block sapling : BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof SaplingBlock).toList()) {
            boolean there = on(() -> grow(end, other, (SaplingBlock) sapling)), here = on(() -> grow(level(), site, (SaplingBlock) sapling));
            if (here) grew++;
            else (there ? worse : never).add(id(sapling));
        }
        check("saplings grow as elsewhere", worse.isEmpty(), grew + " grew; not here but in the End " + worse + "; in neither " + never);
    }

    /** elysium-flora's trees, which come from templates, planted here. */
    private void templates() {
        run("gamemode creative");
        BlockPos site = ground(valley.getX() + 90, valley.getZ() + 90);
        goTo(site);
        pad(site, 14, 45);
        Set<String> grew = new TreeSet<>(), not = new TreeSet<>();
        var all = on(() -> level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).listElements()
                .filter(f -> f.value().feature().getClass().getSimpleName().equals("TemplateTreeFeature")).toList());
        for (var tree : all) {
            boolean ok = on(() -> {
                for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) level().setBlock(site.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 18);
                boolean made = tree.value().place(level(), level().getChunkSource().getGenerator(), level().getRandom(), site);
                for (BlockPos p : BlockPos.betweenClosed(site.offset(-14, 0, -14), site.offset(14, 50, 14))) if (!level().getBlockState(p).isAir()) level().setBlock(p, Blocks.AIR.defaultBlockState(), 18);
                return made;
            });
            (ok ? grew : not).add(tree.key().identifier().toString());
        }
        check("template trees stand at Y " + site.getY(), !grew.isEmpty() && not.isEmpty(), grew.size() + " of " + all.size() + "; not " + not.stream().limit(5).toList());
    }

    private boolean grow(ServerLevel level, BlockPos at, SaplingBlock sapling) {
        boolean grown = false;
        for (int size = 1; size <= 4 && !grown; size++) for (int tries = 0; tries < 6 && !grown; tries++) {
            for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
                level.setBlock(at.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 18);
                level.setBlock(at.offset(x, 0, z), sapling.defaultBlockState().setValue(SaplingBlock.STAGE, 1), 18);
            }
            sapling.advanceTree(level, at, level.getBlockState(at), level.getRandom());
            grown = !level.getBlockState(at).is(sapling);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-14, 0, -14), at.offset(15, 45, 15))) if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
        }
        return grown;
    }

    private static final Set<String> CREATURES = Set.of("naturalist", "friendsandfoes", "crittersandcompanions", "sealife", "ambient_creatures", "birdsandflocks", "wilderwild", "elysium_pigeons", "elysium_fauna", "travelersbackpack");

    /** One of each modded creature on a walled floor high up: a while later all are alive and none is in rock or far off. */
    private void creatures() {
        run("gamemode creative");
        run("difficulty normal");
        run("gamerule spawn_mobs false");
        noon();
        BlockPos site = ground(valley.getX() - 90, valley.getZ() - 90);
        goTo(site);
        pad(site, 20, 24);
        BlockPos pool = site.offset(12, -1, 12);
        on(() -> { for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (int y = -9; y <= 0; y++) level().setBlock(pool.offset(x, y, z), (Math.abs(x) == 6 || Math.abs(z) == 6 || y == -9 ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 2); return null; });
        goTo(site.above(3));
        run("kill @e[type=!player]");
        record Seen(Mob mob, double start, double[] range, int[] inWall) {}
        List<Seen> all = new ArrayList<>();
        Set<String> refused = new TreeSet<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!CREATURES.contains(key.getNamespace())) continue;
            on(() -> {
                boolean wet = type.getCategory().getName().contains("water");
                BlockPos at = wet ? pool.offset(all.size() % 5 - 2, -6, all.size() / 5 % 5 - 2) : site.offset(all.size() * 7 % 27 - 18, 0, all.size() * 5 % 23 - 18);
                try {
                    Entity made = type.create(level(), EntitySpawnReason.COMMAND);
                    if (!(made instanceof Mob mob)) return null;
                    mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                    mob.setInvulnerable(true);
                    mob.setPersistenceRequired();
                    mob.finalizeSpawn(level(), level().getCurrentDifficultyAt(at), EntitySpawnReason.COMMAND, null);
                    if (level().addFreshEntity(mob)) all.add(new Seen(mob, mob.getY(), new double[]{mob.getY(), mob.getY()}, new int[1]));
                    else refused.add(key.toString());
                } catch (RuntimeException broken) { refused.add(key + " " + broken); }
                return null;
            });
        }
        for (int t = 0; t < 120; t++) {
            on(() -> { for (Seen s : all) { double y = s.mob.getY(); s.range[0] = Math.min(s.range[0], y); s.range[1] = Math.max(s.range[1], y); if (s.mob.isInWall()) s.inWall[0]++; } return null; });
            ticks(5);
        }
        check("every creature can be made", refused.isEmpty(), all.size() + " made; not " + refused);
        List<String> gone = on(() -> all.stream().filter(s -> !s.mob.isAlive() && s.mob.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK).map(s -> id(s.mob) + " " + s.mob.getRemovalReason() + " at " + (int) (s.mob.getY() - s.start)).toList());
        // these hide or spin a cocoon by themselves, and the pack's settings turn Naturalist's versions of the others off
        List<String> lost = gone.stream().filter(g -> !g.contains("DISCARDED") || !g.matches("naturalist:(firefly|caterpillar|butterfly|capybara|crab|dragonfly|snail) .*")).toList();
        check("all are alive after 30 s", lost.isEmpty(), lost + ", gone as they should " + gone);
        List<String> stuck = on(() -> all.stream().filter(s -> s.inWall[0] > 12).map(s -> id(s.mob) + " " + s.inWall[0] + "/120").toList());
        check("none suffocates", stuck.isEmpty(), stuck);
        List<String> fell = on(() -> all.stream().filter(s -> s.range[0] < s.start - 40 || s.range[1] > s.start + 150).map(s -> id(s.mob) + String.format(" %.0f to %.0f", s.range[0] - s.start, s.range[1] - s.start)).toList());
        check("none falls or shoots away", fell.isEmpty(), fell);
        log("height ranges of those that left the floor: " + on(() -> all.stream().filter(s -> s.range[1] > s.start + 3).map(s -> id(s.mob) + String.format(" %.0f..%.0f", s.range[0] - s.start, s.range[1] - s.start)).toList()));
        run("kill @e[type=!player]");
        run("gamerule spawn_mobs true");
        pet(site);
    }

    /** Animals that remember a place keep it over a save, at heights a packed position cannot hold. */
    private void pet(BlockPos site) {
        String result = on(() -> {
            Entity rat = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("naturalist:rat")).create(level(), EntitySpawnReason.COMMAND);
            BlockPos high = new BlockPos(site.getX(), 3000, site.getZ()), work = high.offset(3, 1, 2);
            rat.snapTo(high.getX(), high.getY(), high.getZ(), 0, 0);
            rat.getClass().getMethod("setWorkstation", BlockPos.class).invoke(rat, work);
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level().registryAccess());
            rat.saveWithoutId(out);
            Entity back = rat.getType().create(level(), EntitySpawnReason.COMMAND);
            back.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level().registryAccess(), out.buildResult()));
            Object got = back.getClass().getMethod("getWorkstationPos").invoke(back);
            return work.equals(got) ? "" : work + " came back as " + got;
        });
        check("a rat remembers its workplace at Y 3000", result.isEmpty(), result);
    }

    /** Whether each modded water animal's own rule lets it appear just under the surface of a lake here. */
    private void waters() {
        run("gamemode creative");
        run("difficulty normal");
        BlockPos lake = null;
        var ground = cubes().generator();
        for (int r = 0; r < 16000 && lake == null; r += 100) for (int a = 0; a < 36 && lake == null; a++) {
            int x = valley.getX() + (int) (r * Math.cos(a * Math.PI / 18)), z = valley.getZ() + (int) (r * Math.sin(a * Math.PI / 18));
            try { if ((long) ground.waterY(x, z) - ground.surfaceY(x, z) > 5) lake = new BlockPos(x, ground.waterY(x, z), z); } catch (RuntimeException offMap) { }
        }
        check("there is a lake", lake != null, lake);
        if (lake == null) return;
        BlockPos in = lake.below(3);
        goTo(lake.above(3));
        List<String> yes = new ArrayList<>(), no = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!type.getCategory().getName().contains("water") || !CREATURES.contains(key.getNamespace())) continue;
            boolean may = on(() -> { for (int i = 0; i < 200; i++) if (net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(type, level(), EntitySpawnReason.NATURAL, in, level().getRandom())) return true; return false; });
            (may ? yes : no).add(key.toString());
        }
        check("fish may appear in a lake at Y " + in.getY(), yes.size() > no.size(), at(in) + " yes " + yes + ", no " + no);
    }

    /** Birds and Flocks' own spawning, by day in the valley. */
    private void flocks() {
        run("gamemode creative");
        run("difficulty normal");
        noon();
        goTo(ground(valley.getX(), valley.getZ()));
        run("kill @e[type=!player]");
        ticks(40); // what was killed takes a second to go
        run("gamerule spawn_mobs true");
        // Every region's flocks, by the biomes' own lists.
        String wrong = on(() -> {
            StringBuilder out = new StringBuilder();
            int[] n = {0};
            level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).listElements().filter(b -> b.key().identifier().getPath().startsWith("eco/")).forEach(b -> {
                int birds = 0, all = 0;
                for (var w : b.value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap()) {
                    String id = BuiltInRegistries.ENTITY_TYPE.getKey(w.value().type()).toString();
                    all += w.weight();
                    if (id.startsWith("birdsandflocks:")) birds += w.weight();
                    if (id.endsWith("glacier_penguin")) out.append(b.key().identifier()).append(" has penguins, ");
                }
                if (birds == 0 || all > birds && birds > all * 0.5) out.append(b.key().identifier()).append(' ').append(birds).append(" of ").append(all).append(", ");
                n[0]++;
            });
            log("     " + n[0] + " regional biomes");
            return out.toString();
        });
        check("every regional biome has birds, and no more than it should", wrong.isEmpty(), wrong.length() > 600 ? wrong.substring(0, 600) : wrong);
        // How often flocks come by themselves: the mod tries every 20 s while no bird is near. An hour of tries in each of eight places.
        run("tick freeze");
        int[] flocks = {0};
        for (int i = 0; i < 8; i++) {
            goTo(ground(valley.getX() + 300 * i, valley.getZ()));
            java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
            on(() -> {
                for (int t = 0; t < 180; t++) {
                    java.util.Set<Mob> old = new java.util.HashSet<>(birds());
                    tryFlock();
                    List<Mob> came = birds().stream().filter(b -> !old.contains(b)).toList();
                    if (came.isEmpty()) continue;
                    flocks[0]++;
                    kinds.merge(id(came.getFirst()).split(":")[1] + " x" + came.size(), 1, Integer::sum);
                    came.forEach(Mob::discard);
                }
                return null;
            });
            log("     180 tries at " + at(player.blockPosition().below()) + " in " + on(() -> level().getBiome(player.blockPosition()).getRegisteredName()) + ": " + kinds);
        }
        run("tick unfreeze");
        check("flocks come now and then, not all the time", flocks[0] > 15 && flocks[0] < 1000, flocks[0] + " of 1440 tries");
        goTo(ground(valley.getX(), valley.getZ()));
        // The mod tries once in 20 s, so its own attempt is made many times. Birds of the earlier sections may still be about.
        java.util.Set<java.util.UUID> before = on(() -> birds().stream().map(Mob::getUUID).collect(java.util.stream.Collectors.toSet()));
        java.util.function.Supplier<List<Mob>> fresh = () -> birds().stream().filter(b -> !before.contains(b.getUUID())).toList();
        int[] tries = {0};
        on(() -> {
            while (fresh.get().isEmpty() && tries[0]++ < 2000) tryFlock();
            return null;
        });
        List<Mob> birds = on(fresh::get);
        check("a flock comes", !birds.isEmpty(), on(() -> birds.stream().map(GearTest::id).distinct().toList()) + " " + birds.size() + " after " + tries[0] + " tries; creatures of " + on(() -> {
            var biome = level().getBiome(player.blockPosition());
            return biome.getRegisteredName() + " " + biome.value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap().stream().map(w -> BuiltInRegistries.ENTITY_TYPE.getKey(w.value().type()) + " " + w.weight()).toList();
        }));
        double[] high = {0};
        int[] landed = {0};
        for (int t = 0; t < 240; t++) {
            on(() -> { for (Mob b : birds) if (b.isAlive()) { high[0] = Math.max(high[0], b.getY() - ground(b.blockPosition().getX(), b.blockPosition().getZ()).getY()); if (b.onGround()) landed[0]++; } return null; });
            ticks(5);
        }
        check("birds fly", high[0] > 6, String.format("%.0f blocks over the ground at most, on the ground in %d looks, ", high[0], landed[0])
                + on(() -> birds.stream().map(b -> id(b) + " " + b.position() + " " + (b.isAlive() ? "alive" : b.getRemovalReason()) + " after " + b.tickCount + " ticks, player " + (int) b.distanceTo(player) + " away").toList()));
        check("and are not stuck in rock", on(() -> birds.stream().noneMatch(b -> b.isAlive() && b.isInWall())), "");
    }

    private void tryFlock() throws Exception {
        Method attempt = Class.forName("dev.birdsandflocks.variant.fabric.mc26_2.bird.BirdNaturalSpawns").getDeclaredMethod("trySpawnFlock", net.minecraft.server.level.ServerLevel.class, net.minecraft.server.level.ServerPlayer.class);
        attempt.setAccessible(true);
        attempt.invoke(null, level(), player);
    }

    private List<Mob> birds() {
        return level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(160), m -> id(m).startsWith("birdsandflocks:"));
    }

    @Override void reload() throws Exception {
        List<String> found = java.nio.file.Files.readAllLines(java.nio.file.Path.of("geartest.txt"));
        section("after a restart", () -> {
            player = join("Tester");
            run("gamemode creative");
            List<BlockPos> stones = new ArrayList<>();
            for (String line : found) {
                if (line.isEmpty()) continue;
                String[] w = line.split(" ");
                BlockPos at = new BlockPos(Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3]));
                if (w[0].equals("waystone")) stones.add(at);
                if (w[0].equals("drone")) {
                    goTo(at);
                    ticks(300);
                    List<Mob> guards = about(Mob.class, 128, m -> id(m).equals("elysium_sentry:drone") && m.hasCustomName() && m.getCustomName().getString().equals("Guard"));
                    check("the drone still keeps its post", guards.size() == 1 && on(() -> guards.getFirst().position().distanceTo(Vec3.atCenterOf(at))) < 60 && on(() -> guards.getFirst().getY() - at.getY()) > 2, on(() -> guards.stream().map(g -> g.position().subtract(Vec3.atCenterOf(at))).toList()));
                }
            }
            if (stones.size() == 2) {
                goTo(stones.get(0).offset(-2, 0, 0));
                Object low = waystoneAt(stones.get(0));
                var all = (java.util.Collection<?>) on(() -> method("net.blay09.mods.waystones.api.WaystonesAPI", "getAllWaystones").invoke(null, server));
                Object high = all.stream().filter(w -> { try { return stones.get(1).equals(w.getClass().getMethod("getPos").invoke(w)); } catch (ReflectiveOperationException e) { return false; } }).findFirst().orElse(null);
                check("waystones are remembered at their heights", low != null && high != null, all.size() + " known");
                String way = high == null ? "" : warp(high);
                ticks(40);
                check("and warp after a restart", on(() -> player.blockPosition().closerThan(stones.get(1), 4)), on(player::blockPosition) + " " + way);
            }
        });
    }
}
