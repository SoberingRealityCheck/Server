package dev.elysium.update;

import com.google.gson.Gson;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPInputStream;

/**
 * Finds out whether a newer pack is out, fetches what changed, and leaves the rest to {@link Swap}. Knows nothing of the game.
 *
 * Only files the pack itself brought are ever replaced or removed, and only those that differ between the two versions, so a
 * setting the player changed stays until the pack changes that same file; the player's copy is then kept in elysium-update/yours.
 */
final class Updater {
    static final String SETTINGS = "config/elysium-update/page.json";

    /** page: our download page. key: opens its /update addresses, and is in every friend's pack. */
    record Settings(String page, String key) {}
    private record Head(long serial, String version, String list, String signature) {}
    record Fetch(PackList.Entry file, List<long[]> ranges, long bytes) {}

    /** What one update takes. bytes: how much there is to download. */
    record Update(PackList to, byte[] list, List<Fetch> fetches, List<String> drops, long bytes) {
        /** Only a launcher can change the game's own version or Fabric's. */
        boolean needsLauncher(PackList from) { return !to.minecraft().equals(from.minecraft()) || !to.loader().equals(from.loader()); }
    }

    final Path game;
    final PackList installed;
    private final Settings settings;
    // Never follows a redirect, so nothing is ever fetched from anywhere else.
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();
    final AtomicLong got = new AtomicLong();
    volatile boolean stop;

    private Updater(Path game, PackList installed, Settings settings) { this.game = game; this.installed = installed; this.settings = settings; }

    /** Null in a copy of the pack that can't update itself. */
    static Updater open(Path game) {
        PackList installed = PackList.installed(game);
        if (installed == null) return null;
        try {
            Settings s = new Gson().fromJson(Files.readString(game.resolve(SETTINGS)), Settings.class);
            if (s == null || s.key == null || s.page == null || !s.page.matches("https://[a-z0-9.-]+|http://127\\.0\\.0\\.1:\\d+")) return null;
            return new Updater(game, installed, s);
        } catch (IOException | RuntimeException none) { return null; }
    }

