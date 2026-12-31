package dev.elysium.timber;

import java.util.ArrayList;
import java.util.List;

/** Reads bare_trees.txt: one dead tree model a line, its name and then x,y,z of each log (tools/models.py writes it). */
final class BareTrees {
    private BareTrees() {}

    static List<TreeShape.Bare> read(List<String> lines) {
        List<TreeShape.Bare> out = new ArrayList<>();
        for (String line : lines) {
            String[] words = line.trim().split("[ ,]");
            if (words.length < 4) continue;
            int[] logs = new int[words.length - 1];
            for (int i = 0; i < logs.length; i++) logs[i] = Integer.parseInt(words[i + 1]);
            out.add(new TreeShape.Bare(words[0], logs));
        }
        return out;
    }
}
