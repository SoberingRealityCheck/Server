package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A repair mite. It harms nobody and runs from people, and mends any damaged machine it can reach with its torch, so
 * a fight goes badly while they are about. Given a copper ingot it works for whoever gave it, for a while: it follows
 * them and mends what they wear and carry, and their machines.
 */
public class Mite extends PathfinderMob implements Seeded {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Mite.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WELDING = SynchedEntityData.defineId(Mite.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HIRED = SynchedEntityData.defineId(Mite.class, EntityDataSerializers.BOOLEAN);

    /** Health a second one mite gives back, how far its torch throws, and how far off it notices damage. */
    private static final float MENDS = 0.8f;
    private static final double TORCH = 6, NOTICES = 24;
    /** What a copper ingot buys: ten minutes, at most three ingots' worth, and one point of wear every this many ticks. */
    private static final int WAGE = 20 * 60 * 10, WEAR = 12;

    BlockPos post;
    private int slot;
    private UUID owner;
    private long until;
    private LivingEntity patient;

    // Client only.
    private Stance stance;

    public Mite(EntityType<? extends Mite> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 5).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.FOLLOW_RANGE, NOTICES);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.5));
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, 6, 1.1, 1.4, who -> patient == null && !hired()));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override public boolean canUse() { return patient == null && !hired() && super.canUse(); }
        });
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, random.nextInt());
        b.define(WELDING, -1);
        b.define(HIRED, false);
    }

    @Override public int look() { return entityData.get(LOOK); }
    public int welding() { return entityData.get(WELDING); }
    public boolean hired() { return entityData.get(HIRED); }

    void guard(BlockPos post, int slot) {
        this.post = post;
        this.slot = slot;
        setPersistenceRequired();
    }

    @Override
    public void remove(RemovalReason why) {
        if (why.shouldDestroy() && !isRemoved()) Garrison.gone(level(), post, slot);
        super.remove(why);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("look", look());
        out.putInt("slot", slot);
        if (post != null) out.store("post", BlockPos.CODEC, post);
        if (owner != null) {
            out.store("owner", UUIDUtil.CODEC, owner);
            out.putLong("until", until);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("look", look()));
        slot = in.getIntOr("slot", 0);
        post = in.read("post", BlockPos.CODEC).orElse(null);
        owner = in.read("owner", UUIDUtil.CODEC).orElse(null);
        until = in.getLongOr("until", 0);
        entityData.set(HIRED, owner != null);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(Items.COPPER_INGOT)) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel level) {
            long now = level.getGameTime();
            until = Math.min(now + WAGE * 3L, (player.getUUID().equals(owner) ? Math.max(until, now) : now) + WAGE);
            owner = player.getUUID();
            Garrison.gone(level, post, slot);                       // it has left its machines for good
            post = null;
            patient = null;
            entityData.set(HIRED, true);
            setPersistenceRequired();
            held.consume(1, player);
            level.sendParticles(ParticleTypes.WAX_ON, getX(), getY() + 0.4, getZ(), 8, 0.25, 0.2, 0.25, 0);
            playSound(ElysiumRobots.CHIRP, 1, 1.25f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        Player boss = owner == null ? null : level.getPlayerByUUID(owner);
        if (owner != null && level.getGameTime() > until) {
            owner = null;
            boss = null;
            entityData.set(HIRED, false);
            playSound(ElysiumRobots.CHIRP, 1, 0.7f);
        }
        if (tickCount % 10 == 0) patient = look(level, boss);
        Vec3 torch = position().add(0, 0.35, 0);
        boolean at = false;
        if (patient != null && patient.isAlive()) {
            Vec3 spot = patient.getBoundingBox().getCenter();
            at = patient.getBoundingBox().distanceToSqr(torch) < TORCH * TORCH && hasLineOfSight(patient);
            if (patient.getBoundingBox().distanceToSqr(torch) > 4) {
                if (tickCount % 10 == 0) getNavigation().moveTo(patient, 1.2);
            } else getNavigation().stop();
            getLookControl().setLookAt(spot);
            if (at && tickCount % 10 == 0) {
                patient.heal(MENDS / 2);
                weld(level, patient);
            }
        } else if (boss != null && !boss.isSpectator()) {
            double far = distanceTo(boss);
            if (far > 24 && boss.onGround()) teleportTo(boss.getX(), boss.getY(), boss.getZ());
            else if (far > 3.5 && tickCount % 10 == 0) getNavigation().moveTo(boss, 1.25);
            if (far < 5 && tickCount % WEAR == 0) {
                ItemStack worn = worst(boss);
                if (worn != null) {
                    worn.setDamageValue(worn.getDamageValue() - 1);
                    weld(level, boss);
                    entityData.set(WELDING, boss.getId());
                    return;
                }
            } else if (far < 5 && worst(boss) != null) return;       // between two touches of the torch
        }
        entityData.set(WELDING, at ? patient.getId() : -1);
    }

    /** The most worn of what somebody wears and holds. */
    private static ItemStack worst(Player p) {
        ItemStack worst = null;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack s = p.getItemBySlot(slot);
            if (s.isDamageableItem() && s.isDamaged() && (worst == null || share(s) > share(worst))) worst = s;
        }
        return worst;
    }

    private static float share(ItemStack s) { return s.getDamageValue() / (float) s.getMaxDamage(); }

    /** The nearest damaged machine on its side: the enemy ones, or while it is hired the ones that are not. */
    private LivingEntity look(ServerLevel level, Player boss) {
        LivingEntity best = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(NOTICES, 10, NOTICES),
                e -> e != this && e.isAlive() && Machine.is(e, Machine.MACHINES) && e.getHealth() < e.getMaxHealth()
                        && (e instanceof Mite || Machine.is(e, Machine.ROBOTS) != hired()))) {
            if (boss != null && e.distanceToSqr(boss) > 256) continue;
            if (best == null || distanceToSqr(e) < distanceToSqr(best)) best = e;
        }
        return best;
    }

    private void weld(ServerLevel level, Entity on) {
        Vec3 to = on.getBoundingBox().getCenter(), from = position().add(0, 0.35, 0);
        Vec3 skin = on.getBoundingBox().clip(from, to).orElse(to);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, skin.x, skin.y, skin.z, 3, 0.05, 0.05, 0.05, 0.25);
        if (random.nextInt(3) == 0) playSound(ElysiumRobots.WELD, 0.5f, 0.9f + random.nextFloat() * 0.3f);
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean took = super.hurtServer(level, source, amount);
        if (took) Machine.sparks(level, position().add(0, 0.3, 0), 6, 0.1);
        return took;
    }

    // ------------------------------------------------------------------ client

    public Stance stance() { return stance; }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() || tickCount < 2 || !isAlive()) return;
        if (stance == null) {
            RandomSource r = RandomSource.create(look());
            Stance.Foot[] feet = new Stance.Foot[6];
            for (int i = 0; i < 6; i++) {
                int side = i % 2 == 0 ? 1 : -1, row = i / 2 - 1;
                feet[i] = new Stance.Foot((0.6 + r.nextDouble() * 0.15) * side, -row * 0.45 + (r.nextDouble() - 0.5) * 0.1, (i / 2 + i) % 2);
            }
            stance = new Stance(feet, 0.28, 0.14, 1.3, 4);
            stance.height.at = stance.height.was = 0.36;
        }
        Vec3 going = new Vec3(getX() - xo, getY() - yo, getZ() - zo);
        double busy = welding() >= 0 ? 0.03 * Math.sin(tickCount * 1.9) : 0;
        stance.tick(level(), position(), yBodyRot, going, 0.36 + busy, welding() >= 0 ? -0.2 : 0, at -> { });
    }

    @Override protected SoundEvent getAmbientSound() { return ElysiumRobots.CHIRP; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ElysiumRobots.CHIRP; }
    @Override protected SoundEvent getDeathSound() { return ElysiumRobots.DEATH; }
    @Override protected float getSoundVolume() { return 0.35f; }
    @Override public float getVoicePitch() { return 1.5f + random.nextFloat() * 0.4f; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { }
    @Override public boolean isPushedByFluid() { return false; }
}
