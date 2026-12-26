package dev.elysium.atlas.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

/**
 * A gold spark off a bonfire. It wavers as it climbs, and bends by degrees the way it is told: any one spark could be
 * the wind, and only many of them together show a direction.
 */
public class EmberMote extends SingleQuadParticle {
    /** Sideways speed gained each tick: about a block of drift over three and a half of climb. */
    private static final double PULL = 0.00045;
    private final double wayX, wayZ;
    private final float size;

    protected EmberMote(ClientLevel level, double x, double y, double z, double wayX, double wayZ, TextureAtlasSprite sprite, RandomSource random) {
        super(level, x, y, z, sprite);
        this.wayX = wayX;
        this.wayZ = wayZ;
        lifetime = 50 + random.nextInt(50);
        size = 0.05F + 0.035F * random.nextFloat();
        quadSize = size;
        hasPhysics = false;
        gravity = 0;
        friction = 0.99F;
        xd = (random.nextDouble() - 0.5) * 0.012;
        yd = 0.04 + 0.035 * random.nextDouble();
        zd = (random.nextDouble() - 0.5) * 0.012;
        // the colour of Matcha's Estus, some nearly white
        float pale = random.nextFloat() < 0.25F ? 0.6F : 0.0F;
        setColor(1.0F, 0.72F + 0.24F * pale, 0.14F + 0.6F * pale);
    }

    @Override
    public void tick() {
        xd += wayX * PULL + (random.nextDouble() - 0.5) * 0.003;
        zd += wayZ * PULL + (random.nextDouble() - 0.5) * 0.003;
        super.tick();
        float spent = (float) age / lifetime;
        quadSize = size * (1 - 0.6F * spent * spent);
        setAlpha(Math.min(1, 3 * (1 - spent)));
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
