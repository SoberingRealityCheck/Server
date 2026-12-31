package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;

/**
 * A survey colossus. It walks its round and takes no notice of anybody. All of it follows from one number, how far it
 * has walked: where the hull is and how it leans, and where each foot stands or swings. So server and players agree on it without
 * sending anything else, and a foot comes down where its dust says it will. A lift hangs under it; the dish on deck is
 * what one goes up for. Now and then it shakes itself: hold on (sneak).
 */
public class Colossus extends Machine implements Part.Body {
    public static final int WALK = 0, WARNING = 1, SHAKE = 2, SURVEY = 3;
    public static final double DECK = 64, WIDE = 22, TILE = 3.6;
    /** The hips, out from the middle and down from the deck, and the two bones of a leg. */
    public static final double DOWN = 4.5, THIGH = 34, SHIN = 44, ANKLE = 3.6;
    /** How it shows its weight: the part of a cycle a foot takes to give up its load, how far the hull leans, sinks and surges. */
    static final double EASE = 0.17, LEAN = 0.24, DIP = 0.8, SURGE = 0.4;
    static final double SPEED = 0.13, ROUND = 40, STRIDE = 26, SWINGS = 0.24, FOOT = 5, LIFTS = 0.45;
    static final float FOOT_HIT = 16;
    private static final int LIFT = 100, DISH = 101, SURVEY_TICKS = 90;

