package dev.elysium.atlas.mixin;

import dev.elysium.atlas.client.Wind;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Campfire smoke leaves the fire straight, then drifts and breaks up in the wind. Under a roof it stays still. */
@Mixin(CampfireSmokeParticle.class)
public abstract class CampfireSmokeWindMixin extends Particle {
    private CampfireSmokeWindMixin(ClientLevel level, double x, double y, double z) { super(level, x, y, z); }

    @Inject(method = "tick", at = @At("HEAD"))
    private void elysium$blow(CallbackInfo ci) {
        if (!level.canSeeSky(BlockPos.containing(x, y, z))) return;
        double[] wind = Wind.at(level.getGameTime(), x, y, z, level.getRainLevel(1));
        double grip = 0.025 * Math.min(1, age / 30.0);          // none at the flame, full after a second and a half
        xd += (wind[0] - xd) * grip + (random.nextDouble() - 0.5) * 0.007;
        zd += (wind[1] - zd) * grip + (random.nextDouble() - 0.5) * 0.007;
    }
}
