package dev.elysium.cloaks.client;

import dev.elysium.cloaks.CloakItem;
import dev.elysium.cloaks.Cut;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** For our other mods' models, such as armour that makes room for a cloak or has loose cloth of its own. */
public final class CloakApi {
    private static final Vector3fc STILL = new Vector3f();

    private CloakApi() {}

    /** The piece of cloth on this player's back, or null. */
    public static Cut worn(EntityRenderState state) { return state instanceof Worn w ? CloakItem.cut(w.elysium$back().stack) : null; }

    /** Whether a cloak's hood is up over this player's head: nothing may then stand out of the head by more than a helmet does. */
    public static boolean hoodUp(EntityRenderState state) { return state instanceof Worn w && CloakItem.hoodUp(w.elysium$back().stack); }

    /** The air moving past this player, wind and their own speed together, in blocks a second in the torso's frame: +x to their left, +y down, +z behind them. */
    public static Vector3fc breeze(EntityRenderState state) { return state instanceof Worn w ? w.elysium$back().breeze : STILL; }
}
