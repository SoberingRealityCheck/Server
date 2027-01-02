package dev.elysium.striders.mixin;

import dev.elysium.striders.ElysiumStriders;
import dev.elysium.striders.Finery;
import dev.elysium.striders.Giant;
import dev.elysium.striders.Sway;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The size of a strider, its seat, its long step, and the folding of its legs where the ceiling is low. Everything else it does is the game's. */
@Mixin(Strider.class)
abstract class StriderMixin extends Animal implements Giant {
    /** How far short of its full height it stands. Zero is right both before and after the constructor has run. */
    @Unique private float elysium$fold, elysium$foldO, elysium$foldTo;
    @Unique private float elysium$build;
    @Unique private Object elysium$gait;
    @Unique private static final EntityDataAccessor<Integer> elysium$STATE = SynchedEntityData.defineId(Strider.class, EntityDataSerializers.INT);
    @Unique private static final EntityDataAccessor<String> elysium$FINERY = SynchedEntityData.defineId(Strider.class, EntityDataSerializers.STRING);
    /** Ticks it takes to cool, and to climb from the foot of the chains. */
    @Unique private static final int elysium$COOLING = 50, elysium$CLIMB = 32;
    /** Ticks left; the side of the animal the rider came up, 1 for its left. */
    @Unique private int elysium$cooling, elysium$climbing, elysium$side = 1, elysium$was = -1, elysium$settled = 30;
    @Unique private float elysium$from;
    @Unique private Finery elysium$finery;
    @Unique private String elysium$fineryText;

    private StriderMixin(EntityType<? extends Animal> type, Level level) { super(type, level); }

    @Override public float elysium$height(float partial) { return STAND - Mth.lerp(partial, elysium$foldO, elysium$fold); }
    @Override public Object elysium$gait() { return elysium$gait; }
    @Override public void elysium$gait(Object gait) { elysium$gait = gait; }

    @Override public int elysium$state() { return entityData.get(elysium$STATE); }
    @Override public float elysium$cooled(float partial) { return elysium$state() == MOLTEN ? 0 : 1 - Mth.clamp((elysium$cooling - partial) / elysium$COOLING, 0, 1); }
    @Override public float elysium$climbed(float partial) { return elysium$climbing <= 0 ? 1 : 1 - Mth.clamp((elysium$climbing - partial) / elysium$CLIMB, 0, 1); }

    @Override
    public Finery elysium$finery() {
        String text = entityData.get(elysium$FINERY);
        if (!text.equals(elysium$fineryText)) { elysium$finery = Finery.read(text); elysium$fineryText = text; }
        return elysium$finery;
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void elysium$define(SynchedEntityData.Builder data, CallbackInfo ci) { data.define(elysium$STATE, MOLTEN); data.define(elysium$FINERY, ""); }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("elysium_state", elysium$state());
        out.putString("elysium_finery", entityData.get(elysium$FINERY));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(elysium$STATE, Mth.clamp(in.getIntOr("elysium_state", MOLTEN), MOLTEN, CHARMED));
        entityData.set(elysium$FINERY, in.getStringOr("elysium_finery", ""));
    }

