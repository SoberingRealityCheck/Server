package dev.elysium.earthtest;

import dev.elysium.atlas.travel.Passage;
import dev.elysium.earth.passage.PassagePayloads;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Travellers to land that isn't made yet are kept safe: -Dearthtest.passage=true, with an empty tile folder and a tile service
 * that answers slowly, and -Delysium.passage.patience=600 so that the way that never opens ends soon.
 */
public final class PassageTest extends SurvivalTest {
    private ServerPlayer watcher;
    private EmbeddedChannel eyes;
    private final Set<Integer> known = java.util.concurrent.ConcurrentHashMap.newKeySet();   // what the watcher sees

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.passage")) return;
        start(this::passages);
    }
    @Override boolean wanted() { return true; }

    /** The watcher's game answers as the traveller's does. */
    @Override void pump() {
        super.pump();
        if (eyes == null || watcher == player) return;
        ServerPlayer traveller = player;
        EmbeddedChannel line = wire;
        player = watcher; wire = eyes;
        try { super.pump(); } finally { player = traveller; wire = line; }
    }

    @Override void answer(Object sent) {
        if (player == watcher) {
            if (sent instanceof ClientboundAddEntityPacket add) known.add(add.getId());
            if (sent instanceof ClientboundRemoveEntitiesPacket gone) known.removeAll(gone.getEntityIds());
        }
        super.answer(sent);
    }

    private boolean sees() { return on(() -> known.contains(player.getId())); }
    private boolean kept() { return on(() -> Passage.holds(player)); }
    private double from(Vec3 place) { return on(() -> player.position().distanceTo(place)); }
    private ServerLevel nether() { return server.getLevel(Level.NETHER); }
    private Passage.Way never() { return () -> Passage.Look.LATER; }

    /** Tells what the server waits for, whenever a tick is long. */
    private void stalls() {
        Thread at = on(Thread::currentThread);
        Thread look = new Thread(() -> {
            long last = -1, since = 0;
            while (true) {
                try { Thread.sleep(100); } catch (InterruptedException stop) { return; }
                if (tick != last) { last = tick; since = System.currentTimeMillis(); }
                else if (System.currentTimeMillis() - since > 700) {
                    StringBuilder stack = new StringBuilder("a long tick with the traveller at " + player.position() + " in " + player.level().dimension().identifier() + ":");
                    for (StackTraceElement e : at.getStackTrace()) stack.append("\n      ").append(e);
                    System.out.println(stack);
                    since = System.currentTimeMillis();
                }
            }
        }, "stalls");
        look.setDaemon(true);
        look.start();
    }

    private void passages() {
        stalls();
        watcher = join("Watcher");
        eyes = wire;
        player = join("Traveller");
        run("gamemode survival");
        run("time set midnight");
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        until(400, () -> cubes().readyAround(player.blockPosition()));
        ticks(40);
        Vec3 home = on(player::position);
        check("the watcher sees the traveller", until(200, () -> sees()), home);

        section("far /tp to unmade land", () -> {
            Zombie zombie = on(() -> {
                Zombie z = EntityTypes.ZOMBIE.create(level(), EntitySpawnReason.COMMAND);
                z.snapTo(home.x + 5, home.y + 1, home.z, 0, 0);
                z.setPersistenceRequired();
                level().addFreshEntity(z);
                z.setTarget(player);
                return z;
            });
            int x = spawn.getX() - 15_000, z = spawn.getZ() + 3_000;
            worst = 0;
            long before = System.nanoTime();
            run("tp @s " + x + " 2600 " + z);
            check("kept", kept(), "");
            float health = on(player::getHealth);
            check("cannot be hurt", !on(() -> player.hurtServer(level(), level().damageSources().lava(), 5)) && on(player::getHealth) == health, health);
            ticks(10);
            check("the zombie gives up", on(() -> zombie.getTarget() != player), on(() -> String.valueOf(zombie.getTarget())));
            check("nobody sees them", !sees(), "");
            check("still where they were, moving or not", kept() && from(home) < 0.5, from(home));
            on(() -> { player.connection.handleMovePlayer(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(home.add(3, 0, 0), true, false)); return null; });
            check("cannot walk off", from(home) < 0.5, from(home));
            boolean there = until(1600, () -> player.getX() < spawn.getX() - 10_000);
            check("gets there", there, (System.nanoTime() - before) / 1_000_000 + " ms");
            check("onto land that is ready", on(() -> cubes().readyAround(player.blockPosition())), on(player::blockPosition));
            check("free again", until(100, () -> !Passage.holds(player)), "");
            check("the server goes on meanwhile", worst < 1500, worst + " ms");
            on(() -> { zombie.discard(); return null; });
        });

        section("back to made land at once", () -> {
            on(() -> player.teleportTo(level(), home.x, home.y, home.z, Set.of(), 0, 0, true));
            check("back", until(600, () -> player.position().distanceTo(home) < 2 && !Passage.holds(player)), from(home));
            check("the watcher sees them again", until(200, () -> sees()), "");
            on(() -> player.teleportTo(level(), home.x + 3, home.y + 1, home.z, Set.of(), 0, 0, true));
            check("a short hop is not kept", !kept() && from(home) > 2, from(home));
        });

        section("turning back", () -> {
            Vec3 here = on(player::position);
            on(() -> Passage.hold(player, nether(), never()));
            ticks(10);
            check("kept", kept() && !sees(), sees());
            on(() -> { player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new PassagePayloads.TurnBack())); return null; });
            check("let go where they were", until(100, () -> !Passage.holds(player)) && from(here) < 3, from(here));
            check("in sight and mortal again", until(100, () -> sees() && !player.isInvulnerableTo(level(), level().damageSources().lava())), sees());
        });

        section("a place that never comes", () -> {
            Vec3 here = on(player::position);
            on(() -> Passage.hold(player, nether(), never()));
            check("kept", kept(), "");
            check("let go in the end", until(1000, () -> !Passage.holds(player)) && from(here) < 3, from(here));
        });

        section("the End", () -> {
            BlockPos portal = on(() -> player.blockPosition().above());
            worst = 0;
            on(() -> level().setBlockAndUpdate(portal, Blocks.END_PORTAL.defaultBlockState()));
            on(() -> player.teleportTo(level(), portal.getX() + 0.5, portal.getY(), portal.getZ() + 0.5, Set.of(), 0, 0, true));
            check("through the portal", until(1200, () -> player.level().dimension() == Level.END), "worst tick " + worst + " ms");
            check("on the platform and free", until(200, () -> !Passage.holds(player)) && on(() -> !player.isInWall()), on(player::blockPosition));
            on(() -> level().setBlockAndUpdate(portal, Blocks.AIR.defaultBlockState()));
            worst = 0;
            on(() -> player.teleportTo(server.getLevel(Level.END), 300, -40, 300, Set.of(), 0, 0, true));
            check("and falls back to the Earth", until(1600, () -> player.level().dimension() == Level.OVERWORLD), on(player::blockPosition) + ", worst tick " + worst + " ms");
            check("alive", on(player::isAlive), on(player::getHealth));
            on(() -> player.teleportTo(level(), home.x, home.y, home.z, Set.of(), 0, 0, true));
            until(1200, () -> player.position().distanceTo(home) < 2 && !Passage.holds(player));
        });

        section("on horseback to the Nether", () -> {
            Horse horse = on(() -> {
                Horse h = EntityTypes.HORSE.create(level(), EntitySpawnReason.COMMAND);
                h.snapTo(home.x, home.y, home.z, 0, 0);
                h.setTamed(true);
                level().addFreshEntity(h);
                player.startRiding(h, true, true);
                return h;
            });
            BlockPos to = new BlockPos(700, 90, 5207);
            on(() -> Passage.hold(horse, nether(), () -> Passage.ready(nether(), to)
                    ? Passage.Look.open(new TeleportTransition(nether(), Vec3.atBottomCenterOf(to), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)) : Passage.Look.LATER));
            check("both kept", kept() && on(() -> Passage.holds(horse)), "");
            check("nor can the horse be hurt", !on(() -> horse.hurtServer(level(), level().damageSources().lava(), 5)), "");
            check("they get there together", until(1200, () -> player.level() == nether() && player.getVehicle() instanceof Horse), on(() -> String.valueOf(player.getVehicle())));
            check("and are both free", until(200, () -> !Passage.holds(player) && !Passage.holds(player.getVehicle())), "");
            on(() -> { Entity mount = player.getVehicle(); player.stopRiding(); if (mount != null) mount.discard(); return null; });
        });

        section("respawning on land that isn't made", () -> {
            run("gamerule keep_inventory true");
            int x = spawn.getX() - 12_000, z = spawn.getZ() - 2_000, y = cubes().generator().surfaceY(x, z) + 40;
            on(() -> { player.setRespawnPosition(new ServerPlayer.RespawnConfig(net.minecraft.world.level.storage.LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(x, y, z), 0, 0), true), false); return null; });
            run("kill @s");
            check("dead", !on(player::isAlive), "");
            worst = 0;
            long before = System.nanoTime();
            on(() -> { player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN)); return null; });
            boolean lives = until(1200, () -> player.connection.player.isAlive());
            check("lives again", lives, (System.nanoTime() - before) / 1_000_000 + " ms");
            player = on(() -> player.connection.player);
            check("the server goes on meanwhile", worst < 1500, worst + " ms");
            check("at their place", on(() -> Math.abs(player.getX() - x) < 64), on(player::blockPosition));
            on(() -> { player.setRespawnPosition(null, false); return null; });
            on(() -> { player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()); return null; });
        });

        section("leaving on the way", () -> {
            on(() -> player.teleportTo(level(), home.x, home.y, home.z, Set.of(), 0, 0, true));
            until(1200, () -> player.level() == level() && player.position().distanceTo(home) < 2 && !Passage.holds(player));
            run("tp @s " + (spawn.getX() + 9_000) + " 2600 " + (spawn.getZ() - 1_000));
            check("kept", kept(), "");
            ServerPlayer gone = player;
            on(() -> { gone.connection.onDisconnect(new DisconnectionDetails(Component.literal("gone"))); return null; });
            check("no longer kept", until(20, () -> !Passage.holds(gone)), "");
            var saved = on(() -> server.getPlayerList().loadPlayerData(new NameAndId(gone.getGameProfile())));
            var pos = saved.orElseThrow().getListOrEmpty("Pos");
            check("saved where they left", Math.abs(pos.getDoubleOr(0, 0) - home.x) < 3, pos);
            ticks(20);
        });
    }
}
