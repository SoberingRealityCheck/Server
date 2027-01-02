package dev.elysium.earthtest;

import dev.elysium.earth.Land;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.storage.TagValueOutput;

/**
 * -Dearthtest.carts=x,z, with --boots play,reload: workers that make the first of several entities at once must not break them,
 * and a mineshaft whose layout fails twice (play) must come out as the one that never failed (reload).
 */
public final class FirstCartTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.carts");

    @Override boolean wanted() { return PLACE != null; }

    @Override void play() {
        List<EntityType<?>> kinds = List.of(EntityTypes.CHEST_MINECART, EntityTypes.OAK_BOAT, EntityTypes.HOPPER_MINECART, EntityTypes.ITEM_FRAME,
                EntityTypes.TNT_MINECART, EntityTypes.OAK_CHEST_BOAT, EntityTypes.FURNACE_MINECART, EntityTypes.ARMOR_STAND);
        AtomicInteger broken = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            EntityType<?> kind = kinds.get(i % kinds.size());
            Thread thread = new Thread(() -> {
                try {
                    go.await();
                    Entity entity = kind.create(level(), EntitySpawnReason.STRUCTURE);
                    entity.saveWithoutId(TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level().registryAccess()));
                } catch (Throwable failure) {
                    if (broken.getAndIncrement() == 0) log("first failure: " + EntityType.getKey(kind) + " " + failure);
                }
            });
            threads.add(thread);
            thread.start();
        }
        go.countDown();
        try { for (Thread thread : threads) thread.join(); } catch (InterruptedException e) { throw new RuntimeException(e); }
        check("16 workers make the first entities of 8 kinds at once", broken.get() == 0, broken + " broken");
        try {
            var fail = Class.forName("io.github.pirut.chunks3.gen.VanillaStructures").getDeclaredField("FAIL");
            fail.setAccessible(true);
            mineshaft((AtomicInteger) fail.get(null));
            alike(false);
        } catch (NoSuchFieldException old) {
            log("an engine that doesn't lay out again");
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    @Override void reload() throws Exception { mineshaft(null); alike(true); }

    /** Every mineshaft around, made by eight workers at once: forward in the first start, backward in the next. */
    private void alike(boolean backward) throws Exception {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0]) >> 4, z = Integer.parseInt(at[1]) >> 4, reach = Integer.getInteger("earthtest.carts.reach", 40);
        var gen = on(() -> cubes().generator());
        var shaft = on(() -> level().registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT).value());
        var boxes = new java.util.TreeMap<String, net.minecraft.world.level.levelgen.structure.BoundingBox>();
        for (int cx = x - reach; cx <= x + reach; cx += 2) for (int cz = z - reach; cz <= z + reach; cz += 2) {
            int ax = cx, az = cz;
            for (var start : Land.await(gen, () -> gen.structureStarts(ax, az))) if (start.getStructure() == shaft) boxes.put(start.getChunkPos().toString(), start.getBoundingBox());
        }
        var names = new ArrayList<>(boxes.keySet());
        if (backward) java.util.Collections.reverse(names);
        var sums = new java.util.concurrent.ConcurrentSkipListMap<String, String>();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            for (String name : names) pool.submit(() -> {
                try {
                    var box = boxes.get(name);
                    long sum = 0;
                    int timber = 0;
                    var cubes = new ArrayList<int[]>();
                    for (int cy = box.minY() >> 4; cy <= box.maxY() >> 4; cy++) for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) cubes.add(new int[]{cx, cy, cz});
                    if (backward) java.util.Collections.reverse(cubes);
                    for (int[] c : cubes) {
                        var section = Land.await(gen, () -> gen.generate(c[0], c[1], c[2], new ArrayList<>(), new ArrayList<>()));
                        long own = 0;
                        for (int i = 0; i < 4096; i++) {
                            String state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15).toString();
                            own = own * 31 + state.hashCode();
                            if (state.contains("rail") || state.contains("fence") || state.contains("planks") || state.contains("cobweb")) timber++;
                        }
                        sum += own * (c[0] * 31L + c[1] * 17L + c[2] | 1);
                    }
                    sums.put(name, timber + " " + sum);
                } catch (Throwable failure) { sums.put(name, "failed " + failure); }
            });
        }
        var note = java.nio.file.Path.of("mineshafts.txt");
        var lines = sums.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList();
        if (!backward) { java.nio.file.Files.write(note, lines); log(lines.size() + " mineshafts noted"); return; }
        var before = java.nio.file.Files.readAllLines(note);
        var other = lines.stream().filter(line -> !before.contains(line)).toList();
        check("every mineshaft comes out alike in any order", other.isEmpty() && before.size() == lines.size(), before.size() + " and " + lines.size() + " mineshafts, unlike: " + other.size());
        for (String line : other) log("unlike: " + line + " was " + before.stream().filter(b -> b.startsWith(line.substring(0, line.indexOf(']') + 1))).findFirst().orElse("-"));
    }

    private void mineshaft(AtomicInteger fail) throws Exception {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0]), z = Integer.parseInt(at[1]);
        var gen = on(() -> cubes().generator());
        var shaft = on(() -> level().registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT).value());
        BlockPos found = Land.await(gen, () -> gen.locate(s -> s == shaft, x, z, 100));
        check("a mineshaft is near", found != null, found);
        if (found == null) return;
        if (fail != null) fail.set(2);
        long sum = 0;
        int rails = 0, carts = 0;
        for (int cy = -3; cy <= 3; cy++) for (int cz = -3; cz <= 3; cz++) for (int cx = -3; cx <= 3; cx++) {
            int ax = (found.getX() >> 4) + cx, ay = (found.getY() >> 4) + cy, az = (found.getZ() >> 4) + cz;
            List<net.minecraft.nbt.CompoundTag> blocks = new ArrayList<>(), entities = new ArrayList<>();
            var section = Land.await(gen, () -> { blocks.clear(); entities.clear(); return gen.generate(ax, ay, az, blocks, entities); });
            for (int i = 0; i < 4096; i++) {
                String state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15).toString();
                sum = sum * 31 + state.hashCode();
                if (state.contains("rail") || state.contains("oak_fence")) rails++;
            }
            for (var entity : entities) if (entity.toString().contains("minecart")) carts++;
        }
        String got = rails + " rails and fences, " + carts + " carts, sum " + sum;
        log("mineshaft at " + found.toShortString() + ": " + got + (fail == null ? "" : ", layouts still to fail: " + fail.get()));
        check("the mineshaft is there", rails > 0, got);
        var note = java.nio.file.Path.of("mineshaft.txt");
        if (fail != null) java.nio.file.Files.writeString(note, got);
        else check("as it came out after two failures", java.nio.file.Files.readString(note).equals(got), java.nio.file.Files.readString(note));
    }
}
