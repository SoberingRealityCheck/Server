package dev.elysium.gear.client;

import dev.elysium.gear.CarbonLeather;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;

/** Wall runners lean: feet to the wall, head away from it. The runner's own view tips the same way on a slow, even
 * swing and widens a little, so they can tell they're on the wall; a quick tilt is disorienting. */
public final class Lean {
    /** Degrees, at full lean. */
    public static final float BODY = 22, VIEW = 5;
    /** How wide a view gets on a wall, as a share of the usual; sprinting gives 1.15. */
    private static final float WIDE = 1.25F;
    private static final float EASE = 0.3F;
    /** The view's swing: a spring that starts and stops softly and never overshoots, about half a second across. */
    private static final float PULL = 0.16F, DAMP = 0.8F;

    /** Which way the head goes, on x and z, up to length 1. */
    private static final class Tip { float x, z, wasX, wasZ; }
    private static final Tip VIEW_TIP = new Tip();
    private static float swingX, swingZ;

    private static final Map<Integer, Tip> TIPS = new HashMap<>();

    private Lean() {}

    static void tick(Minecraft client) {
        if (client.level == null) {
            TIPS.clear();
            VIEW_TIP.x = VIEW_TIP.z = VIEW_TIP.wasX = VIEW_TIP.wasZ = swingX = swingZ = 0;
            return;
        }
        if (client.isPaused()) return;
        swing(Walls.running());
        TIPS.keySet().removeIf(id -> client.level.getEntity(id) == null);
        for (Player p : client.level.players()) {
            Direction side = p == client.player ? Walls.running() : seen(p);
            Tip tip = side == null ? TIPS.get(p.getId()) : TIPS.computeIfAbsent(p.getId(), id -> new Tip());
            if (tip == null) continue;
            tip.wasX = tip.x;
            tip.wasZ = tip.z;
            tip.x += ((side == null ? 0 : -side.getStepX()) - tip.x) * EASE;
            tip.z += ((side == null ? 0 : -side.getStepZ()) - tip.z) * EASE;
            if (side == null && Math.abs(tip.x) + Math.abs(tip.z) < 0.01F) TIPS.remove(p.getId());
        }
    }

    private static void swing(Direction side) {
        Tip t = VIEW_TIP;
        t.wasX = t.x;
        t.wasZ = t.z;
        swingX += ((side == null ? 0 : -side.getStepX()) - t.x) * PULL - swingX * DAMP;
        swingZ += ((side == null ? 0 : -side.getStepZ()) - t.z) * PULL - swingZ * DAMP;
        t.x += swingX;
        t.z += swingZ;
    }

    /** Is this other player running on a wall? Judged by how they move, so nothing has to be sent. */
    private static Direction seen(Player p) {
        if (!CarbonLeather.wears(p, EquipmentSlot.FEET) || !CarbonLeather.loose(p) || p.isShiftKeyDown()) return null;
        Vec3 v = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
        if (v.horizontalDistance() < 0.2 || Math.abs(v.y) > 0.25) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) if (CarbonLeather.wall(p, d)) return d;
        return null;
    }

    /** The lean of this player now, or null when upright. */
    public static Vector2f of(int id, float partial) {
        Tip t = TIPS.get(id);
        return t == null ? null : at(t, partial);
    }

    /** The runner's own view. */
    public static Vector2f view(float partial) { return at(VIEW_TIP, partial); }

    /** The view's width, given what it would be off the wall. */
    public static float wide(float usual, float effects) {
        float much = Math.min(1, new Vector2f(VIEW_TIP.x, VIEW_TIP.z).length()), on = 1 + (WIDE - 1) * effects;
        return on <= usual ? usual : usual + (on - usual) * much;
    }

    private static Vector2f at(Tip t, float partial) {
        return new Vector2f(t.wasX + (t.x - t.wasX) * partial, t.wasZ + (t.z - t.wasZ) * partial);
    }
}
