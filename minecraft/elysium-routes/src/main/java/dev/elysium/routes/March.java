package dev.elysium.routes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** A walker's orders and how far it has got with them. Saved, so that it goes on after a restart. */
public final class March {
    /** What a table says of a walker. */
    public enum State { HALTED, WALKING, SEARCHING, BLOCKED, ARRIVED, PILOTED, PARKED, WAITING, LOST, LEARNING, CLIMBING, NO_HELM, LANDING, LANDED, NO_GROUND, DRIFTING, LIFTED }

    static final Codec<March> CODEC = RecordCodecBuilder.create(i -> i.group(Route.CODEC.fieldOf("route").forGetter(m -> m.route), Codec.INT.fieldOf("next").forGetter(m -> m.next),
            Codec.BOOL.fieldOf("going").forGetter(m -> m.going), Codec.BOOL.optionalFieldOf("arrived", false).forGetter(m -> m.arrived),
            Codec.INT.fieldOf("x").forGetter(m -> m.x), Codec.INT.optionalFieldOf("y", 64).forGetter(m -> m.y), Codec.INT.fieldOf("z").forGetter(m -> m.z),
            Codec.DOUBLE.optionalFieldOf("high", Double.NaN).forGetter(m -> m.high), Codec.BOOL.optionalFieldOf("lost", false).forGetter(m -> m.lost)).apply(i, March::new));

    Route route;
    /** The stop it is making for. */
    int next;
    boolean going, arrived;
    /** It was on its way and is no longer where it was last seen. */
    boolean lost;
    /** Where it was last seen, for tables while it is out of sight. */
    int x, y, z;
    /** Airships: the height it is kept at. Not a number while nobody has sent it anywhere, or after somebody took it over. */
    double high = Double.NaN;
    /** How often in a row its land was there without it. */
    int missed;
    /** Not saved. */
    State state = State.HALTED;

    March(Route route, int next, boolean going, boolean arrived, int x, int y, int z, double high, boolean lost) {
        this.route = route;
        this.next = Math.clamp(next, 0, Math.max(0, route.stops().size() - 1));
        this.going = going;
        this.arrived = arrived;
        this.x = x;
        this.y = y;
        this.z = z;
        this.high = high;
        this.lost = lost;
    }

    /** New lines on the map. A walker under way keeps making for the stop it had, if that is still there. */
    void redraw(Route with) {
        if (!route.stops().isEmpty() && !with.stops().equals(route.stops())) {
            int same = with.stops().indexOf(route.stops().get(next));
            // One put in just before the stop it is making for comes first.
            if (same == next + 1 && with.stops().size() == route.stops().size() + 1) same = next;
            next = same >= 0 ? same : Math.clamp(next, 0, Math.max(0, with.stops().size() - 1));
            // More drawn on past the end: there is somewhere to go again.
            if (arrived && with.stops().size() > next + 1) next++;
            arrived = false;
        }
        route = with;
        if (with.stops().isEmpty()) { next = 0; going = false; }
    }

    /** On to the stop after this one; at the last, back to the first on patrol, and otherwise done. */
    void passed() {
        if (next + 1 < route.stops().size()) next++;
        else if (route.patrol() && route.stops().size() > 1) next = 0;
        else { going = false; arrived = true; }
    }
}
