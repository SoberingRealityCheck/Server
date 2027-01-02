package dev.elysium.mounts;

import dev.elysium.guide.Almanac;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * An elk. Wild ones keep away from anyone upright, and come to someone who holds out food. Fed enough by hand, and it takes
 * less in winter when grass is under snow, one lets itself be saddled. It is slower than a horse on the flat, but walks up
 * and down two-block steps and runs down what stands in its way.
 */
public class Elk extends AbstractHorse {
    private static final EntityDataAccessor<Boolean> BULL = SynchedEntityData.defineId(Elk.class, EntityDataSerializers.BOOLEAN);
    static final double SLOWEST = 0.155, FASTEST = 0.225;
    /** Ridden it steps over two blocks, and so over fences. Left alone it does not, or no paddock would hold one. */
    private static final double STEP_RIDDEN = 2.05, STEP = 1.1;

    public Elk(EntityType<? extends Elk> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return createBaseHorseAttributes().add(Attributes.MAX_HEALTH, 34).add(Attributes.MOVEMENT_SPEED, 0.19).add(Attributes.JUMP_STRENGTH, 0.62)
                .add(Attributes.STEP_HEIGHT, STEP).add(Attributes.SAFE_FALL_DISTANCE, 8);
    }

    @Override
    protected void randomizeAttributes(RandomSource r) {
        boolean bull = r.nextInt(4) == 0;
        entityData.set(BULL, bull);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((bull ? 34 : 28) + r.nextInt(6) + r.nextInt(6));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(SLOWEST + (FASTEST - SLOWEST) * (r.nextDouble() + r.nextDouble()) / 2);
        getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0.52 + r.nextDouble() * 0.2);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 2.1));
        goalSelector.addGoal(2, new TemptGoal(this, 0.9, i -> i.is(ElysiumMounts.ELK_FOOD), false));
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class, p -> true, 14, 1.4, 2, p -> !isTamed() && !p.isSpectator() && !p.isShiftKeyDown() && !offers((Player) p)));
        goalSelector.addGoal(4, new BreedGoal(this, 1, Elk.class));
        goalSelector.addGoal(5, new FollowParentGoal(this, 1.1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    private static boolean offers(Player p) { return p.getMainHandItem().is(ElysiumMounts.ELK_FOOD) || p.getOffhandItem().is(ElysiumMounts.ELK_FOOD); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(BULL, false);
    }

    /** How big it is drawn: no two the same, and bulls larger. */
    public float build() { return (isBull() ? 0.97f : 0.87f) + (getUUID().getLeastSignificantBits() & 63) / 63f * 0.08f; }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity rider, EntityDimensions size, float scale) {
        return super.getPassengerAttachmentPoint(rider, size, scale).add(0, (1.83 * build() - 1.72) * scale, 0);
    }

    /** Whether it has antlers. */
    public boolean isBull() { return entityData.get(BULL); }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putBoolean("Bull", isBull());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(BULL, in.getBooleanOr("Bull", false));
    }

    @Override
    public void tick() {
        double step = getControllingPassenger() instanceof Player ? STEP_RIDDEN : STEP;
        var has = getAttribute(Attributes.STEP_HEIGHT);
        if (has.getBaseValue() != step) has.setBaseValue(step);
        super.tick();
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isTamed() || isBaby()) return super.mobInteract(player, hand);
        ItemStack food = player.getItemInHand(hand);
        if (!food.is(ElysiumMounts.ELK_FOOD)) return InteractionResult.PASS;            // no breaking in: it is fed, not ridden, until it trusts
        if (level() instanceof ServerLevel level) {
            int trust = (food.is(Items.HAY_BLOCK) ? 24 : 8) + random.nextInt(food.is(Items.HAY_BLOCK) ? 24 : 12);
            if (Almanac.season(level).equals("winter")) trust *= 2;
            heal(2);
            food.consume(1, player);
            playSound(SoundEvents.HORSE_EAT, 0.8f, 0.8f + random.nextFloat() * 0.2f);
            if (modifyTemper(trust) >= getMaxTemper()) {
                tameWithName(player);
                setPersistenceRequired();
            } else level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY(0.9), getZ(), 1 + getTemper() / 20, 0.5, 0.3, 0.5, 0);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean isFood(ItemStack stack) { return stack.is(Items.GOLDEN_CARROT) || stack.is(Items.GOLDEN_APPLE); }
    @Override public boolean canMate(Animal other) { return other != this && other instanceof Elk e && e.isBull() != isBull() && canParent() && e.canParent(); }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
        Elk calf = ElysiumMounts.ELK.create(level, EntitySpawnReason.BREEDING);
        if (calf == null) return null;
        calf.entityData.set(BULL, random.nextBoolean());
        setOffspringAttributes(other, calf);
        var speed = calf.getAttribute(Attributes.MOVEMENT_SPEED);
        speed.setBaseValue(Math.clamp(speed.getBaseValue(), SLOWEST, FASTEST * 1.1));
        return calf;
    }

    @Override protected boolean canPerformRearing() { return false; }

    private static SoundEvent deer(String what) { return BuiltInRegistries.SOUND_EVENT.getValue(Identifier.fromNamespaceAndPath("naturalist", "entity.deer." + what)); }
    @Override protected SoundEvent getAmbientSound() { return deer(isBaby() ? "ambient_baby" : "ambient"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return deer(isBaby() ? "hurt_baby" : "hurt"); }
    @Override protected SoundEvent getDeathSound() { return deer(isBaby() ? "death_baby" : "death"); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.78f; }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        if (!state.liquid() && !level().isClientSide()) level().playSound(isSaddled() && getControllingPassenger() instanceof Player p ? p : null, getX(), getY(), getZ(), state.getSoundType().getStepSound(), getSoundSource(), 0.18f, 0.8f);
    }

    /** Swaps a deer that Naturalist painted as an elk for a real one, in place. */
    static void replace(Entity was, ServerLevel level) {
        if (!Painted.isElk(was)) return;
        level.getServer().execute(() -> {                               // not while the chunk is still handing out its animals
            if (was.isRemoved() || was.isVehicle() || was.isPassenger()) return;
            Elk elk = ElysiumMounts.ELK.create(level, EntitySpawnReason.CONVERSION);
            if (elk == null) return;
            elk.snapTo(was.getX(), was.getY(), was.getZ(), was.getYRot(), was.getXRot());
            elk.randomizeAttributes(elk.random);
            elk.setHealth(elk.getMaxHealth());
            if (was instanceof AgeableMob young) elk.setAge(young.getAge());
            if (was.hasCustomName()) { elk.setCustomName(was.getCustomName()); elk.setPersistenceRequired(); }
            was.discard();
            level.addFreshEntity(elk);
        });
    }
}
