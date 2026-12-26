package io.github.pirut.chunks3test;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.MixinEnvironment;

/**
 * Registers one cubic dimension on the engine's HighlandsGenerator. With
 * -Dchunks3test.check=write|verify on a dedicated server it checks that cubes generate, take edits
 * and come back after a restart, prints [c3test] lines ending in RESULT PASS or FAIL, and stops.
 */
public final class TestMod implements ModInitializer {
    public static final ResourceKey<Level> DIMENSION =
            ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("chunks3test", "highlands"));
    /** Columns checked: near the origin, far off, and negative. */
    /** Columns checked: -Dchunks3test.columns=x,z;x,z for terrain that is only there in places. */
    private static final int[][] COLUMNS = System.getProperty("chunks3test.columns") == null ? new int[][]{{8, 8}, {1000, -700}, {-4096, 4096}}
            : java.util.Arrays.stream(System.getProperty("chunks3test.columns").split(";"))
                    .map(c -> java.util.Arrays.stream(c.split(",")).mapToInt(Integer::parseInt).toArray()).toArray(int[][]::new);

    public static final Engine ENGINE = engine();

    private static Engine engine() {
        try {
            return (Engine) Class.forName("io.github.pirut.chunks3test.cubic.CubicEngine").getConstructor().newInstance();
        } catch (ClassNotFoundException stubBuild) {
            return new Engine() {};
        } catch (ReflectiveOperationException broken) {
            throw new IllegalStateException(broken);
        }
    }

    private int ticks;

    public static void log(String line) { System.out.println("[c3test] " + line); }

    /** Forces every mixin's target class to load, so a mixin that cannot apply fails now, not mid-game. */
    public static void auditMixins() {
        MixinEnvironment.getCurrentEnvironment().audit();
        log("ok mixin audit");
    }

    @Override
    public void onInitialize() {
        ENGINE.register();
        log(ENGINE.active() ? "registered cubic dimension " + DIMENSION.identifier() : "STUB build: no cubic engine");
        ServerTickEvents.END_SERVER_TICK.register(TestMod::timeCarriers);
        String check = System.getProperty("chunks3test.check");
        if (check == null) return;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks != 20) return;
            boolean passed = false;
            try {
                check(server, check.equals("write"));
                passed = true;
            } catch (Throwable failure) {
                log("FAIL " + failure);
                failure.printStackTrace();
            }
            log("RESULT " + (passed ? "PASS" : "FAIL"));
            server.halt(false);
        });
    }

    private static BlockPos wasAt;
    private static long movedAt;

    /** Logs how long after a teleport the vanilla chunk under the player starts to tick. */
    private static void timeCarriers(MinecraftServer server) {
        ServerLevel level = server.getLevel(DIMENSION);
        if (level == null || level.players().isEmpty()) return;
        BlockPos at = level.players().getFirst().blockPosition();
        if (wasAt == null || at.distSqr(wasAt) > 1_000_000) movedAt = System.nanoTime();
        wasAt = at;
        if (movedAt == 0 || !level.isPositionEntityTicking(at)) return;
        log("carrier ticks " + (System.nanoTime() - movedAt) / 1_000_000 + " ms after arriving at " + at.toShortString());
        movedAt = 0;
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        log("ok " + what);
    }

    private static void check(MinecraftServer server, boolean write) {
        auditMixins();
        ServerLevel level = server.getLevel(DIMENSION);
        require(level != null, "dimension " + DIMENSION.identifier() + " is loaded");
        if (!ENGINE.active()) return;
        for (int[] column : COLUMNS) {
            int x = column[0], z = column[1];
            int y = ENGINE.surfaceY(level, x, z);
            BlockPos ground = new BlockPos(x, y, z), marker = new BlockPos(x, y + 40, z);
            long start = System.nanoTime();
            ENGINE.loadAround(level, ground);
            ENGINE.loadAround(level, marker);
            log("generated about " + ground.toShortString() + " in " + (System.nanoTime() - start) / 1_000_000 + " ms");
            require(y > 1000, "ground at " + x + "," + z + " is far above the carrier (Y " + y + ")");
            require(!level.getBlockState(ground).isAir(), "block at ground " + ground.toShortString() + " is " + level.getBlockState(ground));
            if (write) {
                require(level.getBlockState(marker).isAir(), "marker spot is air before the edit");
                level.setBlockAndUpdate(marker, Blocks.DIAMOND_BLOCK.defaultBlockState());
            }
            require(level.getBlockState(marker).is(Blocks.DIAMOND_BLOCK), (write ? "edit reads back at " : "edit survived restart at ") + marker.toShortString());
        }
        require(ENGINE.loadedCubes(level) > 0, "cubes loaded: " + ENGINE.describe(level));
        require(!ENGINE.describe(level).contains("generation failures"), "no generation failures");
        if (write) require(server.saveEverything(false, true, true), "save-all");
    }
}
