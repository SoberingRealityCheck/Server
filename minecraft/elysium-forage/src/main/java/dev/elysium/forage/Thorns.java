package dev.elysium.forage;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

    private static final Map<Entity, Long> LAST = Collections.synchronizedMap(new WeakHashMap<>());

    /** On both sides, because a player's own game moves the player and the mount. No thorns: it only slows. */
    public static void touch(Entity e, @Nullable DamageSource thorns) {
        if (!(e instanceof LivingEntity creature)) return;
        creature.resetFallDistance();                              // they have always broken a fall
        if (creature.isPassenger()) return;                        // the mount wades through, not the rider
        if (!(creature.getControllingPassenger() instanceof Player))
            creature.setDeltaMovement(creature.getDeltaMovement().multiply(DRAG, 1, DRAG));
        if (thorns == null || !(creature.level() instanceof ServerLevel level) || covered(creature)) return;
        Vec3 moved = creature.isClientAuthoritative() ? creature.getKnownMovement() : creature.oldPosition().subtract(creature.position());
        if (Math.abs(moved.x) < STIR && Math.abs(moved.z) < STIR) return;
        long now = level.getGameTime();
        Long last = LAST.get(creature);
        if (last != null && now >= last && now - last < EVERY) return;
        LAST.put(creature, now);
        creature.hurtServer(level, thorns, SCRATCH);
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
