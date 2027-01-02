package dev.elysium.subwaytour;

import com.zurrtum.create.Create;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import com.zurrtum.create.content.trains.entity.Train;
import com.zurrtum.create.content.trains.station.StationBlockEntity;
import com.zurrtum.create.content.trains.track.ITrackBlock;
import com.zurrtum.create.content.trains.track.TrackPropagator;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Builds a train of one carriage on old track as a player would, with a station block beside it, and drives it as far as it goes, the camera in tow. */
final class Drive {
    private static volatile Drive driving;
    static { net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(server -> { Drive d = driving; if (d != null) d.safe(() -> d.go(server)); }); }

    private final BlockPos at;
    private final Direction way;
    private final int seconds;
    private int ticks, waited, moved, shots;
    private volatile Train train;
    private volatile String wrong;
    private volatile Vec3 seen;
    private Vec3 last;
    private double run, fastest;
    private int stood;
    private final Set<Long> walked = new HashSet<>();
    private volatile boolean over;
    private final java.util.ArrayList<Vec3> trail = new java.util.ArrayList<>();

    Drive(int x, int y, int z, int dx, int dz, int seconds) { at = new BlockPos(x, y, z); way = Direction.getApproximateNearest(dx, 0, dz); this.seconds = seconds; }

    boolean tick(Minecraft game, IntegratedServer server) {
        if (ticks == 0) Tour.command(server, "tp @a " + (at.getX() + way.getClockWise().getStepX() * -3) + " " + (at.getY() + 3) + " " + (at.getZ() + way.getClockWise().getStepZ() * -3) + " " + (way.toYRot() + 60) + " 20");
        ticks++;
        // Not before the land is there and drawn, for a while at most.
        if (ticks == 190 && waited++ < 700 && !(CubicLevel.of(game.level) instanceof ClientCubeWorld cubes && Tour.here(cubes, at) && cubes.renderer().pendingCount() <= 4)) ticks--;
        if (ticks == 200) server.execute(() -> safe(() -> build(server.overworld())));
        if (ticks == 230) server.execute(() -> safe(() -> assemble(server.overworld())));
        if (ticks == 240 || ticks == 225) Screenshot.grab(game.gameDirectory, "train_" + ticks + ".png", game.gameRenderer.mainRenderTarget(), 1, s -> {});
        // Driven on the server's own ticks: a tick without a hand on the controls brakes.
        if (ticks > 260 && train != null) driving = this;
        if (ticks > 260 && train != null && ticks % 200 == 100 && shots++ < 12) Screenshot.grab(game.gameDirectory, "ride_" + shots + ".png", game.gameRenderer.mainRenderTarget(), 1, s -> {});
        if (wrong == null && !over && ticks < 260 + seconds * 20) return false;
        driving = null;
        Tour.log("train " + (wrong != null ? "FAILED: " + wrong : "ran " + Math.round(run) + " blocks, fastest " + String.format("%.2f", fastest * 20) + " blocks a second, derailed " + (train != null && train.derailed) + ", ended at " + seen));
        return true;
    }

    private void safe(Runnable r) { try { r.run(); } catch (Throwable t) { wrong = t.toString(); t.printStackTrace(); } }

