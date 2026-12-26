package dev.elysium.earth.gen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Where elevation tiles come from (minecraft/elysium-tiles/FORMAT.md). Called from many threads; may block. */
public interface TileSource {
    /** The tile's file, or null where there is none. Throws {@link Missing} when it exists but cannot be had right now. */
    byte[] read(int level, int tx, int tz) throws IOException;

    /** A tile that could not be fetched yet: the engine asks for the cube again later. */
    final class Missing extends RuntimeException {
        public Missing(String message, Throwable cause) { super(message, cause); }
    }

    /** Tiles in a folder, as {level}/{tx}_{tz}.elt. */
    record Folder(Path root) implements TileSource {
        @Override public byte[] read(int level, int tx, int tz) throws IOException {
            Path file = root.resolve(level + "/" + tx + "_" + tz + ".elt");
            return Files.exists(file) ? Files.readAllBytes(file) : null;
        }
    }
}
