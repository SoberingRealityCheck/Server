package dev.elysium.earth.gen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How many whole metres the sea stands above today's. The number belongs to a world: it is written beside the world's cubes
 * when the world is made, so changing {@link #NEW_WORLDS} never moves the shore of a world that has been played in.
 */
final class SeaLevel {
    /** The one number to change. The map tiles know the reach of any sea from 0 to {@link #HIGHEST}. */
    // 12 is the plan. It waits for map tiles that know which land floods: with older ones a raised sea stands as a wall at the shore.
    static final int NEW_WORLDS = 0;
    static final int HIGHEST = 70;

    private SeaLevel() {}

    /** The sea of the world whose dimension lies in {@code folder}. -Delysium.earth.sea=N sets it for new worlds in tests. */
    static int of(Path folder) {
        Path file = folder.resolve("sea_level.txt");
        try {
            if (Files.exists(file)) return checked(Integer.parseInt(Files.readString(file).trim()));
            // Worlds from before the sea could rise have cubes but no number.
            int sea = Files.exists(folder.resolve("cubes")) ? 0 : checked(Integer.getInteger("elysium.earth.sea", NEW_WORLDS));
            Files.createDirectories(folder);
            Files.writeString(file, sea + "\n");
            return sea;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read or write " + file, e);
        }
    }

    private static int checked(int sea) {
        if (sea < 0 || sea > HIGHEST) throw new IllegalArgumentException("Sea level must be 0 to " + HIGHEST + ", not " + sea);
        return sea;
    }
}
