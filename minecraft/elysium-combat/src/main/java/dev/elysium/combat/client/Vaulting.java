package dev.elysium.combat.client;

import dev.elysium.combat.Vault;
import dev.elysium.combat.VaultPayload;
import dev.elysium.combat.VaultSeenPayload;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Runs the player's own vault, and remembers everyone's for the drawing. */
public final class Vaulting {
    /** Ticks for the spear to come back up to the charge after it leaves the ground. */
    private static final int RECOVER = 7;

    private record Pole(Vec3 at, Vec3 way, long since) {}
    private static final Map<Integer, Pole> POLES = new HashMap<>();
    private static Vec3 ready, run;
    private static int ride = -1;
    private static boolean jumpWasDown;

    private Vaulting() {}

    static void start(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.level == null) {
            POLES.clear();
            ready = null;
            ride = -1;
            return;
        }
        if (client.isPaused()) return;
        long now = client.level.getGameTime();
        POLES.values().removeIf(pole -> now - pole.since > Vault.RIDE + RECOVER || now < pole.since);
        Vec3 moved = new Vec3(p.getX() - p.xo, 0, p.getZ() - p.zo);
        ready = ride >= 0 ? null : Vault.plant(p, moved);
        boolean jump = client.options.keyJump.isDown();
        if (jump && !jumpWasDown && ready != null) {
            run = moved;
            ride = 0;
            POLES.put(p.getId(), new Pole(ready, moved.normalize(), now));
            ClientPlayNetworking.send(new VaultPayload(ready));
            p.playSound(SoundEvents.SPEAR_WOOD_HIT.value(), 1, 0.7F);
            ready = null;
        }
        jumpWasDown = jump;
    }

    /** Called as the player is about to move, after the game's own jump has had its say. */
    public static void carry(LocalPlayer p) {
        if (ride < 0) return;
        if (ride >= Vault.RIDE || !p.isUsingItem() || p.isPassenger() || p.isInWater() || ride > 0 && (p.onGround() || p.horizontalCollision && p.verticalCollision)) {
            ride = -1;
            return;
        }
        Vec3 v = p.getDeltaMovement();
        // the run carries on over the pole; steering still counts, but leaning back can't stop it dead
        double along = Math.max(v.horizontal().dot(run.normalize()), run.length() * 0.95);
        Vec3 way = run.normalize().scale(along);
        p.setDeltaMovement(way.x + (v.x - way.x) * 0.3, Vault.lift(ride, run.length()), way.z + (v.z - way.z) * 0.3);
        ride++;
    }

    static void seen(VaultSeenPayload payload) {
        Minecraft client = Minecraft.getInstance();
        Entity e = client.level == null ? null : client.level.getEntity(payload.player());
        if (e == null) return;
        Vec3 way = payload.plant().subtract(e.position()).horizontal();
        POLES.put(e.getId(), new Pole(payload.plant(), way.lengthSqr() < 0.01 ? e.getLookAngle().horizontal().normalize() : way.normalize(), client.level.getGameTime()));
    }

    /** Would jumping now be a vault? */
    static boolean ready() { return ready != null; }

    /** How far this one is into a vault: 1 on the pole, falling to 0 as the spear comes back up. */
    public static float on(int id, float partial) {
        Pole pole = POLES.get(id);
        if (pole == null) return 0;
        float age = Minecraft.getInstance().level.getGameTime() - pole.since + partial;
        return age < 1 ? Math.max(0, age) : age <= Vault.RIDE ? 1 : Mth.clamp(1 - (age - Vault.RIDE) / RECOVER, 0, 1);
    }

    /** Degrees the spear points from level (0) to straight down (-90) and behind (past -90), to stay on its mark. */
    public static float pitch(int id, float partial) {
        Pole pole = POLES.get(id);
        Entity e = Minecraft.getInstance().level.getEntity(id);
        if (pole == null || e == null) return 0;
        Vec3 to = pole.at.subtract(e.getPosition(partial).add(0, 1.3, 0));
        float down = (float) Math.toDegrees(Math.atan2(to.y, to.dot(pole.way)));
        return Mth.clamp(down > 90 ? down - 360 : down, -125, 0);
    }
}
