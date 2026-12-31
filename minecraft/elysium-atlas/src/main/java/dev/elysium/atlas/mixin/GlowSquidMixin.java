package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.atlas.nether.Lethe;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Glow squids live in the River Lethe. Vanilla wants plain water, far below sea level and pitch dark; the stars in the bed light the river. */
@Mixin(GlowSquid.class)
abstract class GlowSquidMixin {
    @ModifyReturnValue(method = "checkGlowSquidSpawnRules", at = @At("RETURN"))
    private static boolean elysium$inTheLethe(boolean allowed, @Local(argsOnly = true) ServerLevelAccessor level, @Local(argsOnly = true) BlockPos pos) {
        return allowed || level.getBlockState(pos).is(Lethe.BLOCK);
    }
}
