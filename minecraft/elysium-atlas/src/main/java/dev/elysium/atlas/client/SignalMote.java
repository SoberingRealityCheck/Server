package dev.elysium.atlas.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

/** One point of light of an orbital key's signal. It stands still for a few ticks and is gone: the shape moves, not the light. */
public class SignalMote extends SingleQuadParticle {
    private final float bright;

    /** @param size of the point in blocks
     *  @param bright from 0 to 1 */
    protected SignalMote(ClientLevel level, double x, double y, double z, double size, double bright, double ticks, TextureAtlasSprite sprite, RandomSource random) {
        super(level, x, y, z, sprite);
        this.bright = (float) bright;
        lifetime = Math.max(2, (int) ticks);
        quadSize = (float) size;
        hasPhysics = false;
        gravity = 0;
        xd = yd = zd = 0;
        // Deep blue, since shader packs brighten what glows until a pale blue is white.
        float white = (float) Math.max(0, bright - 0.6);
        setColor(0.03F + 0.25F * white, 0.30F + 0.5F * white, 1.0F);
        setAlpha(this.bright);
    }

    @Override public void tick() {
        super.tick();
        setAlpha(bright * Math.max(0, 1 - (float) age / lifetime));
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
