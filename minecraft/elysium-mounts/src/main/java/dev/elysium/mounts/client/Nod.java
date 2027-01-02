package dev.elysium.mounts.client;

import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/** A patted mount dips its head, and nods twice if it did it good. One that has no gallop left carries it low until it has. */
public final class Nod {
    private static int left, all;
    private static float tired;

    private Nod() {}

    static void start(boolean glad) { left = all = glad ? 24 : 12; }
    static void tick() { if (left > 0) left--; tired = Mth.approach(tired, Rider.ME.riding() && Rider.ME.spent() ? 0.2f : 0, 0.01f); }

    public static void show(AbstractHorse m, EquineRenderState state, float partial) {
        if (!Rider.rides(m)) return;
        state.eatAnimation = Math.max(state.eatAnimation, tired);
        if (left <= 0) return;
        float t = Mth.clamp((all - left + partial) / 12f, 0, all / 12f);
        state.eatAnimation = Math.max(state.eatAnimation, 0.3f * Math.abs(Mth.sin(t * Mth.PI)));
    }
}
