package dev.elysium.earth.mixin.compat.seasons.world;

import dev.elysium.earth.compat.Ground;
import net.minecraft.advancements.predicates.MinMaxBounds;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.advancements.predicates.LocationPredicate$PositionPredicate")
abstract class HeightRangeMixin implements Ground.Heights {
    @Shadow @Final private MinMaxBounds.Doubles y;

    @Override public boolean elysium$real() { return y.bounds().min().filter(least -> least > Ground.ORDINARY_TOP).isPresent(); }
}
