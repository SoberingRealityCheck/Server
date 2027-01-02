package dev.elysium.striders.mixin;

import dev.elysium.striders.Giant;
import dev.elysium.striders.Sway;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The size of a strider, its seat, its long step, and the folding of its legs where the ceiling is low. Everything else it does is the game's. */
@Mixin(Strider.class)
abstract class StriderMixin extends Animal implements Giant {
    /** How far short of its full height it stands. Zero is right both before and after the constructor has run. */
    @Unique private float elysium$fold, elysium$foldO, elysium$foldTo;
    @Unique private float elysium$build;
    @Unique private Object elysium$gait;

    private StriderMixin(EntityType<? extends Animal> type, Level level) { super(type, level); }

    @Override public float elysium$height(float partial) { return STAND - Mth.lerp(partial, elysium$foldO, elysium$fold); }
    @Override public Object elysium$gait() { return elysium$gait; }
    @Override public void elysium$gait(Object gait) { elysium$gait = gait; }

    @Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
    private void elysium$size(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        cir.setReturnValue(Giant.size(Giant.build(this, isBaby()), STAND - elysium$fold));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium$stoop(CallbackInfo ci) {
        float build = Giant.build(this, isBaby());
        boolean ridden = isVehicle();
        elysium$foldO = elysium$fold;
        if (tickCount <= 1 || (tickCount + getId()) % (ridden ? 2 : 5) == 0) {
            Vec3 move = getDeltaMovement().multiply(1, 0, 1);
            Vec3 way = ridden ? Vec3.directionFromRotation(0, getYRot()) : move.length() > 0.02 ? move.normalize() : Vec3.ZERO;
            float over = ridden ? RIDER : 0;
            float room = Giant.room(this, getBbWidth(), LOW * build + over, STAND * build + over, way, way == Vec3.ZERO ? 0 : 4);
            elysium$foldTo = Mth.clamp(STAND - (room - over) / build, 0, STAND - LOW);
        }
        // Down quickly, up slowly.
        elysium$fold = tickCount <= 1 ? elysium$foldTo : elysium$foldTo > elysium$fold ? Math.min(elysium$foldTo, elysium$fold + 0.16f) : Math.max(elysium$foldTo, elysium$fold - 0.06f);
        if (elysium$fold != elysium$foldO || build != elysium$build) {
            elysium$build = build;
            refreshDimensions();
        }
    }

    /** The seat rides on the body: the client's gait says how the body sways. */
    @Inject(method = "getPassengerAttachmentPoint", at = @At("HEAD"), cancellable = true)
    private void elysium$seat(Entity passenger, EntityDimensions size, float scale, CallbackInfoReturnable<Vec3> cir) {
        Vec3 seat = super.getPassengerAttachmentPoint(passenger, size, scale);
        cir.setReturnValue(elysium$gait instanceof Sway sway ? seat.add(0, sway.lift() * scale, 0) : seat);
    }

    /** From so high up a rider is set down on the nearest safe ground within reach of the legs, before the game looks for a place of its own. */
    @Inject(method = "getDismountLocationForPassenger", at = @At("HEAD"), cancellable = true)
    private void elysium$setDown(LivingEntity rider, CallbackInfoReturnable<Vec3> cir) {
        Vec3 best = null;
        Pose how = null;
        double least = Double.MAX_VALUE;
        Vec3 look = Vec3.directionFromRotation(0, rider.getYRot());
        int reach = Mth.ceil(4 * Giant.build(this, isBaby()));
        BlockPos at = BlockPos.containing(getX(), getY() + 0.5, getZ());
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -3, -reach), at.offset(reach, 3, reach))) {
            double dx = p.getX() + 0.5 - getX(), dz = p.getZ() + 0.5 - getZ(), away = Math.sqrt(dx * dx + dz * dz);
            if (away > reach + 0.5) continue;
            double worse = away + Math.abs(p.getY() - getY()) * 1.5 - (dx * look.x + dz * look.z) * 0.35;
            if (worse >= least || level().getFluidState(p).is(FluidTags.LAVA)) continue;
            double floor = level().getBlockFloorHeight(p);
            if (!DismountHelper.isBlockFloorValid(floor)) continue;
            // Nothing that burns underfoot.
            BlockState under = level().getBlockState(floor > 0 ? p : p.below());
            if (under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || under.is(net.minecraft.tags.BlockTags.CAMPFIRES) || level().getBlockState(p).is(net.minecraft.tags.BlockTags.FIRE)) continue;
            Vec3 spot = Vec3.upFromBottomCenterOf(p, floor);
            for (Pose pose : rider.getDismountPoses()) {
                AABB box = rider.getLocalBoundsForPose(pose).move(spot);
                if (!DismountHelper.canDismountTo(level(), rider, box)) continue;
                best = spot;
                how = pose;
                least = worse;
                break;
            }
        }
        if (best == null) return;
        rider.setPose(how);
        cir.setReturnValue(best);
    }

    /** The client hears each foot come down instead. */
    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void elysium$quietSteps(BlockPos at, BlockState on, CallbackInfo ci) { ci.cancel(); }

    @Inject(method = "createAttributes", at = @At("RETURN"))
    private static void elysium$longStep(CallbackInfoReturnable<AttributeSupplier.Builder> cir) { cir.getReturnValue().add(Attributes.STEP_HEIGHT, STEP); }

    @Override public int getAmbientSoundInterval() { return 260; }

    /** A big chest carries: heard from 32 blocks. */
    @Override protected float getSoundVolume() { return 2; }
}
