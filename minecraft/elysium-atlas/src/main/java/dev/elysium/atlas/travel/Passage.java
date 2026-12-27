package dev.elysium.atlas.travel;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.TeleportTransition;

/**
 * Long journeys to places that may not be made yet: gates, bonfires, the return bone, the fall from the End. A world whose
 * land comes slowly gives a {@link Keeper}, which keeps the traveller safe until the far side is ready; without one a
 * journey happens at once or not at all.
 */
public final class Passage {
    /** What a {@link Way} finds: the way open, shut for a reason (null to say nothing), or neither yet. */
    public record Look(TeleportTransition open, boolean shut, Component why) {
        public static final Look LATER = new Look(null, false, null);
        public static Look open(TeleportTransition to) { return new Look(to, false, null); }
        public static Look shut(Component why) { return new Look(null, true, why); }
    }

    /** Asked on the server thread, every tick until it is open or shut. Must never wait. */
    public interface Way { Look look(); }

    public interface Keeper {
        /** Keeps a traveller and all aboard until the way is open or shut. False if nobody aboard is a player who can be kept. */
        boolean hold(Entity traveller, ServerLevel to, Way way);
        boolean holds(Entity entity);
        /** Whether the land about a place can be stood on; asks for it if not, without waiting. */
        boolean ready(ServerLevel level, BlockPos pos);
    }

    private static volatile Keeper keeper;

    private Passage() {}

    public static void use(Keeper keeps) { keeper = keeps; }

    /** Goes now if the way is open, else is held until it is. False if it is shut, or not open yet with nobody to hold the traveller. */
    public static boolean go(Entity traveller, ServerLevel to, Way way) {
        Look look = way.look();
        if (look.open != null) return traveller.teleport(look.open) != null;
        if (look.shut) {
            if (look.why != null && traveller instanceof net.minecraft.server.level.ServerPlayer player) player.sendOverlayMessage(look.why);
            return false;
        }
        return hold(traveller, to, way);
    }

    public static boolean hold(Entity traveller, ServerLevel to, Way way) {
        Keeper k = keeper;
        return k != null && k.hold(traveller, to, way);
    }

    public static boolean holds(Entity entity) {
        Keeper k = keeper;
        return k != null && k.holds(entity);
    }

    /** Whether the land about a place is there. Always true without a keeper: asking for a block then makes it. */
    public static boolean ready(ServerLevel level, BlockPos pos) {
        Keeper k = keeper;
        return k == null || k.ready(level, pos);
    }
}