    private HttpResponse<InputStream> ask(String address, String range) throws IOException {
        boolean ours = address.startsWith("/");
        var request = HttpRequest.newBuilder(URI.create(ours ? settings.page + address : address)).timeout(Duration.ofSeconds(60)).header("User-Agent", "elysium-update");
        if (ours) request.header("Authorization", "Bearer " + settings.key);
        if (range != null) request.header("Range", "bytes=" + range);
        try {
            for (int tries = 0; ; tries++) {
                HttpResponse<InputStream> answer;
                try { answer = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream()); }
                catch (IOException e) { throw new IOException((ours ? "The pack page" : "Modrinth") + " can't be reached. Check your connection.", e); }
                int code = answer.statusCode();
                if (code == (range == null ? 200 : 206)) return answer;
                answer.body().close();
                if (code == 429 && "60".equals(answer.headers().firstValue("retry-after").orElse("")) && tries < 5 && !stop) { Thread.sleep(20_000); continue; }
                throw new IOException(code == 429 ? "Today's download limit is reached. Try again tomorrow." : code == 403 ? "This pack may no longer update itself. Get the new one from the pack page." : "The download failed (" + code + ").");
            }
        } catch (InterruptedException e) { throw new IOException("Stopped."); }
    }

    private byte[] whole(String address, int most) throws IOException {
        try (InputStream in = ask(address, null).body()) {
            byte[] data = in.readNBytes(most + 1);
            if (data.length > most) throw new IOException("too long: " + address);
            return data;
        }
    }

    /** The newer version, or null if there is none. */
    Update check() throws IOException {
        Head head;
        try { head = new Gson().fromJson(new String(whole("/update/head", 10_000), java.nio.charset.StandardCharsets.UTF_8), Head.class); }
        catch (com.google.gson.JsonParseException wrong) { throw new IOException("The pack page gave a strange answer."); }
        if (head == null || head.serial <= installed.serial() || head.list == null || !head.list.matches("[0-9a-f]{64}") || head.signature == null) return null;
        byte[] list, signature;
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(whole("/update/file/" + head.list, 16 << 20)))) {
            list = in.readNBytes(64 << 20);
            signature = Base64.getDecoder().decode(head.signature);
        } catch (IllegalArgumentException wrong) { throw new IOException("The pack page gave a strange answer."); }
        PackList to = PackList.read(list, signature);
        // The signed number counts, so an old list can't be passed off as a new one.
        if (to.serial() <= installed.serial()) return null;
        // Numbers are the time of the release. One far ahead would keep every later release out.
        if (to.serial() > System.currentTimeMillis() / 1000 + 86_400) throw new IOException("The update is dated in the future. Check this computer's clock.");
        return compare(to, list);
    }

    Update compare(PackList to, byte[] list) throws IOException {
        Map<String, PackList.Entry> had = new LinkedHashMap<>();
        for (PackList.Entry e : installed.files()) had.put(e.path(), e);
        List<Fetch> fetches = new ArrayList<>();
        long bytes = 0;
        for (PackList.Entry e : to.files()) {
            PackList.Entry old = had.remove(e.path());
            if (old != null && old.sha256().equals(e.sha256())) continue;
            Path here = place(e.path());
            if (Files.isRegularFile(here) && Files.size(here) == e.size() && PackList.hash(here).equals(e.sha256())) continue;
            Fetch f = Files.isRegularFile(stored(e.sha256())) ? new Fetch(e, null, 0) : fetch(e, old, here);
            fetches.add(f);
            bytes += f.bytes;
        }
        List<String> drops = new ArrayList<>();
        for (String path : had.keySet()) if (Files.isRegularFile(place(path))) drops.add(path);
        return new Update(to, list, fetches, drops, bytes);
    }

    /** A mod the player turned off in their launcher stays off. */
    private Path place(String path) throws IOException {
        Path here = Swap.target(game, path), off = here.resolveSibling(here.getFileName() + ".disabled");
        return !Files.exists(here) && Files.isRegularFile(off) ? off : here;
    }

    private Path stored(String sha256) { return Swap.folder(game).resolve("staged").resolve(sha256); }

    /** For a jar that is here in its last version, only the pieces that version lacks. */
    private Fetch fetch(PackList.Entry e, PackList.Entry old, Path here) throws IOException {
        if (e.inline() != null) return new Fetch(e, null, 0);
        if (e.pieces() == null || old == null || old.pieces() == null || !Files.isRegularFile(here) || !PackList.hash(here).equals(old.sha256())) return new Fetch(e, null, e.size());
        List<long[]> ranges = new ArrayList<>(); // from, to in the new file; where it is in the old one, or -1
        Map<String, Long> have = new HashMap<>();
        long at = 0;
        for (PackList.Piece p : old.pieces()) { have.putIfAbsent(p.sha256() + p.size(), at); at += p.size(); }
        long bytes = at = 0;
        for (PackList.Piece p : e.pieces()) {
            long from = have.getOrDefault(p.sha256() + p.size(), -1L);
            long[] last = ranges.isEmpty() ? null : ranges.getLast();
            if (last != null && (from < 0 ? last[2] < 0 : last[2] >= 0 && last[2] + last[1] - last[0] == from)) last[1] += p.size();
            else ranges.add(new long[]{at, at + p.size(), from});
            if (from < 0) bytes += p.size();
            at += p.size();
        }
        return new Fetch(e, ranges, bytes);
    }

    /** Downloads everything into the staging folder and writes the plan. Files that are there already are kept, so it can resume. */
    void stage(Update u) throws IOException {
        got.set(0);
        Path folder = Swap.folder(game), staged = folder.resolve("staged");
        Files.createDirectories(staged);
        if (Files.getFileStore(folder).getUsableSpace() < 2 * u.fetches.stream().mapToLong(f -> f.file.size()).sum() + (64 << 20)) throw new IOException("There isn't enough free disk space.");
        Files.deleteIfExists(folder.resolve(Swap.STATE));
        StringBuilder plan = new StringBuilder(), last = new StringBuilder();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Fetch f : u.fetches) {
            Path file = stored(f.file.sha256());
            if (!Files.isRegularFile(file) || !PackList.hash(file).equals(f.file.sha256())) get(f, file);
            String path = game.relativize(place(f.file.path())).toString().replace(File.separatorChar, '/');
            // Each step moves its own staged file away, so two equal files need two.
            String name = f.file.sha256();
            for (int copy = 1; !used.add(name); copy++) name = f.file.sha256() + copy;
            if (!name.equals(f.file.sha256())) Files.copy(file, stored(name), StandardCopyOption.REPLACE_EXISTING);
            // This mod comes last: whatever happens before that, it is there to carry on.
            (path.startsWith("mods/elysium_update.jar") ? last : plan).append("put\t").append(path).append('\t').append(name).append('\n');
        }
        for (String path : u.drops) plan.append("drop\t").append(game.relativize(place(path)).toString().replace(File.separatorChar, '/')).append("\t\n");
        String list = PackList.hash(u.list);
        Files.write(stored(list), u.list);
        last.append("put\t").append(PackList.LIST).append('\t').append(list).append('\n');
        Files.writeString(folder.resolve(Swap.PLAN), plan.append(last));
        Files.writeString(folder.resolve("to"), Long.toString(u.to.serial()));
        Swap.state(game, Swap.READY);
    }

    private void get(Fetch f, Path file) throws IOException {
        PackList.Entry e = f.file;
        Path part = file.resolveSibling(file.getFileName() + ".part");
        long before = got.get();
        String address = e.url() != null ? e.url() : "/update/file/" + e.sha256();
        if (e.inline() != null) Files.write(part, Base64.getDecoder().decode(e.inline()));
        else if (f.ranges != null) {
            try (RandomAccessFile old = new RandomAccessFile(place(e.path()).toFile(), "r"); OutputStream out = Files.newOutputStream(part)) {
                byte[] buffer = new byte[1 << 16];
                for (long[] r : f.ranges) {
                    if (r[2] < 0) { try (InputStream in = ask(address, r[0] + "-" + (r[1] - 1)).body()) { pour(in, out, r[1] - r[0]); } continue; }
                    old.seek(r[2]);
                    for (long left = r[1] - r[0]; left > 0; ) {
                        int n = old.read(buffer, 0, (int) Math.min(left, buffer.length));
                        if (n < 0) throw new IOException("The installed " + e.path() + " is too short.");
                        out.write(buffer, 0, n);
                        left -= n;
                    }
                }
            }
        } else try (InputStream in = ask(address, null).body(); OutputStream out = Files.newOutputStream(part)) { pour(in, out, e.size()); }
        if (!PackList.hash(part).equals(e.sha256())) {
            Files.delete(part);
            if (f.ranges == null) throw new IOException(e.path() + " arrived damaged. Try again.");
            got.set(before);
            get(new Fetch(e, null, e.size()), file);
            return;
        }
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static int next(InputStream in, byte[] buffer) throws IOException {
        try { return in.read(buffer); } catch (IOException e) { throw new IOException("The download broke off. Try again.", e); }
    }

    private void pour(InputStream in, OutputStream out, long size) throws IOException {
        byte[] buffer = new byte[1 << 16];
        long left = size;
        for (int n; (n = next(in, buffer)) > 0; ) {
            if (stop) throw new IOException("Stopped.");
            if ((left -= n) < 0) throw new IOException("The download is longer than it should be.");
            out.write(buffer, 0, n);
            got.addAndGet(n);
        }
        if (left != 0) throw new IOException("The download broke off. Try again.");
    }

    /** Starts the program that puts a downloaded update in place as soon as this one has ended. */
    static void swapAfterExit(Path game) throws IOException {
        Path folder = Swap.folder(game), jar = folder.resolve("swap.jar"), tries = folder.resolve("tries");
        int before = Files.exists(tries) ? Integer.parseInt(Files.readString(tries).strip()) : 0;
        Files.writeString(tries, Integer.toString(before + 1));
        try (InputStream own = Updater.class.getResourceAsStream("Swap.class"); InputStream step = Updater.class.getResourceAsStream("Swap$Step.class"); InputStream hook = Updater.class.getResourceAsStream("Swap$Hook.class");
             var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(jar))) {
            for (var one : Map.of("dev/elysium/update/Swap.class", own, "dev/elysium/update/Swap$Step.class", step, "dev/elysium/update/Swap$Hook.class", hook).entrySet()) {
                out.putNextEntry(new java.util.zip.ZipEntry(one.getKey()));
                one.getValue().transferTo(out);
            }
        }
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path java = Files.exists(bin.resolve("javaw.exe")) ? bin.resolve("javaw.exe") : Files.exists(bin.resolve("java.exe")) ? bin.resolve("java.exe") : bin.resolve("java");
        new ProcessBuilder(java.toString(), "-Xmx64m", "-cp", jar.toString(), Swap.class.getName(), game.toString(), Long.toString(ProcessHandle.current().pid()))
                .directory(folder.toFile()).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(nothing(folder))).redirectOutput(folder.resolve("swap.log").toFile()).start();
    }

    private static File nothing(Path folder) throws IOException {
        Path empty = folder.resolve("empty");
        if (!Files.exists(empty)) Files.createFile(empty);
        return empty.toFile();
    }

    /** After an update has gone in: keeps settings files the player had changed, and drops the rest of the old version. */
    void tidy() throws IOException {
        Path folder = Swap.folder(game), before = folder.resolve("before"), yours = folder.resolve("yours");
        PackList last = PackList.installed(before);
        Map<String, String> shipped = new HashMap<>();
        if (last != null) for (PackList.Entry e : last.files()) shipped.put(e.path(), e.sha256());
        if (Files.isDirectory(before.resolve("config"))) {
            try (var all = Files.walk(before.resolve("config"))) {
                for (Path p : all.filter(Files::isRegularFile).toList()) {
                    if (p.startsWith(before.resolve("config/elysium-update"))) continue;
                    if (PackList.hash(p).equals(shipped.get(before.relativize(p).toString().replace(File.separatorChar, '/')))) continue;
                    Path keep = yours.resolve(before.relativize(p));
                    Files.createDirectories(keep.getParent());
                    Files.move(p, keep, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        Swap.clear(before);
        Swap.clear(folder.resolve("staged"));
        for (String gone : List.of(Swap.STATE, Swap.PLAN, "to", "tries", "swap.jar", "swap.log", "empty")) Files.deleteIfExists(folder.resolve(gone));
    }

    void forget() throws IOException {
        for (String gone : List.of(Swap.STATE, "to", "tries")) Files.deleteIfExists(Swap.folder(game).resolve(gone));
    }

    /** The number of a downloaded update that waits to go in, or 0. */
    static long waiting(Path game) {
        String state = Swap.state(game);
        if (!state.equals(Swap.READY) && !state.equals(Swap.SWAPPING)) return 0;
        try { return Long.parseLong(Files.readString(Swap.folder(game).resolve("to")).strip()); } catch (IOException | NumberFormatException none) { return 0; }
    }

    static int tries(Path game) {
        try { return Integer.parseInt(Files.readString(Swap.folder(game).resolve("tries")).strip()); } catch (IOException | NumberFormatException none) { return 0; }
    }
}
