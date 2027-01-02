package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** What is alive among the great roots besides what lives on them. All of it goes by the {@link Pulse}. */
public final class Roots {
    private Roots() {}

    /**
     * Sits about as a lump of bark. It gets up for somebody who stops beside it, and for bone meal it leads the way to something
     * good in the wood and lights it up. A cut, and it is a lump again; hurt one, and the guards come.
     */
    public static final class Rootling extends Beast implements Pulse.Feels {
        public static final int LUMP = 1, POINT = 2, NO = 3;
        private final Set<BlockPos> shown = new HashSet<>();
        private BlockPos leads;
        private int alone, patience, hides;
        private Player friend;

        public Rootling(EntityType<? extends Rootling> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.55, 0.9}; }
        @Override protected boolean likes(ItemStack s) { return leads == null && s.is(Items.BONE_MEAL); }
        @Override protected SoundEvent getAmbientSound() { return doing() == LUMP ? null : SoundEvents.AZALEA_LEAVES_STEP; }
        @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.ROOTS_HIT; }
        @Override protected SoundEvent getDeathSound() { return SoundEvents.ROOTS_BREAK; }
        @Override public boolean isPushable() { return doing() != LUMP && super.isPushable(); }

        @Override
        public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) { go(LUMP); return super.finalizeSpawn(level, d, why, group); }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty() || leads != null || doing() == POINT) return false;
            leads = find(level);
            if (leads == null) { getNavigation().stop(); go(NO); playSound(SoundEvents.ROOTS_HIT, 1, 0.6f); return true; }       // it knows of nothing, and takes nothing
            take(by, hand, held);
            friend = by;
            patience = 20 * 60;
            go(0);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY(1), getZ(), 8, 0.3, 0.2, 0.3, 0);
            return true;
        }

        /** The nearest treasure in the wood about that it can walk up to and hasn't shown yet. */
        private BlockPos find(ServerLevel level) {
            List<BlockPos> all = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(blockPosition().offset(-28, -14, -28), blockPosition().offset(28, 14, 28)))
                if (level.isLoaded(p) && level.getBlockState(p).is(Pulse.TREASURES) && !shown.contains(p)) all.add(p.immutable());
            all.sort(Comparator.comparingDouble(p -> p.distSqr(blockPosition())));
            for (BlockPos p : all.subList(0, Math.min(10, all.size()))) {
                var path = getNavigation().createPath(p, 3);
                if (path != null && path.getEndNode() != null && path.getEndNode().asBlockPos().closerThan(p, 5)) return p;
            }
            return null;
        }

        @Override
        protected void live(ServerLevel level) {
            if (hides > 0) { hides--; if (doing() != LUMP) { getNavigation().stop(); go(LUMP); } return; }
            Player near = level.getNearestPlayer(getX(), getY(), getZ(), 16, e -> !e.isSpectator());
            switch (doing()) {
                case LUMP -> {
                    // it takes somebody standing quite still, and a moment to make up its mind
                    if (near == null || distanceTo(near) > 5 || near.getKnownMovement().horizontalDistanceSqr() > 1e-4) act().age = 0;
                    if (act().age > 30) { playSound(SoundEvents.ROOTS_PLACE, 1, 1.3f); alone = 0; go(0); setDeltaMovement(0, 0.3, 0); }
                }
                case NO -> { if (act().age > 24) go(0); }
                case POINT -> {
                    if (leads != null) face(Vec3.atCenterOf(leads), 30);
                    if (act().age % 30 == 5 && onGround()) { setDeltaMovement(0, 0.32, 0); if (leads != null) Pulse.start(level, leads, Pulse.Kind.SHOW, this); }
                    if (act().age > 200 || leads == null || !level.getBlockState(leads).is(Pulse.TREASURES)) { if (leads != null) shown.add(leads); leads = null; go(0); }
                }
                default -> {
                    if (leads != null) {
                        if (--patience <= 0 || friend == null || !friend.isAlive() || friend.level() != level) { leads = null; return; }
                        double far = Vec3.atCenterOf(leads).distanceTo(position());
                        if (far < 3.5 || far < 7 && getNavigation().isDone() && onGround()) { getNavigation().stop(); go(POINT); return; }
                        // it waits for whoever it leads
                        if (distanceTo(friend) > 9) { getNavigation().stop(); getLookControl().setLookAt(friend); if (tickCount % 30 == 0 && onGround()) setDeltaMovement(0, 0.28, 0); }
                        else if (tickCount % 10 == 0 && getNavigation().isDone() && !getNavigation().moveTo(getNavigation().createPath(leads, 3), 1.25)) patience -= 100;
                        return;
                    }
                    alone = near == null ? alone + 1 : 0;
                    if (alone > 200 || tickCount % 20 == 0 && random.nextInt(120) == 0) { getNavigation().stop(); go(LUMP); }
                }
            }
        }

        @Override
        public void feel(ServerLevel level, Pulse p, BlockPos where) { if (p.kind == Pulse.Kind.CUT || p.kind == Pulse.Kind.HURT) { hides = 160 + random.nextInt(120); leads = null; } }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            boolean hurt = super.hurtServer(level, source, amount);
            if (hurt && source.getEntity() instanceof LivingEntity who) {
                hides = 0;
                if (isAlive()) { go(0); Vec3 off = position().add(position().subtract(who.position()).multiply(1, 0, 1).normalize().scale(9)); getNavigation().moveTo(off.x, off.y, off.z, 1.7); }
                playSound(SoundEvents.ROOTS_BREAK, 2, 1.5f);
                Pulse.start(level, blockPosition().below(), Pulse.Kind.HURT, who);
                // those close by hear it even where no root runs
                for (Guard g : level.getEntitiesOfClass(Guard.class, getBoundingBox().inflate(16))) g.wake(who);
            }
            return hurt;
        }
    }

    /** A big knot with a flower in it. It wakes to a cut in the wood, or a hurt rootling, and goes for whoever did that, be it player or beast. */
    public static final class Guard extends Foe implements Pulse.Feels {
        public static final int SLEEP = 2;
        private int calm;
        public Guard(EntityType<? extends Guard> type, Level level) {
            super(type, level);
            xpReward = 15;
            act().reach = 3.6; act().arc = 110; act().damage = 11; act().push = 1; act().up = 0.4; act().windup = 28; act().cool = 36;
        }
        @Override protected double[] sizes() { return new double[]{0.8, 1.15}; }
        @Override protected boolean hunts(LivingEntity e) { return false; }
        @Override public boolean isPushable() { return doing() != SLEEP && super.isPushable(); }
        @Override public double ear() { return 4; }
        @Override protected SoundEvent getAmbientSound() { return doing() == SLEEP ? null : SoundEvents.CREAKING_AMBIENT; }
        @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.CREAKING_SWAY; }
        @Override protected SoundEvent getDeathSound() { return SoundEvents.CREAKING_DEATH; }

        @Override
        public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) { go(SLEEP); return super.finalizeSpawn(level, d, why, group); }

        void wake(LivingEntity who) {
            if (who == this || who instanceof Guard || who instanceof Player p && (p.isCreative() || p.isSpectator())) return;
            if (doing() == SLEEP) { go(0); act().rest = 30; playSound(SoundEvents.CREAKING_ACTIVATE, 2, 0.6f); }
            setTarget(who);
            calm = 0;
        }

        @Override
        public void feel(ServerLevel level, Pulse p, BlockPos where) {
            if ((p.kind == Pulse.Kind.CUT || p.kind == Pulse.Kind.HURT) && p.by instanceof LivingEntity who) wake(who);
            else if (p.kind == Pulse.Kind.STAMP && doing() == SLEEP) { level.broadcastEntityEvent(this, TWITCH); playSound(SoundEvents.CREAKING_SWAY, 0.8f, 0.6f); }
        }

        @Override
        protected void live(ServerLevel level) {
            if (doing() == SLEEP) { if (getTarget() != null) wake(getTarget()); return; }
            boolean idle = getTarget() == null || !getTarget().isAlive() || distanceTo(getTarget()) > 28;
            calm = idle ? calm + 1 : 0;
            if (calm > 160) { setTarget(null); getNavigation().stop(); go(SLEEP); return; }
            fight(level);
        }
        @Override public void warn(ServerLevel level) { playSound(SoundEvents.CREAKING_ATTACK, 1.5f, 0.6f); }
        @Override public void blow(ServerLevel level) { thud(level, ahead(2), 50); sweep(level); Pulse.start(level, blockPosition().below(), Pulse.Kind.STAMP, this); }
    }

    /** The end of a root, curled up. It feels for whoever goes by, and drinks for the root it belongs to. */
    public static final class Feeler extends Beast implements Pulse.Feels {
        public static final int OUT = 1;
        public Feeler(EntityType<? extends Feeler> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.7, 1.4}; }
        @Override protected void registerGoals() {}
        @Override protected boolean likes(ItemStack s) { return Netherlife.water(s); }
        @Override protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) { return !held.isEmpty() && Netherlife.pour(level, blockPosition().below(), by, hand); }
        @Override public boolean isPushable() { return false; }
        @Override protected void pushEntities() {}
        @Override protected SoundEvent getAmbientSound() { return null; }
        @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.ROOTS_HIT; }
        @Override protected SoundEvent getDeathSound() { return SoundEvents.ROOTS_BREAK; }

        @Override
        public void feel(ServerLevel level, Pulse p, BlockPos where) {
            if (p.kind == Pulse.Kind.CUT || p.kind == Pulse.Kind.HURT) { go(0); act().rest = 200; return; }        // and curls up tight
            if (act().rest > 0) return;
            if (doing() != OUT) { go(OUT); playSound(SoundEvents.ROOTS_PLACE, 0.5f, 0.5f); } else act().age = 0;
        }

        @Override
        protected void live(ServerLevel level) {
            setDeltaMovement(0, getDeltaMovement().y, 0);
            if (doing() != OUT) return;
            Player near = level.getNearestPlayer(this, 8);
            if (near != null) face(near.position(), 4);
            if (act().age > 90) go(0);
        }
    }
}
