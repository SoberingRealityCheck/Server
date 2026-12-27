package dev.elysium.atlas.mixin;

import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Fewer puffs, so the sky shows between them: vanilla sends some on 11 ticks in 100. */
@Mixin(CampfireBlockEntity.class)
public abstract class CampfireSmokeAmountMixin {
    @ModifyConstant(method = "particleTick", constant = @Constant(floatValue = 0.11F))
    private static float elysium$thinner(float chance) {
        return 0.045F;
    }
}