    /** The charm cools it. Molten it takes no saddle and nobody on its back; cooled, its horns can be dressed and shears undress them. */
    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void elysium$handle(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        ItemStack held = player.getItemInHand(hand);
        ServerLevel server = level() instanceof ServerLevel l ? l : null;
        if (held.is(ElysiumStriders.CHARM) && elysium$state() != CHARMED) {
            if (server != null) {
                boolean molten = elysium$state() == MOLTEN;
                held.consume(1, player);
                entityData.set(elysium$STATE, CHARMED);
                setPersistenceRequired();
                getNavigation().stop();
                playSound(molten ? ElysiumStriders.QUENCH : ElysiumStriders.DRESS, 2, 1 / Mth.sqrt(Giant.build(this, isBaby())));
                if (molten) {
                    float w = getBbWidth(), h = getBbHeight();
                    server.sendParticles(ParticleTypes.CLOUD, getX(), getY() + h * 0.75, getZ(), 90, w * 0.7, h * 0.14, w * 0.7, 0.06);
                    server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + h * 0.6, getZ(), 40, w * 0.7, h * 0.15, w * 0.7, 0.03);
                }
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        } else if (elysium$state() == MOLTEN) {
            if (!isEquippableInSlot(held, EquipmentSlot.SADDLE)) return;
            // Too hot to put anything on.
            if (server != null) {
                playSound(ElysiumStriders.HISS, 1, 1);
                Vec3 at = player.getEyePosition().add(player.getLookAngle());
                server.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 12, 0.15, 0.15, 0.15, 0.02);
                server.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 16, 0.2, 0.2, 0.2, 0.02);
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        } else if (!isBaby() && !elysium$finery().empty() && held.is(Items.SHEARS) && !isVehicle()) {
            if (server != null) {
                Finery f = elysium$finery();
                spawnAtLocation(server, f.last(), player.getEyeHeight());
                entityData.set(elysium$FINERY, f.less().write());
                held.hurtAndBreak(1, player, hand.asEquipmentSlot());
                playSound(SoundEvents.SHEARS_SNIP, 1, 1);
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        } else if (!isBaby() && elysium$finery().with(held) instanceof Finery more) {
            if (server != null) {
                entityData.set(elysium$FINERY, more.write());
                held.consume(1, player);
                setPersistenceRequired();
                playSound(ElysiumStriders.DRESS, 1, 1);
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        super.dropCustomDeathLoot(level, source, byPlayer);
        for (ItemStack s : elysium$finery().items()) spawnAtLocation(level, s);
        if (elysium$state() == CHARMED) spawnAtLocation(level, ElysiumStriders.CHARM);
    }

    /** The calf of two calm ones is born calm. */
    @Inject(method = "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/monster/Strider;", at = @At("RETURN"))
    private void elysium$calf(ServerLevel level, AgeableMob mate, CallbackInfoReturnable<Strider> cir) {
        if (cir.getReturnValue() != null && elysium$state() != MOLTEN && mate instanceof Giant g && g.elysium$state() != MOLTEN) cir.getReturnValue().getEntityData().set(elysium$STATE, CALM);
    }

    /** A player gets on at the foot of the chains, on the side they stood at, and climbs. */
    @Override
    protected void addPassenger(Entity rider) {
        super.addPassenger(rider);
        if (!(rider instanceof Player) || tickCount < 2 || getPassengers().size() > 1) return;
        double a = yBodyRot * Mth.DEG_TO_RAD;
        elysium$side = (rider.getX() - getX()) * Math.cos(a) + (rider.getZ() - getZ()) * Math.sin(a) >= 0 ? 1 : -1;
        elysium$climbing = Math.round(elysium$CLIMB * elysium$height(1) / STAND);
    }

    /** It stands as it stood while somebody is on the chains, then comes round to where they look instead of whipping there. */
    @Inject(method = "tickRidden", at = @At("HEAD"), cancellable = true)
    private void elysium$hold(Player rider, Vec3 input, CallbackInfo ci) {
        if (elysium$climbing > 0) { elysium$settled = 0; ci.cancel(); return; }
        elysium$from = getYRot();
    }

    @Inject(method = "tickRidden", at = @At("TAIL"))
    private void elysium$comeRound(Player rider, Vec3 input, CallbackInfo ci) {
        if (elysium$settled >= 30) return;
        float yaw = Mth.approachDegrees(elysium$from, rider.getYRot(), 3 + elysium$settled++ * 0.8f);
        setYRot(yaw);
        yRotO = yBodyRot = yHeadRot = yaw;
    }

    /** It waits while somebody is on the chains. */
    @Inject(method = "getRiddenInput", at = @At("HEAD"), cancellable = true)
    private void elysium$wait(Player rider, Vec3 input, CallbackInfoReturnable<Vec3> cir) { if (elysium$climbing > 0) cir.setReturnValue(Vec3.ZERO); }

    @Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
    private void elysium$size(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        cir.setReturnValue(Giant.size(Giant.build(this, isBaby()), STAND - elysium$fold));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium$stoop(CallbackInfo ci) {
        float build = Giant.build(this, isBaby());
        boolean ridden = isVehicle();
        elysium$foldO = elysium$fold;
        int state = elysium$state();
        // One that came with a saddle on was calmed by somebody before.
        if (state == MOLTEN && isSaddled() && !level().isClientSide()) entityData.set(elysium$STATE, state = CALM);
        if (elysium$cooling > 0) elysium$cooling--;
        if (elysium$was == MOLTEN && state != MOLTEN) elysium$cooling = elysium$COOLING;
        elysium$was = state;
        if (elysium$climbing > 0) {
            elysium$climbing = isVehicle() ? elysium$climbing - 1 : 0;
            // A rattle for every hold.
            if (!level().isClientSide() && elysium$climbing % 5 == 2) playSound(ElysiumStriders.CLIMB, 1, 0.8f + random.nextFloat() * 0.3f);
        }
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
        if (elysium$gait instanceof Sway sway) seat = seat.add(0, sway.lift() * scale, 0);
        if (elysium$climbing > 0) {
            // Up the chains hand over hand, then over the edge into the saddle.
            float build = Giant.build(this, isBaby()), t = elysium$climbed(0), up = Math.min(1, t / 0.8f), over = Math.max(0, (t - 0.8f) / 0.2f);
            double hand = Math.floor(up * 5) / 5 + Math.pow(up * 5 % 1, 0.6) / 5;
            // The climber's feet hang below this point: they start clear of the lava the animal wades in.
            double foot = Math.max(0.5 * build, getFluidHeight(FluidTags.LAVA) + passenger.getVehicleAttachmentPoint(this).y + 0.4), top = Math.max(seat.y - 0.9 * build, foot);
            Vec3 chain = new Vec3(elysium$side * 1.35 * build, Mth.lerp(up >= 1 ? 1 : hand, foot, top), 0.1 * build).yRot(-yBodyRot * Mth.DEG_TO_RAD);
            over = over * over * (3 - 2 * over);
            seat = chain.lerp(seat, over).add(0, Math.sin(over * Math.PI) * 0.5, 0);
        }
        cir.setReturnValue(seat);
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
    private static void elysium$longStep(CallbackInfoReturnable<AttributeSupplier.Builder> cir) { cir.getReturnValue().add(Attributes.STEP_HEIGHT, STEP).add(Attributes.TEMPT_RANGE, 24); }

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void elysium$voice(CallbackInfoReturnable<SoundEvent> cir) { cir.setReturnValue(elysium$state() == MOLTEN ? ElysiumStriders.SEETHE : ElysiumStriders.HUM); }

    /** The chirps of the small strider, following somebody or running away. */
    @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/monster/Strider;makeSound(Lnet/minecraft/sounds/SoundEvent;)V"))
    private SoundEvent elysium$callBack(SoundEvent old) { return old == SoundEvents.STRIDER_HAPPY ? getAmbientSound() : ElysiumStriders.HURT; }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void elysium$hurt(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) { cir.setReturnValue(ElysiumStriders.HURT); }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void elysium$last(CallbackInfoReturnable<SoundEvent> cir) { cir.setReturnValue(ElysiumStriders.DEATH); }

    @Override public int getAmbientSoundInterval() { return 260; }

    /** A big chest carries: heard from 32 blocks. */
    @Override protected float getSoundVolume() { return 2; }
}
