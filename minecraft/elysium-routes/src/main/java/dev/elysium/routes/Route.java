package dev.elysium.routes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/** Points on a map, in the order they are to be passed. Never changed: an edit makes a new one. {@code land}: an airship comes down at the last of them. */
public record Route(List<Stop> stops, boolean patrol, int pace, boolean land) {
    /** Enough for a walk across a country, few enough to send often. */
    public static final int MOST = 64;
    public static final Route NONE = new Route(List.of(), false, 3);

    /** @param height what to fly at there; walkers have no use for it */
    public record Stop(int x, int z, int height) {
        public static final int GROUND = Integer.MIN_VALUE;
        static final Codec<Stop> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("x").forGetter(Stop::x), Codec.INT.fieldOf("z").forGetter(Stop::z),
                Codec.INT.optionalFieldOf("height", GROUND).forGetter(Stop::height)).apply(i, Stop::new));
        static final StreamCodec<ByteBuf, Stop> STREAM = StreamCodec.composite(ByteBufCodecs.INT, Stop::x, ByteBufCodecs.INT, Stop::z, ByteBufCodecs.INT, Stop::height, Stop::new);
        /** Nowhere outside the world. */
        public Stop {
            x = Mth.clamp(x, -29_999_000, 29_999_000);
            z = Mth.clamp(z, -29_999_000, 29_999_000);
        }
        public Stop(int x, int z) { this(x, z, GROUND); }
    }

    static final Codec<Route> CODEC = RecordCodecBuilder.create(i -> i.group(Stop.CODEC.listOf().fieldOf("stops").forGetter(Route::stops),
            Codec.BOOL.optionalFieldOf("patrol", false).forGetter(Route::patrol), Codec.INT.optionalFieldOf("pace", 3).forGetter(Route::pace), Codec.BOOL.optionalFieldOf("land", false).forGetter(Route::land)).apply(i, Route::new));
    public static final StreamCodec<ByteBuf, Route> STREAM = StreamCodec.composite(Stop.STREAM.apply(ByteBufCodecs.list(MOST)), Route::stops, ByteBufCodecs.BOOL, Route::patrol, ByteBufCodecs.VAR_INT, Route::pace, ByteBufCodecs.BOOL, Route::land, Route::new);

    public Route(List<Stop> stops, boolean patrol, int pace) { this(stops, patrol, pace, false); }
    public Route {
        stops = List.copyOf(stops.size() > MOST ? stops.subList(0, MOST) : stops);
        pace = Mth.clamp(pace, 1, 5);
    }

    /** The same number for the same route on every machine. */
    public int mark() {
        int n = pace * 4 + (land ? 2 : 0) + (patrol ? 1 : 0);
        for (Stop s : stops) n = ((n * 31 + s.x) * 31 + s.z) * 31 + s.height;
        return n;
    }

    public Route with(List<Stop> other) { return new Route(other, patrol, pace, land); }
    public Route add(int at, Stop stop) { List<Stop> all = new ArrayList<>(stops); all.add(at, stop); return with(all); }
    public Route move(int at, Stop stop) { List<Stop> all = new ArrayList<>(stops); all.set(at, stop); return with(all); }
    public Route drop(int at) { List<Stop> all = new ArrayList<>(stops); all.remove(at); return with(all); }
}
