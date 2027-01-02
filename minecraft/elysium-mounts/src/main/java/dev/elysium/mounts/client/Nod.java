package dev.elysium.mounts.client;

import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/** A patted mount dips its head, and nods twice if it did it good. */
public final class Nod {
    private static int left, all;

    private Nod() {}

    static void start(boolean glad) { left = all = glad ? 24 : 12; }
    static void tick() { if (left > 0) left--; }

    public static void show(AbstractHorse m, EquineRenderState state, float partial) {
        if (left <= 0 || !Rider.rides(m)) return;
        float t = Mth.clamp((all - left + partial) / 12f, 0, all / 12f);
        state.eatAnimation = Math.max(state.eatAnimation, 0.3f * Math.abs(Mth.sin(t * Mth.PI)));
    }
}
