package elysium.seasonalspawns;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Reads values out of a .properties file and collects every mistake, so they can all be reported at once. */
final class Settings {
    private final Properties file;
    private final Set<String> read = new HashSet<>();
    private final List<String> errors = new ArrayList<>();

    Settings(Properties file) {
        this.file = file;
    }

    List<String> errors() {
        return errors;
    }

    void wrong(String message) {
        errors.add(message);
    }

    /** Reports every setting that nothing asked for: most likely a typing mistake. */
    void unused() {
        for (String key : file.stringPropertyNames()) {
            if (!read.contains(key)) {
                wrong("unknown setting " + key);
            }
        }
    }

    boolean hasAny(String start) {
        return file.stringPropertyNames().stream().anyMatch(key -> key.startsWith(start));
    }

    List<String> namesEnding(String end) {
        return file.stringPropertyNames().stream().filter(key -> key.endsWith(end))
                .map(key -> key.substring(0, key.length() - end.length())).toList();
    }

    String text(String key) {
        read.add(key);
        return file.getProperty(key, "").strip();
    }

    int whole(String key) {
        try {
            int value = Integer.parseInt(text(key));
            if (value >= 1) {
                return value;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        wrong(key + " must be a whole number, 1 or more");
        return 1;
    }

    /** Whole numbers: 3-6, or one number for both ends. */
    Density.Range range(String key) {
        double[] ends = span(key, Integer.MAX_VALUE);
        if (ends[0] < 1 || ends[0] != Math.rint(ends[0]) || ends[1] != Math.rint(ends[1])) {
            wrong(key + " must be a range of whole numbers like 2-4");
            return new Density.Range(1, 1);
        }
        return new Density.Range((int) ends[0], (int) ends[1]);
    }

    /** Two numbers from 0 to most, such as 0.2-0.7, or one for both ends. */
    double[] span(String key, double most) {
        String[] parts = text(key).split("-");
        try {
            double min = Double.parseDouble(parts[0].strip());
            double max = Double.parseDouble(parts[parts.length - 1].strip());
            if (parts.length <= 2 && min >= 0 && max >= min && max <= most) {
                return new double[] {min, max};
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        wrong(key + " must be a range like 2-4");
        return new double[] {1, 1};
    }

    double share(String key) {
        double[] value = span(key, 1);
        if (value[0] != value[1]) {
            wrong(key + " must be one number from 0 to 1");
        }
        return value[0];
    }

    /** A list like "naturalist:deer 0.6, minecraft:fox 0.8". May be left out. */
    Map<String, Double> shares(String key) {
        Map<String, Double> found = new HashMap<>();
        for (String entry : text(key).split(",")) {
            if (entry.isBlank()) {
                continue;
            }
            String[] parts = entry.strip().split("\\s+");
            try {
                double share = Double.parseDouble(parts[parts.length - 1]);
                if (parts.length == 2 && parts[0].contains(":") && share >= 0 && share <= 1) {
                    found.put(parts[0], share);
                    continue;
                }
            } catch (NumberFormatException e) {
                // reported below
            }
            wrong(key + ": '" + entry.strip() + "' must be an animal and a number from 0 to 1");
        }
        return found;
    }
}
