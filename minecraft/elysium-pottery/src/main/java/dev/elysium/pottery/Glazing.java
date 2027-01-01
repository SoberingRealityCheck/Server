package dev.elysium.pottery;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Coat;
import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Glaze;
import dev.elysium.pottery.clay.Noise;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What goes into a glaze, from glazes.json, and how it gets onto a pot. */
public final class Glazing {
    private static final String[] PARTS = {"flux", "ash", "milk", "iron", "copper", "cobalt", "manganese", "craze"};
    private static final float[] MOST = {1, 1, 1.2f, 10, 4, 2, 4, 1};
    private static final Map<Item, float[]> MATERIALS = new LinkedHashMap<>();
    static final int COATS = 6;

    private Glazing() {}

    static void load() {
        try (var in = new InputStreamReader(Glazing.class.getResourceAsStream("/glazes.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                if (!(e.getValue() instanceof JsonObject o)) continue;
                Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(e.getKey())).orElseThrow(() -> new IllegalStateException("glazes.json: no item " + e.getKey()));
                float[] v = new float[PARTS.length];
                for (int i = 0; i < v.length; i++) if (o.has(PARTS[i])) v[i] = o.get(PARTS[i]).getAsFloat();
                MATERIALS.put(item, v);
            }
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    /** In the order of the file, the same on both sides. */
    public static List<Item> materials() { return List.copyOf(MATERIALS.keySet()); }
    /** The names of the one or two parts it has most of, for its size. */
    public static List<String> does(Item item) {
        float[] v = MATERIALS.get(item);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < v.length; i++) if (v[i] != 0) order.add(i);
        order.sort(java.util.Comparator.comparingDouble(i -> -Math.abs(v[i]) / MOST[i]));
        return order.stream().limit(2).map(i -> (v[i] < 0 ? "less_" : "") + PARTS[i]).toList();
    }
    public static boolean material(ItemStack s) { return MATERIALS.containsKey(s.getItem()); }

    /** Plain glass to start with; everything put in adds to it. */
    public static Glaze mix(List<ItemStack> in) {
        float[] v = {.4f, 0, .03f, .15f, 0, 0, 0, .1f};
        for (ItemStack s : in) { float[] m = MATERIALS.get(s.getItem()); if (m != null) for (int i = 0; i < v.length; i++) v[i] += m[i]; }
        for (int i = 0; i < v.length; i++) v[i] = Math.clamp(v[i], 0, MOST[i]);
        return new Glaze(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]);
    }

    /** Its colour from a hot, airy kiln, for the bowl it is carried in. */
    public static int color(Glaze g) {
        Shape s = new Shape(new Pot(new byte[]{16, 16, 16, 16, 16}, 0, Clay.WHITE, 7, new int[0], List.of(new Coat(g, .9f, 0, 0, 1, true, 1.3f)), new Firing(.75f, .1f, 0, 0)), 1);
        long[] sum = new long[3];
        int n = 0;
        for (int c : s.color) if (c != 0) { for (int k = 0; k < 3; k++) sum[k] += c >> 16 - 8 * k & 255; n++; }
        int out = 0;
        for (long c : sum) out = out << 8 | (int) (c / n);
        return out;
    }

    /**
     * Glaze from the rim down to where the pot was touched: a dip all the way round, or a pour down one side.
     *
     * @param up    how high on the pot, in pixels
     * @param angle which side, in turns, in the pot's own turn
     */
    static Pot coat(Pot pot, Glaze g, float up, float angle, boolean pour) {
        int h = pot.height();
        float all = 0, covered = 0;
        for (int y = 0; y < h; y++) {
            float l = (float) Math.hypot(1, pot.radius(y + 1) - pot.radius(y));
            all += l;
            covered += l * Math.clamp(y + 1 - up, 0, 1);
        }
        if (up >= h - .05f) covered = all;
        List<Coat> coats = new ArrayList<>(pot.coats());
        float a = Noise.unit(pot.seed(), 50 + coats.size(), 1, 0), b = Noise.unit(pot.seed(), 50 + coats.size(), 2, 0);
        boolean first = coats.stream().noneMatch(Coat::inside);
        coats.add(pour ? new Coat(g, Math.clamp(covered / all, .12f, .95f), 0, angle, .2f + .14f * a, false, 1.2f)
                : new Coat(g, Math.clamp(covered / all, .12f, .95f), .09f * a * a, b, 1, first, 1));
        return new Pot(pot.radii(), pot.handle(), pot.clay(), pot.seed(), pot.paint(), List.copyOf(coats), null);
    }
}
