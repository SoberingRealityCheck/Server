package dev.elysium.thermal.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * How a hanging body swings, for every glider in sight. It is worked out from how each player actually moves, so
 * other players lean and trail the same way without sending anything. Each player's sway has its own beat.
 */
public final class Hang {
    /** One frame's pose. Angles are radians: bank is positive into a right turn, lean is positive head-first. */
    public record Pose(float bank, float lean, float sway, float trail) {}

    private static final class Body {
        float bank, lean, bankV, leanV, trail, lastYaw, lastBank, lastLean, lastTrail;
        double beat, phase;
        boolean on;
    }

    private static final Map<Player, Body> BODIES = new WeakHashMap<>();
    private static Method gliding;

    private Hang() {}

    public static boolean gliding(Player p) {
        try {
            if (gliding == null) gliding = Class.forName("com.evandev.reliable_gliders.api.GlidingState").getMethod("isGliding", Player.class);
            return (boolean) gliding.invoke(null, p);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static void tick(ClientLevel level) {
        for (Player p : level.players()) {
            if (!gliding(p)) {
                BODIES.remove(p);
                continue;
            }
            Body b = BODIES.computeIfAbsent(p, q -> {
                RandomSource r = RandomSource.create(q.getUUID().getLeastSignificantBits());
                Body body = new Body();
                body.beat = 0.09 + r.nextDouble() * 0.05;
                body.phase = r.nextDouble() * Math.PI * 2;
                body.lastYaw = q.getYRot();
                return body;
            });
            double dx = p.getX() - p.xo, dy = p.getY() - p.yo, dz = p.getZ() - p.zo;
            float speed = (float) Math.sqrt(dx * dx + dz * dz);
            float turn = Mth.wrapDegrees(p.getYRot() - b.lastYaw);
            b.lastYaw = p.getYRot();
            float bankTo = Mth.clamp(turn * 0.06F, -0.6F, 0.6F) * Mth.clamp(speed * 2.5F, 0.3F, 1);
            // forward speed tips you over a little, a dive much more; rising lets you hang straight
            float leanTo = Mth.clamp(speed * 0.45F - (float) Math.min(dy + 0.08, 0) * 1.1F - (float) Math.max(dy, 0) * 0.3F,
                    -0.12F, 0.9F);
            b.lastBank = b.bank;
            b.lastLean = b.lean;
            b.lastTrail = b.trail;
            // a soft pendulum: it lags the turn and swings past once before it settles
            b.bankV = (b.bankV + (bankTo - b.bank) * 0.09F) * 0.78F;
            b.leanV = (b.leanV + (leanTo - b.lean) * 0.07F) * 0.8F;
            b.bank += b.bankV;
            b.lean += b.leanV;
            b.trail += (Mth.clamp(speed * 0.7F, 0, 0.55F) - b.trail) * 0.15F;
            if (!b.on) {
                b.lastBank = b.bank;
                b.lastLean = b.lean;
                b.on = true;
            }
        }
    }

    /** Null when this player is not gliding. */
    public static Pose pose(Player p, float partial, float age) {
        Body b = BODIES.get(p);
        if (b == null) return null;
        return new Pose(Mth.lerp(partial, b.lastBank, b.bank), Mth.lerp(partial, b.lastLean, b.lean),
                (float) Math.sin(age * b.beat + b.phase), Mth.lerp(partial, b.lastTrail, b.trail));
    }
}
