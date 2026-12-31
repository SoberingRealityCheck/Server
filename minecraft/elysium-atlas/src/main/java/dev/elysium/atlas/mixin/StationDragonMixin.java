package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.atlas.orbit.Station;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The dragon keeps to the air around the deck, and does not eat the station. */
@Mixin(EnderDragon.class)
public class StationDragonMixin {
    /** The lowest a flight path node may be: 73 in the game, over the deck here. */
    @ModifyExpressionValue(method = "findClosestNode()I", at = @At(value = "CONSTANT", args = "intValue=73"))
    private int elysium$flyAtTheDeck(int lowest) {
        return Station.fits(((EnderDragon) (Object) this).level()) ? Station.DECK + 20 : lowest;
    }

    @Inject(method = "checkWalls", at = @At("HEAD"), cancellable = true)
    private void elysium$keepStation(ServerLevel level, AABB box, CallbackInfoReturnable<Boolean> cir) {
        if (Station.fits(level) && Station.contains(box.getCenter().x, box.getCenter().y, box.getCenter().z))
            cir.setReturnValue(false);
    }
}
