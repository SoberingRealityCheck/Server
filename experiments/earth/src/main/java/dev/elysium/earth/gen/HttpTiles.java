package dev.elysium.earth.gen;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tiles from a web service, kept in a folder: GET {base}/v1/{level}/{tx}_{tz}.elt and .elc with a bearer token. A tile that
 * is not here within a moment counts as {@link TileSource.Missing}, and the engine asks again while the download goes on, so
 * nobody waits long and unmade land is never mistaken for empty land.
 */
final class HttpTiles implements TileSource {
    private static final int AT_ONCE = 16, TRIES = 8;
    /** How long a generating thread waits for a download before it turns to other work. */
    private static final long PATIENCE_MS = 1500;

    private final Folder folder;
    private final String base, token;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private final AtomicLong order = new AtomicLong();
    private final ExecutorService workers = new ThreadPoolExecutor(AT_ONCE, AT_ONCE, 1, TimeUnit.MINUTES, new PriorityBlockingQueue<>(),
            Thread.ofPlatform().daemon().name("earth-tiles-", 0).factory());
    /** Downloads under way; a finished one holds true, or false where the service has no such tile. */
    private final ConcurrentHashMap<String, CompletableFuture<Boolean>> wanted = new ConcurrentHashMap<>();
    private volatile long notBefore, complained;

    /** Coarse tiles first, as each covers the most ground, then in the order they were asked for. */
    private record Job(int rank, long number, Runnable work) implements Runnable, Comparable<Job> {
        @Override public void run() { work.run(); }
        @Override public int compareTo(Job other) { return rank != other.rank ? Integer.compare(rank, other.rank) : Long.compare(number, other.number); }
    }

    /** @param own whether the folder is only this class's cache, which it may clear */
    HttpTiles(Path root, String base, String token, boolean own) {
        folder = new Folder(root);
        this.base = base.replaceAll("/+$", "");
        this.token = token;
        ((ThreadPoolExecutor) workers).allowCoreThreadTimeOut(true);
        if (own) dropOutdated(root);
    }

    /** The service numbers its map and counts up when all tiles are remade; tiles kept from another number are deleted. */
    private void dropOutdated(Path root) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/v1/version")).timeout(Duration.ofSeconds(8))
                .header("Authorization", "Bearer " + token).header("User-Agent", "elysium-earth").build();
        try {
            HttpResponse<String> answer = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() != 200) return;
            String now = JsonParser.parseString(answer.body()).getAsJsonObject().get("version").getAsString();
            Path note = root.resolve("version");
            if (Files.exists(note) && Files.readString(note).strip().equals(now)) return;
            int dropped = 0;
            for (int level = 0; level < 5; level++) {
                Path folder = root.resolve(String.valueOf(level));
                if (!Files.isDirectory(folder)) continue;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.{elt,elc}")) {
                    for (Path file : files) { Files.delete(file); dropped++; }
                }
            }
            Files.createDirectories(root);
            Files.writeString(note, now);
            if (dropped > 0) Regions.LOGGER.info("Earth: the map has changed to version {}; dropped {} kept tiles", now, dropped);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            Regions.LOGGER.warn("Earth: could not ask for the map's version ({}). Keeping the tiles that are here.", failure.toString());
        }
    }

    @Override public byte[] read(int level, int tx, int tz) throws IOException {
        byte[] file = get(level, tx, tz, ".elt");
        // Whoever walks here needs what lies around it next.
        if (level < 2 && file != null) for (int n = 0; n < 9; n++) if (n != 4) want(level, tx + n % 3 - 1, tz + n / 3 - 1, ".elt", 1);
        return file;
    }

    @Override public byte[] cover(int level, int tx, int tz) throws IOException { return get(level, tx, tz, ".elc"); }

    private byte[] get(int level, int tx, int tz, String type) throws IOException {
        byte[] file = folder.file(level, tx, tz, type);
        if (file != null) return file;
        try {
            return want(level, tx, tz, type, 0).get(PATIENCE_MS, TimeUnit.MILLISECONDS) ? folder.file(level, tx, tz, type) : null;
        } catch (TimeoutException | ExecutionException late) {
            throw new Missing("tile " + name(level, tx, tz, type) + " is still on its way", late);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new Missing("stopped", stopped);
        }
    }

    private static String name(int level, int tx, int tz, String type) { return level + "/" + tx + "_" + tz + type; }

    private CompletableFuture<Boolean> want(int level, int tx, int tz, String type, int later) {
        String name = name(level, tx, tz, type);
        CompletableFuture<Boolean> known = wanted.get(name);
        if (known != null) return known;
        if (later > 0 && Files.exists(folder.root().resolve(name))) return CompletableFuture.completedFuture(true);
        CompletableFuture<Boolean> mine = new CompletableFuture<>();
        known = wanted.putIfAbsent(name, mine);
        if (known != null) return known;
        workers.execute(new Job(later * 10 + 4 - level, order.getAndIncrement(), () -> {
            try {
                boolean there = fetch(name, type);
                // The file answers from now on; "no such tile" is remembered for this session.
                if (there) wanted.remove(name, mine);
                mine.complete(there);
            } catch (Throwable failure) {
                wanted.remove(name, mine);
                mine.completeExceptionally(failure);
                complain(name, failure);
            }
        }));
        return mine;
    }

    private boolean fetch(String name, String type) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/v1/" + name)).timeout(Duration.ofSeconds(100))
                .header("Authorization", "Bearer " + token).header("User-Agent", "elysium-earth").build();
        for (int attempt = 0; ; attempt++) {
            long wait = notBefore - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            String trouble;
            try {
                HttpResponse<byte[]> answer = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                int status = answer.statusCode();
                if (status == 200) {
                    byte[] file = answer.body();
                    if (file.length < 16 || file[0] != 'E' || file[1] != 'L' || file[2] != (type.equals(".elt") ? 'T' : 'C')) throw new IOException("not a tile");
                    keep(folder.root().resolve(name), file);
                    return true;
                }
                if (status == 404) return false;
                if (status == 401 || status == 403) throw new IllegalStateException("the tile service refused the token (" + status + ")");
                trouble = "status " + status;
                if (status == 429) notBefore = System.currentTimeMillis() + 1000 * Math.clamp(answer.headers().firstValueAsLong("Retry-After").orElse(5), 1, 60);
            } catch (IOException broken) {
                trouble = broken.toString();
            }
            if (attempt + 1 >= TRIES) throw new IOException(trouble);
            Thread.sleep(Math.min(30_000, 500L << attempt));
        }
    }

    /** Written beside its place and moved there, so that a tile is whole or absent. */
    private static void keep(Path to, byte[] file) throws IOException {
        Files.createDirectories(to.getParent());
        Path part = Files.createTempFile(to.getParent(), "tile", ".part");
        try {
            Files.write(part, file);
            Files.move(part, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private void complain(String name, Throwable failure) {
        long now = System.currentTimeMillis();
        if (now - complained < 30_000) return;
        complained = now;
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        Regions.LOGGER.warn("Earth: could not get tile {}: {}. Land there waits until it can be had.", name, cause.toString());
    }
}