    private static BlockState state(String text) {
        try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK, text, false).blockState(); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalArgumentException(text, e); }
    }

    private void build(ServerLevel level) {
        BlockState track = level.getBlockState(at);
        if (!(track.getBlock() instanceof ITrackBlock)) { wrong = "no track at " + at + " but " + track; return; }
        TrackPropagator.onRailAdded(level, at, track);
        Tour.log("graphs " + Create.RAILWAYS.trackNetworks.size() + ", nodes " + Create.RAILWAYS.trackNetworks.values().stream().map(g -> g.getNodes().size()).toList());
        String axis = way.getAxis().getName();
        for (int n = 0; n <= 5; n += 5) level.setBlock(at.relative(way, n + 1).above(), state("create:small_bogey[axis=" + axis + "]"), 3);
        Direction side = way.getClockWise();
        for (int n = -1; n <= 7; n++) for (int s = -1; s <= 1; s++) level.setBlock(at.relative(way, n).relative(side, s).above(2), state(s == 0 ? "create:andesite_casing" : "minecraft:spruce_planks"), 3);
        // The front is where the station is: a train leaves towards the station's arrow.
        level.setBlock(at.relative(way, 6).above(3), state("create:controls[facing=" + way.getName() + "]"), 3);
        for (int n = -1; n <= 4; n += 5) for (int s = -1; s <= 1; s += 2) level.setBlock(at.relative(way, n).relative(side, s).above(3), state("minecraft:spruce_fence"), 3);
        BlockPos a = at.relative(way, -1).relative(side, -1).above(1), b = at.relative(way, 7).relative(side, 1).above(4);
        level.addFreshEntity(new SuperGlueEntity(level, new AABB(Vec3.atLowerCornerOf(a), Vec3.atLowerCornerOf(b)).expandTowards(1, 1, 1)));
        BlockPos station = at.relative(side.getOpposite(), 2);
        // Beside the track, on whatever is there.
        BlockPos to = at.subtract(station);
        String dir = way.getAxisDirection() == Direction.AxisDirection.POSITIVE ? "1b" : "0b";
        String put = "setblock " + station.getX() + " " + station.getY() + " " + station.getZ() + " create:track_station{TargetTrack:[I;" + to.getX() + "," + to.getY() + "," + to.getZ() + "],TargetDirection:" + dir + ",Ortho:1b}";
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), put);
    }

    private void assemble(ServerLevel level) {
        BlockPos station = at.relative(way.getClockWise().getOpposite(), 2);
        if (!(level.getBlockEntity(station) instanceof StationBlockEntity be)) { wrong = "no station at " + station; return; }
        if (be.getStation() == null) { wrong = "the station found no track"; return; }
        be.enterAssemblyMode(null);
        Tour.log("assembling: direction " + be.getAssemblyDirection());
        Set<Train> had = new HashSet<>(Create.RAILWAYS.trains.values()); // parked ones from earlier rides
        be.assemble(UUID.randomUUID());
        train = Create.RAILWAYS.trains.values().stream().filter(t -> !had.contains(t)).findFirst().orElse(null);
        if (train == null) { wrong = "no train was made: " + field(be, "lastException"); return; }
        be.exitAssemblyMode();
        Tour.log("train made with " + train.carriages.size() + " carriage");
    }

    private static Object field(Object of, String name) {
        try { var f = of.getClass().getDeclaredField(name); f.setAccessible(true); Object v = f.get(of); return v instanceof Exception e && v.getClass().getDeclaredField("component") != null ? v.getClass().getDeclaredField("component").get(v) : v; } catch (ReflectiveOperationException e) { return e; }
    }

    private void go(net.minecraft.server.MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (train.derailed || train.graph == null) {
            Create.RAILWAYS.trains.values().forEach(t -> Tour.log("train " + t.id + (t == train ? " (ours)" : "") + ", derailed " + t.derailed + ", has track " + (t.graph != null)));
            wrong = train.derailed ? "the train crashed or left the rails" : "the train lost its track";
            return;
        }
        if (train.getCurrentStation() != null) train.leaveStation();
        train.manualTick = true;
        train.targetSpeed = Math.min(0.5, train.maxSpeed()); // at a pace the land can be made at
        train.approachTargetSpeed(1);
        Vec3 p = train.carriages.getFirst().getLeadingPoint().getPosition(train.graph);
        // As if someone laid the next piece: Create then follows the old track ahead.
        if (moved % 20 == 0) for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(p).offset(-24, -5, -24), BlockPos.containing(p).offset(24, 5, 24)))
            if (level.getBlockState(q).getBlock() instanceof ITrackBlock && walked.add(q.asLong()) && Math.floorMod(q.getX() + 2 * q.getZ(), 7) == 0 && Create.RAILWAYS.trackNetworks.size() < 200) TrackPropagator.onRailAdded(level, q.immutable(), level.getBlockState(q));
        if (last != null) { double d = p.distanceTo(last); run += d; fastest = Math.max(fastest, d); stood = d < 0.01 ? stood + 1 : 0; }
        last = p; seen = p;
        if (moved++ % 100 == 0) Tour.log(String.format("train at %.1f %.1f %.1f after %d blocks, speed %.2f, derailed %b, waits %d", p.x, p.y, p.z, Math.round(run), train.speed, train.derailed, train.carriageWaitingForChunks));
        if (stood > 160 || train.derailed) over = true;
        // Along the track behind, so that the camera stays in the tunnel through curves.
        if (trail.isEmpty()) for (int n = 24; n > 0; n--) trail.add(p.subtract(way(p).scale(n)));
        trail.add(p);
        double far = 0;
        int n = trail.size() - 1;
        while (n > 0 && far < 17) far += trail.get(n).distanceTo(trail.get(--n));
        Vec3 eye = trail.get(n), to = p.subtract(eye);
        while (trail.size() > 4000) trail.removeFirst();
        if (moved % 2 == 0) for (var player : server.getPlayerList().getPlayers()) player.teleportTo(level, eye.x, eye.y + 3.4, eye.z, Set.of(), (float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) (10 - Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)))), false);
    }

    private Vec3 way(Vec3 p) {
        Vec3 tail = train.carriages.getLast().getTrailingPoint().getPosition(train.graph), d = p.subtract(tail);
        return d.lengthSqr() < 0.01 ? Vec3.atLowerCornerOf(way.getUnitVec3i()) : d.normalize();
    }
}
