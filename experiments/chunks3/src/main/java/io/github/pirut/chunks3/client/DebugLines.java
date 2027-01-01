package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.Timings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The engine's entries on the debug screen, each switched on or off in the game's own debug options (F3+F6).
 * Entries hand their lines to the game afresh each time it asks. Never add lines to the finished list instead: Sodium
 * Extra's steady debug screen draws one kept list for several frames, so lines added there pile up.
 */
public final class DebugLines {
    private DebugLines() {}

    /** One line on how much of the land has loaded; on by default. */
    public static final Identifier LAND = Identifier.fromNamespaceAndPath("chunks3", "land");
    /** Counts and timings for work on the engine; off by default. */
    public static final Identifier ENGINE = Identifier.fromNamespaceAndPath("chunks3", "engine");

    /** Shown wherever there are cubes, also when the server asks for less debug information: neither tells a position. */
    private interface Entry extends DebugScreenEntry {
        void lines(DebugScreenDisplayer to, ClientCubeWorld world);

        @Override
        default void display(DebugScreenDisplayer to, Level level, LevelChunk client, LevelChunk server) {
            ClientCubeWorld world = ClientCubeWorld.current();
            if (world != null) lines(to, world);
        }

        @Override
        default boolean isAllowed(boolean reducedInfo) { return true; }
    }

    public static DebugScreenEntry land() {
        return (Entry) (to, world) -> to.addLine("Land: " + world.renderer().pendingCount() + " to draw, far view "
                + world.far().settledPercent() + "%");
    }

    private static long timingsAt;
    private static String[] timings = new String[0];

    public static DebugScreenEntry engine() {
        return (Entry) (to, world) -> {
            List<String> lines = new ArrayList<>();
            lines.add("Cubes: " + world.loadedCubes() + ", " + world.renderer().meshCount() + " meshes, " + world.renderer().sightInfo());
            lines.add("Far: " + world.far().drawnCount() + "/" + world.far().columnCount() + " columns, " + world.far().settledInViewPercent()
                    + "% in view, " + world.far().vertexBytes() / (1 << 20) + " MB, " + world.far().drawnRanges() + " draws");
            String zoom = world.far().zoomInfo();
            if (!zoom.isEmpty()) lines.add(zoom);
            // Read about twice a second, so they can be read.
            long now = System.nanoTime();
            if (now - timingsAt > 500_000_000L) { timingsAt = now; timings = CubicClient.timings(Timings.SCREEN).split(", "); }
            lines.addAll(List.of(timings));
            to.addToGroup(ENGINE, lines);
        };
    }
}
