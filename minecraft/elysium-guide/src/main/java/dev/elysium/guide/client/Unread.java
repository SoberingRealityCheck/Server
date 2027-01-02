package dev.elysium.guide.client;

import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Progress;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Which recorded species the player has not looked up yet. The ones they have are listed beside their photographs, in
 * read.txt; without that file, on a first opening or another computer, everything so far counts as read.
 */
final class Unread {
    private static String book;
    private static final Set<String> READ = new HashSet<>();

    private static Path file() { return Photos.file(book, "read").resolveSibling("read.txt"); }

    static void open(Progress p) {
        if (p.id().equals(book)) return;
        book = p.id();
        READ.clear();
        try {
            if (Files.exists(file())) READ.addAll(Files.readAllLines(file()));
            else { READ.addAll(p.species().keySet()); save(); }
        } catch (IOException e) {
            READ.addAll(p.species().keySet());
            ElysiumGuide.LOG.warn("could not read {}", file(), e);
        }
    }

    static boolean has(String species) {
        if (READ.contains(species)) return false;
        Progress p = ElysiumGuideClient.progress();                     // read under the name it had before
        return p == null || p.carried().entrySet().stream().noneMatch(e -> e.getValue().equals(species) && READ.contains(e.getKey()));
    }

    static void read(String species) {
        if (READ.add(species)) save();
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), READ.stream().sorted().toList());
        } catch (IOException e) {
            ElysiumGuide.LOG.warn("could not write {}", file(), e);
        }
    }

    private Unread() {}
}
