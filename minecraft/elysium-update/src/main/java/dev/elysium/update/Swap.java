package dev.elysium.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Puts a downloaded update in place once the game has closed: Windows locks the jars of a running game. Runs as its own
 * small program from a copy of this mod's jar, so it uses nothing but Java itself.
 *
 * The update folder holds "plan" (one step a line: put or drop, tab, path in the instance, tab, staged file) and "staged/".
 * Whatever a step replaces moves to "before/" first. If a step fails, everything moves back. If the computer stops halfway,
 * running this again carries on: a step that is done has no staged file, or nothing left to drop.
 */
public final class Swap {
    static final String PLAN = "plan", STATE = "state", READY = "ready", SWAPPING = "swapping", DONE = "done", FAILED = "failed";

    private Swap() {}

    /** For the test, which breaks a swap here. */
    interface Hook { void step(String what) throws IOException; }
    static Hook hook = what -> {};

    record Step(boolean put, String path, String staged) {}

    public static void main(String[] args) throws Exception {
        Path game = Path.of(args[0]).toRealPath();
        if (args.length > 1) {
            var running = ProcessHandle.of(Long.parseLong(args[1]));
            if (running.isPresent()) running.get().onExit().get(30, TimeUnit.MINUTES);
        }
        System.out.println(run(game, 20_000));
    }

    static Path folder(Path game) { return game.resolve("elysium-update"); }

    static String state(Path game) {
        try { return Files.readString(folder(game).resolve(STATE)).strip(); } catch (IOException none) { return ""; }
    }

    static void state(Path game, String state) throws IOException {
        Path file = folder(game).resolve(STATE), next = folder(game).resolve(STATE + ".new");
        Files.writeString(next, state);
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
    }

    static List<Step> plan(Path game) throws IOException {
        List<Step> steps = new ArrayList<>();
        for (String line : Files.readAllLines(folder(game).resolve(PLAN))) {
            String[] part = line.split("\t", -1);
            if (part.length != 3 || !(part[0].equals("put") || part[0].equals("drop")) || !inside(part[1]) || !part[2].matches("[0-9a-f]*")) throw new IOException("bad step: " + line);
            steps.add(new Step(part[0].equals("put"), part[1], part[2]));
        }
        return steps;
    }

    /** Places in the instance an update may touch. Everything of the player's own (saves, options, maps, screenshots) is outside. */
    static boolean inside(String path) {
        if (!path.matches("(mods|config|resourcepacks|shaderpacks|global_packs|aeronautics-assets)/[^\\\\:\\p{Cntrl}]+")) return false;
        for (String part : path.split("/", -1)) if (part.isEmpty() || part.equals(".") || part.equals("..") || part.endsWith(".") || part.endsWith(" ")) return false;
        return true;
    }

    /** A folder on the way that is a link would lead out of the instance. */
    static Path target(Path game, String path) throws IOException {
        if (!inside(path)) throw new IOException("not a pack file: " + path);
        Path at = game;
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            at = at.resolve(parts[i]);
            if (Files.isSymbolicLink(at)) throw new IOException(at + " is a link");
        }
        return at.resolve(parts[parts.length - 1]);
    }

    /** Returns the new state: "done", or "failed" and why. */
    static String run(Path game, long patience) throws IOException {
        String now = state(game);
        if (!now.equals(READY) && !now.equals(SWAPPING)) return now;
        Path staged = folder(game).resolve("staged"), before = folder(game).resolve("before");
        List<Step> steps = plan(game);
        if (now.equals(READY)) {
            for (Step s : steps) if (s.put && !Files.isRegularFile(staged.resolve(s.staged))) return end(game, FAILED + " a downloaded file is missing");
            clear(before);
        }
        state(game, SWAPPING);
        try {
            for (Step s : steps) {
                Path target = target(game, s.path), old = before.resolve(s.path), fresh = staged.resolve(s.staged);
                if (s.put && !Files.exists(fresh)) continue; // done before an interruption
                hook.step("before " + s.path);
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !Files.exists(old, LinkOption.NOFOLLOW_LINKS)) move(target, old, patience);
                hook.step("after " + s.path);
                if (s.put) move(fresh, target, patience);
            }
            return end(game, DONE);
        } catch (IOException problem) {
            for (int i = steps.size() - 1; i >= 0; i--) {
                Step s = steps.get(i);
                Path target = target(game, s.path), old = before.resolve(s.path), fresh = staged.resolve(s.staged);
                if (s.put && !Files.exists(fresh) && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) move(target, fresh, patience);
                if (Files.exists(old, LinkOption.NOFOLLOW_LINKS)) move(old, target, patience);
            }
            return end(game, FAILED + " " + problem);
        }
    }

    private static String end(Path game, String state) throws IOException { state(game, state); return state; }

    /** Moves by renaming, never by writing into a file: launchers share one copy of a jar between instances through hard links. */
    private static void move(Path from, Path to, long patience) throws IOException {
        Files.createDirectories(to.getParent());
        for (long end = System.currentTimeMillis() + patience; ; ) {
            try { Files.move(from, to, StandardCopyOption.ATOMIC_MOVE); return; }
            catch (IOException busy) {
                // A virus scanner or a slow exit can hold a file for a moment.
                if (System.currentTimeMillis() > end) throw busy;
                try { Thread.sleep(250); } catch (InterruptedException stop) { throw new IOException(stop); }
            }
        }
    }

    static void clear(Path folder) throws IOException {
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) return;
        try (var all = Files.walk(folder)) {
            for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
