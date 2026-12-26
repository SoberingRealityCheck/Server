package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Limits;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A rat's workplace and an ostrich's eggs are saved as packed positions, which only hold heights up to 2047: the
 * valley floor is about there. They are never far from the animal, so its own height tells which they meant.
 */
@Pseudo
@Mixin(targets = {
        "com.crispytwig.naturalist.world.entity.animal.rat.Rat",
        "com.crispytwig.naturalist.world.entity.animal.ostrich.Ostrich"}, remap = false)
abstract class SavedPlacesMixin {
    @WrapOperation(method = "name=/readAdditionalSaveData/", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;of(J)Lnet/minecraft/core/BlockPos;"))
    private BlockPos earth$eggs(long packed, Operation<BlockPos> original) { return earth$near(original.call(packed)); }

    /** The rat unpacks its place by a method reference, so catch it on the way in. */
    @ModifyArg(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lcom/crispytwig/naturalist/world/entity/animal/rat/Rat;setWorkstation(Lnet/minecraft/core/BlockPos;)V"))
    private BlockPos earth$workplace(BlockPos saved) { return earth$near(saved); }

    @Unique
    private BlockPos earth$near(BlockPos saved) {
        Entity self = (Entity) (Object) this;
        return Limits.cubic(self.level()) ? Limits.unwrap(saved, self.getY()) : saved;
    }
}
