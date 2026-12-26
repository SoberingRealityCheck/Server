package dev.elysium.daylight.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ecliptic Seasons gives each solar term a daylight length on a 24000 tick day (12000 at the
 * equinox) and uses it as-is on a longer day. Matcha Flavoured's day is 72000 ticks, so daylight
 * shrank to 10 of 60 minutes and the sun crossed the sky three times too fast. Scale the length
 * to the real day instead. Only the sun's own remapping is changed: other users of
 * SolarTerm.getDayTime() still see 24000 tick values.
 */
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.solar.SolarAngelHelper", remap = false)
public class SolarAngelHelperMixin {
    private static final String DAY_TIME =
            "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;getDayTime()I";

    /** Clock ticks to sun ticks: the three uses are today's, tomorrow's and the current term. */
    @ModifyExpressionValue(method = "getSolarAngelTime", at = @At(value = "INVOKE", target = DAY_TIME))
    private static int elysium$scaleDayTime(int dayTime, Holder<WorldClock> clock, long time, long period) {
        return (int) (dayTime * period / 24000L);
    }

    /** The inverse, for time markers (sleeping, waking, sieges). */
    @ModifyExpressionValue(method = "getDayTimeFromSolarAngelTime", at = @At(value = "INVOKE", target = DAY_TIME))
    private static int elysium$scaleMarkerDayTime(int dayTime, Holder<WorldClock> clock, int solarTime, int period,
            ResourceKey<ClockTimeMarker> marker) {
        return (int) ((long) dayTime * period / 24000L);
    }
}
