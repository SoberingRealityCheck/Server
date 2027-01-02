package dev.elysium.mounts.mixin;

import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.Reins;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Steering (Reins) and saddlebags. Donkeys, mules and llamas keep the chest the game gives them. */
@Mixin(AbstractHorse.class)
abstract class AbstractHorseMixin extends Animal {
    @Shadow protected SimpleContainer inventory;
    @Shadow public abstract boolean isTamed();

    private AbstractHorseMixin(EntityType<? extends Animal> type, Level level) { super(type, level); }

    private AbstractHorse self() { return (AbstractHorse) (Object) this; }

    private Reins held(LivingEntity rider) {
        Reins r = Reins.HELD[0];
        return r != null && rider instanceof Player p && r.holds(self(), p) ? r : null;
    }

    @Inject(method = "getRiddenInput", at = @At("RETURN"), cancellable = true)
    private void elysium$input(Player rider, Vec3 input, CallbackInfoReturnable<Vec3> cir) {
        Reins r = held(rider);
        if (r != null) cir.setReturnValue(r.input(self(), rider, cir.getReturnValue()));
    }

    @Inject(method = "getRiddenRotation", at = @At("RETURN"), cancellable = true)
    private void elysium$rotation(LivingEntity rider, CallbackInfoReturnable<Vec2> cir) {
        Reins r = held(rider);
        if (r != null) cir.setReturnValue(r.rotation(self(), (Player) rider, cir.getReturnValue()));
    }

    @Inject(method = "getRiddenSpeed", at = @At("RETURN"), cancellable = true)
    private void elysium$speed(Player rider, CallbackInfoReturnable<Float> cir) {
        Reins r = held(rider);
        if (r != null) cir.setReturnValue(r.speed(self(), rider, cir.getReturnValue()));
    }

    /**
     * Wave Rider: water bears it while it keeps moving. One that has sunk swims up first (Rider). Only the rider's own game says so,
     * because that is what moves it: were the server to hold the surface solid as well, it would throw back a horse that is sinking.
     */
    @Override
    public boolean canStandOnFluid(net.minecraft.world.level.material.FluidState fluid) {
        if (super.canStandOnFluid(fluid)) return true;
        return isVehicle() && fluid.is(net.minecraft.tags.FluidTags.WATER) && getFluidHeight(net.minecraft.tags.FluidTags.WATER) < 0.3
                && level().isClientSide() && getDeltaMovement().horizontalDistance() > 0.06
                && dev.elysium.mounts.Prayers.has(self(), dev.elysium.mounts.Prayers.WAVE_RIDER);
    }

    /** Where its hooves find the surface; the game asks for it only where the test above holds. */
    @Override
    public net.minecraft.world.phys.shapes.VoxelShape getLiquidCollisionShape() {
        return dev.elysium.mounts.Prayers.has(self(), dev.elysium.mounts.Prayers.WAVE_RIDER)
                ? net.minecraft.world.phys.shapes.Shapes.box(0, 0, 0, 1, 0.875, 1) : super.getLiquidCollisionShape();
    }

    /**
     * The game's legs go no faster from a trot up. These keep quickening, and are set to the strides a horse makes at each pace: about 1.3 a
     * second at a walk, 2 at a canter and 2.6 at a gallop.
     */
    @Override
    protected void updateWalkAnimation(float gone) {
        if (isBaby()) { super.updateWalkAnimation(gone); return; }
        float legs = gone < 0.15f ? gone / 0.15f * 0.58f : gone < 0.5f ? net.minecraft.util.Mth.lerp((gone - 0.15f) / 0.35f, 0.58f, 0.95f)
                : Math.min(1.4f, 0.95f + (gone - 0.5f) * 1.05f);
        walkAnimation.update(legs, 0.4f, 1);
    }

    /** Whoever rides it makes the beats for themselves (Gait), in time with the legs they see. Everyone else hears the game's. */
    @org.spongepowered.asm.mixin.injection.Redirect(method = {"playStepSound", "playGallopSound"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/equine/AbstractHorse;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V"))
    private void elysium$beats(AbstractHorse m, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        Player rider = m.getControllingPassenger() instanceof Player p && m.isSaddled() && !(m instanceof net.minecraft.world.entity.animal.camel.Camel) ? p : null;
        if (!m.isSilent() && !m.level().isClientSide()) m.level().playSound(rider, m.getX(), m.getY(), m.getZ(), sound, m.getSoundSource(), volume, pitch);
    }

    // ---- saddlebags: three columns, where a donkey's chest has five. The room is always there, and the slots for it only with bags on (TackSlots),
    // so that putting them on or off in the animal's inventory leaves it open.

    @Inject(method = "getInventoryColumns", at = @At("HEAD"), cancellable = true)
    private void elysium$columns(CallbackInfoReturnable<Integer> cir) { if (ElysiumMounts.takesBags(this)) cir.setReturnValue(3); }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void elysium$pack(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(ElysiumMounts.SADDLEBAGS) || !ElysiumMounts.takesBags(this) || !isTamed() || isBaby() || isVehicle() || ElysiumMounts.hasBags(self())) return;
        if (!level().isClientSide()) {
            ((AttachmentTarget) this).setAttached(ElysiumMounts.BAGS, true);
            stack.consume(1, player);
            playSound(SoundEvents.DONKEY_CHEST, 1, 1.1f);
        }
        cir.setReturnValue(InteractionResult.SUCCESS);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void elysium$save(ValueOutput out, CallbackInfo ci) {
        if (!ElysiumMounts.hasBags(self())) return;
        out.putBoolean("ElysiumBags", true);
        var list = out.list("ElysiumBagItems", ItemStackWithSlot.CODEC);
        for (int i = 0; i < inventory.getContainerSize(); i++)
            if (!inventory.getItem(i).isEmpty()) list.add(new ItemStackWithSlot(i, inventory.getItem(i)));
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void elysium$load(ValueInput in, CallbackInfo ci) {
        if (!ElysiumMounts.takesBags(this) || !in.getBooleanOr("ElysiumBags", false)) return;
        ((AttachmentTarget) this).setAttached(ElysiumMounts.BAGS, true);
        for (ItemStackWithSlot s : in.listOrEmpty("ElysiumBagItems", ItemStackWithSlot.CODEC))
            if (s.isValidInContainer(inventory.getContainerSize())) inventory.setItem(s.slot(), s.stack());
    }

    /** The game drops what is in them; the bags themselves are ours to drop. */
    @Inject(method = "dropEquipment", at = @At("TAIL"))
    private void elysium$drop(ServerLevel level, CallbackInfo ci) {
        if (!ElysiumMounts.hasBags(self())) return;
        ((AttachmentTarget) this).removeAttached(ElysiumMounts.BAGS);
        spawnAtLocation(level, new ItemStack(ElysiumMounts.SADDLEBAGS));
    }
}
