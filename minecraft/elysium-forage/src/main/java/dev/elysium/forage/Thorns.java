package dev.elysium.forage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Prickly pears and sweet berry bushes scratch and do not hold. Both used to stop whatever touched them dead on every tick, as a
 * cobweb does, and hurt it twice a second for as long as it was stuck there.
 */
public final class Thorns {
    private static final float SCRATCH = 0.5f;
    /** Ticks between two scratches, however many plants are touched. */
    private static final int EVERY = 40;
    /** What is left of the speed of someone on foot, for each plant touched, each tick. Three in ten slower at the most. */
    private static final double DRAG = 0.9;
    /** The least movement in a tick that scratches, as for the game's own berry bushes. */
    private static final double STIR = 0.003;

    /** Ticks between two rustles. */
    private static final int RUSTLE = 8;

    private static final Map<Entity, Long> SCRATCHED = Collections.synchronizedMap(new WeakHashMap<>()), RUSTLED = Collections.synchronizedMap(new WeakHashMap<>());
    /** While a scratch is dealt: a horse would rear at one in three, which stops it among the thorns (AbstractHorseMixin). */
    public static boolean scratching;

    /** On both sides, because a player's own game moves the player and the mount. No thorns: it only slows. */
    public static void touch(BlockState plant, BlockPos pos, Entity e, @Nullable DamageSource thorns) {
        if (!(e instanceof LivingEntity creature)) return;
        creature.resetFallDistance();                              // they have always broken a fall
        if (creature.isPassenger()) return;                        // the mount wades through, not the rider
        // Only on the ground, so that nobody is slowed who flies or glides over.
        if (creature.onGround() && !(creature.getControllingPassenger() instanceof Player))
            creature.setDeltaMovement(creature.getDeltaMovement().multiply(DRAG, 1, DRAG));
        if (!(creature.level() instanceof ServerLevel level) || creature.isSpectator()) return;
        Vec3 moved = creature.isClientAuthoritative() ? creature.getKnownMovement() : creature.oldPosition().subtract(creature.position());
        if (Math.abs(moved.x) < STIR && Math.abs(moved.z) < STIR) return;
        if (due(RUSTLED, creature, level, RUSTLE)) {
            var sound = plant.getSoundType();
            level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, 0.5f, sound.getPitch() * (0.8f + level.getRandom().nextFloat() * 0.3f));
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, plant), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.25, 0.2, 0.25, 0);
        }
        if (thorns == null || covered(creature) || !due(SCRATCHED, creature, level, EVERY)) return;
        boolean marked = creature.hurtMarked;
        scratching = true;
        try { creature.hurtServer(level, thorns, SCRATCH); } finally { scratching = false; }
        // Or the server's idea of its speed, which is about none, goes to the player's game and stops it short.
        creature.hurtMarked = marked;
    }

    private static boolean due(Map<Entity, Long> last, Entity e, ServerLevel level, int every) {
        long now = level.getGameTime();
        Long then = last.get(e);
        if (then != null && now >= then && now - then < every) return false;
        last.put(e, now);
        return true;
    }

    /** Legs that the spines don't reach: leggings and boots, or an animal's armor. */
    private static boolean covered(LivingEntity e) {
        return e.hasItemInSlot(EquipmentSlot.BODY) || e.hasItemInSlot(EquipmentSlot.LEGS) && e.hasItemInSlot(EquipmentSlot.FEET);
    }

    /** Whether picking the fruit pricks: only with nothing to pick it with, in either hand. */
    public static boolean pricks(Player picker) { return !tool(picker.getMainHandItem()) && !tool(picker.getOffhandItem()); }

    private static boolean tool(ItemStack s) { return s.has(DataComponents.TOOL) || s.has(DataComponents.WEAPON) || s.isDamageableItem(); }

    private Thorns() {}
}
