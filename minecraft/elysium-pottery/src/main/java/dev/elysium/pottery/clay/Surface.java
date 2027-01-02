package dev.elysium.pottery.clay;

import dev.elysium.pottery.clay.Shape.Part;

/** What one texel of a pot looks like: clay, paint, glaze, and what the fire made of them. */
final class Surface {
    private static final float FOOT = 1.5f;                 // wiped clean, as potters do, so nothing ever sticks to the shelf
    private final Pot pot;
    private final float[] wall;                             // length of the outer wall from the rim down to each height
    private final float length;
    int rgb;
    float gloss;
    private float groove;

    private final int density;

    Surface(Pot pot, int density) {
        this.pot = pot; this.density = density;
        int h = pot.height();
        wall = new float[h + 1];
        for (int y = h - 1; y >= 0; y--) wall[y] = wall[y + 1] + (float) Math.hypot(1, pot.radius(y + 1) - pot.radius(y));
        length = wall[0];
    }

    private float fromRim(float y) {
        int a = Math.max(0, Math.min(pot.height() - 1, (int) y));
        return wall[a] + (wall[a + 1] - wall[a]) * (y - a);
    }

    /** @param slope outward lean of the wall going up: 1 opens flat, 0 upright, -1 closes flat */
    void look(Part part, float turn, float y, float r, float slope, int paint) {
        long seed = pot.seed();
        double a = turn * 2 * Math.PI;
        float x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r;
        boolean outside = part == Part.OUT || part == Part.HANDLE, inside = part == Part.IN || part == Part.FLOOR;
        Firing fire = pot.firing();
        float heat = fire == null ? 0 : fire.heat(), smoke = fire == null ? 0 : fire.smoke();

        // the clay itself
        Clay clay = pot.clay();
        float[] c = fire == null ? of(clay.raw) : mix(of(clay.air), of(clay.smoke), smoke);
        if (fire != null) scale(c, 1.08f - .2f * heat);
        boolean thrown = part == Part.OUT || part == Part.IN;
        float deep = thrown ? pot.form().marks()[Math.round(Math.max(0, Math.min(pot.height(), y)))] / 15f : 0;
        groove = thrown ? deep * ((.5f + .5f * (float) Math.cos(2 * Math.PI * (y / 1.5f + turn))) * 1.4f - .7f + Noise.smooth(seed + 11, turn * 5, y, 0) * .6f - .3f) : 0;     // the spiral the fingers left
        scale(c, 1 - .16f * Math.round(groove * 3) / 3f);
        scale(c, .97f + .06f * step(Noise.unit(seed + 12, Math.round(x * 2), Math.round(y * 2), Math.round(z * 2)), 2));
        if (fire != null && outside) {                                               // the side the flames licked
            float lick = .5f + .5f * (float) Math.cos(2 * Math.PI * (turn - fire.flame()));
            lick = lick * heat * (.5f + Noise.smooth(seed + 13, x * .3f, y * .25f, z * .3f));
            blend(c, smoke > .5f ? of(0x4A3A35) : of(0xB8562E), .45f * step(Math.min(1, lick), 4));
        }
        float speck = Noise.unit(seed + 14, Math.round(x * 2), Math.round(y * 2), Math.round(z * 2));
        boolean spot = speck < clay.specks * .08f;
        if (spot) blend(c, of(0x3A2A22), fire == null ? .3f : .5f);
        gloss = fire == null ? .25f : .04f + .1f * heat;                             // raw clay is wet

        if (part == Part.FOOT) { rgb = pack(c); return; }
        if (paint != 0) blend(c, of(paint), (paint >>> 24) / 255f);

        float s = part == Part.RIM ? 0 : fromRim(y);
        float under = 0;
        for (int i = 0; i < pot.coats().size(); i++) {
            Coat coat = pot.coats().get(i);
            if (inside && !coat.inside()) continue;
            under = coat(c, coat, seed + 100 * (i + 1), part, turn, x, y, z, s, slope, r, heat, smoke, fire != null, under, spot);
        }
        if (fire != null && fire.ash() > 0) ash(c, fire, part, turn, x, y, z, s, slope);
        rgb = pack(c);
    }

