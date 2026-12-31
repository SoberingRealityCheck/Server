package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A dredger. It has no use for eyes: it swims toward splashing and fast boats, rears up out of the water and throws
 * itself at them. Slow rowing, sneaking or keeping still gets past it. If its lunge ends where the water is under two
 * deep it is stranded, belly open, until it has worked itself back.
 */
public class Dredger extends Machine implements Part.Body {
    public static final int PROWL = 0, HUNT = 1, REAR = 2, LUNGE = 3, STRANDED = 4, BACK = 5;
    static final float BITE_HIT = 13;
    public static final int REAR_TICKS = 28, LUNGE_TICKS = 18, STRAND_TICKS = 110, BACK_TICKS = 40, SEGMENTS = 8;
    private static final double HEARS = 34, LOUD = 0.11, GAP = 1.2, LUNGES = 0.8;

    private final Part[] parts = new Part[SEGMENTS];
    /** Where the head has been, newest first. */
    private final List<Vec3> trail = new ArrayList<>();
    private Vec3[] now = new Vec3[SEGMENTS + 1], were = new Vec3[SEGMENTS + 1];
    private final Map<UUID, Vec3> steps = new HashMap<>();
    private Vec3 heard, deep, from = Vec3.ZERO, way = Vec3.ZERO;
    private long until;
    private double lift;
    private boolean bitten;

    // Client only.
    public final Stance.Spring jaw = new Stance.Spring(0.2, 0.7), belly = new Stance.Spring(0.05, 0.75);

