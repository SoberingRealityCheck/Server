package dev.elysium.moments;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A bull elk in the rut. He stands on his ridge and bugles; a rival may answer, come up, and lock antlers with him. */
public class Elk extends Animal {
    static final byte CALM = 0, BUGLING = 1, LOCKED = 2;
    private static final EntityDataAccessor<Byte> ACT = SynchedEntityData.defineId(Elk.class, EntityDataSerializers.BYTE);
    /** How far apart two bulls stand with their antlers together. */
    private static final double REACH = 3.5;

    private final float voice = 0.93f + random.nextFloat() * 0.14f;
    private int act, next = 60 + random.nextInt(200), since = 1000;
    /** Whether he is calling at all: set for the length of a dawn. */
    boolean rutting = true;
    private Elk rival;
    private boolean challenger, beaten;

    // client
    private float raise, raiseWas, lower, lowerWas;

    public Elk(EntityType<? extends Elk> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, 0.21)
                .add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 2.1));
        // Someone who creeps up can come close; someone who walks up cannot.
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, p -> true, 18, 1.5, 2.1, p -> !p.isSpectator() && (!p.isShiftKeyDown() || distanceToSqr(p) < 36)) {
            @Override public boolean canUse() { return act() != LOCKED && super.canUse(); }
        });
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override public boolean canUse() { return act() == CALM && rival == null && random.nextInt(4) == 0 && super.canUse(); }
            @Override public boolean canContinueToUse() { return act() == CALM && super.canContinueToUse(); }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 30, 0.01f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(ACT, CALM);
    }

    public byte act() { return entityData.get(ACT); }

    /** For the Field Guide: he is at it, or was a moment ago. */
    boolean witnessed() { return act() != CALM || since < 50; }

    private void act(byte what, int ticks) {
        entityData.set(ACT, what);
        act = ticks;
    }

    void bugle() {
        if (!(level() instanceof ServerLevel level) || act() != CALM) return;
        getNavigation().stop();
        act(BUGLING, 85);
        next = 380 + random.nextInt(560);
        Sounds.bugle(level, getEyePosition(), voice * (0.98f + random.nextFloat() * 0.04f));
    }

    /** Sets two bulls on each other. The one that came loses about as often as he wins. */
    void meet(Elk other) {
        rival = other;
        other.rival = this;
        other.challenger = true;
        (random.nextBoolean() ? this : other).beaten = true;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        since = act() == CALM ? since + 1 : 0;
        if (act > 0 && --act == 0) {
            boolean fought = act() == LOCKED;
            act(CALM, 0);
            if (fought) part();
        }
        if (rival != null && (!rival.isAlive() || rival.isRemoved())) rival = null;
        if (rival != null) contest(level);
        else if (rutting && act() == CALM && --next <= 0) bugle();
    }

    private void contest(ServerLevel level) {
        double d = distanceTo(rival);
        getLookControl().setLookAt(rival, 30, 30);
        if (act() == LOCKED) {
            // Leaning into each other, the whole knot turning slowly.
            Vec3 middle = position().add(rival.position()).scale(0.5), from = position().subtract(middle);
            double turn = Mth.atan2(from.z, from.x) + 0.012 * Math.sin(tickCount * 0.013) + 0.004;
            double lean = REACH / 2 + (challenger ? 0.12 : -0.12) * Math.sin(tickCount * 0.21);
            Vec3 to = middle.add(Math.cos(turn) * lean, 0, Math.sin(turn) * lean);
            setDeltaMovement((to.x - getX()) * 0.5, getDeltaMovement().y, (to.z - getZ()) * 0.5);
            face(rival);
            if (!challenger && random.nextInt(16) == 0) Sounds.play(level, middle.add(0, 1.4, 0), Sounds.ANTLERS, 0.86f + random.nextFloat() * 0.24f);
            return;
        }
        if (act() == BUGLING) return;
        if (d < REACH + 0.5) {
            if (challenger) return;                                  // the bull whose ridge it is decides for both
            int ticks = 160 + random.nextInt(130);
            getNavigation().stop();
            rival.getNavigation().stop();
            act(LOCKED, ticks);
            rival.act(LOCKED, ticks);
            Sounds.play(level, position().add(0, 1.4, 0), Sounds.ANTLERS, 0.9f);
        } else if (d > 26 && --next <= 0) {
            bugle();
            next = 130 + random.nextInt(160);                        // answering each other, faster as he comes
        } else if (tickCount % 10 == 0 && (challenger || d < 22)) {
            getNavigation().moveTo(rival, d < 12 ? 1.35 : 0.95);
        }
    }

    private void part() {
        Elk other = rival;
        rival = null;
        rutting = !beaten;
        next = 45;
        if (beaten && other != null) {
            Vec3 away = position().subtract(other.position()).normalize().scale(40).add(position());
            getNavigation().moveTo(away.x, getY(), away.z, 2);
        }
    }

    private void face(Elk other) {
        float yaw = (float) Math.toDegrees(Mth.atan2(other.getZ() - getZ(), other.getX() - getX())) - 90;
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        raiseWas = raise;
        lowerWas = lower;
        raise += ((act() == BUGLING ? 1 : 0) - raise) * 0.13f;
        lower += ((act() == LOCKED ? 1 : 0) - lower) * 0.16f;
    }

    /** 0 to 1: head thrown back for a bugle, and head down for a fight. */
    public float raise(float partial) { return Mth.lerp(partial, raiseWas, raise); }
    public float lower(float partial) { return Mth.lerp(partial, lowerWas, lower); }

    @Override public boolean isFood(ItemStack stack) { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
}
