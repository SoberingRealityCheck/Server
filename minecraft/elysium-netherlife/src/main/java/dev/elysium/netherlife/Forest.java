package dev.elysium.netherlife;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Crimson and warped forests, and the spore fields' small mushroom people. */
public final class Forest {
    private Forest() {}

    /** Has a nose for what lies under the ground. For a crimson fungus it digs, and leaves you what it finds. */
    public static final class Cerobeetle extends Beast {
        public static final int DIG = 1;
        public Cerobeetle(EntityType<? extends Cerobeetle> type, Level level) { super(type, level); act().rest = 0; }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.CRIMSON_FUNGUS); }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty() || doing() != 0 || !onGround()) return false;
            if (act().rest > 0) { level.sendParticles(ParticleTypes.SMOKE, getX(), getY(1), getZ(), 6, 0.4, 0.1, 0.4, 0); return true; }   // still full
            take(by, hand, held);
            getNavigation().stop();
            go(DIG);
            return true;
        }

        private ItemStack find() {
            int n = random.nextInt(100);
            return n < 3 ? new ItemStack(Items.ANCIENT_DEBRIS) : n < 30 ? new ItemStack(Items.RAW_GOLD, 1 + random.nextInt(2)) : n < 65 ? new ItemStack(Items.QUARTZ, 2 + random.nextInt(5)) : n < 85 ? new ItemStack(Items.GLOWSTONE_DUST, 2 + random.nextInt(4)) : new ItemStack(Items.MAGMA_CREAM, 1 + random.nextInt(2));
        }

        @Override
        protected void live(ServerLevel level) {
            if (doing() != DIG) return;
            if (act().age % 4 == 0) {
                var s = level.getBlockState(blockPosition().below());
                Vec3 at = ahead(1.2);
                if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, getY() + 0.1, at.z, 12, 0.3, 0.1, 0.3, 0.1);
                playSound(SoundEvents.ROOTED_DIRT_BREAK, 0.8f, 0.8f);
            }
            if (act().age < 70) return;
            spawnAtLocation(level, find());
            act().rest = 4800 + random.nextInt(4800);
            go(0);
        }
    }

    /** For a warped fungus it goes along with you a while, and no enderman near it takes offence. */
    public static final class Warpbeetle extends Beast {
        private Player friend;
        private int left;
        public Warpbeetle(EntityType<? extends Warpbeetle> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.8, 1.2}; }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.WARPED_FUNGUS); }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty()) return false;
            take(by, hand, held);
            friend = by;
            left = 20 * 60 * 10;
            level.broadcastEntityEvent(this, (byte) 7);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            mark(left > 0 ? 1 : 0);
            if (left <= 0 || friend == null || !friend.isAlive() || friend.level() != level) { left = 0; friend = null; return; }
            left--;
            if (tickCount % 10 == 0 && distanceTo(friend) > 4) getNavigation().moveTo(friend, 1.4);
            if (distanceTo(friend) > 20 && onGround() && friend.onGround()) { level.sendParticles(ParticleTypes.PORTAL, getX(), getY(0.5), getZ(), 20, 0.3, 0.3, 0.3, 0.3); teleportTo(friend.getX(), friend.getY(), friend.getZ()); playSound(SoundEvents.ENDERMAN_TELEPORT, 0.5f, 1.6f); }
            for (EnderMan e : level.getEntitiesOfClass(EnderMan.class, getBoundingBox().inflate(16), e -> e.getTarget() instanceof Player)) { e.stopBeingAngry(); e.setTarget(null); }
        }
    }

    /** Keeps its distance and raises an arm; the ground stirs where you stand, and a vine comes up there. Keep moving. */
    public static final class Whisperer extends Foe {
        public static final int CALL = 1;
        private Vec3 spot;
        public Whisperer(EntityType<? extends Whisperer> type, Level level) { super(type, level); xpReward = 9; }

        /** 0 in the crimson woods, 1 in the warped. */
        @Override
        public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level, net.minecraft.world.DifficultyInstance d, net.minecraft.world.entity.EntitySpawnReason why, net.minecraft.world.entity.SpawnGroupData group) {
            mark(level.getBiome(blockPosition()).is(net.minecraft.world.level.biome.Biomes.WARPED_FOREST) ? 1 : 0);
            return super.finalizeSpawn(level, d, why, group);
        }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            if (doing() == 0) {
                if (prey == null || !prey.isAlive()) return;
                getLookControl().setLookAt(prey, 30, 30);
                double d = distanceTo(prey);
                boolean sees = hasLineOfSight(prey);
                if (d < 15 && sees && act().rest == 0) { getNavigation().stop(); spot = null; go(CALL); playSound(voice("call"), 1.4f, 1); }
                else if (tickCount % 10 == 0) {
                    if (d > 11 || !sees) getNavigation().moveTo(prey, 1);
                    else if (d < 6) { Vec3 off = position().add(position().subtract(prey.position()).multiply(1, 0, 1).normalize().scale(7)); getNavigation().moveTo(off.x, off.y, off.z, 1.2); }
                    else getNavigation().stop();
                }
                return;
            }
            if (prey == null) { go(0); return; }
            face(prey.position(), 20);
            if (act().age == 8) spot = prey.position();
            if (spot != null && act().age % 2 == 0) {
                var s = level.getBlockState(net.minecraft.core.BlockPos.containing(spot).below());
                if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), spot.x, spot.y + 0.1, spot.z, 10, 0.5, 0.05, 0.5, 0.05);
            }
            if (act().age < 30) return;
            if (spot != null) {
                // one where you were, and a few about it
                for (int i = 0, n = 1 + random.nextInt(3); i < n; i++) {
                    Vec3 at = i == 0 ? spot : spot.add(random.nextGaussian() * 1.8, 0, random.nextGaussian() * 1.8);
                    if (level.getBlockState(net.minecraft.core.BlockPos.containing(at).below()).isAir() || !level.getBlockState(net.minecraft.core.BlockPos.containing(at)).getCollisionShape(level, net.minecraft.core.BlockPos.containing(at)).isEmpty()) continue;
                    Vine v = (Vine) Netherlife.KINDS.get("vine").create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
                    if (v == null) break;
                    v.snapTo(at.x, at.y, at.z, random.nextFloat() * 360, 0);
                    v.finalizeSpawn(level, level.getCurrentDifficultyAt(v.blockPosition()), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED, null);
                    v.mark(mark());
                    level.addFreshEntity(v);
                }
            }
            act().rest = 90 + random.nextInt(50);
            go(0);
        }
    }

    /** What a whisperer calls up: it holds whoever it came up under until it withers or is cut. */
    public static final class Vine extends Foe {
        public static final int UP = 1;
        public Vine(EntityType<? extends Vine> type, Level level) { super(type, level); act().reach = 0.7; act().arc = 360; act().damage = 4; act().push = 0; act().up = 0.1; }
        @Override protected void registerGoals() {}
        @Override public boolean isPushable() { return false; }
        @Override protected void pushEntities() {}

        @Override
        protected void live(ServerLevel level) {
            setDeltaMovement(0, getDeltaMovement().y, 0);
            if (tickCount < 3) { if (doing() != UP) { go(UP); playSound(voice("burst"), 1, 1); sweep(level); } return; }
            if (tickCount > 110) { if (doing() != 0) { go(0); playSound(voice("down"), 1, 1); } if (tickCount > 118) discard(); return; }
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.45), this::foe)) e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 4, false, false), this);
        }
        @Override protected boolean shouldDropLoot(ServerLevel level) { return false; }
    }

    /** Becomes whatever mushroom it is given, and by and by sheds a few more of the same. */
    public static final class Shroomloin extends Beast {
        private static final Item[] KINDS = {Items.CRIMSON_FUNGUS, Items.WARPED_FUNGUS, Items.RED_MUSHROOM, Items.BROWN_MUSHROOM};
        private int ripe = -1;
        public Shroomloin(EntityType<? extends Shroomloin> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.7, 1.3}; }
        private static int kind(ItemStack s) { for (int i = 0; i < KINDS.length; i++) if (s.is(KINDS[i])) return i; return -1; }
        @Override protected boolean likes(ItemStack s) { return kind(s) >= 0; }

        @Override
        public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level, net.minecraft.world.DifficultyInstance d, net.minecraft.world.entity.EntitySpawnReason why, net.minecraft.world.entity.SpawnGroupData group) {
            mark(random.nextInt(KINDS.length));
            return super.finalizeSpawn(level, d, why, group);
        }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty() || ripe > 0) return false;
            mark(kind(held));
            take(by, hand, held);
            ripe = 20 * (60 + random.nextInt(120));
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY(1), getZ(), 8, 0.3, 0.2, 0.3, 0);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            if (ripe < 0) return;
            if (ripe < 60) { getNavigation().stop(); if (doing() == 0) go(1); }      // it shakes before they come off
            if (--ripe > 0) return;
            ripe = -1;
            go(0);
            spawnAtLocation(level, new ItemStack(KINDS[mark()], 2 + random.nextInt(3)));
            playSound(SoundEvents.FUNGUS_BREAK, 1, 1.2f);
        }
    }
}
