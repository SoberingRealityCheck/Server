package dev.elysium.earthtest;

import com.google.common.collect.HashBasedTable;
import dev.elysium.earth.WorldFrame;
import dev.elysium.map.CubicSurvey;
import dev.elysium.map.Vista;
import dev.elysium.map.VistaPacket;
import dev.elysium.map.VistaSurvey;
import folk.sisby.surveyor.SurveyorExploration;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.packet.C2SKnownTerrainPacket;
import folk.sisby.surveyor.packet.S2CUpdateRegionPacket;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RaycastUtil;
import folk.sisby.surveyor.util.RegionPos;
import io.github.pirut.chunks3.CubeKey;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;

/**
 * Checks what elysium_map records of the cubic world against its blocks: -Dearthtest.map=true with the boots play and
 * reload. The stand-in players also act as map clients: what they are sent is put through the wire format and compared.
 */
public final class MapTest implements ModInitializer {
    /** Points a walk visits; the seed can be set to try other land. */
    private static final int STOPS = 4;
    private static final long SEED = Long.getLong("earthtest.seed", 26);
    private static final Path SAVED = Path.of("maptest.txt");

    private final SurvivalTest host = new SurvivalTest();

    /** A player and the map its game would hold. */
    private static final class Client {
        ServerPlayer player;
        EmbeddedChannel wire;
        final Map<ChunkPos, Seen> map = new HashMap<>();
        final Map<Long, Vista> views = new HashMap<>();
        int viewBytes;
        int packets, bytes;
    }

    /** One chunk's record, spelled out. */
    private record Seen(int[] y, int[] water, String[] block, boolean guess) {}

    private Client tester, friend;

    @Override public void onInitialize() {
        String mode = System.getProperty("earthtest");
        if (mode == null || !Boolean.getBoolean("earthtest.map")) return;
        host.start(() -> { if (mode.equals("play")) play(); else reload(); });
    }

    // Helpers ---------------------------------------------------------------------------------------

    private WorldTerrain terrain() { return WorldSummary.of(host.level()).terrain(); }