    public Dredger(EntityType<? extends Dredger> type, Level level) { super(type, level); xpReward = 20; }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 90).add(Attributes.ARMOR, 6).add(Attributes.FOLLOW_RANGE, 34).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void registerGoals() { }
    @Override public boolean isInWall() { return false; }
    @Override public boolean removeWhenFarAway(double far) { return false; }
    @Override public int dying() { return 30; }
    @Override public Vec3 heart() { return position().add(0, 0.8, 0); }
    @Override public void travel(Vec3 input) { if (isAlive()) setDeltaMovement(Vec3.ZERO); else { setDeltaMovement(0, -0.06, 0); move(MoverType.SELF, getDeltaMovement()); } }

    /** The height of the water's face there, or NaN; and how deep it is. */
    private double face(double x, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(getY()) + 4; y > getY() - 7; y--) {
            p.set(Mth.floor(x), y, Mth.floor(z));
            if (level().getFluidState(p).is(FluidTags.WATER)) return y + 0.9;
            if (!level().getBlockState(p).getCollisionShape(level(), p).isEmpty()) return Double.NaN;
        }
        return Double.NaN;
    }

    private int depth(double x, double z) {
        double top = face(x, z);
        if (Double.isNaN(top)) return 0;
        int n = 0;
        BlockPos p = BlockPos.containing(x, top - 0.5, z);
        while (n < 6 && level().getFluidState(p.below(n)).is(FluidTags.WATER)) n++;
        return n;
    }

    /** Room to swim: deep enough, with a bit of water either side. */
    private boolean swims(double x, double z) { return depth(x, z) >= 2 && depth(x + 0.9, z) >= 1 && depth(x - 0.9, z) >= 1 && depth(x, z + 0.9) >= 1 && depth(x, z - 0.9) >= 1; }

    private void listen(ServerLevel level) {
        double best = 1e9;
        for (Player p : level.players()) {
            Entity body = p.getVehicle() != null ? p.getVehicle() : p;
            Vec3 last = steps.put(p.getUUID(), body.position());
            if (last == null || !fair(p) || distanceTo(p) > HEARS) continue;
            boolean wet = body.isInWater() || depth(body.getX(), body.getZ()) > 0 && Math.abs(face(body.getX(), body.getZ()) - body.getY()) < 1.2;
            double speed = body.position().subtract(last).horizontalDistance();
            if (!wet || speed < LOUD || p.isShiftKeyDown() || distanceTo(p) >= best) continue;
            best = distanceTo(p);
            heard = body.position();
            until = level.getGameTime() + 90;
            setTarget(p);
        }
        if (level.getGameTime() > until) { heard = null; setTarget(null); }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        for (int i = 0; i < SEGMENTS; i++) parts[i] = Part.keep(parts[i], this, i + 1, 1.4f, 1.3f);
        listen(level);
        if (deep == null) deep = position();
        switch (act()) {
            case REAR -> {
                lift = Math.min(2.3, lift + 0.14);
                if (heard != null && age < REAR_TICKS - 5) steer(heard, 9);
                settle(getX(), getZ());
                if (age % 3 == 0) level.sendParticles(ParticleTypes.SPLASH, getX(), getY() - lift + 0.8, getZ(), 25, 0.9, 0.1, 0.9, 0.2);
                if (age >= REAR_TICKS) {
                    way = Vec3.directionFromRotation(0, getYRot()).scale(LUNGES);
                    bitten = false;
                    playSound(ElysiumRobots.RAM, 2.5f, 0.75f);
                    act(LUNGE);
                }
            }
            case LUNGE -> lunge(level);
            case STRANDED -> {
                if (age % 8 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 2, 0.6, 0.2, 0.6, 0.02);
                if (age >= STRAND_TICKS) { from = position(); act(BACK); }
            }
            case BACK -> {
                double t = Math.min(1, age / (double) BACK_TICKS);
                setPos(from.lerp(deep, t));
                if (t >= 1) { act(PROWL); rested = level.getGameTime() + 40; }
            }
            default -> swim(level);
        }
    }

    private float steer(Vec3 at, float rate) {
        float want = (float) Math.toDegrees(Math.atan2(getX() - at.x, at.z - getZ()));
        setYRot(Mth.approachDegrees(getYRot(), want, rate));
        yBodyRot = yHeadRot = getYRot();
        return Math.abs(Mth.wrapDegrees(want - getYRot()));
    }

    private void settle(double x, double z) {
        double top = face(x, z);
        setPos(x, (Double.isNaN(top) ? getY() - lift : Mth.lerp(0.3, getY() - 0, top - 0.95 + lift)), z);
    }

    private void swim(ServerLevel level) {
        lift = Math.max(0, lift - 0.12);
        boolean hunting = heard != null;
        if (hunting != (act() == HUNT)) {
            if (hunting) playSound(ElysiumRobots.GROAN, 2.5f, 0.6f);
            act(hunting ? HUNT : PROWL);
        }
        double speed = hunting ? 0.27 : 0.11;
        float turn = hunting ? 5.5f : 2;
        if (hunting) {
            double far = heard.subtract(position()).horizontalDistance();
            float off = steer(heard, turn);
            if (far < 9 && off < 30 && level.getGameTime() > rested) {
                playSound(ElysiumRobots.WARN, 3, 0.55f);
                act(REAR);
                return;
            }
        } else setYRot(getYRot() + (float) Math.sin(tickCount * 0.021 + look() % 7) * 1.3f);
        // feels its way: straight on, else the nearest heading with water in it
        for (int i = 0; i < 13; i++) {
            float yaw = getYRot() + (i + 1) / 2 * 15 * (i % 2 == 0 ? 1 : -1);
            Vec3 d = Vec3.directionFromRotation(0, yaw);
            if (!swims(getX() + d.x * 3, getZ() + d.z * 3) || !swims(getX() + d.x * 1.5, getZ() + d.z * 1.5)) continue;
            if (i > 0) setYRot(Mth.approachDegrees(getYRot(), yaw, turn + 3));
            break;
        }
        yBodyRot = yHeadRot = getYRot();
        Vec3 d = Vec3.directionFromRotation(0, getYRot()).scale(speed);
        if (swims(getX() + d.x, getZ() + d.z)) {
            settle(getX() + d.x, getZ() + d.z);
            deep = position();
        } else setYRot(getYRot() + 6);
        if (hunting && age % 4 == 0) level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.9, getZ(), 8, 0.7, 0.1, 0.7, 0.1);
    }

    private void lunge(ServerLevel level) {
        double t = age / (double) LUNGE_TICKS, x = getX() + way.x, z = getZ() + way.z, top = face(x, z);
        lift = 2.3 * Math.max(0, 1 - t * 1.25);
        boolean wall = !level.getBlockState(BlockPos.containing(x + way.x, getY() + 0.6, z + way.z)).getCollisionShape(level, BlockPos.containing(x + way.x, getY() + 0.6, z + way.z)).isEmpty();
        if (!wall) {
            double y = Double.isNaN(top) ? Math.max(ground(x, z), getY() - 0.3) : Math.max(top - 0.95 + lift, ground(x, z));
            setPos(x, y, z);
        }
        if (!bitten) for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.7, 0.4, 0.7), Machine::fair)) {
            bitten = true;
            e.stopRiding();
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "bite"), this), BITE_HIT);
            Machine.fling(e, way.normalize().scale(0.8).add(0, 0.5, 0));
            playSound(ElysiumRobots.SLAM, 2, 1.2f);
        }
        if (t < 1 && !wall) return;
        lift = 0;
        level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1, getZ(), 80, 1.4, 0.2, 1.4, 0.3);
        playSound(ElysiumRobots.SLAM, 2.5f, 0.8f);
        if (depth(getX(), getZ()) < 2) { playSound(ElysiumRobots.VENT, 2, 0.8f); act(STRANDED); }
        else { act(PROWL); rested = level.getGameTime() + 50 + random.nextInt(30); }
    }

    private double ground(double x, double z) {
        for (int y = Mth.floor(getY()) + 2; y > getY() - 8; y--) {
            BlockPos p = BlockPos.containing(x, y, z);
            if (!level().getBlockState(p).getCollisionShape(level(), p).isEmpty()) return y + 1;
        }
        return getY() - 8;
    }

    // ------------------------------------------------------------------ the body behind the head, the same on both sides

    @Override
    public void tick() {
        super.tick();
        Vec3 head = position();
        if (trail.isEmpty()) {
            Vec3 back = Vec3.directionFromRotation(0, getYRot()).scale(-0.4);
            for (int i = 0; i < 40; i++) trail.add(head.add(back.scale(i)));
        } else if (trail.getFirst().distanceTo(head) > 0.12) trail.addFirst(head);
        while (trail.size() > 200) trail.removeLast();
        were = now;
        now = new Vec3[SEGMENTS + 1];
        now[0] = head;
        double gone = 0, want = GAP * 1.15;
        int n = 1;
        Vec3 last = head;
        for (Vec3 p : trail) {
            double d = p.distanceTo(last);
            while (n <= SEGMENTS && gone + d >= want) {
                Vec3 at = last.lerp(p, d < 1e-6 ? 0 : (want - gone) / d);
                // what it left in the air behind a leap has come down since
                double sink = Math.min(1, n * 0.3);
                now[n] = new Vec3(at.x, Mth.lerp(sink, at.y, Math.min(at.y, act() == REAR || act() == LUNGE ? at.y - 0.5 * n * 0.3 : at.y)), at.z);
                n++;
                want += GAP;
            }
            gone += d;
            last = p;
        }
        for (; n <= SEGMENTS; n++) now[n] = last;
        if (were[0] == null) were = now;
    }

    public Vec3 segment(int i, float partial) { return now[0] == null ? position() : were[i].lerp(now[i], partial); }
    @Override public Vec3 partAt(int i) { return now[i] == null ? position() : now[i]; }

    @Override
    public boolean partHurt(ServerLevel level, int i, DamageSource source, float amount) { return hurtServer(level, source, amount * 0.8f); }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() instanceof Player p && act() == PROWL) { heard = p.position(); until = level.getGameTime() + 90; setTarget(p); }
        if (act() == STRANDED) { playSound(ElysiumRobots.VENT, 1.5f, 0.8f); return amount * 2.2f; }
        clang(level, 0.9f);
        return amount * 0.5f;
    }

    // ------------------------------------------------------------------ client

    @Override
    protected void animate() {
        jaw.to(switch (act()) { case REAR -> 0.95 + 0.06 * Math.sin(age * 1.7); case LUNGE -> age < 5 ? 1 : 0.1; case STRANDED -> 0.4 + 0.25 * Math.sin(age * 0.35); case HUNT -> 0.3; default -> 0.1; });
        belly.to(act() == STRANDED ? 1 : 0);
    }

    @Override protected void fall() { jaw.to(0.8); belly.to(1); }
    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.GROAN; }
    @Override public float getVoicePitch() { return 0.6f + random.nextFloat() * 0.1f; }
    @Override public int getAmbientSoundInterval() { return 180; }
    @Override protected float getSoundVolume() { return 1.8f; }
}
