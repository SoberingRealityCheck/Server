package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

/** Goes to light: a glowing block, or the lantern in someone's hand, which it then circles. A brush takes the glow off its wings as dust. */
public class Moth extends AmbientCreature implements Pulse.Feels {
    private static final int BRIGHT = 10;

    private BlockPos lamp;
    /** Bark that lit up, and until when it remembers. */
    private Vec3 glow;
    private int fades;
    private LivingEntity bearer;
    private Vec3 goal;
    private int dusted;
    private final double turn = random.nextBoolean() ? 1 : -1, wide = 1.4 + random.nextDouble() * 2.2, phase = random.nextDouble() * 6.3;

    public Moth(EntityType<? extends Moth> type, Level level) { super(type, level); setNoGravity(true); }

    static AttributeSupplier.Builder stats() { return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.FOLLOW_RANGE, 16); }

    static boolean lit(ItemStack s) { return s.getItem() instanceof BlockItem b && b.getBlock().defaultBlockState().getLightEmission() >= BRIGHT; }

    private boolean glows(BlockPos p) {
        var s = level().getBlockState(p);
        return s.getLightEmission() >= BRIGHT && s.getFluidState().isEmpty();
    }

    /** Where the light here comes from: up the slope of the light, block by block. Null when it ends at lava or fire. */
    private BlockPos source(ServerLevel level) {
        BlockPos at = blockPosition();
        for (int step = 0; step < 15; step++) {
            BlockPos best = at;
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                if (glows(next)) return next;
                if (level.getBrightness(LightLayer.BLOCK, next) > level.getBrightness(LightLayer.BLOCK, best)) best = next;
            }
            if (best == at) return null;
            at = best;
        }
        return null;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (dusted > 0) dusted--;
        if ((tickCount + getId()) % 20 == 0) {
            bearer = level.getNearestPlayer(getX(), getY(), getZ(), 14, p -> p instanceof LivingEntity l && p.isAlive() && !p.isSpectator() && (lit(l.getMainHandItem()) || lit(l.getOffhandItem())));
            if (lamp != null && (!glows(lamp) || random.nextInt(40) == 0)) lamp = null;
            if (lamp == null) lamp = source(level);
        }
        if (glow != null && tickCount > fades) glow = null;
        Vec3 want;
        Vec3 light = bearer != null ? bearer.position().add(0, bearer.getBbHeight() * 0.75, 0) : lamp != null ? Vec3.atCenterOf(lamp) : glow;
        if (light != null) {
            // round and round, never quite a circle
            double a = phase + turn * tickCount * 0.11, r = wide * (1 + 0.3 * Math.sin(tickCount * 0.037 + phase));
            want = light.add(r * Math.cos(a), 0.6 * Math.sin(tickCount * 0.09 + phase) + 0.3, r * Math.sin(a));
        } else {
            if (goal == null || goal.distanceTo(position()) < 1.5 || random.nextInt(80) == 0) {
                BlockPos p = blockPosition().offset(random.nextInt(17) - 8, random.nextInt(9) - 4, random.nextInt(17) - 8);
                goal = level.isLoaded(p) && level.getBlockState(p).isAir() && level.getFluidState(p.below(3)).isEmpty() ? Vec3.atCenterOf(p) : null;
            }
            want = goal == null ? position() : goal;
        }
        Vec3 to = want.subtract(position());
        double far = to.length();
        Vec3 push = far < 0.05 ? Vec3.ZERO : to.scale(Math.min(0.2, far * 0.2) / far);
        setDeltaMovement(getDeltaMovement().lerp(push, 0.18).add(random.nextGaussian() * 0.012, random.nextGaussian() * 0.02, random.nextGaussian() * 0.012));
        Vec3 v = getDeltaMovement();
        if (v.horizontalDistanceSqr() > 1e-4) { float yaw = (float) Math.toDegrees(Math.atan2(v.z, v.x)) - 90; setYRot(net.minecraft.util.Mth.rotLerp(0.2f, getYRot(), yaw)); setYBodyRot(getYRot()); setYHeadRot(getYRot()); }
    }

    @Override public double ear() { return 15; }
    @Override public double over() { return 20; }
    /** Any bark that glows will do, whatever set it off. */
    @Override public void feel(ServerLevel level, Pulse p, BlockPos where) { glow = Vec3.atCenterOf(where).add(0, 1.6, 0); fades = tickCount + 120 + random.nextInt(80); }
    /** Whether it is at a light just now, and easy to find. */
    boolean drawn() { return glow != null || lamp != null || bearer != null; }

    @Override public void travel(Vec3 input) { move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement()); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(Items.BRUSH) || dusted > 0) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel level) {
            spawnAtLocation(level, new ItemStack(Items.GLOWSTONE_DUST, 1 + random.nextInt(2)));
            level.sendParticles(ParticleTypes.WAX_ON, getX(), getY(0.5), getZ(), 8, 0.3, 0.3, 0.3, 0.5);
            playSound(SoundEvents.BRUSH_GENERIC, 1, 1.3f);
            held.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
            dusted = 6000 + random.nextInt(6000);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) {
        getAttribute(Attributes.SCALE).setBaseValue(0.45 + random.nextDouble() * 0.5);
        return super.finalizeSpawn(level, d, why, group);
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected float getSoundVolume() { return 0.35f; }
    @Override public int getAmbientSoundInterval() { return 300; }
    @Override protected SoundEvent getAmbientSound() { return Netherlife.SOUNDS.get("moth.ambient"); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return Netherlife.SOUNDS.get("moth.hurt"); }
    @Override protected SoundEvent getDeathSound() { return Netherlife.SOUNDS.get("moth.death"); }
}
