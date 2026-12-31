package dev.elysium.robots;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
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
    private static final float MENDS = 0.5f;
    private static final double TORCH = 1.7, NOTICES = 24;
    /** What a copper ingot buys: ten minutes, at most three ingots' worth, and one point of wear every this many ticks. */
    private static final int WAGE = 20 * 60 * 10, WEAR = 12;

    BlockPos post;
    private int slot;
    private UUID owner;
    private long until;
    private LivingEntity patient;
    private LivingEntity threat;
    private Walker aboard;
    private float climb;
    private int berth, dazed, hopped, smoking;
    private long smokeAt;

    // Client only.
    private Stance stance;

    public Mite(EntityType<? extends Mite> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 5).add(Attributes.MOVEMENT_SPEED, 0.36)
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
    /** Whether it is up on a machine's back. */
    public boolean aloft() { return aboard != null; }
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
        if (dazed > 0) {                                             // knocked off its perch: this is when to stamp on it
            dazed--;
            aboard = null;
            setNoGravity(false);
            getNavigation().stop();
            entityData.set(WELDING, -1);
            if (dazed % 5 == 0) Machine.sparks(level, position().add(0, 0.3, 0), 3, 0.1);
            return;
        }
        if (tickCount % 10 == 0) patient = look(level, boss);
        if (tickCount % 5 == 0) {
            threat = boss != null ? null : level.getNearestPlayer(this, NOTICES);
            if (threat == null && patient instanceof Machine m) threat = m.getTarget();
        }
        if (threat != null && (!Machine.fair(threat) || !threat.isAlive())) threat = null;
        dodge(level);
        if (patient != null && patient.isAlive()) {
            entityData.set(WELDING, mend(level) ? patient.getId() : -1);
            return;
        }
        down();
        if (boss != null && !boss.isSpectator()) {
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
        } else if (threat != null && distanceTo(threat) < 11 && hasLineOfSight(threat)) flee(level);
        else if (!hired() && tickCount % 20 == 0) keepUp(level);
        entityData.set(WELDING, -1);
    }

    /** Gets to the far side of its patient from whoever is about, climbs up if there is a back to climb on, and welds. */
    private boolean mend(ServerLevel level) {
        AABB box = patient.getBoundingBox();
        Vec3 me = position().add(0, 0.35, 0), middle = box.getCenter();
        getLookControl().setLookAt(middle);
        if (patient instanceof Walker w && w.perch(berth) != null) {
            if (aboard == null && box.distanceToSqr(me) < 4 && onGround()) {        // a jump, and hold on
                aboard = w;
                climb = 0;
                setNoGravity(true);
                getNavigation().stop();
                playSound(ElysiumRobots.CHIRP, 0.8f, 1.6f);
            }
        } else down();
        if (aboard != null) {
            climb = Math.min(1, climb + 0.12f);
            Vec3 to = position().lerp(aboard.perch(berth), climb);
            setPos(to.x, to.y + (climb < 0.7 ? 0.12 : 0), to.z);
            setDeltaMovement(Vec3.ZERO);
            fallDistance = 0;
            setYRot(aboard.getYRot() + (berth % 2 == 0 ? 90 : -90));
            yBodyRot = yHeadRot = getYRot();
            if (climb < 1) return false;
        } else {
            Vec3 away = threat == null ? me.subtract(middle) : middle.subtract(threat.position());
            Vec3 lee = middle.add(away.multiply(1, 0, 1).normalize().yRot((berth - 1) * 0.6f).scale(box.getXsize() * 0.5 + 0.9));
            boolean there = box.distanceToSqr(me) < TORCH * TORCH;
            if (tickCount % 8 == 0 && (!there || threat != null && lee.distanceToSqr(position()) > 4)) getNavigation().moveTo(lee.x, patient.getY(), lee.z, 1.35);
            if (!there) return false;
        }
        if (tickCount % 10 == 0) {
            patient.heal(MENDS / 2);
            if (patient instanceof Walker w) w.splint(10);
            weld(level, patient);
        }
        // out in the open with its patient failing: smoke, and they have to come in to see
        if (threat != null && patient.getHealth() < patient.getMaxHealth() * 0.45f && level.getGameTime() > smokeAt && distanceTo(threat) < 20) {
            smokeAt = level.getGameTime() + 500 + random.nextInt(200);
            smoking = 70;
            playSound(ElysiumRobots.VENT, 1.2f, 1.7f);
        }
        if (smoking > 0 && smoking-- % 2 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, middle.x, patient.getY() + 1, middle.z, 6, 1.9, 0.9, 1.9, 0.012);
        return true;
    }

    private void down() {
        if (aboard == null) return;
        aboard = null;
        setNoGravity(false);
        setDeltaMovement((random.nextDouble() - 0.5) * 0.3, 0.2, (random.nextDouble() - 0.5) * 0.3);
    }

    /** A quick hop out from under an arrow, or from somebody near enough to strike who has it in their eye. */
    private void dodge(ServerLevel level) {
        if (hopped > 0) hopped--;
        if (hopped > 0 || aboard != null || !onGround() || hired()) return;
        Vec3 from = null;
        for (Projectile p : level.getEntitiesOfClass(Projectile.class, getBoundingBox().inflate(7), p -> !(p.getOwner() instanceof Machine) && p.getDeltaMovement().lengthSqr() > 0.05)) {
            Vec3 to = position().subtract(p.position()), way = p.getDeltaMovement().normalize();
            if (to.dot(way) > 0 && to.subtract(way.scale(to.dot(way))).length() < 1.1) from = way;
        }
        if (from == null && threat != null && distanceTo(threat) < 3.6) {
            Vec3 to = getEyePosition().subtract(threat.getEyePosition()).normalize();
            if (threat.getLookAngle().dot(to) > 0.93) from = to;
        }
        if (from == null) return;
        hopped = 34 + random.nextInt(24);                            // it needs a while before it can again
        Vec3 side = new Vec3(-from.z, 0, from.x).normalize().scale(random.nextBoolean() ? 0.55 : -0.55);
        if (!level.noCollision(this, getBoundingBox().move(side.scale(2.5)).move(0, 0.3, 0))) side = side.scale(-1);
        setDeltaMovement(side.x, 0.3, side.z);
        hurtMarked = true;
        playSound(ElysiumRobots.CHIRP, 0.9f, 1.8f);
    }

    /** Stays within call of a machine that is in a fight, so as to be there when it is hurt. */
    private void keepUp(ServerLevel level) {
        Machine near = null;
        for (Machine m : level.getEntitiesOfClass(Machine.class, getBoundingBox().inflate(40, 14, 40), m -> m.isAlive() && m.getTarget() != null))
            if (near == null || distanceToSqr(m) < distanceToSqr(near)) near = m;
        if (near == null || distanceTo(near) < 8) return;
        Vec3 back = near.position().subtract(near.getTarget().position()).multiply(1, 0, 1).normalize().scale(4).add(near.position());
        getNavigation().moveTo(back.x, near.getY(), back.z, 1.2);
    }

    /** With nothing to mend and somebody after it, it runs for the nearest machine that can fight, screaming, and sets it on them. */
    private void flee(ServerLevel level) {
        if (tickCount % 10 != 0) return;
        Machine help = null;
        for (Machine m : level.getEntitiesOfClass(Machine.class, getBoundingBox().inflate(32, 12, 32), LivingEntity::isAlive))
            if (help == null || distanceToSqr(m) < distanceToSqr(help)) help = m;
        if (help == null) return;                                    // then its ordinary fear will have to do
        Vec3 behind = help.position().subtract(threat.position()).multiply(1, 0, 1).normalize().scale(help.getBbWidth() * 0.5 + 1.2).add(help.position());
        getNavigation().moveTo(behind.x, help.getY(), behind.z, 1.5);
        if (help.getTarget() == null && distanceTo(threat) < 7) {
            playSound(ElysiumRobots.CHIRP, 1.6f, 1.9f);
            help.setTarget(threat);
        }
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

    /** Which damaged machine on its side needs it most: the enemy ones, or while it is hired the ones that are not. */
    private LivingEntity look(ServerLevel level, Player boss) {
        LivingEntity best = null;
        double most = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(NOTICES, 10, NOTICES),
                e -> e != this && e.isAlive() && Machine.is(e, Machine.MACHINES) && e.getHealth() < e.getMaxHealth()
                        && (e instanceof Mite || Machine.is(e, Machine.ROBOTS) != hired()))) {
            if (boss != null && e.distanceToSqr(boss) > 256) continue;
            // the worst hurt near by first, and no crowding: two to a patient while there are others to see to
            int busy = 0;
            for (Mite m : level.getEntitiesOfClass(Mite.class, getBoundingBox().inflate(NOTICES), m -> m != this && m.patient == e)) busy++;
            double worth = 1 - e.getHealth() / e.getMaxHealth() - Math.sqrt(distanceToSqr(e)) / 30 - Math.max(0, busy - 1) * 0.5 + (e == patient ? 0.25 : 0) - (e instanceof Mite ? 0.4 : 0);
            if (best == null || worth > most) {
                best = e;
                most = worth;
                berth = busy;
            }
        }
        return best;
    }

    private void weld(ServerLevel level, Entity on) {
        Vec3 to = on.getBoundingBox().getCenter(), from = position().add(0, 0.35, 0);
        Vec3 skin = on.getBoundingBox().clip(from, to).orElse(to);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, skin.x, skin.y, skin.z, 3, 0.05, 0.05, 0.05, 0.25);
        if (random.nextInt(3) == 0) playSound(ElysiumRobots.WELD, 0.5f, 0.9f + random.nextFloat() * 0.3f);
    }

    @Override public boolean isInWall() { return aboard == null && super.isInWall(); }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (aboard != null && source.getEntity() != null && !(source.getEntity() instanceof Machine)) {   // struck off its perch: on its back, open
            Vec3 off = position().subtract(aboard.position()).multiply(1, 0, 1).normalize();
            aboard = null;
            setNoGravity(false);
            setDeltaMovement(off.x * 0.45, 0.35, off.z * 0.45);
            hurtMarked = true;
            dazed = 50;
            if (getHealth() > 1) amount = Math.min(amount, getHealth() - 1);
        }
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
