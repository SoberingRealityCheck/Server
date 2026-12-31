package io.github.mortuusars.envelope.world.mail.delivery;

import com.google.common.base.Preconditions;
import com.mojang.serialization.Codec;
import io.github.mortuusars.envelope.Config;
import io.github.mortuusars.mortaar.util.Ticks;
import io.netty.buffer.ByteBuf;
import net.minecraft.SharedConstants;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

public record TravelDuration(int ticks) {
    public static final Codec<TravelDuration> CODEC =
          ExtraCodecs.POSITIVE_INT.xmap(TravelDuration::new, TravelDuration::ticks);

    public static final StreamCodec<ByteBuf, TravelDuration> STREAM_CODEC =
          ByteBufCodecs.INT.map(TravelDuration::new, TravelDuration::ticks);

    public static final TravelDuration DEFAULT = new TravelDuration(600); // 30 sec

    public TravelDuration {
        Preconditions.checkArgument(ticks > 0, "Duration must be larger than 0.");
    }

    public int seconds() {
        return ticks / SharedConstants.TICKS_PER_SECOND;
    }

    // --

    /** The travel speed at which the times in the config hold. */
    private static final double USUAL_SPEED = 25;

    /**
     * The square root makes the first kilometers count most, as with a bird that flies near its home and skips the empty middle.
     * No leg is longer than the longest trip in the config, whatever the courier's speed.
     */
    public static TravelDuration basedOnDistance(int distanceInBlocks, double travelSpeed) {
        double longest = Config.Server.DELIVERY_LONGEST_TRAVEL_MINUTES.get() * 60;
        double share = Math.sqrt(distanceInBlocks / (double) Config.Server.DELIVERY_LONGEST_TRAVEL_DISTANCE.get());
        double seconds = longest * Math.min(1, share * USUAL_SPEED / travelSpeed);
        return new TravelDuration(Math.max(1, (int) Ticks.fromSeconds(seconds)));
    }
}
