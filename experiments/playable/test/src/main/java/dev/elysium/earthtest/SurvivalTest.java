package dev.elysium.earthtest;

import com.mojang.authlib.GameProfile;
import dev.elysium.earth.EarthSpawn;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSource;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.gate.TearBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Plays through survival basics on a dedicated server with a stand-in player, in two boots:
 * -Dearthtest=play, then -Dearthtest=reload on the same world. Every check prints one [earthtest] line;
 * a failed check does not stop the rest. The last line is RESULT with the number that failed.
 */
public class SurvivalTest implements ModInitializer {
    MinecraftServer server;
    volatile long tick;
    int failed;
    ServerPlayer player;
    EmbeddedChannel wire;

    /** Whether this is the test to run: others that build on it have a switch of their own. */
    boolean wanted() { return !Boolean.getBoolean("earthtest.bones") && System.getProperty("earthtest.restart") == null && System.getProperty("earthtest.ride") == null && System.getProperty("earthtest.save") == null && System.getProperty("earthtest.load") == null && System.getProperty("earthtest.carts") == null && System.getProperty("earthtest.capital") == null && !Boolean.getBoolean("earthtest.latelight") && System.getProperty("earthtest.homes") == null && System.getProperty("earthtest.nether") == null && System.getProperty("earthtest.lethe") == null && !Boolean.getBoolean("timbertest") && !Boolean.getBoolean("earthtest.nearspawn") && !Boolean.getBoolean("earthtest.weather") && !Boolean.getBoolean("earthtest.daylight") && !Boolean.getBoolean("earthtest.newcomer") && !Boolean.getBoolean("earthtest.goto") && System.getProperty("earthtest.spawns") == null && System.getProperty("earthtest.wild.year") == null && System.getProperty("earthtest.birds") == null && System.getProperty("earthtest.shops") == null && System.getProperty("earthtest.dig") == null && System.getProperty("earthtest.masts") == null && !Boolean.getBoolean("earthtest.machines") && !Boolean.getBoolean("earthtest.surface") && !Boolean.getBoolean("geartest") && !Boolean.getBoolean("earthtest.map") && System.getProperty("earthtest.seasons") == null && System.getProperty("earthtest.court") == null && System.getProperty("earthtest.domain") == null && System.getProperty("earthtest.far") == null && System.getProperty("earthtest.town") == null && System.getProperty("earthtest.join") == null && !Boolean.getBoolean("earthtest.bonfire") && !Boolean.getBoolean("earthtest.passage") && System.getProperty("earthtest.travel") == null && System.getProperty("earthtest.villages") == null && System.getProperty("earthtest.power") == null && System.getProperty("earthtest.dishes") == null; }

    /** What the player reports each tick instead of standing still, while a test moves them. */
    volatile Runnable moves;
    /** Times the server put the player back somewhere: teleports, and moves it did not accept. */
    volatile int corrections;

    /** The longest time between two ticks since this was last set to 0, in milliseconds. */
    volatile long worst;
    private long ticked;

    /** Server thread, each tick: answers what a real client would, and ticks the player as its connection does. */
    void pump() {
        if (wire == null || player == null || player.connection == null) return;
        for (Object sent; (sent = wire.readOutbound()) != null; ) answer(sent);
        player.connection.tick();
        // A client reports where it stands; blocks it touches, such as portals, act on those reports.
        if (moves != null) moves.run();
        else if (player.isAlive() && !player.isSleeping()) player.connection.handleMovePlayer(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(player.position(), true, false));
    }

