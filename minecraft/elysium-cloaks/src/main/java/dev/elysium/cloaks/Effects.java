package dev.elysium.cloaks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.CampfireBlock;
import org.apache.commons.lang3.mutable.MutableFloat;

/** What each piece does. */
public final class Effects {
    /** Cape: added to sprinting speed, and to the push of a jump (1.44 blocks high instead of 1.25, still under a fence's 1.5). */
    private static final AttributeModifier SPRINT = more("cape_sprint", 0.10), JUMP = more("cape_jump", 0.08);
    /** Cape: the level of Feather Falling it counts as, on top of any on the boots. */
    private static final int FEATHER_FALLING = 1;
    /** Cloak: the share of its usual distance from which a creature notices the wearer, walking and sneaking. */
    private static final double HIDDEN = 0.75, HIDDEN_SNEAKING = 0.5;
    /** Serape: blocks from a lit campfire, ticks between half hearts, and ticks after a fight before it starts. */
    private static final int REACH = 5, EVERY = 60, AFTER_FIGHT = 100;

    private Effects() {}

    private static AttributeModifier more(String name, double share) {
        return new AttributeModifier(ElysiumCloaks.id(name), share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    static void tick(ServerPlayer p) {
        boolean cape = CloakItem.worn(p) == Cut.CAPE;
        set(p, Attributes.MOVEMENT_SPEED, SPRINT, cape && p.isSprinting());
        set(p, Attributes.JUMP_STRENGTH, JUMP, cape);
        warm(p);
    }

    /** Never saved with the player, so nothing stays behind if the mod goes. */
    private static void set(ServerPlayer p, net.minecraft.core.Holder<Attribute> what, AttributeModifier modifier, boolean on) {
        AttributeInstance a = p.getAttribute(what);
        if (a == null || a.hasModifier(modifier.id()) == on) return;
        if (on) a.addTransientModifier(modifier);
        else a.removeModifier(modifier.id());
    }

    /** Protection against this damage, with the cape's Feather Falling, as strong as the datapacks make that enchantment. */
    public static float protection(ServerLevel level, LivingEntity wearer, DamageSource source, float points) {
        if (CloakItem.worn(wearer) != Cut.CAPE) return points;
        MutableFloat sum = new MutableFloat(points);
        level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.FEATHER_FALLING)
                .ifPresent(e -> e.value().modifyDamageProtection(level, FEATHER_FALLING, BackSlot.get(wearer), wearer, source, sum));
        return sum.floatValue();
    }

    /** Asked by hunting monsters and by shy animals alike. */
    public static double seen(LivingEntity wearer, double share) {
        if (CloakItem.worn(wearer) != Cut.CLOAK || wearer.isSprinting()) return share;
        return share * (wearer.isDiscrete() ? HIDDEN_SNEAKING : HIDDEN);
    }

    private static void warm(ServerPlayer p) {
        if ((p.tickCount + p.getId()) % EVERY != 0 || CloakItem.worn(p) != Cut.SERAPE) return;
        if (!p.isAlive() || p.getHealth() >= p.getMaxHealth()) return;
        if (p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < AFTER_FIGHT) return;
        BlockPos at = p.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-REACH, -2, -REACH), at.offset(REACH, 2, REACH))) {
            if (pos.distSqr(at) <= REACH * REACH && CampfireBlock.isLitCampfire(p.level().getBlockState(pos))) {
                p.heal(1);
                return;
            }
        }
    }
}
