package dev.elysium.earth.gen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Where elevation tiles come from (minecraft/elysium-tiles/FORMAT.md). Called from many threads; may block. */
public interface TileSource {
    /** The tile's file, or null where there is none. Throws {@link Missing} when it exists but cannot be had right now. */
    byte[] read(int level, int tx, int tz) throws IOException;

    /** The land cover tile (.elc, bake/cut_cover.py) of the same grid, or null where there is none. */
    default byte[] cover(int level, int tx, int tz) throws IOException { return null; }

    /** A piece of a town file (minecraft/elysium-towns/FORMAT.md), or null where the cell has none. */
    default byte[] town(int cx, int cz, int from, int length) throws IOException { return null; }

    /** A name for the version of the map, or empty where there is only the one. */
    default String edition() { return ""; }

    /** The folder town files are kept in, by the version of their data. */
    String TOWNS = "towns/v1";

    /** A tile that could not be fetched yet: the engine asks for the cube again later. */
    final class Missing extends RuntimeException {
        public Missing(String message, Throwable cause) { super(message, cause); }
    }

    /** Tiles in a folder, as {level}/{tx}_{tz}.elt. */
    record Folder(Path root) implements TileSource {
        @Override public byte[] read(int level, int tx, int tz) throws IOException {
            return file(level, tx, tz, ".elt");
        }
        @Override public byte[] cover(int level, int tx, int tz) throws IOException { return file(level, tx, tz, ".elc"); }
        @Override public byte[] town(int cx, int cz, int from, int length) throws IOException {
            Path file = root.resolve(TOWNS + "/" + cx + "_" + cz + ".etn");
            if (!Files.exists(file)) return null;
            try (var in = new java.io.RandomAccessFile(file.toFile(), "r")) {
                byte[] part = new byte[length];
                in.seek(from);
                in.readFully(part);
                return part;
            }
        }
        byte[] file(int level, int tx, int tz, String type) throws IOException {
            Path file = root.resolve(level + "/" + tx + "_" + tz + type);
            return Files.exists(file) ? Files.readAllBytes(file) : null;
        }
    }
}
