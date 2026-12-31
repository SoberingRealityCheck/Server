package dev.elysium.north;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Rangifer tarandus. The herd moves off from anyone who walks up to it, and lets someone who crouches come close. */
public class Caribou extends Grazer {
    public Caribou(EntityType<? extends Caribou> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder stats() { return createAnimalAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.23).add(Attributes.STEP_HEIGHT, 1.1); }

    @Override protected float bulls() { return 0.35f; }

    /** Bulls drop theirs after the rut, in early winter. Cows, who need to defend a feeding crater, keep theirs until they calve in May. */
    @Override public boolean antlered(int term) { return term < 0 || (isBull() ? term >= 5 && term <= 20 : term <= 6 || term >= 11); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.9));
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Wolf.class, 14, 1.5, 1.9));
        goalSelector.addGoal(3, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(4, new AvoidEntityGoal<>(this, Player.class, p -> true, 11, 1.2, 1.7, p -> !p.isSpectator() && !p.isShiftKeyDown() && !(p instanceof Player q && q.isCreative())));
        goalSelector.addGoal(5, new BreedGoal(this, 1));
        goalSelector.addGoal(6, new FollowParentGoal(this, 1.15));
        goalSelector.addGoal(7, new Graze(this));
        goalSelector.addGoal(8, new WaterAvoidingRandomStrollGoal(this, 0.9));
        goalSelector.addGoal(9, new LookAtPlayerGoal(this, Player.class, 14));
        goalSelector.addGoal(10, new RandomLookAroundGoal(this));
    }

    @Override protected SoundEvent getAmbientSound() { return sound("caribou.idle"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return sound("caribou.hurt"); }
    @Override protected SoundEvent getDeathSound() { return sound("caribou.hurt"); }
}
