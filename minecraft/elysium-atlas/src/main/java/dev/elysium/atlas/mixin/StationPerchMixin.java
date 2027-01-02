package dev.elysium.atlas.mixin;

import dev.elysium.atlas.orbit.Station;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonPhaseInstance;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonLandingApproachPhase;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Among the deck's spires the dragon can circle for minutes on its way in to perch. After half a minute it stops
 * looking for the way round and comes straight down.
 */
@Mixin(DragonLandingApproachPhase.class)
public abstract class StationPerchMixin extends AbstractDragonPhaseInstance {
    @Unique private int elysium$circling;

    private StationPerchMixin(EnderDragon dragon) { super(dragon); }

    @Inject(method = "begin", at = @At("HEAD"))
    private void elysium$restart(CallbackInfo ci) { elysium$circling = 0; }

    @Inject(method = "doServerTick", at = @At("TAIL"))
    private void elysium$comeDown(ServerLevel level, CallbackInfo ci) {
        if (Station.fits(level) && ++elysium$circling > 600) dragon.getPhaseManager().setPhase(EnderDragonPhase.LANDING);
    }
}
