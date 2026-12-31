package dev.elysium.north;

import dev.elysium.guide.Almanac;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.tags.ItemTags;

import java.util.EnumSet;

/** What the three share: bulls and cows, no two of one size, and long pauses with the head down. */
public abstract class Grazer extends Animal {
    private static final EntityDataAccessor<Boolean> BULL = SynchedEntityData.defineId(Grazer.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> GRAZING = SynchedEntityData.defineId(Grazer.class, EntityDataSerializers.BOOLEAN);

    protected Grazer(EntityType<? extends Grazer> type, Level level) { super(type, level); }

    /** The share of grown animals that are bulls. */
    protected abstract float bulls();

    /** Whether it carries antlers at this time of the year, by the solar term (0 is early February, -1 where there is no calendar). */
    public abstract boolean antlered(int term);

    public final boolean antlered() { return !isBaby() && antlered(Almanac.term(level())); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(BULL, false);
        b.define(GRAZING, false);
    }

    public final boolean isBull() { return entityData.get(BULL); }
    public final boolean isGrazing() { return entityData.get(GRAZING); }

    /** How large it is drawn: each its own, and bulls larger. */
    public float build() { return (isBull() ? 1 : 0.88f) + (getUUID().getLeastSignificantBits() & 63) / 63f * 0.09f - 0.045f; }

    /** A rider sits on the back as it is drawn. */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity rider, EntityDimensions size, float scale) {
        return super.getPassengerAttachmentPoint(rider, size, scale).scale(build());
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason why, SpawnGroupData group) {
        entityData.set(BULL, random.nextFloat() < bulls());
        return super.finalizeSpawn(level, difficulty, why, group);
    }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
        AgeableMob calf = (AgeableMob) getType().create(level, EntitySpawnReason.BREEDING);
        if (calf != null) calf.getEntityData().set(BULL, random.nextBoolean());
        return calf;
    }

    @Override public boolean canMate(Animal other) { return super.canMate(other) && other instanceof Grazer g && g.isBull() != isBull(); }
    @Override public boolean isFood(ItemStack stack) { return stack.is(ItemTags.COW_FOOD); }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putBoolean("Bull", isBull());
        out.putBoolean("Grazing", isGrazing());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(BULL, in.getBooleanOr("Bull", false));
        entityData.set(GRAZING, isNoAi() && in.getBooleanOr("Grazing", false));       // a posed one keeps its pose
    }

    protected static SoundEvent sound(String name) { return ElysiumNorth.SOUNDS.get(name); }
    @Override protected abstract SoundEvent getHurtSound(DamageSource source);
    @Override public int getAmbientSoundInterval() { return 500; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { if (!state.liquid()) playSound(state.getSoundType().getStepSound(), 0.2f, 0.75f); }

    /** Head down for some seconds. Anything more urgent ends it. */
    protected static final class Graze extends Goal {
        private final Grazer who;
        private int left;

        Graze(Grazer who) { this.who = who; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() { return who.onGround() && who.getRandom().nextInt(reducedTickDelay(160)) == 0; }
        @Override public boolean canContinueToUse() { return left > 0 && who.hurtTime == 0; }
        @Override public void start() { left = adjustedTickDelay(100 + who.getRandom().nextInt(260)); who.getNavigation().stop(); who.entityData.set(GRAZING, true); }
        @Override public void tick() { left--; }
        @Override public void stop() { who.entityData.set(GRAZING, false); }
    }
}
