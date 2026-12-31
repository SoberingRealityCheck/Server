package dev.elysium.cloaks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.CampfireBlock;

/** What each piece does. The cape's tailwind is in client/Tailwind, because only clients know the wind. */
public final class Effects {
    /** Cloak: the share of its usual distance from which a creature notices the wearer, walking and sneaking. */
    private static final double HIDDEN = 0.75, HIDDEN_SNEAKING = 0.5;
    /** Serape: blocks from a lit campfire, ticks between half hearts, and ticks after a fight before it starts. */
    private static final int REACH = 5, EVERY = 60, AFTER_FIGHT = 100;

    private Effects() {}

    /** Asked by hunting monsters and by shy animals alike. */
    public static double seen(LivingEntity wearer, double share) {
        if (CloakItem.worn(wearer) != Cut.CLOAK || wearer.isSprinting()) return share;
        return share * (wearer.isDiscrete() ? HIDDEN_SNEAKING : HIDDEN);
    }

    static void warm(ServerPlayer p) {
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
