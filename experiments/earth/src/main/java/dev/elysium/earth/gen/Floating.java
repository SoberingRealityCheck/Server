package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.gate.Gates;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.floating=PLACES.json;OUT.jsonl: generates a square of cubes at each place, plants, structures and ruins
 * included, and writes every block there that nothing holds up (tools/floating.py runs it and sums it up). No player is needed.
 *
 * <p>PLACES.json is a list of [name, x, z] or [name, x, z, cubes each way], or of {"kind": K, "x":, "z":, "reach":, "count":},
 * which asks the generator for the nearest of its gates, courts, sites or roads, or for one of each kind of structure
 * ("structures"). What is told apart:
 * <ul>
 * <li>"adrift": blocks joined to nothing, not even by a corner, that leads to the ground or out of the square;
 * <li>"corner": the same, but some corner or edge touches;
 * <li>"unsupported": plants, torches, lanterns and the like that the game itself would drop at the next block update;
 * <li>"misplaced": plants the game would drop too, but which stand on something firm, such as grass on planks;
 * <li>"half": one half of a tall plant or door; "chain": a hanging chain with nothing above it; "falls": sand or gravel over air.
 * </ul>
 */
final class Floating {
    private static final int SHOWN = 12;

    private record Place(String name, int x, int z, int reach) {}

