package dev.elysium.north;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Ovibos moschatus. It does not run from anything: leave it alone and it grazes on, hurt one and the whole herd comes. */
public class MuskOx extends Grazer {
    public MuskOx(EntityType<? extends MuskOx> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder stats() {
        return createAnimalAttributes().add(Attributes.MAX_HEALTH, 36).add(Attributes.MOVEMENT_SPEED, 0.19).add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.ATTACK_KNOCKBACK, 1.2).add(Attributes.KNOCKBACK_RESISTANCE, 0.6).add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override protected float bulls() { return 0.4f; }
    @Override public boolean antlered(int term) { return true; }

    /** In May and June the winter wool hangs off it in rags. */
    public boolean shedding(int term) { return term >= 6 && term <= 9; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.7, false) { @Override public boolean canUse() { return !isBaby() && super.canUse(); } });
        goalSelector.addGoal(2, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(3, new BreedGoal(this, 1));
        goalSelector.addGoal(4, new FollowParentGoal(this, 1.15));
        goalSelector.addGoal(5, new Graze(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
    }

    @Override protected SoundEvent getAmbientSound() { return sound("musk_ox.idle"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return sound("musk_ox.hurt"); }
    @Override protected SoundEvent getDeathSound() { return sound("musk_ox.hurt"); }
}
