package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Open lava. */
public final class Serpent extends Foe {
    public static final int LURK = 1, LEAP = 2;
    private static final int FLIGHT = 36;
    /** Client: where its head has been, newest first; its body follows. */
    public final Vec3[] been = new Vec3[90];

    private Vec3 want, from, to;
    private double over;

    public Serpent(EntityType<? extends Serpent> type, Level level) { super(type, level); xpReward = 25; noPhysics = true; }
    @Override protected boolean flies() { return true; }
    @Override protected double[] sizes() { return new double[]{1.1, 1.8}; }

    /** It goes for those out over the lava or at its edge, never for anyone on or beside a strider. */
    @Override
    protected boolean hunts(LivingEntity e) {
        if (!(level() instanceof ServerLevel level) || strider(level, e)) return false;
        for (int dy = 0; dy < 12; dy++) for (int[] d : new int[][]{{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}}) if (lava(level, e.blockPosition().offset(d[0], -dy, d[1]))) return true;
        return false;
    }

    private static boolean lava(ServerLevel level, BlockPos p) { return level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA); }
    /** A strider, or whoever rides one. */
    static boolean carried(Entity e) {
        for (Entity v = e; v != null; v = v.getVehicle()) if (v instanceof Strider) return true;
        return false;
    }
    private static boolean strider(ServerLevel level, LivingEntity e) {
        return carried(e) || !level.getEntitiesOfClass(Strider.class, e.getBoundingBox().inflate(14)).isEmpty();
    }

    /** The lava's top in this column near y, or null. */
    static Double surface(ServerLevel level, double x, double y, double z) {
        for (int dy = 12; dy > -24; dy--) {
            BlockPos p = BlockPos.containing(x, y + dy, z);
            if (lava(level, p) && level.getBlockState(p.above()).isAir()) return (double) p.getY() + 0.9;
        }
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        System.arraycopy(been, 0, been, 1, been.length - 1);
        been[0] = position();
    }

    @Override
    protected void live(ServerLevel level) {
        LivingEntity prey = getTarget();
        if (prey != null && !hunts(prey) && doing() != LEAP) { setTarget(null); prey = null; }
        switch (doing()) {
            case LURK -> {
                Double top = surface(level, getX(), getY(), getZ());
                steer(new Vec3(getX(), (top == null ? getY() : top) - 2.6, getZ()), 0.2, 0.2);
                level.sendParticles(ParticleTypes.LAVA, getX(), (top == null ? getY() : top) + 0.3, getZ(), 2, 0.8, 0, 0.8, 0);
                if (act().age % 7 == 0) playSound(SoundEvents.LAVA_POP, 2, 0.5f);
                if (act().age < 32) return;
                if (prey == null || top == null) { go(0); return; }
                from = position();
                Vec3 far = prey.position().subtract(from).multiply(2, 0, 2);
                to = null;
                for (double k = 1; k < 1.7 && to == null; k += 0.15) { Double end = surface(level, from.x + far.x * k, prey.getY(), from.z + far.z * k); if (end != null) to = new Vec3(from.x + far.x * k, end - 2, from.z + far.z * k); }
                if (to == null) { act().rest = 60; go(0); return; }
                over = Math.min(from.y + 16, prey.getY() + 1);
                playSound(voice("idle"), 4, 0.8f);
                go(LEAP);
            }
            case LEAP -> {
                double t = Math.min(1, act().age / (double) FLIGHT);
                double lift = over - (from.y + to.y) / 2;
                Vec3 at = from.lerp(to, t).add(0, lift * 4 * t * (1 - t), 0);
                setDeltaMovement(at.subtract(position()));
                face(position().add(getDeltaMovement().scale(5)), 90);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.5), e -> foe(e) && !strider(level, e))) hit(level, e, 8, 0.5, 0.25);
                if (act().age == 4 || act().age == FLIGHT - 3) { level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 1, getZ(), 30, 1, 0.3, 1, 0); playSound(SoundEvents.STRIDER_STEP_LAVA, 3, 0.6f); }
                if (t >= 1) { act().rest = 130 + random.nextInt(80); go(0); }
            }
            default -> {
                if (prey != null) {
                    double a = tickCount * 0.03 + getId();
                    want = prey.position().add(11 * Math.cos(a), 0, 11 * Math.sin(a));
                    if (act().rest == 0 && position().subtract(prey.position()).horizontalDistance() < 15) { go(LURK); return; }
                } else if (want == null || position().subtract(want).horizontalDistance() < 3 || random.nextInt(200) == 0) want = position().add(random.nextInt(41) - 20, 0, random.nextInt(41) - 20);
                Double top = surface(level, want.x, getY(), want.z);
                if (top == null) { want = null; setDeltaMovement(getDeltaMovement().scale(0.8)); return; }
                Vec3 step = position().add(want.subtract(position()).multiply(1, 0, 1).normalize().scale(2));
                Double near = surface(level, step.x, getY(), step.z);
                if (near == null) { want = position().add(getDeltaMovement().scale(-20)).add(random.nextInt(17) - 8, 0, random.nextInt(17) - 8); setDeltaMovement(getDeltaMovement().scale(0.5)); return; }
                steer(new Vec3(want.x, near - 0.7 + 0.5 * Math.sin(tickCount * 0.12), want.z), prey != null ? 0.42 : 0.2, 0.1);
                setDeltaMovement(getDeltaMovement().x, Math.clamp(near - 0.7 + 0.5 * Math.sin(tickCount * 0.12) - getY(), -0.2, 0.2), getDeltaMovement().z);
                face(position().add(getDeltaMovement().multiply(20, 0, 20)), 10);
            }
        }
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override protected float getSoundVolume() { return 2; }
    @Override public boolean isInWall() { return false; }
}
