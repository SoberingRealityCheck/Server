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
 * A dredger. It has no use for eyes: it goes by splashing and by whatever strikes it. It lunges, goes under and comes up on
 * the far side, gapes and draws the water in with whoever is swimming in it, and heaves charges at people who shoot
 * from the bank. Two things undo it: its open throat, which a blow from in front chokes, and shallow water, where a
 * lunge leaves it stranded with its belly up. It learns which of its tricks fail, so the same bait won't work for ever.
 */
public class Dredger extends Machine implements Part.Body {
    public static final int PROWL = 0, HUNT = 1, REAR = 2, LUNGE = 3, STRANDED = 4, BACK = 5, GAPE = 6, DRAW = 7, HEAVE = 8, SPIT = 9, DIVE = 10, CHOKED = 11;
    public static final int GAPE_TICKS = 18, DRAW_TICKS = 55, HEAVE_TICKS = 18, SPIT_TICKS = 24, DIVE_TICKS = 46, CHOKE_TICKS = 65;
    private static final double DRAWS = 9.5;
    private static final List<Mind.Move> MOVES = List.of(
            new Mind.Move(REAR, 60, m -> Math.abs(m.off) > 50 ? 0 : 0.9 * Mind.within(m.far, 3, 10, 2)),
            new Mind.Move(GAPE, 130, m -> !m.target.isInWater() && !(m.target.getVehicle() != null && m.target.getVehicle().isInWater()) || Math.abs(m.off) > 50 ? 0 : 0.95 * Mind.within(m.far, 3, 8.5, 1)),
            new Mind.Move(HEAVE, 80, m -> (m.target.isInWater() ? 0.35 : 0.8 + 0.4 * m.shoots) * Mind.within(m.far, 6, 28, 4)),
            new Mind.Move(DIVE, 150, m -> !m.target.isInWater() ? 0 : (0.55 + 0.5 * m.shoots + 0.3 * m.rushes) * Mind.within(m.far, 3, 16, 3)));
    private Mind mind;
    private boolean wound;
    static final float BITE_HIT = 13;
    public static final int REAR_TICKS = 28, LUNGE_TICKS = 18, STRAND_TICKS = 85, BACK_TICKS = 40, SEGMENTS = 8;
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
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 110).add(Attributes.ARMOR, 6).add(Attributes.FOLLOW_RANGE, 34).add(Attributes.KNOCKBACK_RESISTANCE, 1);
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
        // whoever struck it, it goes on minding for a while, splashing or not
        if (getTarget() != null && wound && level.getGameTime() < until && distanceTo(getTarget()) < 44 && getTarget().isAlive()) { heard = getTarget().position(); best = distanceTo(getTarget()); }
        else wound = false;
        for (Player p : level.players()) {
            Entity body = p.getVehicle() != null ? p.getVehicle() : p;
            Vec3 last = steps.put(p.getUUID(), body.position());
            if (last == null || !fair(p) || distanceTo(p) > HEARS) continue;
            boolean wet = body.isInWater() || depth(body.getX(), body.getZ()) > 0 && Math.abs(face(body.getX(), body.getZ()) - body.getY()) < 1.2;
            double speed = body.position().subtract(last).horizontalDistance();
            if (!wet || speed < LOUD || p.isShiftKeyDown() || distanceTo(p) >= best) continue;
            best = distanceTo(p);
            heard = body.position();
            until = Math.max(until, level.getGameTime() + 90);
            setTarget(p);
        }
        if (level.getGameTime() > until) { heard = null; setTarget(null); }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        for (int i = 0; i < SEGMENTS; i++) parts[i] = Part.keep(parts[i], this, i + 1, 1.4f, 1.3f);
        listen(level);
        if (mind == null) mind = new Mind(random);
        if (getTarget() != null) mind.watch(this, getTarget(), true); else mind.forget();
        if (deep == null) deep = position();
        switch (act()) {
            case REAR -> {
                lift = Math.min(2.3, lift + 0.14);
                if (heard != null && age < REAR_TICKS - 5) steer(getTarget() == null ? heard : heard.add(getTarget().getKnownMovement().multiply(1, 0, 1).scale(REAR_TICKS - age + 7)), 9);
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
            case GAPE -> {
                lift = Mth.approach((float) lift, 0.5f, lift < 0 ? 0.2f : 0.06f);
                if (heard != null) steer(heard, 3);
                settle(getX(), getZ());
                if (age % 3 == 0) level.sendParticles(ParticleTypes.BUBBLE_POP, mouth().x, mouth().y, mouth().z, 8, 1.2, 0.3, 1.2, 0.02);
                if (age >= GAPE_TICKS) { bitten = false; playSound(ElysiumRobots.HUM, 3, 0.5f); act(DRAW); }
            }
            case DRAW -> draw(level);
            case HEAVE -> {
                lift = Mth.approach((float) lift, 0.8f, lift < 0 ? 0.22f : 0.08f);
                if (heard != null) steer(heard, 5);
                settle(getX(), getZ());
                if (age >= HEAVE_TICKS) { hits = 0; act(SPIT); }
            }
            case SPIT -> {
                settle(getX(), getZ());
                if (age % 6 == 1 && age < 20 && getTarget() != null) {
                    int n = age / 6;
                    Vec3 at = getTarget().position().add(getTarget().getKnownMovement().multiply(1, 0, 1).scale(n * 14));
                    if (n > 0) at = at.add((random.nextDouble() - 0.5) * 6, 0, (random.nextDouble() - 0.5) * 6);
                    double top = face(at.x, at.z);
                    at = Double.isNaN(top) ? under(at.add(0, 2, 0), 14) : new Vec3(at.x, top, at.z);
                    lob(level, mouth().add(0, 0.8, 0), at, 26 + random.nextInt(8), false);
                }
                if (age >= SPIT_TICKS) { mind.tried(HEAVE, hits > 0); calm(20); }
            }
            case DIVE -> dive(level);
            case CHOKED -> {
                lift = Mth.approach((float) lift, 0.1f, 0.05f);
                settle(getX(), getZ());
                if (age % 6 == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, mouth().x, mouth().y, mouth().z, 4, 0.3, 0.2, 0.3, 0.03);
                if (age >= CHOKE_TICKS) calm(15);
            }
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

    private Vec3 mouth() { return position().add(Vec3.directionFromRotation(0, getYRot()).scale(1.3)).add(0, 0.7, 0); }

    private void calm(int ticks) { act(PROWL); rested = level().getGameTime() + ticks; }

    /** Draws the water in, and everybody in it who is before its mouth; swim across the pull, not against it. */
    private void draw(ServerLevel level) {
        if (heard != null) steer(heard, 1.6f);
        settle(getX(), getZ());
        Vec3 mouth = mouth(), nose = Vec3.directionFromRotation(0, getYRot());
        for (int i = 0; i < 4; i++) {
            double a = (random.nextDouble() - 0.5) * 1.3, far = 2 + random.nextDouble() * 7;
            Vec3 at = mouth.add(nose.yRot((float) a).scale(far)), in = mouth.subtract(at).normalize();
            level.sendParticles(ParticleTypes.SPLASH, at.x, getY() + 0.95 - lift, at.z, 3, 0.2, 0.05, 0.2, 0.05);
            level.sendParticles(ParticleTypes.BUBBLE, at.x, getY() + 0.4 - lift, at.z, 0, in.x, 0, in.z, 0.6);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(DRAWS, 3, DRAWS), Machine::fair)) {
            Entity body = e.getRootVehicle();
            Vec3 to = mouth.subtract(body.position()).multiply(1, 0, 1);
            if (!body.isInWater() || to.length() > DRAWS || to.normalize().dot(nose) > -0.55) continue;
            body.push(to.normalize().scale(0.055 + 0.03 * (1 - to.length() / DRAWS)));
            body.hurtMarked = true;
            if (to.length() > 1.5 || bitten) continue;
            bitten = true;
            e.stopRiding();
            strike(level, e, "bite", BITE_HIT);
            fling(e, nose.yRot(random.nextBoolean() ? 0.8f : -0.8f).scale(1.1).add(0, 0.55, 0));
            playSound(ElysiumRobots.SLAM, 2, 1.2f);
        }
        if (!bitten && age < DRAW_TICKS) return;
        mind.tried(GAPE, bitten);
        calm(bitten ? 45 : 25);
    }

    /** Under, past them, and up on the side they aren't watching. Bubbles give away where it is. */
    private void dive(ServerLevel level) {
        lift = Math.max(-2.2, lift - 0.16);
        LivingEntity t = getTarget();
        if (age == 1 && t != null) way = t.position().add(t.position().subtract(position()).multiply(1, 0, 1).normalize().scale(6));
        Vec3 to = way.subtract(position()).multiply(1, 0, 1);
        if (to.length() > 0.6) steer(way, 14);
        Vec3 d = Vec3.directionFromRotation(0, getYRot()).scale(Math.min(0.42, to.length()));
        if (swims(getX() + d.x, getZ() + d.z)) { settle(getX() + d.x, getZ() + d.z); deep = position(); }
        else settle(getX(), getZ());
        double top = face(getX(), getZ());
        if (age % 2 == 0 && !Double.isNaN(top)) level.sendParticles(ParticleTypes.BUBBLE_POP, getX(), top + 0.1, getZ(), 7, 0.7, 0.05, 0.7, 0.02);
        if (age < DIVE_TICKS && to.length() > 1) return;
        if (t != null) {
            setYRot((float) Math.toDegrees(Math.atan2(getX() - t.getX(), t.getZ() - getZ())));
            heard = t.position();
            dived = true;
            playSound(ElysiumRobots.WARN, 3, 0.55f);
            act(REAR);
        } else calm(20);
    }
    private boolean dived;
    private long stung, choked;

    private float steer(Vec3 at, float rate) {
        float want = (float) Math.toDegrees(Math.atan2(getX() - at.x, at.z - getZ()));
        setYRot(Mth.approachDegrees(getYRot(), want, rate));
        yBodyRot = yHeadRot = getYRot();
        return Math.abs(Mth.wrapDegrees(want - getYRot()));
    }

    private void settle(double x, double z) {
        double top = face(x, z);
        setPos(x, (Double.isNaN(top) ? getY() - lift : Mth.lerp(0.3, getY() - 0, top - 0.95 + lift)), z);
        if (lift < -0.2) setPos(x, Math.max(getY(), ground(x, z)), z);
    }

    private void swim(ServerLevel level) {
        // shot at, it goes under for a while and comes on unseen but for its bubbles
        boolean under = level.getGameTime() < stung && depth(getX(), getZ()) >= 3;
        if (under && age % 3 == 0) level.sendParticles(ParticleTypes.BUBBLE_POP, getX(), getY() - lift + 1, getZ(), 5, 0.7, 0.05, 0.7, 0.02);
        lift = under ? Math.max(-1.9, lift - 0.14) : lift < 0 ? Math.min(0, lift + 0.12) : Math.max(0, lift - 0.12);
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
            if (level.getGameTime() > rested && mind.target != null) {
                Mind.Move m = mind.choose(MOVES, level.getGameTime(), x -> x.act() != DIVE || depth(getX(), getZ()) >= 3);
                if (m != null) {
                    dived = false;
                    switch (m.act()) {
                        case REAR -> playSound(ElysiumRobots.WARN, 3, 0.55f);
                        case GAPE -> playSound(ElysiumRobots.REAR, 3, 0.6f);
                        case HEAVE -> playSound(ElysiumRobots.LOAD, 3, 0.7f);
                        default -> playSound(ElysiumRobots.GROAN, 3, 0.5f);
                    }
                    act(m.act());
                    return;
                }
            }
            // somebody on dry land it can't reach: along the bank rather than nose against it
            if (far < 9 && !mind.target.isInWater() && off < 40) setYRot(getYRot() + turn * 1.6f);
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
            strike(level, e, "bite", BITE_HIT);
            Machine.fling(e, way.normalize().scale(0.8).add(0, 0.5, 0));
            playSound(ElysiumRobots.SLAM, 2, 1.2f);
        }
        if (t < 1 && !wall) return;
        lift = 0;
        mind.tried(dived ? DIVE : REAR, bitten);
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
        if (source.getEntity() instanceof LivingEntity by && fair(by)) {
            wound = true;
            if (source.getDirectEntity() != by && level.getGameTime() > stung + 40) stung = level.getGameTime() + 70 + random.nextInt(50);
            heard = by.position();
            until = level.getGameTime() + 220;
            setTarget(by);
        }
        if (act() == STRANDED) { playSound(ElysiumRobots.VENT, 1.5f, 0.8f); return amount * 1.8f; }
        if (act() == CHOKED) return amount * 1.4f;
        if (lift < -1) return amount * 0.15f;                         // most of it is spent on the water
        if (level.getGameTime() > choked && (act() == GAPE || act() == DRAW || act() == SPIT || act() == HEAVE)) {
            // once it has been caught out it minds its throat for a while
            Vec3 way = blow(source);
            if (way != null && way.multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, getYRot())) > 0.6) {
                if (mind != null) mind.tried(act() == GAPE || act() == DRAW ? GAPE : HEAVE, false);
                playSound(ElysiumRobots.SHATTER, 2, 0.6f);
                choked = level.getGameTime() + 260;
                act(CHOKED);
                return amount * 1.8f;
            }
        }
        clang(level, 0.9f);
        return amount * 0.5f;
    }

    // ------------------------------------------------------------------ client

    @Override
    protected void animate() {
        jaw.to(switch (act()) { case REAR -> 0.95 + 0.06 * Math.sin(age * 1.7); case LUNGE -> age < 5 ? 1 : 0.1; case STRANDED -> 0.4 + 0.25 * Math.sin(age * 0.35); case HUNT -> 0.3; case GAPE, HEAVE -> 1.1 * Math.min(1, age / 10.0); case DRAW -> 1.15 + 0.08 * Math.sin(age * 1.9); case SPIT -> 0.9 + 0.25 * Math.sin(age); case CHOKED -> 0.55 + 0.3 * Math.sin(age * 0.9); default -> 0.1; });
        belly.to(act() == STRANDED ? 1 : act() == CHOKED ? 0.45 : 0);
    }

    @Override protected void fall() { jaw.to(0.8); belly.to(1); }
    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.GROAN; }
    @Override public float getVoicePitch() { return 0.6f + random.nextFloat() * 0.1f; }
    @Override public int getAmbientSoundInterval() { return 180; }
    @Override protected float getSoundVolume() { return 1.8f; }
}
