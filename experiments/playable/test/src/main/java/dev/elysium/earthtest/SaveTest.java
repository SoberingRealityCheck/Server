package dev.elysium.earthtest;

import io.github.pirut.chunks3.Cube;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;

/**
 * -Dearthtest.save=x,z, with --boots play,reload,end: is anything lost when the server dies or stops in the middle of a save?
 * play marks a block in many cubes and saves, waiting for the disk; marks others, saves without waiting, and kills the process while
 * that is being written. reload looks for the first marks, makes more, saves without waiting and stops the server at once. end looks
 * for those. The marks are on the same spots in every boot.
 */
public final class SaveTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.save");
    private static final int CUBES = 1500;

    @Override boolean wanted() { return PLACE != null; }

    private List<BlockPos> spots() {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0]), z = Integer.parseInt(at[1]), y = cubes().generator().surfaceY(x, z) + 2;
        player = join("Tester");
        run("gamemode spectator");
        on(() -> player.teleportTo(level(), x + 0.5, y, z + 0.5, java.util.Set.of(), 0, 0, true));
        List<BlockPos> spots = new ArrayList<>();
        for (int dy = -1; dy <= 3; dy++) for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++)
            if (spots.size() < CUBES) spots.add(new BlockPos(((x >> 4) + dx) * 16 + 3, ((y >> 4) + dy) * 16 + 3, ((z >> 4) + dz) * 16 + 3));
        // Cubes buried in rock are never loaded, so they take no mark. The first boot notes which ones are there.
        Path list = Path.of("save-test-spots.txt");
        try {
            if (Files.exists(list)) {
                var noted = new java.util.HashSet<>(Files.readAllLines(list));
                spots.removeIf(spot -> !noted.contains(spot.toShortString()));
                until(1200, () -> spots.stream().allMatch(this::loaded));
            } else {
                for (long last = -1, now = 0; now != last || now == 0; ) { last = now; ticks(100); now = on(() -> spots.stream().filter(this::loaded).count()); }
                on(() -> spots.removeIf(spot -> !loaded(spot)));
                Files.write(list, spots.stream().map(BlockPos::toShortString).toList());
            }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        log(spots.size() + " cubes to mark");
        return spots;
    }

    private boolean loaded(BlockPos spot) { return cubes().cubeAtBlock(spot.getX(), spot.getY(), spot.getZ()) != null; }

    private void mark(List<BlockPos> spots, int shift, Block block) {
        on(() -> { for (BlockPos spot : spots) level().setBlock(spot.offset(shift, 0, 0), block.defaultBlockState(), 2); return null; });
    }

    private int count(List<BlockPos> spots, int shift, Block block) {
        return on(() -> (int) spots.stream().filter(spot -> level().getBlockState(spot.offset(shift, 0, 0)).is(block)).count());
    }

    /** Names the marks that are not there, and what stands in their place. */
    private void missing(String when, List<BlockPos> spots, int shift, Block block) {
        on(() -> {
            int shown = 0, all = 0;
            for (BlockPos spot : spots) {
                var at = spot.offset(shift, 0, 0);
                var state = level().getBlockState(at);
                if (state.is(block)) continue;
                all++;
                if (shown++ < 80) log("missing " + when + " " + (at.getX() >> 4) + " " + (at.getY() >> 4) + " " + (at.getZ() >> 4) + " " + state + " cube " + (cubes().cubeAtBlock(at.getX(), at.getY(), at.getZ()) != null));
            }
            log("missing " + when + ": " + all);
            return null;
        });
    }

    private Path cubeFiles() throws Exception {
        try (Stream<Path> all = Files.walk(server.getWorldPath(LevelResource.ROOT))) {
            return all.filter(file -> file.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.-?\\d+\\.nbt")).findFirst().orElseThrow().getParent();
        }
    }

    @Override void play() {
        try { killed(); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private void killed() throws Exception {
        List<BlockPos> spots = spots();
        mark(spots, 0, Blocks.GOLD_BLOCK);
        missing("gold at once", spots, 0, Blocks.GOLD_BLOCK);
        run("save-all flush");
        Path folder = cubeFiles();
        ticks(40);
        missing("gold after the save", spots, 0, Blocks.GOLD_BLOCK);
        mark(spots, 2, Blocks.DIAMOND_BLOCK);
        long before = System.currentTimeMillis();
        on(() -> { server.saveEverything(false, false, true); return null; });
        long took = System.currentTimeMillis() - before;
        for (long end = before + 20_000; System.currentTimeMillis() < end; ) {
            int written = 0, all = 0;
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.toList()) try { all++; if (Files.getLastModifiedTime(file).toMillis() > before) written++; } catch (java.nio.file.NoSuchFileException gone) { }
            }
            if (written >= Integer.getInteger("earthtest.killAfter", 8)) {
                log("save took the game " + took + " ms; killed after " + written + " of " + all + " files");
                System.out.flush();
                Runtime.getRuntime().halt(9);
            }
        }
        check("killed in the middle of a save", false, "nothing was written");
    }

    @Override void reload() {
        List<BlockPos> spots = spots();
        missing("gold in a later start", spots, 0, Blocks.GOLD_BLOCK);
        int gold = count(spots, 0, Blocks.GOLD_BLOCK), diamond = count(spots, 2, Blocks.DIAMOND_BLOCK), emerald = count(spots, 4, Blocks.EMERALD_BLOCK);
        check("what was saved before is all there", gold == spots.size(), gold + " of " + spots.size());
        log("of the save cut short: " + diamond + " of " + spots.size());
        if (System.getProperty("earthtest").equals("end")) {
            check("nothing is lost when the server stops during a save", emerald == spots.size(), emerald + " of " + spots.size());
            return;
        }
        mark(spots, 4, Blocks.EMERALD_BLOCK);
        on(() -> { server.saveEverything(false, false, true); return null; }); // and the script's end stops the server
    }
}
