package dev.elysium.combat.mixin;

import dev.elysium.combat.Spears;
import dev.elysium.combat.client.Aim;
import dev.elysium.combat.client.QueuedJab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin implements QueuedJab {
    /** A click this many ticks before the spear is ready still counts. */
    @Unique private static final int EARLY = 6;

    @Shadow public HitResult hitResult;
    @Shadow public LocalPlayer player;
    @Shadow public MultiPlayerGameMode gameMode;
    @Shadow private boolean startAttack() { throw new AssertionError(); }

    @Unique private HitResult elysium$plant;
    @Unique private boolean elysium$struckThrough;
    @Unique private ItemStack elysium$early;

    /** A blow aimed at a mob behind a plant lands on the mob. Only this click: using and digging still see the plant. */
    @Inject(method = "startAttack", at = @At("HEAD"))
    private void elysium$through(CallbackInfoReturnable<Boolean> cir) {
        elysium$plant = null;
        if (player == null) return;
        ItemStack held = player.getMainHandItem();
        if (Spears.is(held)) {
            elysium$early = player.cannotAttackWithItem(held, 0) && !player.cannotAttackWithItem(held, EARLY) ? held : null;
            return;
        }
        EntityHitResult mob = Aim.behindPlants((Minecraft) (Object) this);
        if (mob == null) return;
        elysium$plant = hitResult;
        hitResult = mob;
        elysium$struckThrough = true;
    }

    @Inject(method = "startAttack", at = @At("RETURN"))
    private void elysium$after(CallbackInfoReturnable<Boolean> cir) {
        if (elysium$plant != null) hitResult = elysium$plant;
        elysium$plant = null;
    }

    /** Still holding the button after such a blow doesn't then cut the plant. */
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void elysium$spare(boolean down, CallbackInfo ci) {
        if (!down) elysium$struckThrough = false;
        else if (elysium$struckThrough) {
            gameMode.stopDestroyBlock();
            ci.cancel();
        }
    }

    @Override
    public void elysium$tickJab() {
        if (elysium$early == null) return;
        if (player == null || player.getMainHandItem() != elysium$early || player.isUsingItem() || ((Minecraft) (Object) this).gui.screen() != null) {
            elysium$early = null;
        } else if (!player.cannotAttackWithItem(elysium$early, 0)) {
            elysium$early = null;
            startAttack();
        }
    }
}
