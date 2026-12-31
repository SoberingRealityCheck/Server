package dev.elysium.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** A halberd's sweep: crouch and strike, once it has recharged. Client and server each keep the time, so the bar and the blow agree. */
public final class Sweep {
    /** Ticks from one sweep to the next. */
    public static final int RECHARGE = 120;
    /** Of the stab's damage. */
    public static final float SHARE = 2 / 3F;
    /** The server's clock may run this far behind the client's. */
    private static final int SLACK = 10;

    private static final Map<UUID, Long> CLIENT = new HashMap<>(), SERVER = new HashMap<>();

    private Sweep() {}

    /** Whether a blow now would be a sweep. */
    public static boolean next(Player p) {
        return p.isShiftKeyDown() && Spears.halberd(p.getMainHandItem()) && ready(p);
    }

    public static boolean ready(Player p) {
        return since(p) >= RECHARGE - (p.level().isClientSide() ? 0 : SLACK);
    }

    /** 0 just after a sweep, 1 when the next is ready. */
    public static float charge(Player p, float partial) {
        return Mth.clamp((since(p) + partial) / RECHARGE, 0, 1);
    }

    public static void spend(Player p) { times(p).put(p.getUUID(), p.level().getGameTime()); }

    /** This very tick's blow is the sweep. */
    public static boolean striking(Player p) { return Spears.halberd(p.getMainHandItem()) && since(p) == 0; }

    public static void forgetClient() { CLIENT.clear(); }
    static void forgetServer(UUID who) { SERVER.remove(who); }

    private static long since(Player p) {
        Long last = times(p).get(p.getUUID());
        long gone = last == null ? RECHARGE : p.level().getGameTime() - last;
        return gone < 0 ? RECHARGE : gone;
    }

    private static Map<UUID, Long> times(Player p) { return p.level().isClientSide() ? CLIENT : SERVER; }
}
