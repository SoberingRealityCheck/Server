package dev.elysium.combat.client;

import dev.elysium.combat.Spears;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** How a halberd's blow looks. It all follows the arm's swing, 0 to 1, which every client already knows for every player. */
public final class Sweeping {
    /** The turn is done by this part of the swing; the rest brings the spear back up. */
    private static final float TURNED = 0.8F;
    /** One arc of the trail for this many degrees, this far out. */
    private static final float ARC = 45, OUT = 2.2F;

    private Sweeping() {}

    public static boolean on(HumanoidRenderState state) {
        return state.attackTime > 0 && Spears.halberd(state.getMainHandItemStack());
    }

    /** Degrees round, to the left: quick off the mark, slowing at the end. */
    public static float turn(float swing) {
        float left = 1 - Math.min(1, swing / TURNED);
        return 360 * (1 - left * left);
    }

    /** 1 while the spear is held level, 0 at rest. */
    public static float level(float swing) {
        float on = Math.min(Math.min(1, swing / 0.1F), Math.min(1, (1 - swing) / (1 - TURNED)));
        return on * on * (3 - 2 * on);
    }

    /** White arcs that follow the blade round. */
    static void trail(Minecraft client) {
        if (client.level == null || client.isPaused()) return;
        for (Player p : client.level.players()) {
            if (p.attackAnim <= p.oAttackAnim || p.isInvisible() || !Spears.halberd(p.getMainHandItem())) continue;
            int from = (int) (turn(p.oAttackAnim) / ARC), to = (int) (turn(p.attackAnim) / ARC);
            for (int i = from; i < to; i++) {
                float yaw = (p.getYRot() - i * ARC) * Mth.DEG_TO_RAD;
                client.level.addParticle(ParticleTypes.SWEEP_ATTACK, p.getX() - Mth.sin(yaw) * OUT, p.getY(0.55), p.getZ() + Mth.cos(yaw) * OUT, 0, 0, 0);
            }
        }
    }
}