    /** Lays one coat over the colour so far and returns how thick the glaze is now. */
    private float coat(float[] c, Coat coat, long seed, Part part, float turn, float x, float y, float z, float s, float slope, float r,
                       float heat, float smoke, boolean fired, float under, boolean spot) {
        Glaze g = coat.glaze();
        boolean inside = part == Part.IN || part == Part.FLOOR;
        float melt = fired ? Math.max(0, Math.min(1.3f, (heat - .25f) * 1.5f + g.flux() * .5f)) : 0;
        float runny = melt * (.35f + .65f * g.flux() + .5f * g.ash());

        float away = Math.abs(turn - coat.angle() - Math.round(turn - coat.angle())) * 2;          // 0 at the lowest side, 1 opposite
        float line = length * (coat.depth() + coat.tilt() * (1 - 2 * away));
        line += (Noise.smooth(seed, x * .35f, 0, z * .35f) - .5f) * 2.2f;
        if (coat.width() < 1) {
            float edge = coat.width() - away;
            if (edge <= 0) return under;
            line *= Math.min(1, .45f + 1.6f * (float) Math.sqrt(edge));
        }
        float rivulet = Noise.smooth(seed + 1, turn * 22 + .5f, 0, 0) * (1 - turn) + Noise.smooth(seed + 1, turn * 22 - 21.5f, 0, 0) * turn;
        float run = runny * coat.thick() * (.6f + 7 * (float) Math.pow(Math.max(0, rivulet - .35f) / .65f, 1.7));
        float limit = length - FOOT - Noise.smooth(seed + 2, x * .5f, 0, z * .5f) * 1.2f;
        float end = Math.min(line + run, limit), thick;
        if (inside) {
            thick = part == Part.FLOOR ? 1.5f + runny * .8f : .55f + .75f * (1 - y / pot.height()) * (1 + runny);
        } else if (part == Part.RIM) thick = .45f - .25f * runny * .6f;
        else {
            if (s > end) return under;
            float down = end <= 0 ? 1 : s / end;
            thick = .8f + runny * .55f * (down - .5f);
            thick *= 1 - .6f * (float) Math.exp(-s / (.55f + .7f * runny));                        // drawn thin at the rim
            thick *= 1 + .45f * Math.max(0, Math.abs(slope) - .35f);                               // and lies thick where the wall is flat
            if (end - s < .9f) thick += runny * (.55f + .5f * (run > 2 ? 1 : 0));                  // a bead where the run stopped
        }
        thick *= coat.thick() * (.86f + .28f * Noise.smooth(seed + 3, x * .45f, y * .3f, z * .45f));
        if (!inside) thick *= 1 + .5f * groove;                                                     // and fills the grooves
        float t = Math.max(.08f, step(thick / 2.4f, 14) * 2.4f);

        if (!fired) {                                                                             // dry glaze is a flat chalky coat
            float[] chalk = of(0xD9D2C4);
            blend(chalk, of(0x8A4A32), Math.min(.75f, g.iron() * .09f)); blend(chalk, of(0x6E8F7E), Math.min(.6f, g.copper() * .2f)); blend(chalk, of(0x76739A), Math.min(.6f, g.cobalt() * .4f));
            blend(c, chalk, Math.min(.95f, .55f + .4f * t)); gloss = .02f;
            return under + t;
        }

        // the chemistry
        float iron = g.iron() + pot.clay().iron * .12f * (spot ? 4 : 1) * (inside ? .7f : 1), copper = g.copper(), red = ramp(smoke, .35f, .7f);
        float heavy = ramp(iron, 3.5f, 8);                                                        // saturated iron goes brown, then black
        float streak = (Noise.smooth(seed + 4, x * 1.6f, y * .22f, z * 1.6f) - .5f) * 2;
        t *= 1 + .55f * g.ash() * streak;
        float soak = t * (.75f + .25f * melt);
        float[] eat = new float[3];                                                              // how much red, green and blue it swallows
        float light = Math.min(iron, 4);
        add(eat, .05f, .16f, .42f, light * (1 - red));                                            // honey
        add(eat, .21f, .065f, .13f, light * red);                                                  // celadon
        add(eat, 1.25f, 1.75f, 2.1f, heavy);
        add(eat, .50f, .21f, .44f, copper * (1 - red));
        add(eat, .13f, .55f, .47f, copper * red);
        add(eat, 1.05f, .68f, .2f, g.cobalt());
        add(eat, .28f, .46f, .24f, g.manganese());
        float cloud = 1 - (float) Math.exp(-t * (2.2f * g.milk() + .12f + .35f * copper * red + .5f * (1 - Math.min(1, melt))));
        float[] white = of(0xEFE9DA);
        if (g.milk() > .2f) blend(white, of(0x9FB4DC), red * 1.1f * ramp(t, .5f, 1.3f));            // bone in smoke: the blue of Jun ware
        blend(c, white, cloud);
        for (int k = 0; k < 3; k++) c[k] *= (float) Math.exp(-eat[k] * soak);
        if (heavy > 0) {
            float thin = ramp(.75f - t, 0, .5f);                                                  // breaks rust where it is thin
            blend(c, of(0xA4541F), heavy * thin * .85f);
            float fur = ramp(Noise.smooth(seed + 5, x * 1.9f, y * .3f + 7, z * 1.9f), .56f, .72f) * ramp(t, .5f, .9f) * (1 - ramp(s / length, .55f, .95f));
            blend(c, of(0xA8662E), heavy * fur * g.ash() * .8f);
            int around = Math.max(3, Math.round(4 * r));
            if (heat > .7f && g.ash() < .3f && Noise.blot(seed + 6, turn * around, (part == Part.FLOOR ? 60 + z : inside ? 40 + y : s) * .8f, around, .42f * ramp(t, .5f, 1.1f)) < 0)
                blend(c, red > .5f ? of(0x7F8C9E) : of(0x8E5F33), heavy * (.45f + .3f * Noise.unit(seed + 6, Math.round(x * 2), Math.round(y * 2), Math.round(z * 2))));
        }
        if (copper > .4f && red > .3f) {                                                          // copper red is never even
            float patch = ramp(Noise.smooth(seed + 7, x * .3f, y * .25f, z * .3f), .35f, .6f);
            blend(c, of(0x7A2422), red * Math.min(1, copper * .6f) * (.35f + .5f * patch) * ramp(t, .4f, .9f));
        }
        float fit = g.craze() * Math.min(1, melt);
        if (fit > .25f && t > .4f) {
            float size = 4.6f - 1.5f * fit, px = 1f / density, v = part == Part.FLOOR ? 60 + z : inside ? 40 + y : s;
            int around = Math.max(3, Math.round(2 * (float) Math.PI * r / size));
            float u = part == Part.FLOOR ? x / size : turn * around, du = part == Part.FLOOR ? px / size : px / size * around * size / (2 * (float) Math.PI * r);
            int wrap = part == Part.FLOOR ? 999 : around, here = Noise.cell(seed + 8, u, v / size, wrap);
            if (here != Noise.cell(seed + 8, u + du, v / size, wrap) || here != Noise.cell(seed + 8, u, (v + px) / size, wrap)) blend(c, of(0x5B4632), .08f + .2f * fit);
        }
        scale(c, 1 + .05f * (step(Noise.unit(seed + 9, Math.round(x * 2), Math.round(y * 2), Math.round(z * 2)), 2) - .5f));
        float shine = Math.min(1, melt) * (.55f + .45f * g.flux()) * (1 - .45f * g.ash());
        gloss = Math.max(gloss, shine * Math.min(1, .4f + t * .6f));
        return under + t;
    }

