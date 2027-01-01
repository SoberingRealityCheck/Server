package dev.elysium.earthtest;

import net.minecraft.core.BlockPos;

/**
 * -Dearthtest.ride=name,x,z,dx,dz;... a player rides over new land at -Dearthtest.speed blocks a second (20) for
 * -Dearthtest.seconds (40), in a straight line along dx,dz. As on a client, it stands still while the land at its feet has not
 * been made and sent. With -Dearthtest.distant=true it also asks for distant land as a client does, and with
 * -Dearthtest.saves=true the server saves every ten seconds on the way. At the end the player joins the map's sync again, once
 * knowing nothing and once holding every record. Logs how much of the ride it stood still, how far the made land reached ahead, and how many cubes came.
 */
public final class RideTest extends SurvivalTest {
    private static final String RIDES = System.getProperty("earthtest.ride");

    @Override boolean wanted() { return RIDES != null; }
    @Override void play() { ride(); }
    @Override void reload() { ride(); }

    private final java.util.Set<Long> chunks = new java.util.HashSet<>(), far = new java.util.HashSet<>();
    private final java.util.Map<Long, Integer> asked = new java.util.HashMap<>();
    /** Bytes sent: near land, distant land and vanilla's chunks, as packed on the wire (one in eight is packed to find out). */
    private final long[] bytes = new long[3];
    private final java.util.zip.Deflater packer = new java.util.zip.Deflater();
    private int packets, farLeft;
    private static final boolean SAVES = Boolean.getBoolean("earthtest.saves");
    private int mapped;
    private static final boolean FAR = Boolean.getBoolean("earthtest.distant");

    private void count(int kind, byte[] data) {
        if (packets++ % 8 != 0) return;
        packer.reset(); packer.setInput(data); packer.finish();
        byte[] out = new byte[8192];
        while (!packer.finished()) bytes[kind] += 8L * packer.deflate(out);
    }

    @Override void answer(Object sent) {
        super.answer(sent);
        switch (sent) {
            case net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket chunk -> chunks.add(net.minecraft.world.level.ChunkPos.pack(chunk.getX(), chunk.getZ()));
            case net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket gone -> chunks.remove(gone.pos().pack());
            case net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom -> {
                switch (custom.payload()) {
                    case io.github.pirut.chunks3.net.CubePayloads.CubeData cube -> count(0, cube.section());
                    case io.github.pirut.chunks3.net.CubePayloads.FarColumnData column -> {
                        far.add(column.key()); asked.remove(column.key());
                        for (byte[] section : column.sections()) count(1, section);
                    }
                    case folk.sisby.surveyor.packet.S2CUpdateRegionPacket map -> mapped += map.set().cardinality();
                    default -> {}
                }
            }
            default -> {}
        }
    }

    /** Server thread: asks for distant land nearest first, no more than 192 columns at once, as the client does. */
    private void askFar() {
        int bx = player.getBlockX(), bz = player.getBlockZ();
        asked.values().removeIf(at -> server.getTickCount() - at > 200);
        if (server.getTickCount() % 5 != 0 || asked.size() >= 192) return;
        java.util.List<long[]> plan = new java.util.ArrayList<>();
        for (int level = io.github.pirut.chunks3.far.Far.RING_LEVEL; level <= io.github.pirut.chunks3.far.Far.MAX_LEVEL; level++) {
            int cx = bx >> (4 + level), cz = bz >> (4 + level);
            for (int x = -48; x <= 48; x++) for (int z = -48; z <= 48; z++) {
                long key = io.github.pirut.chunks3.far.Far.key(level, cx + x, cz + z);
                if (far.contains(key) || asked.containsKey(key) || !io.github.pirut.chunks3.far.Far.kept(key, bx, bz, io.github.pirut.chunks3.far.Far.RING_LEVEL, io.github.pirut.chunks3.far.Far.hole())) continue;
                plan.add(new long[]{key, Math.max(Math.abs(x), Math.abs(z)) * 8L + level});
            }
        }
        farLeft = plan.size();
        plan.sort(java.util.Comparator.comparingLong(one -> one[1]));
        long[] keys = plan.stream().limit(192 - asked.size()).mapToLong(one -> one[0]).toArray();
        for (long key : keys) asked.put(key, server.getTickCount());
        if (keys.length > 0) cubes().far().request(player, keys);
    }

