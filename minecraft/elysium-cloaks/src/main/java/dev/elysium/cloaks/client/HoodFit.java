package dev.elysium.cloaks.client;

import dev.elysium.armor.ArmorModels;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * How big a raised hood is over what its wearer has on their head, in the head's model pixels: the smallest that covers it.
 * Side is half its width, ahead and behind its depth from the middle of the head. In front its roof is top high as far out as
 * ridge, then slants down to eave at the sides; at the back it all lies fall lower, and reaches nape below the neck. The front of
 * the helmet stays open: out is how far it stands before the middle of the head, chin how far it reaches below the neck, and face the
 * dots it takes up seen from ahead, in rows of 16 from 14 above the neck down.
 */
record HoodFit(float side, float ahead, float behind, float top, float ridge, float eave, float fall, float nape,
               float out, float chin, BitSet face) {
    static final HoodFit BARE = new HoodFit(5, 5.4F, 5, 9, 5, 9, 0, 0.4F, 4.3F, 0.1F, new BitSet());

    /** Whether the helmet covers the mouth, where a scarf would lie. */
    boolean masked() { return face.nextSetBit(11 * 16) >= 0; }
    /** Armour that isn't ours keeps to the game's own helmet. */
    private static final HoodFit PLAIN = new HoodFit(5.5F, 5.75F, 5.5F, 9.5F, 5.5F, 9.5F, 0, 0.4F, 5.1F, 1, new BitSet());
    /** Air between the helmet and the cloth. */
    private static final float ROOM = 0.15F;
    private static final boolean OURS = FabricLoader.getInstance().isModLoaded("elysium_armor");
    private static final Map<Object, HoodFit> KNOWN = new IdentityHashMap<>();

    boolean slanted() { return ridge < side; }

    static HoodFit over(ItemStack helmet) {
        if (helmet.isEmpty()) return BARE;
        HoodFit ours = OURS ? Ours.fit(helmet) : null;
        return ours == null ? PLAIN : ours;
    }

    /** After the resource packs change. */
    static void forget() { KNOWN.clear(); }

    /** Apart, so that it is only loaded with Elysium Armor. */
    private static final class Ours {
        static HoodFit fit(ItemStack helmet) {
            Equippable worn = helmet.get(DataComponents.EQUIPPABLE);
            if (worn == null || worn.assetId().isEmpty()) return null;
            ArmorModels.Shape shape = ArmorModels.of(worn.assetId().get().identifier());
            Map<ArmorModels.Part, float[]> parts = shape == null ? null : shape.pieces().get(EquipmentSlot.HEAD);
            float[] faces = parts == null ? null : parts.get(ArmorModels.Part.HEAD);
            return faces == null ? null : KNOWN.computeIfAbsent(faces, f -> around(points(faces, ArmorModels.FACE, 6), front(points(faces, ArmorModels.FACE, 20))));
        }
    }

    /** So many points each way over every face, as distance from the middle, height above the neck and distance back. */
    static List<float[]> points(float[] faces, int size, int n) {
        List<float[]> all = new ArrayList<>();
        for (int f = 0; f < faces.length; f += size) {
            for (int i = 0; i <= n; i++) for (int j = 0; j <= n; j++) {
                float s = i / (float) n, t = j / (float) n;
                float[] p = new float[3];
                for (int k = 0; k < 3; k++) {
                    p[k] = (faces[f + k] * (1 - s) + faces[f + 5 + k] * s) * (1 - t) + (faces[f + 15 + k] * (1 - s) + faces[f + 10 + k] * s) * t;
                }
                p[0] = Math.abs(p[0]);
                p[1] = -p[1];
                all.add(p);
            }
        }
        return all;
    }

    /** Its front, as the dots it covers. */
    static BitSet front(List<float[]> helmet) {
        BitSet face = new BitSet();
        for (float[] p : helmet) {
            int y = (int) Math.floor(14 - p[1]), x = (int) p[0];
            if (p[2] > -4.2F || y < 0 || x > 7) continue;
            face.set(y * 16 + 8 + x);
            face.set(y * 16 + 7 - x);
        }
        return face;
    }

    /** Whether the helmet's front shows anywhere between two corners, given across and down from the neck. */
    boolean shows(float x0, float y0, float x1, float y1) {
        for (int y = Math.max(0, (int) Math.floor(y0 + 14.05F)); y < y1 + 13.95F; y++) {
            for (int x = Math.max(0, (int) Math.floor(x0 + 8.05F)); x < Math.min(16, x1 + 7.95F); x++) if (face.get(y * 16 + x)) return true;
        }
        return false;
    }

    static HoodFit around(List<float[]> helmet, BitSet face) {
        float out = BARE.out, chin = BARE.chin;
        for (float[] p : helmet) {
            if (p[2] > -3) continue;
            chin = Math.max(chin, -p[1]);
            if (p[1] < 6) out = Math.max(out, -p[2]);
        }
        float side = 5, ahead = BARE.ahead, behind = 5, nape = BARE.nape;
        for (float[] p : helmet) {
            if (p[2] > 3) {                                       // cloth or fur hanging behind
                behind = Math.max(behind, up(p[2] + ROOM));
                nape = Math.max(nape, up(ROOM - p[1]));
            }
            if (p[1] < 0) continue;
            side = Math.max(side, up(p[0] + ROOM));
            if (p[0] > 3 || p[1] > 8) ahead = Math.max(ahead, up(-p[2] + ROOM));
        }
        List<float[]> all = new ArrayList<>(helmet);
        // the head under it, with the skin's outer layer
        for (float z = -4.5F; z <= 4.5F; z += 4.5F) all.add(new float[]{4.5F, 8.5F, z});
        HoodFit best = null;
        float least = Float.MAX_VALUE;
        for (float fall = 0; fall <= 2.5F; fall += 0.5F) {
            // how high the roof must be in front, by distance from the middle
            float[] need = new float[Math.round(side * 4) + 1];
            Arrays.fill(need, -99);
            for (float[] p : all) {
                int at = Math.min(need.length - 1, (int) Math.ceil(p[0] * 4));
                need[at] = Math.max(need[at], p[1] + ROOM + fall * Math.clamp((p[2] + ahead) / (ahead + behind), 0, 1));
            }
            float top = BARE.top;
            for (float h : need) top = Math.max(top, up(h));
            for (float ridge = 1; ridge <= side; ridge += 0.25F) {
                float eave = ridge == side ? top : top - 1.2F * (side - ridge);
                for (int i = 0; i < need.length; i++) {
                    float x = i / 4F;
                    if (x > ridge) eave = Math.max(eave, top - (top - need[i]) * (side - ridge) / (x - ridge));
                }
                if (eave > top - 0.5F && ridge < side) continue;
                float size = ridge * top + (side - ridge) * (top + eave) / 2 - side * fall / 2 + fall * 0.5F;
                if (size < least) {
                    least = size;
                    best = new HoodFit(side, ahead, behind, top, ridge, ridge == side ? top : up(eave), fall, nape, out, chin, face);
                }
            }
        }
        return best;
    }

    /** To the next quarter of a pixel. */
    private static float up(float v) { return (float) Math.ceil(v * 4 - 0.01F) / 4; }
}
