package io.github.pirut.chunks3.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/** Checksums of files, to tell whether they are the same as before. */
public final class Sums {
    private Sums() {}

    /** A checksum of a file, or of all files under a folder with their names; "?" for one that can't be read. */
    public static String of(Path path) {
        CRC32 sum = new CRC32();
        byte[] buffer = new byte[1 << 16];
        try (Stream<Path> walk = Files.walk(path)) {
            List<Path> files = walk.filter(Files::isRegularFile).sorted().toList();
            for (Path file : files) {
                if (files.size() > 1) sum.update(path.relativize(file).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                try (InputStream in = Files.newInputStream(file)) { for (int n; (n = in.read(buffer)) > 0; ) sum.update(buffer, 0, n); }
            }
        } catch (IOException | java.io.UncheckedIOException failure) { return "?"; }
        return Long.toHexString(sum.getValue());
    }
}
