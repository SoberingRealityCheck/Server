package dev.elysium.atlas.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

/** A small full-bright speck that drifts slowly, swelling into view and fading again. */
public class LetheMote extends SingleQuadParticle {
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
        setAlpha((float) Math.sin(Math.PI * Math.min(1.0, (double) age / lifetime)));
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