    private static final EntityDataAccessor<Vector3fc> CENTRE = SynchedEntityData.defineId(Colossus.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> GONE = SynchedEntityData.defineId(Colossus.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HOIST = SynchedEntityData.defineId(Colossus.class, EntityDataSerializers.FLOAT);

    /** A foot: where it belongs under the hull, its place in the gait, and the spots it has stood on. */
    public static final class Foot { public double x, z, hipX, hipZ, phase; int k = Integer.MIN_VALUE; public Vec3 before, after; public Vec3 at, was; public boolean up; }
    public final Foot[] feet = new Foot[6];
    /** Where a foot is, drawn between ticks. */
    public static Vec3 at(Foot f, float partial) { return f.was.lerp(f.at, partial); }
    /** How far it has walked, in blocks; and how high the lift hangs, over the ground. */
    public double gone, goneWas, hoist = 0.6, hoistWas = 0.6;
    private double low = 0.6;
    private int lifting, waits, hatch;
    private boolean called, riding;
    private final List<double[]> tiles = new ArrayList<>();
    private Part[] floor;
    private Part lift, dish;
    private Player surveyor;
    private boolean begun;

    public Colossus(EntityType<? extends Colossus> type, Level level) {
        super(type, level);
        noPhysics = true;
        for (int i = 0; i < 6; i++) {
            Foot f = feet[i] = new Foot();
            int side = i % 2 == 0 ? 1 : -1, row = i / 2 - 1;
            f.x = side * (row == 0 ? 38 : 32);
            f.z = row * 30;
            f.hipX = side * (row == 0 ? 19 : 14.5);
            f.hipZ = row * 14;
            f.phase = ((i / 2) * 2 + (side > 0 ? 0 : 3)) % 6 / 6.0;                 // one foot after another, sides taking turns
        }
        // small floors: the game does not find one whose middle is more than two blocks from whoever stands on it
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) if (Math.hypot(x, z) < 6.1) { if (x == 0 && z == 0) hatch = tiles.size(); tiles.add(new double[] {x * TILE, z * TILE}); }
    }

    public static AttributeSupplier.Builder attributes() { return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 1000).add(Attributes.KNOCKBACK_RESISTANCE, 1); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(CENTRE, new Vector3f()); b.define(GONE, -1f); b.define(HOIST, 0.6f); }
    @Override protected void registerGoals() { }
    @Override public boolean isInWall() { return false; }
    @Override public boolean removeWhenFarAway(double far) { return false; }
    @Override public int dying() { return 20; }
    @Override public Vec3 heart() { return position().add(0, DECK - 2, 0); }
    @Override public void travel(Vec3 input) { setDeltaMovement(Vec3.ZERO); }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double far) { return far < 600 * 600; }
    @Override protected float through(ServerLevel level, DamageSource source, float amount) { return 0; }

    private Vec3 path(double s) {
        Vector3fc c = entityData.get(CENTRE);
        return new Vec3(c.x() + Math.cos(s / ROUND) * ROUND, c.y(), c.z() + Math.sin(s / ROUND) * ROUND);
    }

    /** What a foot carries, from 1 to 0: it is let off its weight before it lifts, and takes it up again once it is down. */
    private static double load(double in) {
        double t = in > 1 - EASE ? (1 - in) / EASE : in < SWINGS ? 0 : Math.min(1, (in - SWINGS) / EASE);
        return t * t * (3 - 2 * t);
    }

    /**
     * Where the hull is once it has gone so far: it leans over the feet that carry it before another may lift, sinks
     * as each one lands and is pushed up again, and is shoved along between landings rather than sliding evenly.
     */
    private Vec3 hull(double s) {
        double sum = 0, x = 0, z = 0, dip = 0;
        for (Foot f : feet) {
            double c = s / STRIDE + f.phase, in = c - Math.floor(c), w = load(in), down = (in - SWINGS) / 0.2;
            sum += w;
            x += f.x * w;
            z += f.z * w;
            if (down > 0 && down < 1) dip += Math.pow(Math.sin(Math.PI * Math.pow(down, 0.7)), 2) * DIP;
        }
        double push = -SURGE * Math.sin(Math.PI * 12 * (s / STRIDE - SWINGS - 0.025));
        return path(s + push).add(x / sum * LEAN, -dip, z / sum * LEAN * 0.7);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) { super.addAdditionalSaveData(out); Vector3fc c = entityData.get(CENTRE); out.putDouble("cx", c.x()); out.putDouble("cy", c.y()); out.putDouble("cz", c.z()); out.putDouble("gone", gone); }
    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        if (in.getDoubleOr("cy", -9999) < -9000) return;
        begun = true;
        entityData.set(CENTRE, new Vector3f((float) in.getDoubleOr("cx", 0), (float) in.getDoubleOr("cy", 0), (float) in.getDoubleOr("cz", 0)));
        gone = in.getDoubleOr("gone", 0);
    }

    @Override
    public void tick() {
        super.tick();
        goneWas = gone;
        hoistWas = hoist;
        if (level() instanceof ServerLevel level) {
            if (!begun) { begun = true; entityData.set(CENTRE, position().toVector3f()); }
            gone += SPEED;
            entityData.set(GONE, (float) gone);
            entityData.set(HOIST, (float) hoist);
        } else {
            float told = entityData.get(GONE);
            if (told < 0) return;
            gone = Math.abs(told - gone) > 2 ? told : gone + SPEED + (told - gone - SPEED) * 0.1;
            hoist = Mth.lerp(0.5, hoist, entityData.get(HOIST));
        }
        // where it was follows from the same number: what the server says of its place would only make it stutter
        Vec3 was = hull(goneWas), at = hull(gone);
        setPos(at);
        xo = xOld = was.x;
        yo = yOld = was.y;
        zo = zOld = was.z;
        for (Foot f : feet) walk(f);
        if (level().isClientSide()) carry(at.subtract(was));
    }

    private double cycle(Foot f) { return gone / STRIDE + f.phase; }

    /** Where a foot stands during its n-th step: under where the hull will be halfway through it. */
    private Vec3 stand(Foot f, int n) {
        Vec3 spot = path((n - f.phase + SWINGS + (1 - SWINGS) / 2) * STRIDE).add(f.x, 0, f.z);
        HitResult hit = level().clip(new ClipContext(spot.add(0, 20, 0), spot.add(0, -20, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : spot;
    }

    private void walk(Foot f) {
        double c = cycle(f), in = c - Math.floor(c);
        int n = (int) Math.floor(c);
        if (n != f.k) {
            f.before = f.k == n - 1 && f.after != null ? f.after : stand(f, n - 1);
            f.after = stand(f, n);
            f.k = n;
        }
        boolean up = in < SWINGS;
        double t = Math.min(1, in / SWINGS), g = Mth.clamp((t - 0.12) / 0.74, 0, 1), e = g * g * (3 - 2 * g);   // peeled up, carried over, let fall
        f.was = f.at;
        f.at = f.before.lerp(f.after, e).add(0, up ? Math.sin(Math.PI * Math.pow(t, 1.35)) * 9 : 0, 0);
        if (f.was == null) f.was = f.at;
        if (up && t > 0.35 && level() instanceof ServerLevel l && tickCount % 2 == 0)     // dust where it is going to come down
            for (int i = 0; i < 14; i++) { double a = random.nextDouble() * 6.28; l.sendParticles(ParticleTypes.DUST_PLUME, f.after.x + Math.cos(a) * FOOT, f.after.y + 0.1, f.after.z + Math.sin(a) * FOOT, 1, 0, 0, 0, 0); }
        if (f.up && !up && level() instanceof ServerLevel l) stamp(l, f.after);
        f.up = up;
    }

    private void stamp(ServerLevel level, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, ElysiumRobots.SLAM, getSoundSource(), 7, 0.5f + random.nextFloat() * 0.08f);
        BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 400, 4, 0.3, 4, 0.4);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(FOOT, 2.5, FOOT), Machine::fair)) {
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "stomp"), this), FOOT_HIT);
            Machine.fling(e, e.position().subtract(at).multiply(1, 0, 1).normalize().scale(0.9).add(0, 0.4, 0));
        }
    }

    // ------------------------------------------------------------------ on board

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (floor == null) floor = new Part[tiles.size()];
        for (int i = 0; i < floor.length; i++) floor[i] = Part.keep(floor[i], this, i, (float) TILE + 0.02f, 0.6f);
        lift = Part.keep(lift, this, LIFT, 1.8f, 0.25f);
        dish = Part.keep(dish, this, DISH, 1, 1.4f);
        ride(level);
        boolean aboard = !aboard(level).isEmpty();
        switch (act()) {
            case WARNING -> { if (age >= 50) { act(SHAKE); playSound(ElysiumRobots.RAM, 4, 0.5f); } }
            case SHAKE -> {
                if (age == 4) for (Player p : aboard(level)) if (!p.isShiftKeyDown()) {
                    Machine.fling(p, p.position().subtract(position()).multiply(1, 0, 1).normalize().scale(0.55).add(0, 0.55, 0));
                }
                if (age >= 24) { act(WALK); rested = level.getGameTime() + 700 + random.nextInt(500); }
            }
            case SURVEY -> {
                if (age % 15 == 0) level.playSound(null, getX(), getY() + DECK + 5, getZ(), ElysiumRobots.TICKING, getSoundSource(), 2, 0.7f + age / 100f);
                if (age >= SURVEY_TICKS) {
                    if (surveyor != null) {
                        surveyor.sendOverlayMessage(Component.literal("Survey taken. In the full world, this draws the country around you on the Atlas."));
                        level.playSound(null, surveyor.blockPosition(), ElysiumRobots.CHIRP, getSoundSource(), 1.5f, 0.6f);
                    }
                    act(WALK);
                }
            }
            default -> {
                if (!aboard) rested = Math.max(rested, level.getGameTime() + 400);
                else if (level.getGameTime() > rested) { level.playSound(null, getX(), getY() + DECK, getZ(), ElysiumRobots.WARN, getSoundSource(), 4, 0.5f); act(WARNING); }
            }
        }
    }

    private List<Player> aboard(ServerLevel level) {
        Vec3 d = position().add(0, DECK, 0);
        return level.getEntitiesOfClass(Player.class, new AABB(d, d).inflate(WIDE, 0, WIDE).setMinY(d.y - 0.5).setMaxY(d.y + 2.5), p -> !p.isSpectator() && !p.getAbilities().flying && p.getVehicle() == null);
    }

    /** Step on it, or use it: it takes you to the other end, and comes back down by itself. */
    private void ride(ServerLevel level) {
        if (lift == null) return;
        // hangs clear of the highest ground under it
        double ground = -99;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) ground = Math.max(ground, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(getX()) + x * 2, Mth.floor(getZ()) + z * 2));
        low += Mth.clamp(ground - getY() + 0.5 - low, -0.1, 0.25);
        hoist = Math.max(hoist, low);
        if (lift.isVehicle()) {
            hoist = Mth.clamp(hoist + lifting * LIFTS, low, DECK);
            if (tickCount % 12 == 0) lift.playSound(ElysiumRobots.TICKING, 0.8f, 0.6f);
            if (lifting > 0 && hoist >= DECK || lifting < 0 && hoist <= low) { lift.ejectPassengers(); waits = 60; }
            return;
        }
        if (waits > 0) { waits--; return; }
        if (called) {                                                               // wanted on deck: comes up, and waits there a while
            hoist = Math.min(DECK, hoist + LIFTS);
            if (hoist >= DECK) { called = false; waits = 200; }
            return;
        }
        if (hoist > low) {
            hoist = Math.max(low, hoist - LIFTS);
            return;
        }
        for (Player p : level.getEntitiesOfClass(Player.class, lift.getBoundingBox().inflate(0.2, 0.7, 0.2), p -> !p.isSpectator() && !p.isShiftKeyDown() && p.getVehicle() == null)) {
            board(p);
            return;
        }
    }

    private void board(Player p) {
        if (lift == null || lift.isVehicle()) return;
        lifting = hoist > DECK / 2 ? -1 : 1;
        p.startRiding(lift);
    }

    @Override
    public InteractionResult partUse(Player p, int i) {
        if (i != LIFT && i != DISH && i != hatch) return InteractionResult.PASS;
        if (level().isClientSide()) return InteractionResult.SUCCESS;
        if (i == hatch && hoist < DECK - 1) { if (lift != null && !lift.isVehicle()) called = true; }
        else if (i != DISH) board(p);
        else if (act() == WALK) { surveyor = p; act(SURVEY); }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean floor(int i) { return i != DISH; }

    @Override
    public Vec3 partAt(int i) {
        if (i == LIFT) return position().add(0, hoist - 0.25, 0);
        if (i == DISH) return position().add(-7, DECK, -4);
        double[] t = i < tiles.size() ? tiles.get(i) : null;
        return t == null ? null : position().add(t[0], DECK - 0.6, t[1]);
    }

    /** Each client moves its own player along with the deck. */
    private void carry(Vec3 going) {
        for (Player p : level().players()) {
            if (!p.isLocalPlayer()) continue;
            boolean rode = riding;
            riding = p.getVehicle() instanceof Part part && part.body() == this;
            // let off at the top, the client has the lift a little lower than the server does: put its player on the deck, not under it
            if (rode && !riding && p.getVehicle() == null && hoist > DECK - 5) p.setPos(p.getX(), getY() + DECK + 0.05, p.getZ());
            if (p.getAbilities().flying || p.getVehicle() != null) continue;
            Vec3 off = p.position().subtract(position());
            if (off.horizontalDistance() > WIDE + 1 || off.y < DECK - 1.5 || off.y > DECK + 1.6) continue;
            p.move(MoverType.SHULKER_BOX, going);
            // the deck heaves, and in jumps where the connection is slow: whoever it has come up through stands on it again
            double over = p.getY() - getY() - DECK;
            if (over >= 0 || Math.hypot(p.getX() - getX(), p.getZ() - getZ()) > WIDE - 0.5) continue;
            p.setPos(p.getX(), getY() + DECK + 0.001, p.getZ());
            if (p.getDeltaMovement().y < 0) p.setDeltaMovement(p.getDeltaMovement().multiply(1, 0, 1));
            p.setOnGround(true);
            p.resetFallDistance();
        }
    }

    @Override protected void animate() { }
    @Override protected void fall() { }
    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.GROAN; }
    @Override public float getVoicePitch() { return 0.5f; }
    @Override protected float getSoundVolume() { return 4; }
    @Override public int getAmbientSoundInterval() { return 320; }
}
