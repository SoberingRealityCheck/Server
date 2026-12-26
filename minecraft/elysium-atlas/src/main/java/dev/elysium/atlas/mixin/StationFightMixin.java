package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.atlas.orbit.Station;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The dragon appears above the deck and its gateways open level with it. */
@Mixin(EnderDragonFight.class)
public class StationFightMixin {
    @Shadow private ServerLevel level;

    /** The fight only counts players within 192 of y 128, which would leave out everyone on the deck. */
    @ModifyExpressionValue(method = "init", at = @At(value = "CONSTANT", args = "intValue=128"))
    private int elysium$watchTheDeck(int y, ServerLevel end) {
        return Station.fits(end) ? Station.DECK : y;
    }

    @ModifyExpressionValue(method = "createNewDragon", at = @At(value = "CONSTANT", args = "intValue=128"))
    private int elysium$dragonAboveDeck(int y) {
        return Station.fits(level) ? Station.DECK + 60 : y;
    }

    @ModifyExpressionValue(method = "spawnNewGateway()V", at = @At(value = "CONSTANT", args = "intValue=75"))
    private int elysium$gatewaysAtDeck(int y) {
        return Station.fits(level) ? Station.DECK + 4 : y;
    }
}
