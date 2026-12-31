package dev.elysium.north;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import dev.elysium.guide.Almanac;

/** Alces alces. Alone, or a cow with her calf. It wades as readily as it walks, and fights back. */
public class Moose extends Grazer {
    public Moose(EntityType<? extends Moose> type, Level level) {
        super(type, level);
        setPathfindingMalus(PathType.WATER, 0);
        setPathfindingMalus(PathType.WATER_BORDER, 0);
    }

    static AttributeSupplier.Builder stats() {
        return createAnimalAttributes().add(Attributes.MAX_HEALTH, 44).add(Attributes.MOVEMENT_SPEED, 0.21).add(Attributes.ATTACK_DAMAGE, 7)
                .add(Attributes.ATTACK_KNOCKBACK, 1.5).add(Attributes.KNOCKBACK_RESISTANCE, 0.7).add(Attributes.STEP_HEIGHT, 1.2);
    }

    @Override protected float bulls() { return 0.5f; }

    /** Bulls only, from the first growth in May until they drop in December. */
    @Override public boolean antlered(int term) { return isBull() && (term < 0 || term >= 6 && term <= 20); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.9, false) { @Override public boolean canUse() { return !isBaby() && super.canUse(); } });
        goalSelector.addGoal(2, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(3, new BreedGoal(this, 1));
        goalSelector.addGoal(4, new FollowParentGoal(this, 1.15));
        goalSelector.addGoal(5, new Graze(this));
        goalSelector.addGoal(6, new RandomStrollGoal(this, 0.85));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        playSound(sound("moose.attack"), 1, getVoicePitch());
        return super.doHurtTarget(level, target);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        if (isBaby()) return sound("moose.calf_idle");
        int term = Almanac.term(level());
        return sound(isBull() && term >= 14 && term <= 17 ? "moose.bellow" : "moose.idle");         // the rut, September and October
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return sound(isBaby() ? "moose.calf_hurt" : "moose.hurt"); }
    @Override protected SoundEvent getDeathSound() { return sound(isBaby() ? "moose.calf_death" : "moose.death"); }
}
