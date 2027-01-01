package dev.elysium.forage.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.elysium.forage.Thorns;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wilder Wild's prickly pear, by our rules (Thorns). Items on the ground are left to it. */
@Pseudo
@Mixin(targets = "net.frozenblock.wilderwild.block.PricklyPearCactusBlock")
abstract class PricklyPearMixin {
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void elysium$touch(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise, CallbackInfo ci) {
        if (entity instanceof net.minecraft.world.entity.item.ItemEntity) return;
        Thorns.touch(state, pos, entity, level.damageSources().cactus());
        ci.cancel();
    }

    @WrapWithCondition(method = "onPlayerPick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private static boolean elysium$pick(Player picker, DamageSource source, float amount) { return Thorns.pricks(picker); }
}
