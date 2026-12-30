package dev.elysium.pigeons;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * What a pigeon does while its flock is down, after Envelope's pigeon: it settles on its feet for a while, and it eats
 * seeds that lie near. When the flock lands and leaves stays with Birds and Flocks. This goal takes no flags: were it to
 * push the flock's own ground goal aside, the bird would go back to flying.
 */
final class GroundHabits extends Goal {
    private static final int SIGHT = 12;
    private static final int BITE = 14;

    private final SmallBird bird;
    /** Ticks left to sit, 0 when it stands. */
    private int sitting;
    private int eating;
    private ItemEntity seeds;
    /** Seeds it still wants, and when it is hungry again. */
    private int appetite;
    private long hungry;

    GroundHabits(SmallBird bird) { this.bird = bird; }

    private boolean down() { return bird.isGroundActivity() && bird.onGround() && !bird.isInLiquid(); }

    @Override public boolean canUse() { return down(); }
    @Override public boolean canContinueToUse() { return down(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        rise();
        if (eating > 0) bird.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        eating = 0;
        seeds = null;
    }

    @Override
    public void tick() {
        if (eating > 0) { eat(); return; }
        if (seeds == null && bird.tickCount % 10 == bird.getId() % 10) look();
        if (seeds != null) { fetch(); return; }
        if (sitting > 0) {
            bird.getNavigation().stop();
            if (--sitting == 0) rise();
        } else if (bird.getRandom().nextInt(300) == 0) {
            sitting = 160 + bird.getRandom().nextInt(400);
            bird.setPose(Pose.SITTING);
        }
    }

    private void rise() {
        sitting = 0;
        if (bird.getPose() == Pose.SITTING) bird.setPose(Pose.STANDING);
    }

    private static boolean food(ItemEntity i) { return i.isAlive() && i.onGround() && !i.hasPickUpDelay() && i.getItem().is(ElysiumPigeons.FOOD); }

    private void look() {
        long now = bird.level().getGameTime();
        if (appetite <= 0) {
            if (now < hungry) return;
            appetite = 3 + bird.getRandom().nextInt(5);
        }
        double best = Double.MAX_VALUE;
        for (ItemEntity i : bird.level().getEntitiesOfClass(ItemEntity.class, bird.getBoundingBox().inflate(SIGHT, 3, SIGHT), GroundHabits::food)) {
            double d = i.distanceToSqr(bird);
            if (d < best) { best = d; seeds = i; }
        }
        if (seeds != null) rise();
    }

    private void fetch() {
        if (!food(seeds) || seeds.distanceToSqr(bird) > 400) { seeds = null; return; }
        bird.getLookControl().setLookAt(seeds);
        if (seeds.distanceToSqr(bird) > 0.8) {
            if (bird.tickCount % 5 == 0 && !bird.getNavigation().moveTo(seeds, 1.2)) seeds = null;     // out of reach
            return;
        }
        bird.getNavigation().stop();
        ItemStack rest = seeds.getItem().copy();
        bird.setItemSlot(EquipmentSlot.MAINHAND, rest.split(1));
        bird.setDropChance(EquipmentSlot.MAINHAND, 0);
        if (rest.isEmpty()) seeds.discard(); else seeds.setItem(rest);
        seeds = null;
        eating = BITE;
        if (--appetite <= 0) hungry = bird.level().getGameTime() + 1200 + bird.getRandom().nextInt(2400);
    }

    private void eat() {
        bird.getNavigation().stop();
        if (--eating == BITE / 2 && bird.level() instanceof ServerLevel level) {
            ItemStack seed = bird.getMainHandItem();
            float yaw = bird.yBodyRot * Mth.DEG_TO_RAD;
            if (!seed.isEmpty()) level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(seed)),
                    bird.getX() - Mth.sin(yaw) * 0.3, bird.getY() + 0.1, bird.getZ() + Mth.cos(yaw) * 0.3, 3, 0.06, 0.03, 0.06, 0.02);
            PigeonSounds.play(level, bird, PigeonSounds.EAT, 0.4f);
        }
        if (eating == 0) bird.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }
}
