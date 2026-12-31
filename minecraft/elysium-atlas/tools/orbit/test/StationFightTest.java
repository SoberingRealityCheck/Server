import com.mojang.authlib.GameProfile;
import dev.elysium.atlas.orbit.LiftVent;
import dev.elysium.atlas.orbit.Station;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The dragon fight on the station's deck, start to finish, on a dedicated server with a stand-in player.
 * Put Matcha in world/datapacks and run with -Dstationtest=true. See run.sh.
 */
public class StationFightTest implements ModInitializer {
    private MinecraftServer server;
    private volatile long tick;
    private int failed;
    private ServerPlayer player;
    private EmbeddedChannel wire;

    @Override public void onInitialize() {
        if (!Boolean.getBoolean("stationtest")) return;
        ServerTickEvents.END_SERVER_TICK.register(s -> { pump(); tick++; });
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            server = s;
            Thread thread = new Thread(() -> {
                try { play(); }
                catch (Throwable broken) { failed++; log("FAIL script stopped: " + broken); broken.printStackTrace(); }
                log("RESULT " + (failed == 0 ? "PASS" : failed + " FAILED"));
                server.halt(false);
            }, "stationtest");
            thread.setDaemon(true);
            thread.start();
        });
    }

    // What a client would answer, so the server treats the stand-in as a player.
    private void pump() {
        if (wire == null || player == null || player.connection == null) return;
        for (Object sent; (sent = wire.readOutbound()) != null; ) answer(sent);
        player.connection.tick();
        if (player.isAlive()) player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(player.position(), true, false));
    }

    private void answer(Object sent) {
        var game = player.connection;
        switch (sent) {
            case ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::answer);
            case ClientboundPlayerPositionPacket moved -> game.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(moved.id()));
            case net.minecraft.network.protocol.common.ClientboundKeepAlivePacket alive ->
                    game.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(alive.getId()));
            case ClientboundChunkBatchFinishedPacket batch -> game.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(20));
            case ClientboundRespawnPacket world -> game.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            default -> {}
        }
    }

    private static void log(String line) { System.out.println("[stationtest] " + line); }

    private void check(String what, boolean ok, Object detail) {
        if (!ok) failed++;
        log((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")");
    }

    private <T> T on(Callable<T> action) {
        return server.submit(() -> { try { return action.call(); } catch (Exception e) { throw new RuntimeException(e); } }).join();
    }

    private void ticks(int n) {
        long until = tick + n;
        while (tick < until) try { Thread.sleep(10); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
    }

    private boolean until(int limit, BooleanSupplier done) {
        for (int i = 0; i < limit; i += 10) { if (on(done::getAsBoolean)) return true; ticks(10); }
        return false;
    }

    private String command(String text) {
        StringBuilder said = new StringBuilder();
        on(() -> {
            var source = server.createCommandSourceStack().withEntity(player).withLevel(player.level()).withPosition(player.position())
                    .withCallback((ok, value) -> said.append(ok ? "" : "failed ").append(value));
            server.getCommands().performPrefixedCommand(source, text);
            return null;
        });
        return said.toString();
    }

    private ServerLevel end() { return server.getLevel(Level.END); }

    private void join() {
        player = on(() -> {
            GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes("Tester".getBytes()), "Tester");
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer made = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            wire = new EmbeddedChannel(connection);
            BlockPos spawn = server.overworld().getRespawnData().pos();
            made.snapTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
            server.getPlayerList().placeNewPlayer(connection, made, cookie);
            made.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            return made;
        });
        player = on(() -> server.getPlayerList().getPlayer(player.getUUID()));
    }

    /** Blocks standing in the upper station, to see what the dragon and the crystals take with them. */
    private int solid() {
        return on(() -> {
            int n = 0;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = -48; x <= 48; x++)
                for (int z = -48; z <= 48; z++)
                    for (int y = Station.DECK - 40; y <= Station.DECK + 40; y++) {
                        var b = end().getBlockState(p.set(x, y, z));
                        if (!b.isAir() && !b.is(Blocks.FIRE) && !b.is(Blocks.END_PORTAL) && !b.is(Blocks.DRAGON_EGG)) n++;
                    }
            return n;
        });
    }

    private List<EnderDragon> dragons() { return on(() -> List.copyOf(end().getDragons())); }

    private List<EndCrystal> crystals() {
        return on(() -> end().getEntitiesOfClass(EndCrystal.class, new AABB(-100, Station.DECK - 40, -100, 100, Station.DECK + 100, 100)));
    }

    private void stand(double x, double y, double z) {
        on(() -> player.teleportTo(end(), x, y, z, java.util.Set.of(), 90, 0, true));
        ticks(20);
    }

    private void play() {
        join();
        ticks(40);
        command("effect give @s minecraft:resistance infinite 4 true");
        command("effect give @s minecraft:regeneration infinite 4 true");
        command("effect give @s minecraft:slow_falling infinite 0 true");

        log("-- arrival");
        on(() -> { player.level().setBlockAndUpdate(player.blockPosition(), Blocks.END_PORTAL.defaultBlockState()); return null; });
        check("an end portal takes the player to the End", until(600, () -> player.level().dimension() == Level.END), on(() -> player.level().dimension()));
        ticks(200);
        Vec3 want = Station.arrival(on(() -> end().getSeed())), at = on(() -> player.position());
        check("arrives at the receiver gallery", at.distanceTo(want) < 3, at + ", wanted " + want);
        check("stands on the gallery", !on(() -> end().getBlockState(player.blockPosition().below()).isAir()), on(() -> end().getBlockState(player.blockPosition().below())));

        floors();

        log("-- the deck");
        double deck = Station.DECK + 1;
        stand(18.5, deck, 0.5);
        check("a dragon appears", until(1200, () -> !end().getDragons().isEmpty()), dragons().size() + " dragon(s)");
        ticks(200);
        check("exactly one dragon", dragons().size() == 1, dragons().size());
        check("crystals are on the deck", crystals().size() >= 6, crystals().size());
        String bar = command("execute if entity @e[type=minecraft:ender_dragon]");
        check("boss bar shows for a player on the deck", barPlayers() == 1, barPlayers() + " player(s); " + bar);
        int before = solid();

        log("-- flight");
        watch("flying", 2400);

        log("-- crystals");
        for (EndCrystal crystal : crystals()) {
            on(() -> crystal.hurtServer(end(), end().damageSources().playerAttack(player), 1));
            ticks(10);
        }
        ticks(100);
        check("every crystal breaks", crystals().isEmpty(), crystals().size() + " left");
        int blasted = before - solid();
        check("the crystals' blasts leave the deck standing", blasted < 200, blasted + " blocks lost");

        log("-- perch");
        EnderDragon dragon = dragons().get(0);
        on(() -> { dragon.getPhaseManager().setPhase(EnderDragonPhase.LANDING_APPROACH); return null; });
        boolean sat = until(2400, () -> dragon.getPhaseManager().getCurrentPhase().isSitting());
        check("the dragon perches", sat, on(() -> dragon.getPhaseManager().getCurrentPhase().getPhase() + " at " + dragon.position()));
        if (sat) {
            Vec3 perch = on(dragon::position);
            check("it perches in the middle of the deck", Math.hypot(perch.x, perch.z) < 8 && Math.abs(perch.y - Station.DECK) < 12, perch);
        }

        log("-- the kill");
        boolean dead = false;
        for (int i = 0; i < 200 && !dead; i++) {
            on(() -> { dragon.hurt(end(), dragon.head, end().damageSources().playerAttack(player), 80); return null; });
            ticks(10);
            dead = on(() -> dragon.isDeadOrDying());
        }
        check("the dragon can be killed", dead, on(dragon::getHealth));
        check("the body clears", until(2400, () -> dragon.isRemoved()), on(() -> dragon.position()));
        ticks(100);

        log("-- after");
        String done = command("execute if entity @a[advancements={matcha:end/kill_dragon=true}]");
        check("Matcha counts the kill", done.startsWith("1"), done);
        String safe = command("execute if score gamerule gamerule_safe_surface matches 1");
        check("Matcha's safe surface is on", safe.startsWith("1"), safe);
        BlockPos portal = on(() -> {
            for (int y = Station.DECK + 30; y > Station.DECK - 30; y--)
                for (int x = -3; x <= 3; x++)
                    for (int z = -3; z <= 3; z++)
                        if (end().getBlockState(new BlockPos(x, y, z)).is(Blocks.END_PORTAL)) return new BlockPos(x, y, z);
            return null;
        });
        check("the way out opens on the deck", portal != null, portal);
        check("a gateway opens level with the deck", gateway() != null, gateway());
        int lost = before - solid();
        check("the station is left standing", lost < 200, lost + " blocks lost since before the fight");
        if (portal != null) {
            stand(portal.getX() + 0.5, portal.getY(), portal.getZ() + 0.5);
            ticks(100);
            // a first trip home stops at the credits until the client asks to come back
            on(() -> { player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN)); return null; });
            ticks(40);
            on(() -> { player = server.getPlayerList().getPlayer(player.getUUID()); return null; });
            check("the way out leads home", until(600, () -> player.level().dimension() == Level.OVERWORLD), on(() -> player.level().dimension()));
        }
    }

    /** The vents: one floor's fight from sealed to open, the lift, and the End's lighter weight. */
    private void floors() {
        command("effect give @s minecraft:resistance infinite 4 true");
        var lifts = Station.of(on(() -> end().getSeed())).lifts;
        var sealed = lifts.stream().filter(l -> l.sealed()).toList();
        var lift = sealed.getFirst();
        BlockPos vent = new BlockPos(lift.x(), Station.BASE + lift.y(), lift.z());
        for (int f = 0; f < sealed.size(); f++) {
            var here = sealed.get(f);
            log("-- the fight on floor " + f);
            BlockPos v = new BlockPos(here.x(), Station.BASE + here.y(), here.z());
            stand(v.getX() + 4.5, v.getY() + 1, v.getZ() + 0.5);
            check("the floor's vent starts sealed", on(() -> !end().getBlockState(v).getValue(LiftVent.OPEN)), on(() -> end().getBlockState(v)));
            AABB floor = new AABB(-95, v.getY(), -95, 95, v.getY() + here.rise() - 4, 95);
            java.util.function.Supplier<List<Mob>> foes = () -> end().getEntitiesOfClass(Mob.class, floor, m -> m.isAlive() && m.entityTags().contains(LiftVent.FOE));
            double radius = f == 0 ? 48 : 58;
            if (f == 0) {
                check("the first wave comes", until(300, () -> !foes.get().isEmpty()), on(() -> foes.get().size() + " foes"));
                stand(11.5, 167, 0.5);
                ticks(300);
                stand(v.getX() + 4.5, v.getY() + 1, v.getZ() + 0.5);
                check("an abandoned floor resets", on(() -> foes.get().isEmpty()), on(() -> foes.get().size() + " foes"));
            }
            for (int wave = 0; wave < 3; wave++) {
                check("wave " + (wave + 1) + " comes", until(400, () -> !foes.get().isEmpty()), on(() -> foes.get().stream()
                        .collect(java.util.stream.Collectors.groupingBy(m -> m.getType().toShortString(), java.util.stream.Collectors.counting()))));
                check("inside the hall", on(() -> foes.get().stream().allMatch(m -> Math.hypot(m.getX(), m.getZ()) <= radius)),
                        on(() -> foes.get().stream().map(m -> (int) Math.hypot(m.getX(), m.getZ())).toList()));
                float before = on(() -> (float) player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DAMAGE_RESISTED)));
                boolean linemen = on(() -> foes.get().stream().anyMatch(m -> m.getType().toShortString().equals("lineman")));
                if (linemen) check("a lineman gets up onto the catwalks", until(300, () -> foes.get().stream()
                        .anyMatch(m -> m.getType().toShortString().equals("lineman") && m.getY() > v.getY() + 5)),
                        on(() -> foes.get().stream().filter(m -> m.getType().toShortString().equals("lineman")).map(m -> (int) (m.getY() - v.getY())).toList()));
                ticks(300);
                float after = on(() -> (float) player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DAMAGE_RESISTED)));
                check("they attack", after > before, before + " -> " + after);
                check("still sealed", on(() -> !end().getBlockState(v).getValue(LiftVent.OPEN)), on(() -> foes.get().size() + " foes"));
                on(() -> { foes.get().forEach(m -> m.kill(end())); return null; });
                ticks(40);
            }
            check("the vent opens after the last wave", until(400, () -> end().getBlockState(v).getValue(LiftVent.OPEN)), on(() -> end().getBlockState(v)));
            
        }

        log("-- the lift");
        var pig = on(() -> EntityTypes.PIG.spawn(end(), vent.above(), EntitySpawnReason.COMMAND));
        double[] top = {0};
        until(400, () -> (top[0] = Math.max(top[0], pig.getY() - vent.getY())) > lift.rise() - 3);
        check("the vent carries a rider to the floor above", top[0] > lift.rise() - 4, String.format("rose %.1f of %d", top[0], lift.rise()));
        check("things weigh three quarters as much here", Math.abs(on(pig::getGravity) - 0.06) < 1e-6, on(pig::getGravity));
        on(() -> { pig.discard(); return null; });
    }

    private BlockPos gateway() {
        return on(() -> {
            for (int i = 0; i < 20; i++) {
                double a = 2 * (-Math.PI + Math.PI / 20 * i);
                int x = (int) Math.floor(96 * Math.cos(a)), z = (int) Math.floor(96 * Math.sin(a));
                for (int y = Station.DECK - 10; y <= Station.DECK + 20; y++)
                    if (end().getBlockState(new BlockPos(x, y, z)).is(Blocks.END_GATEWAY)) return new BlockPos(x, y, z);
            }
            return null;
        });
    }

    private int barPlayers() {
        return on(() -> {
            EnderDragonFight fight = end().getDragonFight();
            var field = EnderDragonFight.class.getDeclaredField("dragonEvent");
            field.setAccessible(true);
            return ((net.minecraft.server.level.ServerBossEvent) field.get(fight)).getPlayers().size();
        });
    }

    /** Samples where the dragon goes while the player stands on the deck. */
    private void watch(String what, int length) {
        double low = 1e9, far = 0;
        int inside = 0, samples = 0;
        for (int i = 0; i < length; i += 10) {
            if (dragons().isEmpty()) break;
            EnderDragon dragon = dragons().get(0);
            Vec3 p = on(dragon::position);
            samples++;
            low = Math.min(low, p.y - Station.DECK);
            far = Math.max(far, Math.hypot(p.x, p.z));
            if (p.y < Station.DECK - 4 && Math.hypot(p.x, p.z) < 40) inside++;
            ticks(10);
        }
        check("the dragon stays on the deck's side while " + what, low > -30 && far < 200 && inside == 0,
                String.format("lowest %.0f from the deck, farthest %.0f from the axis, %d of %d samples inside the spire", low, far, inside, samples));
    }
}
