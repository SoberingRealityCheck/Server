package dev.elysium.netherlife;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** A monster. */
public abstract class Foe extends Monster implements Acting {
    private static final EntityDataAccessor<Byte> DOING = SynchedEntityData.defineId(Foe.class, EntityDataSerializers.BYTE), MARK = SynchedEntityData.defineId(Foe.class, EntityDataSerializers.BYTE);
    private final Act act = new Act();
    private final String kin = BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();

    protected Foe(EntityType<? extends Foe> type, Level level) { super(type, level); setNoGravity(flies()); }

    /** The smallest and the largest it grows. */
    protected double[] sizes() { return new double[]{0.85, 1.15}; }
    protected boolean flies() { return false; }
    /** What it does this tick, on the server. */
    protected abstract void live(ServerLevel level);

    @Override public Act act() { return act; }
    @Override public byte doing() { return entityData.get(DOING); }
    @Override public byte mark() { return entityData.get(MARK); }
    @Override public void go(int what) { entityData.set(DOING, (byte) what); act.age = 0; }
    @Override public void mark(int what) { entityData.set(MARK, (byte) what); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DOING, (byte) 0);
        b.define(MARK, (byte) 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) for (int i = 0; i < 3; i++) act.poses[i].to(doing() == i + 1);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        act.age++;
        if (act.rest > 0) act.rest--;
        live(level);
    }

    @Override public void handleEntityEvent(byte id) { if (id == 4) act.swiped = tickCount; else if (id == TWITCH) act.twitched = tickCount; else super.handleEntityEvent(id); }

    @Override
    public void travel(Vec3 input) {
        if (flies()) move(MoverType.SELF, getDeltaMovement());
        else super.travel(rooted() ? Vec3.ZERO : input);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) {
        double[] s = sizes();
        getAttribute(Attributes.SCALE).setBaseValue(s[0] + random.nextDouble() * (s[1] - s[0]));
        return super.finalizeSpawn(level, d, why, group);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) { super.addAdditionalSaveData(out); out.putByte("Mark", mark()); }
    @Override protected void readAdditionalSaveData(ValueInput in) { super.readAdditionalSaveData(in); mark(in.getByteOr("Mark", (byte) 0)); go(in.getByteOr("Doing", (byte) 0)); }   // Doing is never saved: it is for /summon
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return !flies() && super.causeFallDamage(distance - 4, multiplier, source); }
    @Override public int getAmbientSoundInterval() { return 220; }
    protected SoundEvent voice(String what) { return Netherlife.SOUNDS.get(kin + "." + what); }
    @Override protected SoundEvent getAmbientSound() { return voice("idle"); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return voice("hurt"); }
    @Override protected SoundEvent getDeathSound() { SoundEvent e = voice("die"); return e == null ? voice("hurt") : e; }

    static AttributeSupplier.Builder stats(double health, double speed, double sight) {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, health).add(Attributes.MOVEMENT_SPEED, speed).add(Attributes.FOLLOW_RANGE, sight).add(Attributes.ATTACK_DAMAGE, 4);
    }

    /** Whether it goes for this player of its own accord. */
    protected boolean hunts(LivingEntity e) { return true; }

    @Override
    protected void registerGoals() {
        if (!flies()) {
            goalSelector.addGoal(0, new FloatGoal(this));
            goalSelector.addGoal(5, new RandomStrollGoal(this, 0.7) { @Override public boolean canUse() { return getTarget() == null && !rooted() && super.canUse(); } });
            goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10));
            goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        }
        targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (e, l) -> hunts(e)));
    }
}
