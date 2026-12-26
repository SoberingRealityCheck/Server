package dev.elysium.atlas.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

/** A small full-bright speck that drifts slowly, swelling into view and fading again. */
public class LetheMote extends SingleQuadParticle {
    /** Blocks from the camera: nothing drawn inside the first, full strength beyond the second. */
    private static final double NEAR_GONE = 1.0, NEAR_FULL = 2.5;

    protected LetheMote(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, RandomSource random) {
        super(level, x, y, z, sprite);
        lifetime = 60 + random.nextInt(60);
        quadSize = 0.05F + 0.05F * random.nextFloat();
        hasPhysics = false;
        gravity = 0;
        friction = 1;
        xd = (random.nextDouble() - 0.5) * 0.006;
        yd = (random.nextDouble() - 0.4) * 0.003;
        zd = (random.nextDouble() - 0.5) * 0.006;
        // mostly pale blue, now and then a green one
        if (random.nextInt(5) == 0) setColor(0.62F, 1.0F, 0.82F);
        else setColor(0.66F, 0.82F, 1.0F);
        setAlpha(0);
    }

    @Override
    public void tick() {
        super.tick();
        // fade out close to the eye, or a speck drifting past a swimmer fills the screen
        var eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
        double near = Math.clamp((Math.sqrt(eye.distanceToSqr(x, y, z)) - NEAR_GONE) / (NEAR_FULL - NEAR_GONE), 0.0, 1.0);
        setAlpha((float) (near * Math.sin(Math.PI * Math.min(1.0, (double) age / lifetime))));
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
