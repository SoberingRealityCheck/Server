package dev.elysium.mounts.client;

import dev.elysium.mounts.ElysiumMounts;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/** The way in for the mixins. */
public final class Bags {
    private Bags() {}

    public static void note(AbstractHorse mount, EntityRenderState state) { ((FabricRenderState) (Object) state).setData(Tack.BAGS, ElysiumMounts.hasBags(mount)); }
    /** How much wind the mount being ridden has, or 1 when none is. */
    public static float wind() { return Rider.ME.riding() ? Rider.ME.wind() : 1; }
}
