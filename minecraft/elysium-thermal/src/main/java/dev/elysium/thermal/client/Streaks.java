package dev.elysium.thermal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Pale threads of air off the wingtips of a fast glider. Drawn for every player each client can see, worked out
 * from how they are moving, so friends see each other dive and nothing extra goes over the network.
 */
final class Streaks {
    static void tick(ClientLevel level) {
        double cruise = Glide.cruise();
        for (Player p : level.players()) {
            if (p.isSpectator() || p.onGround() || p.isInWater() || p.isPassenger() || p.isFallFlying()) continue;
            if (!glider(p.getMainHandItem()) && !glider(p.getOffhandItem())) continue;
            // how far it moved this tick: works for our own player and for others, whose velocity we are not told
            Vec3 step = p.position().subtract(p.xo, p.yo, p.zo);
            double speed = step.horizontalDistance();
            // a plain jump or fall with a glider in hand is faster downward than any glide
            if (step.y < -0.75 || speed < cruise * 1.15 || speed > 3) continue;
            float rush = (float) Mth.clamp((speed - cruise * 1.15) / cruise, 0.1, 1);
            draw(level, p, step, rush);
        }
    }

    private static void draw(ClientLevel level, Player p, Vec3 step, float rush) {
        RandomSource r = level.getRandom();
        Vec3 side = new Vec3(-step.z, 0, step.x).normalize();
        boolean own = p == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        for (int s = -1; s <= 1; s += 2) {
            if (r.nextFloat() > 0.25F + rush * 0.75F) continue;
            // wider and higher for our own eyes, so the threads stay at the edge of the view
            double out = (own ? 1.8 : 1.0) + r.nextDouble() * 0.35, back = r.nextDouble();
            Vec3 at = p.position().add(side.scale(s * out)).add(step.scale(own ? 1.5 - back : -back))
                    .add(0, 1.7 + r.nextDouble() * 0.25, 0);
            var spark = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.END_ROD,
                    at.x, at.y, at.z, 0, 0, 0);
            if (!(spark instanceof SimpleAnimatedParticle tinted)) continue;
            tinted.setColor(0xD8E8F0);
            tinted.setFadeColor(0xD8E8F0);
            tinted.setLifetime(4 + r.nextInt(3 + Math.round(rush * 5)));
            tinted.scale(0.25F + r.nextFloat() * 0.3F);
        }
    }

    private static boolean glider(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("reliable_gliders:glider");
    }
}
