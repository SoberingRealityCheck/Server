package dev.elysium.thermal.client;

import dev.elysium.thermal.Column;
import dev.elysium.thermal.Columns;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

public final class ElysiumThermalClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Glide.load();
        Tips.register();
        ClientPlayNetworking.registerGlobalReceiver(Column.TYPE, (column, context) -> {
            ClientLevel level = context.client().level;
            if (level == null) return;
            Columns.add(level, column);
            burst(level, column);
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Columns.clear());
    }

    private void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level == null || client.player == null || client.isPaused() || !level.tickRateManager().runsNormally()) return;
        for (Column c : Columns.in(level)) draw(level, c);
        Glide.tick(client);
        Streaks.tick(level);
        Hang.tick(level);
        Columns.lift(client.player);
        Columns.tick(level);
    }

    /**
     * A tinted end-rod spark. It lights itself, so it stays blue at night and under shaders, where plain dust
     * turns black. Made through the particle engine, which also skips the 32-block particle limit.
     */
    private static void glow(RandomSource r, int colour, double x, double y, double z) {
        var spark = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.END_ROD, x, y, z, 0, 0, 0);
        if (!(spark instanceof SimpleAnimatedParticle tinted)) return;
        tinted.setColor(colour);
        tinted.setFadeColor(colour);
        tinted.setLifetime(6 + r.nextInt(7));
        tinted.scale(1.3F + r.nextFloat());
    }

    private static void burst(ClientLevel level, Column c) {
        level.addParticle(ParticleTypes.GUST_EMITTER_LARGE, c.base.x, c.base.y + 0.5, c.base.z, 0, 0, 0);
        level.playLocalSound(c.base.x, c.base.y, c.base.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 3.0F, 0.5F, false);
        level.playLocalSound(c.base.x, c.base.y, c.base.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 0.5F, false);
    }

    /**
     * A blue swirl that shows the column's real size. On impact it winds out from the middle and climbs to the
     * top; then its arms hold at the true radius and height, and thin out as the lift fades.
     */
    private static void draw(ClientLevel level, Column c) {
        RandomSource r = level.getRandom();
        float fade = Math.min(1.0F, (c.life - c.age) / 20.0F);
        double open = Math.min(1.0, c.age / 12.0);
        double spin = c.age * c.twist;
        // dots per arm follow the height, so a tall column looks as full as a short one
        int arms = 4, points = Math.max(1, Math.round(c.height / 2.8F * fade));
        for (int arm = 0; arm < arms; arm++) {
            for (int i = 0; i < points; i++) {
                double t = (i + r.nextDouble()) / points;
                double h = t * c.height * open;
                double d = c.radius * open * Math.min(1.0, 0.35 + t * 1.6);
                double a = spin + arm * Math.PI * 2 / arms + h * 0.32 * Math.signum(c.twist);
                int blue = r.nextInt(5) == 0 ? 0x40C8FF : r.nextBoolean() ? 0x0088E8 : 0x005CC0;
                // true = draw past the usual 32 blocks, so the top still shows from the ground
                glow(r, blue, c.base.x + Math.cos(a) * d, c.base.y + 0.2 + h, c.base.z + Math.sin(a) * d);
            }
        }
        // sparks that visibly travel up and out, so the push reads as moving air
        for (int i = 0; i < Math.round(4 * fade); i++) {
            double a = r.nextDouble() * Math.PI * 2, d = c.radius * r.nextDouble();
            double h = r.nextDouble() * c.height * open * 0.7;
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                    c.base.x + Math.cos(a) * d, c.base.y + h, c.base.z + Math.sin(a) * d,
                    Math.cos(a + 1.4) * 0.12, c.strength * 0.5, Math.sin(a + 1.4) * 0.12);
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < Math.round(5 * fade); i++) {
            double a = r.nextDouble() * Math.PI * 2, d = c.radius * r.nextDouble();
            double x = c.base.x + Math.cos(a) * d, z = c.base.z + Math.sin(a) * d;
            BlockState ground = level.getBlockState(p.set(x, c.base.y - 0.5, z));
            if (ground.isAir()) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.DUST_PILLAR, ground), x, c.base.y + 0.1, z,
                    0, 0.6 + r.nextDouble() * 0.9, 0);
        }
        // the column says when it is about to die: a choke and a last few puffs, a second and a half ahead
        if (c.life - c.age == 30) {
            level.playLocalSound(c.base.x, c.base.y + 4, c.base.z, SoundEvents.BREEZE_DEFLECT, SoundSource.PLAYERS,
                    2.0F, 0.5F + r.nextFloat() * 0.15F, false);
        }
        if (c.life - c.age < 30 && c.age % (3 + r.nextInt(4)) == 0) {
            double a = r.nextDouble() * Math.PI * 2, d = c.radius * r.nextDouble();
            level.addParticle(ParticleTypes.SMALL_GUST, c.base.x + Math.cos(a) * d,
                    c.base.y + 1 + r.nextDouble() * c.height * 0.4, c.base.z + Math.sin(a) * d, 0, 0, 0);
        }
        if (c.age % 8 == 0) {
            level.playLocalSound(c.base.x, c.base.y + 6, c.base.z, SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS,
                    2.0F * fade, 0.5F + r.nextFloat() * 0.1F, false);
        }
    }
}