    /** Ash blown onto whatever faces up and toward the fire; where it is hot it melts and runs. */
    private void ash(float[] c, Firing fire, Part part, float turn, float x, float y, float z, float s, float slope) {
        float up = part == Part.RIM || part == Part.FLOOR ? 1 : part == Part.IN ? .15f : Math.max(0, .25f - slope);
        float facing = .5f + .5f * (float) Math.cos(2 * Math.PI * (turn - fire.flame()));
        long seed = pot.seed() + 900;
        float fall = fire.ash() * (.35f + .9f * up) * (.3f + .9f * facing);
        float rivulet = Noise.smooth(seed, x * 1.5f, y * .12f, z * 1.5f);
        float here = fall * (1.25f - s / length) + (rivulet - .62f) * .9f + (Noise.unit(seed + 1, Math.round(x * 2), Math.round(y * 2), Math.round(z * 2)) - .5f) * .3f;
        if (here < .32f) return;
        float t = step(Math.min(1, (here - .32f) * 2.2f), 4);
        float melted = ramp(fire.heat(), .55f, .85f);
        blend(c, mix(of(0xB8AE98), fire.smoke() > .5f ? of(0x7C8A5E) : of(0x9C8A4A), melted), .35f + .5f * t);
        gloss = Math.max(gloss, melted * .6f * t);
    }

    static float step(float v, int steps) { return Math.round(Math.max(0, Math.min(1, v)) * steps) / (float) steps; }
    static float ramp(float v, float a, float b) { float t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }
    private static float[] of(int rgb) { return new float[]{(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f}; }
    private static float[] mix(float[] a, float[] b, float t) { blend(a, b, t); return a; }
    private static void blend(float[] a, float[] b, float t) { for (int i = 0; i < 3; i++) a[i] += (b[i] - a[i]) * t; }
    private static void scale(float[] a, float f) { for (int i = 0; i < 3; i++) a[i] *= f; }
    private static void add(float[] a, float r, float g, float b, float f) { a[0] += r * f; a[1] += g * f; a[2] += b * f; }
    private static int pack(float[] c) { int v = 0; for (int i = 0; i < 3; i++) v = v << 8 | Math.max(0, Math.min(255, Math.round(c[i] * 255))); return v; }
}