    private Client join(String name) {
        Client client = new Client();
        client.player = host.join(name);
        client.wire = host.wire;
        host.on(() -> {
            // Say which messages this game understands, as Fabric's handshake does.
            client.player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(
                    net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER, List.of(S2CUpdateRegionPacket.ID.id(), VistaPacket.ID.id()))));
            return null;
        });
        return client;
    }

    /** Server thread, each tick: reads map messages, then hands the rest to the survival test's stand-in. */
    private void pump() {
        for (Client client : new Client[]{tester, friend}) {
            if (client == null) continue;
            List<Object> rest = new ArrayList<>();
            for (Object sent; (sent = client.wire.readOutbound()) != null; ) {
                if (sent instanceof ClientboundCustomPayloadPacket(S2CUpdateRegionPacket update)) receive(client, update);
                else if (sent instanceof ClientboundCustomPayloadPacket(VistaPacket view)) receive(client, view);
                else rest.add(sent);
            }
            host.player = client.player;
            for (Object sent : rest) host.answer(sent);
            client.player.connection.tick();
        }
        host.player = tester == null ? null : tester.player;
        host.wire = null; // both are answered here
    }

    private void receive(Client client, S2CUpdateRegionPacket sent) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(new FriendlyByteBuf(Unpooled.buffer()), host.server.registryAccess());
        S2CUpdateRegionPacket.CODEC.encode(buffer, sent);
        client.packets++;
        client.bytes += buffer.readableBytes();
        S2CUpdateRegionPacket update = S2CUpdateRegionPacket.CODEC.decode(buffer);
        if (update.dimension() != Level.OVERWORLD) return;
        int[] bits = update.set().stream().toArray();
        for (int i = 0; i < bits.length; i++) {
            client.map.put(update.regionPos().toChunk(bits[i]), spell(update.chunks().get(i), id -> BuiltInRegistries.BLOCK.byId(update.blockPalette().get(id))));
        }
    }

    private void receive(Client client, VistaPacket view) {
        client.viewBytes += view.packed().length;
        try { client.views.put(Vista.key(view.x(), view.z()), Vista.unpack(view.x(), view.z(), view.packed())); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    /** Whether the player's map shows the distant land at a place, and how high; null if not. */
    private Integer shown(Client client, double latitude, double longitude) {
        double[] at = WorldFrame.toBlock(longitude, latitude);
        int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
        Vista square = client.views.get(Vista.key(Math.floorDiv(x, Vista.WIDTH), Math.floorDiv(z, Vista.WIDTH)));
        int cell = Math.floorMod(z, Vista.WIDTH) / Vista.CELL * Vista.SIDE + Math.floorMod(x, Vista.WIDTH) / Vista.CELL;
        return square == null || !square.seen.get(cell) ? null : (int) square.height[cell];
    }

    /** Cells of distant land the player's map shows east of x. */
    private static long beyond(Client client, double x) {
        return client.views.values().stream().mapToLong(v -> v.seen.stream().filter(i -> v.x * (double) Vista.WIDTH + i % Vista.SIDE * Vista.CELL > x).count()).sum();
    }

    private double[] look(String from) {
        long start = System.nanoTime();
        host.ticks(20);
        host.until(4000, () -> VistaSurvey.of(host.level()).stats()[4] == 0);
        host.ticks(200); // and it is sent
        double[] stats = host.on(() -> VistaSurvey.of(host.level()).stats());
        SurvivalTest.log(String.format("     view from %s: %.0f squares read at %.0f us, %.0f km2 seen, %d squares and %d KB sent, done in %d s", from, stats[0], stats[3],
                stats[2] * 0.128 * 0.128, host.on(() -> tester.views.size()), host.on(() -> tester.viewBytes / 1024), (System.nanoTime() - start) / 1_000_000_000));
        return stats;
    }

    private static Seen spell(ChunkSummary chunk, java.util.function.IntFunction<Block> blocks) {
        LayerSummary.Raw raw = chunk.toSingleLayer(null, null, 999); // as the atlas reads it
        int[] y = new int[256], water = new int[256];
        String[] block = new String[256];
        Arrays.fill(y, Integer.MIN_VALUE);
        if (raw != null) for (int i = 0; i < 256; i++) {
            if (!raw.exists().get(i)) continue;
            y[i] = 999 - raw.depths()[i];
            water[i] = raw.waterDepths()[i];
            block[i] = BuiltInRegistries.BLOCK.getKey(blocks.apply(raw.blocks()[i])).toString();
        }
        return new Seen(y, water, block, chunk.mayBeGuess());
    }

    /** Server thread. */
    private Seen stored(ChunkPos pos) {
        ChunkSummary chunk = terrain().get(pos);
        if (chunk == null) return null;
        var palette = terrain().getBlockPalette(pos);
        return spell(chunk, palette::byId);
    }

    /** Server thread. The structures starting about here that are on the player's map. */
    private List<String> visited(BlockPos start) {
        ChunkPos at = ChunkPos.containing(start);
        return SurveyorExploration.of(tester.player).starts().row(Level.OVERWORLD).entrySet().stream().filter(e -> !e.getKey().identifier().getPath().contains("underground") && e.getValue().longStream().mapToObj(ChunkPos::unpack).anyMatch(p -> p.getChessboardDistance(at) < 12)).map(e -> e.getKey().identifier().toString()).toList();
    }

    /** Server thread. Columns within some chunks of a block recorded as inside a building: how many, and how many of them the generator has no building in. */
    private int[] roofs(int x, int z, int reach) {
        int[] found = new int[2];
        for (int cx = (x >> 4) - reach; cx <= (x >> 4) + reach; cx++) for (int cz = (z >> 4) - reach; cz <= (z >> 4) + reach; cz++) {
            ChunkPos pos = new ChunkPos(cx, cz);
            ChunkSummary chunk = terrain().get(pos);
            if (chunk == null) continue;
            var raw = chunk.toSingleLayer(null, null, 0);
            var palette = terrain().getBiomePalette(pos);
            for (int i = 0; i < 256; i++) {
                if (!raw.exists().get(i) || !palette.registry().getKey(palette.byId(raw.biomes()[i])).getPath().equals("ruined_city")) continue;
                found[0]++;
                if (host.cubes().generator().buildingFloor(pos.getMinBlockX() + (i >> 4), pos.getMinBlockZ() + (i & 15)) == Integer.MIN_VALUE) found[1]++;
            }
        }
        return found;
    }

    /** Server thread. Columns within some chunks of a block recorded as one of the atlas mod's biomes. */
    private int recorded(String biome, int x, int z, int reach) {
        int found = 0;
        for (int cx = (x >> 4) - reach; cx <= (x >> 4) + reach; cx++) for (int cz = (z >> 4) - reach; cz <= (z >> 4) + reach; cz++) {
            ChunkPos pos = new ChunkPos(cx, cz);
            ChunkSummary chunk = terrain().get(pos);
            if (chunk == null) continue;
            var raw = chunk.toSingleLayer(null, null, 0);
            var palette = terrain().getBiomePalette(pos);
            for (int i = 0; i < 256; i++) if (raw.exists().get(i) && palette.registry().getKey(palette.byId(raw.biomes()[i])).getPath().equals(biome)) found++;
        }
        return found;
    }

    /** Server thread. The top block of a column and the water over it, read block by block; null if a cube is missing. */
    private Object[] truth(int x, int z) {
        int water = 0;
        Object[] cover = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = host.cubes().skyTop(x, z) + 48; ; y--) {
            BlockState state = host.level().getBlockState(pos.set(x, y, z));
            if (state.is(Blocks.VOID_AIR)) {
                if (y > host.cubes().skyTop(x, z)) continue;
                return null;
            }
            if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) { water++; continue; }
            if (state.isAir()) { water = 0; cover = null; continue; }
            Object[] here = {y, water, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()};
            boolean shows = state.getMapColor(host.level(), pos) != net.minecraft.world.level.material.MapColor.NONE;
            // Of plants the map shows the lowest, standing on the ground; vines and flowers hanging in the air don't count.
            if (!((folk.sisby.surveyor.mixin.AccessAbstractBlock) state.getBlock()).isCollidable()) cover = shows ? here : null;
            else if (cover != null) return cover;
            else if (shows) return here;
        }
    }

    private void settle() {
        host.ticks(40);
        host.until(1200, () -> CubicSurvey.stats(host.level())[1] == 0);
        host.ticks(20);
    }

    private int ground(int x, int z) { return host.on(() -> Math.max(host.cubes().generator().surfaceY(x, z), host.cubes().generator().waterY(x, z))); }

    private void go(int x, int y, int z) {
        host.goTo(new BlockPos(x, y, z));
        settle();
    }

    /** Compares every real record round the player with the blocks, and with what the player was sent. */
    private void compare(String where) {
        host.on(() -> {
            ChunkPos centre = tester.player.chunkPosition();
            int columns = 0, wrong = 0, chunks = 0, guesses = 0, missing = 0, unsent = 0, hidden = 0, wet = 0, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            String first = "";
            Map<String, Integer> blocks = new TreeMap<>();
            for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
                if (dx * dx + dz * dz > 49) continue;
                ChunkPos pos = new ChunkPos(centre.x() + dx, centre.z() + dz);
                Seen seen = stored(pos);
                if (seen == null) { missing++; continue; }
                if (seen.guess) guesses++; else chunks++;
                Seen sent = tester.map.get(pos);
                if (sent == null || !Arrays.equals(sent.y, seen.y) || !Arrays.equals(sent.water, seen.water) || !Arrays.equals(sent.block, seen.block) || sent.guess != seen.guess) unsent++;
                if (!SurveyorExploration.of(tester.player).exploredChunk(Level.OVERWORLD, pos)) unsent++;
                if (seen.guess) continue;
                for (int i = 0; i < 256; i++) {
                    int x = pos.getMinBlockX() + (i >> 4), z = pos.getMinBlockZ() + (i & 15);
                    Object[] real = truth(x, z);
                    if (real == null) { hidden++; continue; }
                    columns++;
                    if ((int) real[1] > 0) wet++;
                    low = Math.min(low, (int) real[0]);
                    high = Math.max(high, (int) real[0]);
                    blocks.merge(((String) real[2]).replace("minecraft:", ""), 1, Integer::sum);
                    if (seen.y[i] != (int) real[0] || seen.water[i] != (int) real[1] || !real[2].equals(seen.block[i])) {
                        if (wrong++ == 0) first = ", first " + x + " " + z + ": map " + seen.y[i] + " " + seen.water[i] + " " + seen.block[i] + ", world " + Arrays.toString(real);
                    }
                }
            }
            host.check("records match the blocks " + where, wrong == 0 && columns > 20000, wrong + " wrong of " + columns + " columns, Y " + low + " to " + high + ", " + wet + " under water, " + hidden + " out of reach" + first);
            host.check("chunks round the player are recorded " + where, missing == 0, chunks + " seen, " + guesses + " still surveyed, " + missing + " missing");
            host.check("the player was sent the same " + where, unsent == 0, unsent + " differ, " + tester.packets + " messages, " + tester.bytes / 1024 + " KB so far");
            SurvivalTest.log("     blocks: " + blocks);
            return null;
        });
    }

    private void cost(String when) {
        host.on(() -> {
            double[] stats = CubicSurvey.stats(host.level());
            SurvivalTest.log(String.format("     recorder %s: %.0f chunks, %.0f us each on average, slowest %.0f us, slowest tick %.0f us; server tick %.1f ms", when, stats[0], stats[2], stats[3], stats[4], host.server.getAverageTickTimeNanos() / 1e6));
            return null;
        });
    }

    // The scripts -----------------------------------------------------------------------------------

    private void play() {
        host.section("spawn", () -> {
            Client client = join("Tester");
            host.on(() -> { tester = client; return null; });
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> pump());
            host.ticks(5);
            host.run("gamemode creative");
            host.run("gamerule random_tick_speed 0"); // so nothing changes between recording and checking
            host.run("gamerule mob_griefing false"); // sheep eat grass
            host.run("difficulty peaceful");
            BlockPos at = host.on(tester.player::blockPosition);
            go(at.getX(), at.getY(), at.getZ());
            // A new world's first cubes take a while: compare what was seen, not what was only surveyed.
            host.until(2400, () -> { ChunkPos centre = tester.player.chunkPosition(); for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                Seen seen = dx * dx + dz * dz > 49 ? null : stored(new ChunkPos(centre.x() + dx, centre.z() + dz));
                if (dx * dx + dz * dz <= 49 && (seen == null || seen.guess)) return false; } return true; });
            settle();
            compare("at spawn");
            cost("at spawn");
        });
        BlockPos home = host.on(tester.player::blockPosition);
        Random random = new Random(SEED);

        host.section("view", () -> {
            double[] mesa = look("the start");
            Integer baldy = host.on(() -> shown(tester, 35.8322, -105.7581)), plains = host.on(() -> shown(tester, 35.594, -105.222));
            host.check("a mountain 38 km away is on the map", baldy != null && baldy > 3500, baldy);
            host.check("the plains behind the mountains are not", plains == null, plains);
            double[] top = WorldFrame.toBlock(-105.7581, 35.8322);
            long behind = host.on(() -> beyond(tester, top[0] + 4000));
            go((int) top[0], ground((int) top[0], (int) top[1]) + 2, (int) top[1]);
            double[] summit = look("Santa Fe Baldy");
            long now = host.on(() -> beyond(tester, top[0] + 4000));
            host.check("the land behind them is, once you stand on top", now > 2000 && now > 10 * behind, "cells east of the crest: " + behind + ", then " + now);
            host.check("the player was sent all of it", host.on(() -> tester.views.values().stream().mapToLong(v -> v.seen.cardinality()).sum()) == (long) summit[2] && summit[2] > mesa[2], (long) summit[2]);
        });

        host.section("walk", () -> {
            for (int stop = 1; stop <= STOPS; stop++) {
                int x = home.getX() + random.nextInt(1200, 5000) * (random.nextBoolean() ? 1 : -1), z = home.getZ() + random.nextInt(1200, 5000) * (random.nextBoolean() ? 1 : -1);
                go(x, ground(x, z) + 2, z);
                compare("at stop " + stop);
            }
            cost("after the walk");
        });

        host.section("water", () -> {
            // The nearest open water in a widening search.
            int[] lake = host.on(() -> {
                var generator = host.cubes().generator();
                for (int reach = 64; reach < 12000; reach += 64) for (int i = 0; i < reach * 8; i += 64) {
                    int side = i / (reach * 2), along = i % (reach * 2) - reach;
                    int x = home.getX() + (side == 0 ? along : side == 1 ? along : side == 2 ? reach : -reach), z = home.getZ() + (side == 0 ? -reach : side == 1 ? reach : along);
                    if (generator.waterY(x, z) >= generator.surfaceY(x, z) + 3) return new int[]{x, z, generator.waterY(x, z), generator.surfaceY(x, z)};
                }
                return null;
            });
            host.check("found water", lake != null, Arrays.toString(lake));
            if (lake == null) return;
            go(lake[0], lake[2] + 2, lake[1]);
            compare("on the water");
            int[] depth = host.on(() -> { Seen seen = stored(tester.player.chunkPosition()); return new int[]{Arrays.stream(seen.water).max().getAsInt()}; });
            host.check("water is recorded with its depth", depth[0] >= 3, depth[0] + " deep");
        });

        host.section("summit", () -> {
            int[] peak = host.on(() -> { int[] view = {0, 0}; int best = Integer.MIN_VALUE; var generator = host.cubes().generator();
                for (int x = home.getX() - 12000; x < home.getX() + 12000; x += 100) for (int z = home.getZ() - 12000; z < home.getZ() + 12000; z += 100) {
                    int y = generator.surfaceY(x, z); if (y > best) { best = y; view[0] = x; view[1] = z; } }
                return view; });
            go(peak[0], ground(peak[0], peak[1]) + 2, peak[1]);
            compare("on the highest ground");
            cost("after the summit");
        });

        host.section("far survey", () -> {
            host.ticks(200);
            host.on(() -> {
                ChunkPos centre = tester.player.chunkPosition();
                int guesses = 0, off = 0;
                for (int dx = -40; dx <= 40; dx++) for (int dz = -40; dz <= 40; dz++) {
                    ChunkPos pos = new ChunkPos(centre.x() + dx, centre.z() + dz);
                    Seen seen = dx * dx + dz * dz <= 1600 ? stored(pos) : null;
                    if (seen == null || !seen.guess) continue;
                    guesses++;
                    int y = host.cubes().generator().surfaceY(pos.getMinBlockX() + 2, pos.getMinBlockZ() + 2);
                    if (seen.y[2 * 16 + 2] != y || !tester.map.containsKey(pos)) off++;
                }
                host.check("land out of sight is surveyed at its real height", guesses > 2000 && off == 0, guesses + " chunks, " + off + " off");
                return null;
            });
        });

        host.section("edits and late cubes", () -> {
            int x = home.getX() + random.nextInt(100, 300), z = home.getZ() + random.nextInt(100, 300), y = ground(x, z);
            // High over the ground, whose cubes stay unloaded: the survey stands.
            go(x, y + 220, z);
            ChunkPos pos = ChunkPos.containing(new BlockPos(x, y, z));
            int i = (x & 15) * 16 + (z & 15);
            int guess = host.on(() -> { Seen seen = stored(pos); return seen == null ? 0 : seen.guess ? 1 : 2; });
            host.check("ground out of reach is not recorded as empty", guess != 0, new String[]{"nothing", "surveyed", "recorded earlier"}[guess]);
            go(x, y + 2, z);
            compare("once its cubes arrive");
            for (int[] step : new int[][]{{y + 1, 1}, {y + 30, 1}, {y + 30, 0}, {y + 1, 0}, {y, 0}}) {
                int before = host.on(() -> tester.packets);
                BlockPos at = new BlockPos(x, step[0], z);
                for (int up = 1; step[1] == 1 && step[0] > y + 1 && up < 30; up++) host.set(new BlockPos(x, y + up, z), Blocks.GOLD_BLOCK);
                host.set(at, step[1] == 1 ? Blocks.GOLD_BLOCK : Blocks.AIR);
                Object[] want = host.on(() -> truth(x, z));
                boolean shown = host.until(100, () -> stored(pos).y[i] == (int) want[0] && tester.map.get(pos).y[i] == (int) want[0] && want[2].equals(tester.map.get(pos).block[i]));
                host.check((step[1] == 1 ? "building" : "digging") + " at Y " + step[0] + " shows", shown, Arrays.toString(want) + ", " + (host.on(() -> tester.packets) - before) + " messages");
            }
            for (int up = 2; up < 30; up++) host.set(new BlockPos(x, y + up, z), Blocks.AIR);
            // A slab does not block the sky, but is what the map shows.
            BlockPos over = new BlockPos(x, y + 12, z);
            host.set(over, Blocks.STONE_SLAB);
            host.check("a floating slab shows", host.until(100, () -> stored(pos).y[i] == y + 12), host.on(() -> stored(pos).block[i]));
            // Left at once after an edit: the change must not be lost with the cubes.
            host.set(over, Blocks.AIR);
            host.set(new BlockPos(x, y + 7, z), Blocks.DIAMOND_BLOCK);
            host.goTo(new BlockPos(x + 3000, ground(x + 3000, z) + 2, z));
            host.until(200, () -> host.cubes().cube(CubeKey.ofBlock(x, y + 7, z)) == null);
            settle();
            host.check("an edit made just before leaving is kept", host.on(() -> stored(pos).y[i]) == y + 7, host.on(() -> stored(pos).y[i] + " " + stored(pos).block[i]));
        });

        host.section("places", () -> {
            // A structure: surveyed from a distance it is on no map, and once it is loaded and seen it is.
            var gen = host.on(() -> host.cubes().generator());
            var kinds = host.on(() -> host.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE));
            BlockPos found = null;
            for (int radius = 100; found == null && radius <= 400; radius += 50) { // land still being fetched is passed over
                int reach = radius;
                found = dev.elysium.earth.Land.await(gen, () -> gen.locate(s -> s.step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES
                        && !kinds.getKey(s).getPath().contains("underground"), home.getX(), home.getZ(), reach));
                if (found == null) host.ticks(40);
            }
            BlockPos place = found;
            host.check("a structure somewhere about", place != null, place);
            int x = place.getX(), z = place.getZ();
            go(x - 450, ground(x - 450, z) + 2, z);
            host.ticks(100);
            host.on(() -> { tester.player.snapTo(tester.player.getX(), tester.player.getY(), tester.player.getZ(), -90, 0); return null; });
            host.until(1200, () -> stored(ChunkPos.containing(place)) != null);
            host.ticks(40);
            host.check("surveyed but not visited, it is not marked", host.on(() -> stored(ChunkPos.containing(place)).guess && visited(place).isEmpty()), place);
            go(x, ground(x, z) + 2, z);
            host.check("visited, it is", host.until(200, () -> !visited(place).isEmpty()), host.on(() -> visited(place)));
        });

        host.section("builds", () -> {
            // What a player raises is told from the land and from ruins, and forgotten when it is gone.
            int x = home.getX() + 40, z = home.getZ() + 40;
            go(x, ground(x, z) + 2, z);
            int base = host.on(() -> { int top = Integer.MIN_VALUE; for (int i = 0; i < 63; i++) top = Math.max(top, host.cubes().skyTop(x + i % 9, z + i / 9)); return top; });
            int before = host.on(() -> recorded("drowned_city", x, z, 2));
            for (int i = 0; i < 63; i++) host.set(new BlockPos(x + i % 9, base + 4, z + i / 9), Blocks.SPRUCE_PLANKS);
            for (int i = 0; i < 9; i++) host.set(new BlockPos(x + i, base + 5, z - 20), Blocks.STONE); // stone is land
            settle();
            int roofed = host.on(() -> recorded("drowned_city", x, z, 2));
            host.check("nothing of the land is taken for a build", before == 0, before);
            host.check("a roof of planks is on the map as one", roofed == 63, roofed + " of 63 columns");
            for (int i = 0; i < 63; i++) host.set(new BlockPos(x + i % 9, base + 4, z + i / 9), Blocks.AIR);
            settle();
            int after = host.on(() -> recorded("drowned_city", x, z, 2));
            host.check("taken down, it is gone", after == 0, after);
        });

        host.section("city", () -> {
            // The middle of Santa Fe, unless -Dearthtest.map.city=x,z says another; the tiles must hold its towns.
            int[] at = Arrays.stream(System.getProperty("earthtest.map.city", "-530574,454211").split(",")).mapToInt(Integer::parseInt).toArray();
            go(at[0] - 450, ground(at[0] - 450, at[1]) + 40, at[1]);
            host.until(1200, () -> stored(new ChunkPos(at[0] >> 4, at[1] >> 4)) != null);
            host.ticks(40);
            host.check("a city surveyed from afar shows no buildings", host.on(() -> stored(new ChunkPos(at[0] >> 4, at[1] >> 4)).guess && roofs(at[0], at[1], 3)[0] == 0), host.on(() -> roofs(at[0], at[1], 3)[0]));
            go(at[0], ground(at[0], at[1]) + 40, at[1]);
            host.until(600, () -> roofs(at[0], at[1], 3)[0] > 500);
            host.ticks(100);
            int[] roofs = host.on(() -> roofs(at[0], at[1], 3));
            host.check("visited, it does", roofs[0] > 500, roofs[0] + " columns of 12544");
            host.check("only where buildings are", roofs[1] == 0, roofs[1]);
            double[] cost = host.on(() -> CubicSurvey.stats(host.level()));
            host.check("recording it is cheap", cost[2] < 1000, String.format("%.0f us a chunk, slowest %.0f, slowest tick %.0f", cost[2], cost[3], cost[4]));
        });

        // What the generator says it has built: run with -Delysium.earth.castles=x,z,seed, which puts a castle there.
        if (System.getProperty("elysium.earth.castles") != null) host.section("domains", () -> {
            int[] at = Arrays.stream(System.getProperty("elysium.earth.castles").split(";")[0].split(",")).mapToInt(Integer::parseInt).toArray();
            go(at[0] - 700, ground(at[0] - 700, at[1]) + 40, at[1]);
            host.check("the generator knows of a place", host.until(2400, () -> !host.cubes().generator().places(at[0] - 300, at[1] - 300, at[0] + 300, at[1] + 300).isEmpty()), host.on(() -> host.cubes().generator().places(at[0] - 1500, at[1] - 1500, at[0] + 1500, at[1] + 1500)));
            var place = host.on(() -> host.cubes().generator().places(at[0] - 300, at[1] - 300, at[0] + 300, at[1] + 300).getFirst());
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("elysium_map", "place/" + place.kind() + "/" + place.at().getX() + "/" + place.at().getZ());
            java.util.function.Supplier<Boolean> marked = () -> folk.sisby.surveyor.landmark.WorldLandmarks.of(host.level()).get(folk.sisby.surveyor.landmark.WorldLandmarks.GLOBAL, id) != null;
            host.ticks(100);
            host.check("from afar it is not marked", !host.on(marked::get), id);
            go(place.at().getX() + 20, place.at().getY() + 40, place.at().getZ());
            host.check("up close it is", host.until(400, marked::get), id);
        });

        host.section("a second player", () -> {
            Client client = join("Friend");
            host.on(() -> { friend = client; return null; });
            host.ticks(20);
            host.on(() -> { client.player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new C2SKnownTerrainPacket(HashBasedTable.create()))); return null; });
            int known = host.on(() -> terrain().bitSet(SurveyorExploration.of(tester.player)).values().stream().mapToInt(java.util.BitSet::cardinality).sum());
            host.until(2000, () -> friend.map.size() >= known);
            host.check("a friend who joins gets the map so far", host.on(() -> friend.map.size()) >= known, host.on(() -> friend.map.size()) + " of " + known + " chunks");
            int x = home.getX() - random.nextInt(5000, 7000), z = home.getZ() + random.nextInt(5000, 7000);
            go(x, ground(x, z) + 2, z);
            compare("with a friend far away");
            ChunkPos here = host.on(tester.player::chunkPosition);
            host.check("the friend gets it as it is explored", host.on(() -> friend.map.containsKey(here) && Arrays.equals(friend.map.get(here).y, tester.map.get(here).y) && !friend.map.get(here).guess), here);
            BlockPos built = new BlockPos(x, ground(x, z) + 9, z);
            host.set(built, Blocks.GOLD_BLOCK);
            host.check("and a building there", host.until(100, () -> friend.map.get(here).y[(x & 15) * 16 + (z & 15)] == built.getY()), built);
        });

        host.section("looking", () -> {
            int hits = 0, tries = 24, reach = 0;
            for (int n = 0; n < tries; n++) {
                float yaw = random.nextFloat(360), pitch = random.nextFloat(5, 80);
                HitResult hit = host.on(() -> {
                    ServerPlayer player = tester.player;
                    player.snapTo(player.getX(), player.getY(), player.getZ(), yaw, pitch);
                    return RaycastUtil.playerViewRaycast(player, 8);
                });
                BlockPos at = BlockPos.containing(hit.getLocation().add(host.on(() -> tester.player.getViewVector(1)).scale(0.01)));
                boolean solid = host.on(() -> hit.getType() == HitResult.Type.BLOCK && !host.level().getBlockState(at).isAir());
                boolean open = host.on(() -> hit.getType() == HitResult.Type.MISS && (hit.getLocation().distanceTo(tester.player.getEyePosition()) > 90 || !host.cubes().isLoaded(at)));
                if (solid || open) hits++;
                if (solid) reach = Math.max(reach, (int) hit.getLocation().distanceTo(host.on(() -> tester.player.getEyePosition())));
            }
            host.check("the view ends on real blocks", hits == tries && reach > 2, hits + " of " + tries + ", furthest " + reach + " blocks");
        });

        host.section("travelling", () -> {
            // 40 blocks a second for 60 s over new land: the recorder has to keep up without holding a tick.
            double[] before = host.on(() -> CubicSurvey.stats(host.level()));
            int x0 = home.getX() + 6000, z0 = home.getZ();
            go(x0, ground(x0, z0) + 20, z0);
            List<Double> slow = new ArrayList<>();
            for (int step = 0; step < 300; step++) {
                int x = x0 - step * 8;
                host.on(() -> { long t = System.nanoTime(); CubicSurvey.stats(host.level()); tester.player.teleportTo(x, Math.max(host.cubes().generator().surfaceY(x, z0), 0) + 20, z0); return t; });
                host.ticks(4);
                slow.add(host.on(() -> host.server.getAverageTickTimeNanos() / 1e6));
            }
            settle();
            double[] after = host.on(() -> CubicSurvey.stats(host.level()));
            SurvivalTest.log(String.format("     %.0f chunks recorded, mean tick at worst %.1f ms", after[0] - before[0], slow.stream().mapToDouble(v -> v).max().orElse(0)));
            compare("after travelling");
            cost("after travelling");
            host.check("recording one chunk stays under 1 ms on average", after[2] < 1000, String.format("%.0f us", after[2]));
        });

        host.section("saving", () -> {
            host.run("save-all flush");
            host.ticks(40);
            host.on(() -> { Files.writeString(SAVED, digest()); return null; });
            SurvivalTest.log("     " + host.on(this::digest));
        });
    }

    /** Server thread. Every record of the overworld, boiled down. */
    private String digest() {
        long hash = 0;
        int guesses = 0, seen = 0;
        for (var entry : terrain().bitSet((SurveyorExploration) null).entrySet()) for (int bit : entry.getValue().stream().toArray()) {
            ChunkPos pos = entry.getKey().toChunk(bit);
            Seen chunk = stored(pos);
            if (chunk.guess) guesses++; else seen++;
            hash += (31L * Arrays.hashCode(chunk.y) + Arrays.hashCode(chunk.water)) * 31 + Arrays.hashCode(chunk.block) + pos.pack() * 7919;
        }
        return seen + " seen, " + guesses + " surveyed, sum " + Long.toHexString(hash) + ", " + (long) VistaSurvey.of(host.level()).stats()[2] + " cells of view";
    }

    private void reload() {
        host.section("after a restart", () -> {
            String was = Files.readString(SAVED), now = host.on(this::digest);
            host.check("every record came back", was.equals(now), now + " (saved " + was + ")");
            Client client = join("Tester");
            host.on(() -> { tester = client; return null; });
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> pump());
            host.ticks(5);
            host.run("gamemode creative");
            host.on(() -> { client.player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new C2SKnownTerrainPacket(HashBasedTable.create()))); return null; });
            settle();
            host.ticks(200);
            compare("after a restart");
            cost("after a restart");
        });
    }
}
