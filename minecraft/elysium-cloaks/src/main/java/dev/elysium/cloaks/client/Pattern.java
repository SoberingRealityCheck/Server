package dev.elysium.cloaks.client;

import net.minecraft.world.item.DyeColor;

/**
 * What is woven into the cloth: one pattern for each of the game's sixteen dyes and one for undyed wool. A mixed colour has the
 * pattern of the dye it is nearest to. They are plants,
 * weather and everyday things, from Japanese work cloth and the look of New Mexico. Leave out what is sacred to the Pueblos,
 * the Navajo and other nations, such as thunderbirds, cloud terraces, hourglasses and crosses.
 */
enum Pattern {
    /** Snow. */
    WHITE(Old.INDIGO, Old.MADDER, "..b..M..b.b", "a.a.a.", ".aaa..", "aabaa.", ".aaa..", "a.a.a."),
    /** Chillies hung up to dry. */
    ORANGE(Old.CHARCOAL, Old.MOSS, "..b...M...b.a", ".bb.", "..a.", ".aa.", ".a..", "a..."),
    /** Blossom. */
    MAGENTA(Old.CREAM, Old.WELD, "...M.....M", ".a.a..", "aabaa.", ".a.a.."),
    /** Waves. */
    LIGHT_BLUE(Old.CREAM, Old.INDIGO, "..M..M..M", "..aa..", ".abba.", "ab..ba"),
    /** Rows of chevrons. */
    YELLOW(Old.CHARCOAL, Old.MADDER, "...M..b..M", "a...", "ba.a", ".bab", "..b."),
    /** Leaves on a slant. */
    LIME(Old.MOSS, Old.CREAM, "..M..b..M..b", "aa....", "aab...", ".baa..", "..aa.."),
    /** Paving. */
    PINK(Old.CREAM, Old.MADDER, "...M...a..M", "aa..", "aa..", "..bb", "..bb"),
    /** Rain. */
    GRAY(Old.CREAM, Old.INDIGO, ".M..M..M", "a...", "a.b.", "a.b.", "..b."),
    /** Ticking. */
    LIGHT_GRAY(Old.CHARCOAL, Old.INDIGO, "..M..b..M..b..M", "a.a.", ".a.a"),
    /** The squared scroll of a noodle bowl. */
    CYAN(Old.CREAM, Old.WELD, "..b..M..b..a", "aaaaa.", "a...a.", "a.a.a.", "a.aaa.", "a....."),
    /** Diamonds. */
    PURPLE(Old.WELD, Old.CREAM, "..a..M..a.a", "...a....", "..aba...", ".ab.ba..", "..aba...", "...a...."),
    /** Rice measures, seen from above. */
    BLUE(Old.CREAM, Old.TURQUOISE, "..b..M...b.b", "aaaaa...", "a...a...", "a.b.a...", "a...a...", "aaaaa..."),
    /** Quail tracks. */
    BROWN(Old.WELD, Old.CREAM, "..b..M..M..b", "a.a.a...", ".aaa....", "..a.....", "..a....."),
    /** Pines. */
    GREEN(Old.CREAM, Old.WALNUT, "..b.M...b", "..a...", ".aaa..", "..a...", ".aaa..", "aaaaa.", "..b..."),
    /** Fish scales. */
    RED(Old.CREAM, Old.CHARCOAL, "..b.a.M.a.b", "..a...", ".aaa..", "aaaaa.", "bbbbbb"),
    /** A few stars. */
    BLACK(Old.CREAM, Old.TURQUOISE, "..M...M", "..a.....", ".aba....", "..a...a.", "........", "....b..."),
    /** Plain stripes. */
    UNDYED(Old.WALNUT, Old.INDIGO, "..M...M...M", "a", ".", "b", "b", ".", "a");

    /** Colours of old wool, all long in the sun. */
    static final class Old {
        static final int CREAM = 0xCFC4AB, CHARCOAL = 0x453C38, MADDER = 0x8A5444, INDIGO = 0x4C5C6C, WELD = 0xAE8F55, WALNUT = 0x67503F,
                MOSS = 0x6A7059, TURQUOISE = 0x64877F;
    }

    /** The two threads beside the dyed one. */
    final int a, b;
    private final String rows;
    private final String[] figure;

    Pattern(int a, int b, String rows, String... figure) {
        this.a = a;
        this.b = b;
        this.rows = rows;
        this.figure = figure;
    }

    static Pattern of(int color, int undyed) {
        if (color == undyed) return UNDYED;
        Pattern best = UNDYED;
        int least = Integer.MAX_VALUE;
        for (DyeColor dye : DyeColor.values()) {
            int c = dye.getTextureDiffuseColor(), r = (c >> 16 & 255) - (color >> 16 & 255), g = (c >> 8 & 255) - (color >> 8 & 255), b = (c & 255) - (color & 255);
            int far = r * r + g * g + b * b;
            if (far < least) {
                least = far;
                best = values()[dye.ordinal()];
            }
        }
        return best;
    }

    int tall() { return figure.length; }

    int wide() { return figure[0].length(); }

    /** The thread at a place in the figure, which repeats sideways: 'a', 'b' or '.' for the dye. */
    char figure(int x, int y) { return y < 0 || y >= figure.length ? '.' : figure[y].charAt(Math.floorMod(x, wide())); }

    /** The same for a whole blanket, by rows from the shoulder: stripes, and M for a row of figures. */
    char blanket(int x, int y) {
        for (int i = 0; i < rows.length() && y >= 0; i++) {
            char c = rows.charAt(i);
            if (c == 'M') {
                if (y < tall()) return figure(x, y);
                y -= tall();
            } else if (y-- == 0) return c;
        }
        return '.';
    }
}