    private void ride() {
        double speed = Double.parseDouble(System.getProperty("earthtest.speed", "20")) / 20;
        int seconds = Integer.getInteger("earthtest.seconds", 40), settle = Integer.getInteger("earthtest.settle", 400);
        player = join("Tester");
        run("gamemode spectator");
        for (String ride : RIDES.split(";")) {
            String[] at = ride.split(",");
            double dx = Double.parseDouble(at[3]), dz = Double.parseDouble(at[4]), length = Math.hypot(dx, dz);
            double[] pos = {Double.parseDouble(at[1]), Double.parseDouble(at[2])};
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            int first = cubes().generator().surfaceY((int) Math.floor(pos[0]), (int) Math.floor(pos[1]));
            on(() -> player.teleportTo(level(), pos[0], first + 1, pos[1], java.util.Set.of(), yaw, 0, true));
            ticks(settle);
            worst = 0;
            java.util.Arrays.fill(bytes, 0);
            int bare = 0;
            int stuck = 0, longest = 0, run = 0, least = 999, ticks = seconds * 20;
            long ahead = 0, start = System.nanoTime();
            StringBuilder line = new StringBuilder();
            for (int t = 0; t < ticks; t++) {
                if (SAVES && t % 200 == 100) run("save-all");
                // One step a tick, and never faster than a player's own game.
                long early = start + t * 50_000_000L - System.nanoTime(), now = tick;
                if (early > 0) java.util.concurrent.locks.LockSupport.parkNanos(early);
                synchronized (this) { while (tick <= now) try { wait(1000); } catch (InterruptedException stop) { throw new RuntimeException(stop); } }
                if (!on(() -> chunks.contains(net.minecraft.world.level.ChunkPos.pack((int) Math.floor(pos[0]) >> 4, (int) Math.floor(pos[1]) >> 4)))) bare++;
                int reach = on(() -> {
                    if (FAR) askFar();
                    int clear = 0;
                    for (; clear < 16; clear++) {
                        int x = (int) Math.floor(pos[0] + dx / length * clear * 16), z = (int) Math.floor(pos[1] + dz / length * clear * 16), y;
                        try { y = cubes().generator().surfaceY(x, z) + 1; } catch (RuntimeException missing) { break; }
                        if (!cubes().sentTo(player, x, y, z) || !cubes().sentTo(player, x, y - 2, z)) break;
                        if (clear == 0) {
                            pos[0] += dx / length * speed; pos[1] += dz / length * speed;
                            player.teleportTo(level(), pos[0], y, pos[1], java.util.Set.of(), yaw, 0, true);
                        }
                    }
                    return clear;
                });
                ahead += reach;
                least = Math.min(least, reach);
                if (reach == 0) { stuck++; longest = Math.max(longest, ++run); } else run = 0;
                if (t % 40 == 0) line.append(reach).append(' ');
            }
            log(String.format(java.util.Locale.ROOT, "%s: stuck %.1f%% of the ride, %d ticks at the longest; land ahead %.1f cubes on average, least %d; %.0f s, worst tick %d ms; every 2 s: %s",
                    at[0], 100.0 * stuck / ticks, longest, (double) ahead / ticks, least, (System.nanoTime() - start) / 1e9, worst, line));
            double mb = 1e6 * seconds;
            log(String.format(java.util.Locale.ROOT, "%s: %d ticks without a vanilla chunk; MB/s packed: near %.2f, distant %.2f; %d distant columns here, %d still to ask for",
                    at[0], bare, bytes[0] / mb, bytes[1] / mb, far.size(), farLeft));
            String state = on(() -> cubes().describe());
            log(at[0] + ": " + state);
        }
        mapSync();
        if (MOUNT) mount();
        check("still running", true, RIDES);
    }

