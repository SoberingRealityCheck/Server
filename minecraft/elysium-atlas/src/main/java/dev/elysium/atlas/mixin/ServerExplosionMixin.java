package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.atlas.nether.IceLineFeature;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** No explosion breaks the frozen line in the Nether: a ghast shooting at someone on it must not cut the route for good. */
@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {
    @Shadow @Final private ServerLevel level;

    @ModifyReturnValue(method = "calculateExplodedPositions", at = @At("RETURN"))
    private List<BlockPos> elysium$keepIceLine(List<BlockPos> blown) {
        return IceLineFeature.spare(level, blown);
    }
}
