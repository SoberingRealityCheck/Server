package dev.elysium.fauna.client;

import dev.elysium.fauna.Forms;

import java.util.Arrays;
import java.util.Map;

/** The arithmetic of a coat, on pixels as 0xAARRGGBB. */
final class Paint {
    /** Where Birds and Flocks' birds keep each part: x, y, width, height on their 64x64 sheet. */
    private static final Map<String, int[][]> BIRD = Map.of(
            "body", new int[][] {{0, 0, 24, 14}}, "wing", new int[][] {{24, 0, 24, 10}}, "tail", new int[][] {{24, 10, 12, 8}},
            "face", new int[][] {{36, 12, 8, 5}}, "head", new int[][] {{0, 16, 24, 12}}, "tip", new int[][] {{24, 20, 16, 9}},
            "breast", new int[][] {{40, 24, 8, 8}}, "bill", new int[][] {{48, 0, 8, 8}}, "legs", new int[][] {{56, 0, 8, 8}});
    /** The same on the 128x128 sheet of the raven that elysium-forage draws in place of theirs (its raven.json). */
    private static final Map<String, int[][]> RAVEN = Map.of(
            "body", new int[][] {{0, 0, 30, 15}, {22, 25, 16, 8}, {100, 25, 10, 6}},
            "wing", new int[][] {{30, 0, 18, 13}, {78, 15, 14, 9}, {0, 15, 36, 10}},
            "tip", new int[][] {{66, 25, 12, 7}, {92, 15, 28, 9}, {38, 34, 84, 3}, {0, 39, 18, 3}},
            "tail", new int[][] {{68, 0, 26, 11}, {36, 15, 24, 10}, {0, 25, 20, 8}},
            "head", new int[][] {{48, 0, 18, 10}, {60, 15, 18, 9}, {12, 34, 12, 4}, {52, 25, 14, 7}, {90, 25, 8, 6}},
            "breast", new int[][] {{38, 25, 14, 7}},
            "bill", new int[][] {{78, 25, 12, 5}, {24, 34, 13, 3}, {0, 34, 12, 5}},
            "legs", new int[][] {{110, 25, 16, 6}, {18, 39, 12, 3}});

    static void coat(int[] px, int w, int h, Forms.Form form, int shade, String base) {
        boolean[] done = new boolean[px.length];
        boolean raven = base.startsWith("elysium_forage:");
        if (raven) for (int i = 0; i < px.length; i++) done[i] = (px[i] >> 16 & 255) > (px[i] & 255) + 12;      // its brown eyes
        for (int[] s : form.coat().swaps())
            for (int i = 0; i < px.length; i++)
                if (!done[i] && px[i] >>> 24 != 0 && far(px[i], s[0]) <= s[2]) {
                    px[i] = shaded(s[1], lum(px[i]) / Math.max(1, lum(s[0])), px[i]);
                    done[i] = true;
                }
        for (Map.Entry<String, int[]> p : form.coat().paint().entrySet()) {
            int[][] where = (raven ? RAVEN : BIRD).get(p.getKey());
            int size = raven ? 128 : 64;
            if (where != null) for (int[] r : where) part(px, done, w, new int[] {r[0] * w / size, r[1] * h / size, r[2] * w / size, r[3] * h / size}, p.getValue()[0]);
            else if (!BIRD.containsKey(p.getKey())) ramp(px, done, p.getValue());
        }
        cast(px, form, shade);
    }

    /** One color for a part, as light and dark as the part is. Eyes, which stand out from it, stay. */
    private static void part(int[] px, boolean[] done, int w, int[] r, int color) {
        float[] lums = new float[r[2] * r[3]];
        int n = 0;
        for (int y = r[1]; y < r[1] + r[3]; y++) for (int x = r[0]; x < r[0] + r[2]; x++) if (px[y * w + x] >>> 24 != 0) lums[n++] = lum(px[y * w + x]);
        if (n == 0) return;
        lums = Arrays.copyOf(lums, n);
        Arrays.sort(lums);
        float middle = Math.max(8, lums[n / 2]);
        for (int y = r[1]; y < r[1] + r[3]; y++) for (int x = r[0]; x < r[0] + r[2]; x++) {
            int i = y * w + x;
            if (done[i] || px[i] >>> 24 == 0) continue;
            float l = lum(px[i]);
            if (Math.abs(l - middle) > 60) continue;
            px[i] = shaded(color, 1 + (l - middle) / Math.max(70, middle), px[i]);
        }
    }

    /** From the darkest pixels to the lightest along a row of colors. */
    private static void ramp(int[] px, boolean[] done, int[] colors) {
        float[] lums = new float[px.length];
        int n = 0;
        for (int i = 0; i < px.length; i++) if (!done[i] && px[i] >>> 24 > 8) lums[n++] = lum(px[i]);
        if (n == 0) return;
        lums = Arrays.copyOf(lums, n);
        Arrays.sort(lums);
        float low = lums[n / 20], high = Math.max(low + 1, lums[n - 1 - n / 20]);
        for (int i = 0; i < px.length; i++) {
            if (done[i] || px[i] >>> 24 == 0) continue;
            float t = clamp((lum(px[i]) - low) / (high - low), 0, 1) * (colors.length - 1);
            int a = Math.min((int) t, Math.max(0, colors.length - 2));
            px[i] = px[i] & 0xff000000 | mix(colors[a], colors[Math.min(a + 1, colors.length - 1)], t - a);
        }
    }

    private static void cast(int[] px, Forms.Form form, int shade) {
        Forms.Cast c = form.cast();
        float way = (shade + 0.5f) / Coats.SHADES * 2 - 1;                              // -0.75 to 0.75
        float strength = c.strength() * form.dusty() * (1 + 0.35f * way), light = (1 - c.dark()) * (1 + 0.1f * way), dust = Math.max(1, lum(c.dust()));
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 == 0) continue;
            float l = lum(px[i]);
            int p = mix(px[i], shaded(c.dust(), l / dust, 0), strength);
            l = lum(p);
            int out = px[i] & 0xff000000;
            for (int s = 16; s >= 0; s -= 8) out |= (int) clamp((l + ((p >> s & 255) - l) * c.saturation()) * light, 0, 255) << s;
            px[i] = out;
        }
    }

    private static float lum(int p) { return 0.299f * (p >> 16 & 255) + 0.587f * (p >> 8 & 255) + 0.114f * (p & 255); }

    private static float far(int a, int b) {
        float r = (a >> 16 & 255) - (b >> 16 & 255), g = (a >> 8 & 255) - (b >> 8 & 255), u = (a & 255) - (b & 255);
        return (float) Math.sqrt(r * r + g * g + u * u);
    }

    private static int shaded(int color, float by, int alpha) {
        int out = alpha & 0xff000000;
        for (int s = 16; s >= 0; s -= 8) out |= (int) clamp((color >> s & 255) * by, 0, 255) << s;
        return out;
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) clamp((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t, 0, 255) << s;
        return out;
    }

    private static float clamp(float v, float low, float high) { return Math.max(low, Math.min(high, v)); }

    private Paint() {}
}