    private static final boolean MOUNT = Boolean.getBoolean("earthtest.mount");

    /** A horse whose rider's steps arrive late and together, 15 blocks at once, has to stay where the rider went. */
    private void mount() {
        run("gamerule player_movement_check false");
        double[] moved = on(() -> {
            BlockPos at = player.blockPosition().above(20);
            for (int x = -3; x <= 20; x++) for (int z = -3; z <= 3; z++) level().setBlockAndUpdate(at.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var horse = net.minecraft.world.entity.EntityTypes.HORSE.create(level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            horse.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            horse.setTamed(true);
            horse.setItemSlot(net.minecraft.world.entity.EquipmentSlot.SADDLE, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SADDLE));
            level().addFreshEntity(horse);
            player.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            player.startRiding(horse, true, true);
            return new double[]{horse.getX(), horse.getY(), horse.getZ()};
        });
        ticks(20);
        double went = on(() -> {
            var horse = player.getRootVehicle();
            player.connection.handleMoveVehicle(new net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket(new net.minecraft.world.phys.Vec3(moved[0] + 15, horse.getY(), moved[2]), 0, 0, true));
            return horse.getX() - moved[0];
        });
        check("a horse keeps the steps that arrive after a pause", went > 14, went + " blocks");
    }

    /** Joins the shared map as a client knowing nothing, then as one holding all of it. */
    private void mapSync() {
        var terrain = folk.sisby.surveyor.terrain.WorldTerrain.of(level());
        // The test player watches without exploring, so it is told it has seen all there is.
        on(() -> { terrain.bitSet((folk.sisby.surveyor.SurveyorExploration) null).forEach((region, set) -> folk.sisby.surveyor.SurveyorExploration.of(player).chunks().put(level().dimension(), region, set)); return null; });
        // Without a real game behind it, it also has to say that it takes the map's packets.
        on(() -> { player.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(
                net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER, java.util.List.of(folk.sisby.surveyor.packet.S2CUpdateRegionPacket.ID.id())))); return null; });
        for (boolean holds : new boolean[]{false, true}) {
            mapped = 0;
            worst = 0;
            on(() -> {
                var known = com.google.common.collect.HashBasedTable.<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, folk.sisby.surveyor.util.RegionPos, java.util.BitSet>create();
                if (holds) known.row(level().dimension()).putAll(terrain.bitSetWithoutGuesses());
                if (holds && GUESSES != null) {
                    var guesses = com.google.common.collect.HashBasedTable.<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, folk.sisby.surveyor.util.RegionPos, java.util.BitSet>create();
                    @SuppressWarnings("unchecked") var mine = (java.util.Map<folk.sisby.surveyor.util.RegionPos, java.util.BitSet>) terrain.getClass().getMethod("guesses").invoke(terrain);
                    guesses.row(level().dimension()).putAll(mine);
                    player.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket((net.minecraft.network.protocol.common.custom.CustomPacketPayload) GUESSES.newInstance(guesses)));
                }
                player.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new folk.sisby.surveyor.packet.C2SKnownTerrainPacket(known)));
                return null;
            });
            ticks(600);
            int all = on(() -> terrain.bitSet((folk.sisby.surveyor.SurveyorExploration) null).values().stream().mapToInt(java.util.BitSet::cardinality).sum());
            log("map, a player holding " + (holds ? "all of it" : "nothing") + ": " + mapped + " of " + all + " chunks sent in 30 s, worst tick " + worst + " ms");
        }
    }

    /** Missing in older versions of the map. */
    private static final java.lang.reflect.Constructor<?> GUESSES = guesses();
    private static java.lang.reflect.Constructor<?> guesses() {
        try { return Class.forName("folk.sisby.surveyor.packet.C2SKnownGuessesPacket").getConstructors()[0]; }
        catch (ClassNotFoundException older) { return null; }
    }
}
