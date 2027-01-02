package dev.elysium.atlas.client;

import dev.elysium.atlas.gate.GateSky;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * The gates whose stain a shader pack may draw in the sky, nearest four, for Iris uniforms elysium_gate_0 to _3 (from the
 * camera, and strength) and elysium_gate_looks. A gate keeps its slot while it is among them, and comes and goes over
 * seconds; the stain of one just woken takes a little longer to clear.
 */
public final class GateStains {
    private static final int SLOTS = 4;
    private static final float EASE = 1 / 80F, CLEARS = 1 / 200F;

    private static volatile List<GateSky.Stain> known = List.of();
    private static final GateSky.Stain[] slot = new GateSky.Stain[SLOTS];
    private static final float[] strength = new float[SLOTS];

    private GateStains() {}

    public static void receive(GateSky.Payload p) { known = p.stains(); }

    public static void forget() {
        known = List.of();
        java.util.Arrays.fill(slot, null);
        java.util.Arrays.fill(strength, 0);
    }

    public static void tick(Minecraft client) {
        if (client.level == null || client.isPaused()) return;
        Vec3 eye = client.gameRenderer.mainCamera().position();
        List<GateSky.Stain> wanted = known.stream().filter(s -> away(s, eye) < GateSky.SEEN).sorted(Comparator.comparingDouble(s -> away(s, eye))).limit(SLOTS).toList();
        for (int i = 0; i < SLOTS; i++) {
            float target = 0;
            if (slot[i] != null && wanted.contains(slot[i])) target = (float) Math.clamp((GateSky.SEEN - away(slot[i], eye)) / 15_000, 0, 1);
            strength[i] += Math.clamp(target - strength[i], slot[i] == null || known.contains(slot[i]) ? -EASE : -CLEARS, EASE);
            if (strength[i] > 0 || target > 0) continue;
            slot[i] = null;
            for (GateSky.Stain s : wanted) if (!java.util.Arrays.asList(slot).contains(s)) { slot[i] = s; break; }
        }
    }

    private static double away(GateSky.Stain s, Vec3 eye) { return Math.hypot(s.x() + 0.5 - eye.x, s.z() + 0.5 - eye.z); }

    public static Vector4f place(int i) {
        Minecraft client = Minecraft.getInstance();
        GateSky.Stain s = slot[i];
        if (s == null || client.level == null || !GateSky.has(client.level)) return new Vector4f(0, 0, 0, 0); // JOML's empty one has w = 1, which is full strength
        Vec3 eye = client.gameRenderer.mainCamera().position();
        return new Vector4f((float) (s.x() + 0.5 - eye.x), (float) (s.y() - eye.y), (float) (s.z() + 0.5 - eye.z), strength[i]);
    }

    public static Vector4f looks() {
        float[] look = new float[SLOTS];
        for (int i = 0; i < SLOTS; i++) if (slot[i] != null) look[i] = slot[i].look();
        return new Vector4f(look[0], look[1], look[2], look[3]);
    }
}