    static void run(MinecraftServer server, String set) throws IOException {
        String[] files = set.split(";");
        JsonArray asked = JsonParser.parseString(Files.readString(Path.of(files[0]))).getAsJsonArray();
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator gen)) continue;
            List<Place> places = new ArrayList<>();
            for (JsonElement one : asked) {
                if (one.isJsonObject()) { find(level, gen, one.getAsJsonObject(), places); continue; }
                JsonArray p = one.getAsJsonArray();
                places.add(new Place(p.get(0).getAsString(), p.get(1).getAsInt(), p.get(2).getAsInt(), p.size() > 3 ? p.get(3).getAsInt() : 3));
            }
            System.out.println("[earth] looking for floating blocks at " + places.size() + " places");
            Path results = Path.of(files[1]);
            Files.deleteIfExists(results);
            AtomicInteger done = new AtomicInteger();
            IntStream.range(0, places.size()).parallel().forEach(i -> {
                Place p = places.get(i);
                JsonObject out;
                try {
                    out = whole(gen, () -> new Floating(level, gen, p).look());
                } catch (RuntimeException failure) {
                    failure.printStackTrace();
                    out = new JsonObject();
                    out.addProperty("error", failure.toString());
                }
                out.addProperty("place", p.name); out.addProperty("x", p.x); out.addProperty("z", p.z);
                synchronized (results) {
                    try {
                        Files.writeString(results, out + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } catch (IOException failure) {
                        throw new java.io.UncheckedIOException(failure);
                    }
                }
                if (done.incrementAndGet() % 20 == 0) System.out.println("[earth] looked at " + done.get() + " of " + places.size());
            });
        }
    }

    /** Asks again while tiles are on their way, as the engine does. */
    private static <T> T whole(EarthGenerator gen, java.util.function.Supplier<T> ask) {
        for (int asked = 1; ; asked++) try {
            return ask.get();
        } catch (RuntimeException failure) {
            if (!gen.missingData(failure) || asked > 1500) throw failure;
        }
    }

    private static void find(ServerLevel level, EarthGenerator gen, JsonObject o, List<Place> out) {
        String kind = o.get("kind").getAsString();
        int x = o.get("x").getAsInt(), z = o.get("z").getAsInt(), reach = o.get("reach").getAsInt(), count = o.has("count") ? o.get("count").getAsInt() : 1;
        List<Place> found = new ArrayList<>();
        switch (kind) {
            case "gates" -> { for (Gates.Gate g : whole(gen, () -> gen.gates().about(x - reach, z - reach, x + reach, z + reach))) found.add(new Place("gate", g.x(), g.z(), 6)); }
            case "courts" -> { for (int[] c : whole(gen, () -> gen.courts().about(x, z, reach))) found.add(new Place("court", c[0], c[1], 8)); }
            case "sites" -> { for (var s : whole(gen, () -> gen.sites().about(x, z, reach)).entrySet()) found.add(new Place(s.getKey(), s.getValue()[0], s.getValue()[1], (s.getValue()[2] >> 4) + 2)); }
            case "roads" -> {
                var random = net.minecraft.util.RandomSource.create(x * 31L + z);
                for (int tries = 0; tries < count * 4 && found.size() < count; tries++) {
                    int[] at = whole(gen, () -> gen.roads().pick(x - reach, z - reach, reach * 2, random));
                    if (at != null) found.add(new Place("road", at[0], at[1], 3));
                }
            }
            case "structures" -> {
                for (var structure : level.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().toList()) {
                    String name = structure.key().identifier().toString();
                    BlockPos at = whole(gen, () -> gen.locate(s -> s == structure.value(), x, z, reach >> 4));
                    System.out.println("[earth] " + name + " " + at);
                    if (at != null) out.add(new Place(name, at.getX(), at.getZ(), 4));
                }
            }
            default -> throw new IllegalArgumentException("no such kind: " + kind);
        }
        found.sort(java.util.Comparator.comparingDouble(p -> Math.hypot(p.x - x, p.z - z)));
        for (int i = 0; i < Math.min(count, found.size()); i++) out.add(found.get(i));
    }

    // One place ------------------------------------------------------------------------------------

    private static final byte AIR = 0, THIN = 1, SOLID = 2;

    private final EarthGenerator gen;
    private final ServerLevel level;
    private final int side, high, x0, y0, z0;
    private final BlockState[] states;
    private final byte[] kind;
    /** Blocks tied to the ground or to the edge of the square: by faces, and by corners as well. */
    private final boolean[] held, near;
    private final int[] ground, water;
    private final Map<String, Map<String, Integer>> counts = new TreeMap<>();
    private final Map<String, List<String>> shown = new TreeMap<>();
    private final LevelReader reader;
    private int light;

    private Floating(ServerLevel level, EarthGenerator gen, Place p) {
        this.gen = gen;
        this.level = level;
        side = p.reach * 2 << 4;
        x0 = (p.x >> 4) - p.reach << 4; z0 = (p.z >> 4) - p.reach << 4;
        ground = new int[side * side]; water = new int[side * side];
        int low = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (int i = 0; i < side * side; i++) {
            int x = x0 + i % side, z = z0 + i / side;
            ground[i] = gen.surfaceY(x, z); water[i] = gen.waterY(x, z);
            low = Math.min(low, ground[i]); top = Math.max(top, Math.max(gen.skyTopY(x, z), Math.max(ground[i], water[i])));
        }
        int depth = Integer.getInteger("elysium.earth.floating.depth", 24);
        y0 = low - depth >> 4 << 4;
        high = (top + 64 >> 4 << 4) - y0;
        states = new BlockState[side * side * high];
        kind = new byte[states.length];
        for (int cy = 0; cy < high >> 4; cy++) for (int cz = 0; cz < side >> 4; cz++) for (int cx = 0; cx < side >> 4; cx++) {
            LevelChunkSection section = gen.generate((x0 >> 4) + cx, (y0 >> 4) + cy, (z0 >> 4) + cz, new ArrayList<>(), new ArrayList<>());
            if (section.hasOnlyAir()) continue;
            for (int b = 0; b < 4096; b++) {
                BlockState state = section.getBlockState(b & 15, b >> 8, b >> 4 & 15);
                if (state.isAir()) continue;
                int i = at((cx << 4) + (b & 15), (cy << 4) + (b >> 8), (cz << 4) + (b >> 4 & 15));
                states[i] = state;
                kind[i] = state.getBlock() instanceof LilyPadBlock || state.getBlock() instanceof BigDripleafBlock || state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() ? THIN : SOLID;
            }
        }
        held = new boolean[states.length];
        near = new boolean[states.length];
        reader = reader();
    }

    private int at(int x, int y, int z) { return (y * side + z) * side + x; }
    private boolean inside(int x, int y, int z) { return x >= 0 && z >= 0 && y >= 0 && x < side && z < side && y < high; }

    private JsonObject look() {
        tie(held, false);
        tie(near, true);
        boolean[] told = new boolean[states.length];
        for (int i = 0; i < states.length; i++) if (kind[i] == SOLID && !held[i] && !told[i]) piece(i, told);
        for (int y = 1; y < high - 1; y++) for (int z = 2; z < side - 2; z++) for (int x = 2; x < side - 2; x++) if (kind[at(x, y, z)] != AIR) single(x, y, z);
        JsonObject out = new JsonObject();
        out.addProperty("at", gen.describe(new BlockPos(x0 + side / 2, ground[side * side / 2 + side / 2], z0 + side / 2)));
        out.addProperty("cells", side * side);
        for (var e : counts.entrySet()) {
            JsonObject kinds = new JsonObject();
            e.getValue().entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(k -> kinds.addProperty(k.getKey(), k.getValue()));
            out.add(e.getKey(), kinds);
            JsonArray some = new JsonArray();
            shown.get(e.getKey()).forEach(some::add);
            out.add(e.getKey() + "_at", some);
        }
        return out;
    }

    /** Marks every solid block joined to the floor or the sides of the box. */
    private void tie(boolean[] mark, boolean corners) {
        int[] queue = new int[1 << 16];
        int n = 0;
        for (int i = 0; i < states.length; i++) {
            int x = i % side, z = i / side % side, y = i / (side * side);
            if (kind[i] != SOLID || y != 0 && x != 0 && z != 0 && x != side - 1 && z != side - 1) continue;
            mark[i] = true;
            if (n == queue.length) queue = Arrays.copyOf(queue, n * 2);
            queue[n++] = i;
        }
        while (n > 0) {
            int i = queue[--n], x = i % side, z = i / side % side, y = i / (side * side);
            for (int k = 0; k < 27; k++) {
                int dx = k % 3 - 1, dy = k / 3 % 3 - 1, dz = k / 9 - 1;
                if (!corners && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1 || !inside(x + dx, y + dy, z + dz)) continue;
                int j = at(x + dx, y + dy, z + dz);
                if (kind[j] != SOLID || mark[j]) continue;
                mark[j] = true;
                if (n == queue.length) queue = Arrays.copyOf(queue, n * 2);
                queue[n++] = j;
            }
        }
    }

    /** Tells of one floating piece as a whole. */
    private void piece(int start, boolean[] told) {
        List<Integer> piece = new ArrayList<>(List.of(start));
        told[start] = true;
        Map<String, Integer> made = new TreeMap<>();
        for (int n = 0; n < piece.size(); n++) {
            int i = piece.get(n), x = i % side, z = i / side % side, y = i / (side * side);
            made.merge(name(states[i]), 1, Integer::sum);
            for (Direction d : Direction.values()) {
                if (!inside(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ())) continue;
                int j = at(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                if (kind[j] == SOLID && !held[j] && !told[j]) { told[j] = true; piece.add(j); }
            }
        }
        String what = near[start] ? "corner" : "adrift", most = made.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        if (Boolean.getBoolean("elysium.earth.floating.map")) map(piece, what + " " + most);
        tell(what, most, start % side, start / (side * side), start / side % side, piece.size() + " blocks " + made + " under it " + under(start));
    }

    /** Prints a piece and what is around it, layer by layer from the top; its own blocks are in capitals. */
    private void map(List<Integer> piece, String title) {
        int[] low = {side, high, side}, top = {0, 0, 0};
        for (int i : piece) {
            int[] p = {i % side, i / (side * side), i / side % side};
            for (int k = 0; k < 3; k++) { low[k] = Math.min(low[k], p[k]); top[k] = Math.max(top[k], p[k]); }
        }
        StringBuilder out = new StringBuilder("[floating] " + title + " from " + (x0 + low[0]) + " " + (y0 + low[1]) + " " + (z0 + low[2]) + "\n");
        Map<String, Character> signs = new TreeMap<>();
        var own = new java.util.HashSet<>(piece);
        for (int y = Math.min(high - 1, top[1] + 1); y >= Math.max(0, low[1] - 10); y--) {
            out.append("y ").append(y0 + y).append('\n');
            for (int z = Math.max(0, low[2] - 2); z <= Math.min(side - 1, top[2] + 2); z++) {
                for (int x = Math.max(0, low[0] - 2); x <= Math.min(side - 1, top[0] + 2); x++) {
                    int i = at(x, y, z);
                    char sign = states[i] == null ? '.' : signs.computeIfAbsent(name(states[i]), n -> (char) ('a' + signs.size()));
                    out.append(own.contains(i) ? Character.toUpperCase(sign) : sign);
                }
                out.append('\n');
            }
        }
        System.out.println(out.append(signs));
    }

    /** What is below a block, as far as the first solid one. */
    private String under(int i) {
        List<String> names = new ArrayList<>();
        for (int n = 1; n <= 12 && i - n * side * side >= 0; n++) {
            int j = i - n * side * side;
            names.add(states[j] == null ? "-" : name(states[j]));
            if (kind[j] == SOLID) break;
        }
        return String.join(" ", names);
    }

    private void single(int x, int y, int z) {
        BlockState state = states[at(x, y, z)], below = states[at(x, y - 1, z)], above = states[at(x, y + 1, z)];
        String name = name(state);
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            boolean lower = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
            BlockState other = lower ? above : below;
            if (other == null || !other.is(state.getBlock())) tell("half", name, x, y, z, lower ? "no upper half" : "no lower half");
        }
        if (state.getBlock() instanceof FallingBlock && (below == null || !below.getFluidState().isEmpty() && kind[at(x, y - 1, z)] == THIN)) tell("falls", name, x, y, z, "over " + (below == null ? "air" : name(below)));
        if (state.getBlock() instanceof ChainBlock && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y && above == null) {
            // A chain that stands on something is as wrong as one that hangs from nothing.
            tell("chain", name, x, y, z, "nothing above");
        }
        BlockPos pos = new BlockPos(x0 + x, y0 + y, z0 + z);
        try {
            light = 0;
            if (state.canSurvive(reader, pos)) return;
            light = 15;
            boolean footing = (state.getBlock() instanceof VegetationBlock || state.getBlock() instanceof CactusBlock || state.getBlock() instanceof SugarCaneBlock) && below != null && below.isFaceSturdy(reader, pos.below(), Direction.UP);
            if (!state.canSurvive(reader, pos)) tell(footing ? "misplaced" : "unsupported", name, x, y, z, "on " + (below == null ? "air" : name(below)));
        } catch (RuntimeException asksMore) {
            counts.computeIfAbsent("untested", k -> new TreeMap<>()).merge(name + " " + asksMore, 1, Integer::sum);
            shown.computeIfAbsent("untested", k -> new ArrayList<>());
        }
    }

    private void tell(String what, String name, int x, int y, int z, String more) {
        int depth = ground[z * side + x] - (y0 + y);
        // Caves are told apart from what is seen from outside.
        String where = depth > 6 ? "deep " + what : what;
        int seen = counts.computeIfAbsent(where, k -> new TreeMap<>()).merge(name, 1, Integer::sum);
        List<String> some = shown.computeIfAbsent(where, k -> new ArrayList<>());
        if (seen <= SHOWN / 4 && some.size() < 6 * SHOWN) some.add(name + " " + (x0 + x) + " " + (y0 + y) + " " + (z0 + z) + " (" + -depth + " over ground) " + more);
    }

    private static String name(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().replace("minecraft:", ""); }

    /** The square as the game's own checks see it. */
    private LevelReader reader() {
        InvocationHandler answers = (self, method, args) -> switch (method.getName()) {
            case "getBlockState" -> state((BlockPos) args[0]);
            case "getFluidState" -> state((BlockPos) args[0]).getFluidState();
            case "getBrightness", "getRawBrightness", "getMaxLocalRawBrightness" -> light;
            case "canSeeSky" -> true;
            case "isEmptyBlock" -> state((BlockPos) args[0]).isAir();
            case "getMinY" -> -4096;
            case "getHeight" -> args == null ? 16384 : gen.surfaceY((int) args[1], (int) args[2]) + 1;
            case "getBlockEntity", "getChunkForCollisions" -> null;
            case "registryAccess" -> level.registryAccess();
            case "enabledFeatures" -> level.enabledFeatures();
            case "dimensionType" -> level.dimensionType();
            case "getSeaLevel" -> gen.seaLevel();
            case "isClientSide" -> false;
            case "hasChunk", "hasChunkAt", "hasChunksAt" -> true;
            case "getBiome" -> gen.biome(((BlockPos) args[0]).getX(), ((BlockPos) args[0]).getY(), ((BlockPos) args[0]).getZ());
            default -> {
                if (method.isDefault()) yield InvocationHandler.invokeDefault(self, method, args);
                throw new UnsupportedOperationException(method.getName());
            }
        };
        return (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(), new Class<?>[]{LevelReader.class}, answers);
    }

    private BlockState state(BlockPos p) {
        int x = p.getX() - x0, y = p.getY() - y0, z = p.getZ() - z0;
        BlockState state = inside(x, y, z) ? states[at(x, y, z)] : null;
        return state == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : state;
    }
}