    void answer(Object sent) {
        var game = player.connection;
        switch (sent) {
            case net.minecraft.network.protocol.game.ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::answer);
            case net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket moved -> {
                    corrections++;
                    game.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(moved.id()));
            }
            case net.minecraft.network.protocol.common.ClientboundKeepAlivePacket alive ->
                    game.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(alive.getId()));
            case net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket batch ->
                    game.handleChunkBatchReceived(new net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket(20));
            case net.minecraft.network.protocol.game.ClientboundRespawnPacket world ->
                    game.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            default -> {}
        }
    }

    @Override public void onInitialize() {
        String mode = System.getProperty("earthtest");
        if (mode == null || !wanted()) return;
        start(mode.equals("play") ? this::play : this::reload);
    }

    /** Runs a script beside the server once it is up, then stops the server. */
    void start(Step steps) {
        ServerTickEvents.END_SERVER_TICK.register(s -> { long now = System.nanoTime(); if (ticked != 0) worst = Math.max(worst, (now - ticked) / 1_000_000); ticked = now; pump(); tick++; synchronized (this) { notifyAll(); } });
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            server = s;
            Thread thread = new Thread(() -> {
                try {
                    steps.run();
                } catch (Throwable broken) {
                    failed++;
                    log("FAIL script stopped: " + broken);
                    broken.printStackTrace();
                }
                log("RESULT " + (failed == 0 ? "PASS" : failed + " FAILED"));
                server.halt(false);
            }, "earthtest");
            thread.setDaemon(true);
            thread.start();
        });
    }

    // Script helpers ------------------------------------------------------------------------------

    static void log(String line) { System.out.println("[earthtest] " + line); }

    void check(String what, boolean ok, Object detail) {
        if (!ok) failed++;
        log((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")");
    }

    /** Runs on the server thread and returns its result; a throw counts as a failed check. */
    <T> T on(Callable<T> action) {
        if (server.isSameThread()) try { return action.call(); } catch (Exception e) { throw new RuntimeException(e); }
        try { return server.submit(() -> { try { return action.call(); } catch (Exception e) { throw new RuntimeException(e); } }).join(); }
        catch (RuntimeException broken) { throw broken; }
    }

    /** Waits n ticks, and as long as they should last: a server catching up runs them faster than its workers follow. */
    void ticks(int n) {
        try { Thread.sleep(n * 50L); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
        long until = tick + 1;
        synchronized (this) {
            while (tick < until) try { wait(1000); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
        }
    }

    boolean until(int limit, BooleanSupplier done) {
        for (int i = 0; i < limit; i += 2) { if (on(done::getAsBoolean)) return true; ticks(2); }
        return false;
    }

    interface Step { void run() throws Exception; }

    /** Sections to run besides the first and last, by the start of their names, or all of them. */
    private static final List<String> ONLY = List.of(System.getProperty("earthtest.only", "").split(","));

    void section(String name, Step step) {
        if (!ONLY.contains("") && !name.equals("spawn") && !name.startsWith("things") && !name.startsWith("after") && ONLY.stream().noneMatch(name::startsWith)) return;
        long start = System.nanoTime();
        log("-- " + name);
        try { step.run(); }
        catch (Throwable broken) { failed++; log("FAIL " + name + " threw " + broken); broken.printStackTrace(); }
        log("   took " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    void run(String command) {
        on(() -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withEntity(player).withLevel(player.level()).withPosition(player.position()), command);
            return null;
        });
    }

    ServerLevel level() { return server.overworld(); }
    ServerCubeWorld cubes() { return EarthSpawn.cubes(level()); }
    BlockState at(BlockPos pos) { return on(() -> level().getBlockState(pos)); }
    void set(BlockPos pos, Block block) { on(() -> level().setBlockAndUpdate(pos, block.defaultBlockState())); }

    ServerPlayer join(String name) {
        return on(() -> {
            GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer made = new ServerPlayer(server, level(), profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            wire = new EmbeddedChannel(connection);
            BlockPos spawn = level().getRespawnData().pos();
            Vec3 at = EarthSpawn.near(level(), cubes(), spawn);
            made.snapTo(at.x, at.y, at.z, 0, 0);
            server.getPlayerList().placeNewPlayer(connection, made, cookie);
            made.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            return made;
        });
    }

    void goTo(BlockPos pos) {
        on(() -> player.teleportTo(level(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, java.util.Set.of(), 0, 0, true));
        until(200, () -> cubes().readyAround(pos));
        ticks(20);
    }

    /** A flat stone floor with open air above it, for tests that need a known place. */
    void pad(BlockPos centre, int reach, int height) {
        on(() -> {
            for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
                level().setBlock(centre.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
                for (int dy = 0; dy < height; dy++) level().setBlock(centre.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2);
            }
            return null;
        });
        ticks(5);
    }

    void midnight() { run("time set midnight"); }
    void noon() { run("time set noon"); }

    <T extends Entity> List<T> about(Class<T> type, double reach, Predicate<T> test) {
        return on(() -> level().getEntitiesOfClass(type, player.getBoundingBox().inflate(reach), test));
    }

    // The play-through -----------------------------------------------------------------------------

    void play() {
        BlockPos[] home = new BlockPos[1];
        section("spawn", () -> {
            BlockPos spawn = on(() -> level().getRespawnData().pos());
            int ground = on(() -> cubes().generator().surfaceY(spawn.getX(), spawn.getZ()));
            check("spawn point on the ground", Math.abs(spawn.getY() - ground) <= 3, spawn.toShortString() + ", ground " + ground);
            player = join("Tester");
            run("gamemode survival");
            ticks(40);
            BlockPos feet = on(player::blockPosition);
            check("player stands on solid ground", on(() -> level().getBlockState(feet.below()).isSolid() && !player.isInWall()),
                    feet.toShortString() + " on " + at(feet.below()));
            check("player alive after 2 s", on(() -> player.isAlive() && player.getHealth() == player.getMaxHealth()), on(player::getHealth));
            home[0] = feet;
        });
        BlockPos base = home[0].offset(24, 0, 0);
        BlockPos pad = on(() -> { cubes().loadAround(base); return new BlockPos(base.getX(), level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ()) + 1, base.getZ()); });
        run("gamemode creative");
        goTo(pad);
        pad(pad, 12, 40);           // clear of the crowns of tall trees about it

        section("heights and light", () -> {
            check("getHeight is the floor's top", on(() -> level().getHeight(Heightmap.Types.MOTION_BLOCKING, pad.getX(), pad.getZ())) == pad.getY(), pad);
            until(100, () -> cubes().lightReady(pad));
            check("open sky light is 15", on(() -> level().getBrightness(LightLayer.SKY, pad)) == 15, on(() -> level().getBrightness(LightLayer.SKY, pad)));
            check("canSeeSky", on(() -> level().canSeeSky(pad)), "");
            set(pad.offset(5, 0, 5), Blocks.TORCH);
            boolean lit = until(100, () -> level().getBrightness(LightLayer.BLOCK, pad.offset(5, 0, 7)) == 12);
            check("torch lights blocks around it", lit, on(() -> level().getBrightness(LightLayer.BLOCK, pad.offset(5, 0, 7))) + " by " + at(pad.offset(5, 0, 5)) + ", ready " + on(() -> cubes().lightReady(pad.offset(5, 0, 7))));
            set(pad.offset(5, 0, 5), Blocks.AIR);
        });

        section("water, sand, plants, redstone", () -> {
            BlockPos w = pad.offset(-6, 1, -6);
            set(w, Blocks.WATER);
            check("water flows", until(100, () -> level().getFluidState(w.offset(2, -1, 0)).isSource() || !level().getFluidState(w.offset(2, -1, 0)).isEmpty()), at(w.offset(2, -1, 0)));
            set(w, Blocks.AIR);
            check("water dries up", until(200, () -> level().getFluidState(w.offset(2, -1, 0)).isEmpty()), at(w.offset(2, -1, 0)));
            BlockPos s = pad.offset(-6, 6, 6);
            set(s, Blocks.SAND);
            check("sand falls and lands", until(100, () -> level().getBlockState(s.below(6)).is(Blocks.SAND)), at(s.below(6)));
            BlockPos crop = pad.offset(6, 0, -6);
            on(() -> { level().setBlockAndUpdate(crop.below(), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7)); level().setBlockAndUpdate(crop, Blocks.WHEAT.defaultBlockState()); return null; });
            run("gamerule random_tick_speed 3000");
            check("wheat grows by random ticks", until(400, () -> level().getBlockState(crop).is(Blocks.WHEAT) && level().getBlockState(crop).getValue(net.minecraft.world.level.block.CropBlock.AGE) > 2), at(crop));
            BlockPos vine = pad.offset(6, 3, 6);
            for (Block berries : List.of(Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT)) {
                set(vine.above(), Blocks.STONE);
                on(() -> level().setBlock(vine, berries.defaultBlockState().setValue(net.minecraft.world.level.block.CaveVines.BERRIES, true), 2));
                String picked = on(() -> {
                    try { net.minecraft.world.level.block.CaveVines.use(null, level().getBlockState(vine), level(), vine); } catch (RuntimeException e) { return e.toString(); }
                    return level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(vine).inflate(3)).stream().map(e -> e.getItem().toString()).toList().toString();
                });
                check("glow berries can be picked", picked.contains("glow_berries"), picked);
                run("kill @e[type=item]");
            }
            set(vine, Blocks.AIR); set(vine.above(), Blocks.AIR);
            BlockPos sapling = pad.offset(8, 0, 8);
            on(() -> { level().setBlockAndUpdate(sapling.below(), Blocks.DIRT.defaultBlockState()); level().setBlockAndUpdate(sapling, Blocks.OAK_SAPLING.defaultBlockState()); return null; });
            check("sapling grows into a tree", until(600, () -> level().getBlockState(sapling).is(Blocks.OAK_LOG)), at(sapling));
            run("gamerule random_tick_speed 3");
            BlockPos lamp = pad.offset(0, 0, 8);
            set(lamp, Blocks.REDSTONE_LAMP);
            for (int i = 1; i <= 4; i++) set(lamp.offset(-i, 0, 0), Blocks.REDSTONE_WIRE);
            set(lamp.offset(-5, 0, 0), Blocks.REDSTONE_BLOCK);
            check("redstone lights a lamp", until(20, () -> level().getBlockState(lamp).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT)), at(lamp));
            BlockPos piston = pad.offset(0, 0, 10);
            on(() -> level().setBlockAndUpdate(piston, Blocks.PISTON.defaultBlockState().setValue(net.minecraft.world.level.block.DirectionalBlock.FACING, Direction.UP)));
            set(piston.above(), Blocks.IRON_BLOCK);
            set(piston.east(), Blocks.REDSTONE_BLOCK);
            check("piston pushes", until(40, () -> level().getBlockState(piston.above(2)).is(Blocks.IRON_BLOCK)), at(piston.above(2)));
            BlockPos hopper = pad.offset(-9, 1, 0);
            set(hopper.below(), Blocks.CHEST); set(hopper, Blocks.HOPPER);
            run("summon item " + (hopper.getX() + 0.5) + " " + (hopper.getY() + 1.2) + " " + (hopper.getZ() + 0.5) + " {Item:{id:\"minecraft:diamond\",count:3}}");
            check("hopper fills a chest", until(100, () -> level().getBlockEntity(hopper.below()) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest
                    && chest.countItem(net.minecraft.world.item.Items.DIAMOND) == 3), "3 diamonds");
        });

        section("in water and lava", () -> {
            BlockPos tank = pad.offset(-8, 0, 5), feet = tank.offset(1, 0, 1);
            String box = (tank.getX() - 1) + " " + tank.getY() + " " + (tank.getZ() - 1) + " " + (tank.getX() + 3) + " " + (tank.getY() + 3) + " " + (tank.getZ() + 3);
            String inside = tank.getX() + " " + tank.getY() + " " + tank.getZ() + " " + (tank.getX() + 2) + " " + (tank.getY() + 2) + " " + (tank.getZ() + 2);  // under a lid, or it runs out
            run("fill " + box + " minecraft:glass");
            run("fill " + inside + " minecraft:water");
            goTo(feet);
            check("a player is in water", until(40, player::isInWater), at(feet));
            check("with their head under", until(40, player::isUnderWater), on(player::getEyePosition));
            check("a sprint there becomes a swim", on(() -> { player.getAbilities().flying = false; player.setSprinting(true); player.updateSwimming(); return player.isSwimming(); }), on(player::getPose));
            on(() -> { player.setSprinting(false); player.updateSwimming(); return null; });
            goTo(pad);
            check("and is dry again outside", until(40, () -> !player.isInWater()), at(pad));
            var cow = on(() -> EntityTypes.COW.spawn(level(), feet, EntitySpawnReason.COMMAND));
            check("a cow floats up", until(200, () -> cow.getY() > feet.getY() + 1), on(cow::position));
            on(() -> { cow.discard(); return null; });
            run("fill " + inside + " minecraft:air");  // lava let into water turns to obsidian
            run("fill " + inside + " minecraft:lava");
            var other = on(() -> EntityTypes.COW.spawn(level(), feet, EntitySpawnReason.COMMAND));
            check("lava burns", until(100, () -> other.isInLava() && other.getHealth() < other.getMaxHealth()), on(other::getHealth) + " in " + at(feet));
            on(() -> { other.discard(); return null; });
            run("fill " + box + " minecraft:air");
        });

        section("mining and building", () -> {
            run("gamemode survival");
            run("item replace entity @s weapon.mainhand with minecraft:diamond_pickaxe");
            BlockPos stone = pad.offset(2, -1, 0);
            on(() -> { player.gameMode.destroyBlock(stone); return null; });
            check("stone breaks and drops", until(40, () -> level().getBlockState(stone).isAir()
                    && (!level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(stone).inflate(3)).isEmpty()
                    || player.getInventory().countItem(net.minecraft.world.item.Items.COBBLESTONE) > 0)), at(stone));
            run("gamemode creative");
            for (int y : new int[]{-1000, 200, 1200, 5000, 12000}) {
                BlockPos spot = new BlockPos(pad.getX() + 40, y, pad.getZ());
                goTo(spot);
                set(spot.below(), Blocks.STONE); set(spot, Blocks.AIR); set(spot.above(), Blocks.AIR);
                run("item replace entity @s weapon.mainhand with minecraft:oak_planks 64");
                var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(spot.below()).add(0, 0.5, 0), Direction.UP, spot.below(), false);
                on(() -> player.teleportTo(level(), spot.getX() + 2.5, spot.getY() + 1, spot.getZ() + 0.5, java.util.Set.of(), 0, 0, true));
                ticks(3);
                on(() -> { player.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(net.minecraft.world.InteractionHand.MAIN_HAND, hit, 1)); return null; });
                ticks(3);
                boolean placed = at(spot).is(Blocks.OAK_PLANKS);
                on(() -> { player.gameMode.destroyBlock(spot); return null; });
                check("place and break at Y " + y, placed && at(spot).isAir(), placed);
            }
            goTo(pad);
        });

        section("mobs", () -> {
            run("difficulty hard");
            run("kill @e[type=!player,type=!item]");
            on(() -> { level().setBlock(pad.offset(0, 0, 0), Blocks.AIR.defaultBlockState(), 3); return null; });
            midnight();
            run("gamemode survival");
            run("effect give @s minecraft:resistance infinite 4 true");
            run("effect give @s minecraft:regeneration infinite 4 true");
            Mob[] zombie = new Mob[1];
            on(() -> zombie[0] = net.minecraft.world.entity.EntityTypes.ZOMBIE.spawn(level(), pad.offset(9, 0, 0), net.minecraft.world.entity.EntitySpawnReason.COMMAND));
            double far = on(() -> zombie[0].distanceTo(player));
            boolean came = until(200, () -> zombie[0].distanceTo(player) < 2.5);
            check("zombie walks to the player", came, String.format("%.1f to %.1f blocks", far, on(() -> zombie[0].distanceTo(player))) + on(() -> " alive " + zombie[0].isAlive() + " target " + zombie[0].getTarget() + " at " + zombie[0].position() + " path " + zombie[0].getNavigation().getPath() + " ground " + zombie[0].onGround() + " invisible/peaceful " + player.isInvisible() + " effects " + player.getActiveEffects()));
            run("kill @e[type=zombie]");
            // Natural spawning.
            long start = tick;
            until(1200, () -> level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(128), m -> m.getType().getCategory() == MobCategory.MONSTER).size() >= 8);
            List<Mob> monsters = about(Mob.class, 128, m -> m.getType().getCategory() == MobCategory.MONSTER);
            check("monsters spawn at night", monsters.size() >= 3, monsters.size() + " after " + (tick - start) + " ticks: " + on(() -> monsters.stream().map(m -> m.getType().toShortString()).sorted().distinct().toList()));
            List<Mob> all = about(Mob.class, 128, m -> true);
            long inRock = on(() -> all.stream().filter(m -> m.isInWall() || m.getY() < CUBE_FLOOR).count());
            check("no mob is in rock or the void", inRock == 0, inRock + " of " + all.size());
            List<Mob> animals = about(Mob.class, 160, m -> m.getType().getCategory() == MobCategory.CREATURE);
            check("animals live here", !animals.isEmpty(), animals.size() + ": " + on(() -> animals.stream().map(m -> m.getType().toShortString()).sorted().distinct().toList()));
            run("kill @e[type=!player,type=!item]");
        });

        section("sleep, die, respawn", () -> {
            goTo(pad);
            noon();
            run("difficulty peaceful");
            midnight();
            BlockPos bed = pad.offset(3, 0, 3);
            on(() -> {
                BlockState foot = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("red_bed")).defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH);
                level().setBlockAndUpdate(bed, foot);
                level().setBlockAndUpdate(bed.north(), foot.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
                player.teleportTo(level(), bed.getX() + 1.5, bed.getY(), bed.getZ(), java.util.Set.of(), 0, 0, true);
                return null;
            });
            ticks(5);
            on(() -> { player.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false), 2)); return null; });
            check("falls asleep in a bed", until(20, player::isSleeping), "");
            check("night passes", until(300, () -> !player.isSleeping() && level().isBrightOutside()), on(() -> level().getOverworldClockTime()));
            check("bed is the respawn point", on(() -> player.getRespawnConfig() != null && player.getRespawnConfig().respawnData().pos().closerThan(bed, 2)), on(() -> String.valueOf(player.getRespawnConfig())));
            goTo(new BlockPos(pad.getX() + 400, on(() -> cubes().generator().surfaceY(pad.getX() + 400, pad.getZ())) + 1, pad.getZ()));
            die();
            check("respawns at the bed", on(() -> player.blockPosition().closerThan(bed, 5)), on(player::blockPosition) + " bed " + bed);
            set(bed, Blocks.AIR); set(bed.north(), Blocks.AIR);
            die();
            BlockPos spawn = on(() -> level().getRespawnData().pos());
            check("without a bed, respawns by the world spawn", on(() -> Math.hypot(player.getX() - spawn.getX(), player.getZ() - spawn.getZ()) < 20
                    && level().getBlockState(player.blockPosition().below()).isSolid() && !player.isInWall()), on(player::blockPosition) + " spawn " + spawn);
        });

        section("portals", () -> {
            run("gamemode creative");
            goTo(pad);
            BlockPos p = pad.offset(-4, 0, 4);
            on(() -> {
                for (int i = -1; i <= 2; i++) for (int k = -1; k <= 3; k++) level().setBlock(p.offset(i, k, 0), (i == -1 || i == 2 || k == -1 || k == 3 ? Blocks.OBSIDIAN : Blocks.AIR).defaultBlockState(), 2);
                level().setBlockAndUpdate(p, Blocks.FIRE.defaultBlockState());
                return null;
            });
            ticks(20);
            check("an obsidian frame stays dark", !on(() -> level().getBlockState(p.above()).is(Blocks.NETHER_PORTAL)), at(p.above()));
            set(p, Blocks.AIR);
        });

        section("the first gate", () -> {
            Gates.Gate g = firstGate();
            goTo(new BlockPos(g.x(), on(() -> cubes().generator().surfaceY(g.x(), g.z())) + 1, g.z()));
            BlockPos tear = on(() -> Gates.world().tear(g));
            goTo(tear);
            BlockPos beside = on(() -> level().getBlockState(tear).getValue(TearBlock.AXIS)) == net.minecraft.core.Direction.Axis.X ? tear.south(4) : tear.east(4);
            goTo(beside);
            run("gamemode survival");
            on(() -> {
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOWSTONE_DUST, 16));
                for (int n = 0; n < 12 && !level().getBlockState(tear).getValue(TearBlock.OPEN); n++) player.gameMode.useItemOn(player, level(), player.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND,
                        new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(tear), net.minecraft.core.Direction.SOUTH, tear, false));
                return null;
            });
            check("Estus Ash wakes it and is used up", on(() -> level().getBlockState(tear).getValue(TearBlock.OPEN) && player.getMainHandItem().getCount() <= 13), at(tear));
            run("gamemode creative");
            on(() -> player.teleportTo(level(), tear.getX() + 0.5, tear.getY(), tear.getZ() + 0.5, java.util.Set.of(), 0, 0, true));
            check("goes to the Nether", untilMoved(Level.NETHER), on(() -> player.level().dimension().identifier() + " " + player.blockPosition()));
            check("stands clear in the Nether", on(() -> !player.isInWall()), "");
            BlockPos other = on(player::blockPosition);
            ticks(400);
            on(() -> { player.teleportTo(player.level(), other.getX() + 0.5, other.getY(), other.getZ() - 2.5, java.util.Set.of(), 0, 0, true); return null; });
            check("comes back to the Earth", untilMoved(Level.OVERWORLD), on(() -> player.level().dimension().identifier().toString()));
            check("arrives at the same gate", on(() -> player.blockPosition().closerThan(beside, 6)), on(player::blockPosition) + " gate " + beside);
        });

        section("things to find again", () -> {
            goTo(pad);
            set(pad.offset(-11, 0, -11), Blocks.BARREL);
            run("item replace block " + (pad.getX() - 11) + " " + pad.getY() + " " + (pad.getZ() - 11) + " container.0 with minecraft:emerald 7");
            run("summon cow " + (pad.getX() + 0.5) + " " + pad.getY() + " " + (pad.getZ() - 4.5) + " {CustomName:\"Bess\",PersistenceRequired:1b,NoAI:1b}");
            set(new BlockPos(pad.getX(), pad.getY() + 300, pad.getZ()), Blocks.GOLD_BLOCK);
            goTo(new BlockPos(pad.getX(), pad.getY() + 300, pad.getZ()));
            set(new BlockPos(pad.getX(), pad.getY() + 299, pad.getZ()), Blocks.GOLD_BLOCK);
            goTo(pad);
            ticks(20);
            run("save-all flush");
            on(() -> {
                java.nio.file.Files.writeString(java.nio.file.Path.of("earthtest.txt"), pad.getX() + " " + pad.getY() + " " + pad.getZ());
                return null;
            });
        });
        log("cubes: " + on(() -> cubes().describe()));
        log("tick time ms: " + on(() -> server.getAverageTickTimeNanos() / 1e6));
    }

    private static final int CUBE_FLOOR = 17;

    private boolean untilMoved(net.minecraft.resources.ResourceKey<Level> to) {
        return until(400, () -> player.level().dimension() == to);
    }

    void die() {
        on(() -> { player.kill(player.level()); return null; });
        ticks(5);
        on(() -> {
            player.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            return player = player.connection.player;
        });
        ticks(20);
    }

    /** The gate near the spawn. */
    private Gates.Gate firstGate() {
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        return ((dev.elysium.earth.gen.EarthGenerator) cubes().generator()).gates().about(spawn.getX() - 5000, spawn.getZ() - 5000, spawn.getX() + 5000, spawn.getZ() + 5000).getFirst();
    }

    void reload() throws Exception {
        String[] saved = java.nio.file.Files.readString(java.nio.file.Path.of("earthtest.txt")).trim().split(" ");
        BlockPos pad = new BlockPos(Integer.parseInt(saved[0]), Integer.parseInt(saved[1]), Integer.parseInt(saved[2]));
        section("after a restart", () -> {
            check("the gate is still awake", until(100, () -> Gates.isAwake(firstGate())), "");
            player = join("Tester");
            run("gamemode creative");
            goTo(pad);
            check("floor is still there", at(pad.below()).is(Blocks.STONE), at(pad.below()));
            check("barrel kept its emeralds", on(() -> level().getBlockEntity(pad.offset(-11, 0, -11)) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel
                    && barrel.countItem(net.minecraft.world.item.Items.EMERALD) == 7), at(pad.offset(-11, 0, -11)));
            check("the cow is back", until(100, () -> !level().getEntitiesOfClass(LivingEntity.class, new AABB(pad).inflate(16), e -> e.hasCustomName()).isEmpty()), "Bess");
            goTo(new BlockPos(pad.getX(), pad.getY() + 300, pad.getZ()));
            check("block high in the air is still there", at(new BlockPos(pad.getX(), pad.getY() + 299, pad.getZ())).is(Blocks.GOLD_BLOCK), "");
        });
    }
}
