package dev.elysium.atlas.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * One grain of the gold dust that hangs about a bonfire. No grain is meant to be followed: they are faint, they all
 * ride the same slow eddies, they shimmer, and ripples of brightness spread out through them from the fire. Every few
 * seconds the whole cloud leans and streams the way the bonfire points, then settles. Weight and wind do not touch it.
 */
public class EmberMote extends SingleQuadParticle {
    /** Ticks a call lasts, and the ticks between calls: each fire keeps its own beat in this range. */
    private static final int CALL = 50, BEAT = 100, SPREAD = 50;

    private final double wayX, wayZ, fireX, fireY, fireZ;
    private float size;
    private final float phase, rate;
    private final long beat, offset;

    protected EmberMote(ClientLevel level, double x, double y, double z, double wayX, double wayZ, TextureAtlasSprite sprite, RandomSource random) {
        super(level, x, y, z, sprite);
        this.wayX = wayX;
        this.wayZ = wayZ;
        fireX = Math.floor(x) + 0.5;
        fireY = Math.floor(y - 0.5) + 0.5;
        fireZ = Math.floor(z) + 0.5;
        long fire = Mth.getSeed(BlockPos.containing(fireX, fireY, fireZ));
        beat = BEAT + Math.floorMod(fire >>> 8, (long) SPREAD);
        offset = Math.floorMod(fire >>> 24, beat) + random.nextInt(8);
        phase = random.nextFloat() * Mth.TWO_PI;
        rate = 0.5F + 0.9F * random.nextFloat();
        lifetime = 60 + random.nextInt(60);
        size = 0.012F + 0.016F * random.nextFloat();
        quadSize = size;
        hasPhysics = false;
        xd = (random.nextDouble() - 0.5) * 0.04;
        yd = 0.01 + 0.03 * random.nextDouble();
        zd = (random.nextDouble() - 0.5) * 0.04;
        // Estus gold, as lib/light/estus.glsl of Illuminate has it in sRGB, some nearly white
        float pale = random.nextFloat() < 0.2F ? 0.6F : 0.0F;
        setColor(1.0F, 0.86F + 0.12F * pale, 0.2F + 0.55F * pale);
        setAlpha(0);
    }

    /** How hard the fire is calling now, 0 to 1: two swells with a breath between. */
    private double call() {
        long at = Math.floorMod(level.getGameTime() + offset, beat) - (beat - CALL);
        if (at < 0 || wayX == 0 && wayZ == 0) return 0;
        double wave = Math.sin(at * Math.PI * 2 / CALL);
        return Math.min(1, 1.3 * wave * wave);
    }

    @Override
    public net.minecraft.client.particle.Particle scale(float by) {
        size *= by;
        return super.scale(by);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        double t = level.getGameTime() * 0.045;
        double rx = x - fireX, ry = y - fireY, rz = z - fireZ;
        // the eddies are a matter of place and time only, so neighbouring grains move as one body
        double toX = 0.014 * (Math.sin(ry * 3.1 + t) + Math.cos(rz * 2.3 - t * 0.7)) - rz * 0.012 - rx * 0.008;
        double toZ = 0.014 * (Math.sin(rx * 2.7 - t * 0.8) + Math.cos(ry * 2.1 + t * 1.3)) + rx * 0.012 - rz * 0.008;
        double toY = 0.012 + 0.008 * (Math.sin(rx * 3.3 + t * 1.1) + Math.cos(rz * 2.9 - t));

        double call = call();
        if (call > 0) {
            toX = Mth.lerp(call, toX, wayX * 0.075 + toX * 0.5);
            toZ = Mth.lerp(call, toZ, wayZ * 0.075 + toZ * 0.5);
        }
        xd += (toX - xd) * 0.14;
        yd += (toY - yd) * 0.14;
        zd += (toZ - zd) * 0.14;
        move(xd, yd, zd);

        // a ripple of light going out from the fire, and each grain's own shimmer on top of it
        double ripple = Math.pow(0.5 + 0.5 * Math.sin(Math.sqrt(rx * rx + ry * ry + rz * rz) * 5.5 - age * 0.02 - t * 7), 4);
        double shimmer = Math.pow(0.5 + 0.5 * Math.sin(age * rate + phase), 3);
        float spent = (float) age / lifetime;
        float fade = Math.min(1, Math.min(age / 6.0F, 3 * (1 - spent)));
        setAlpha(fade * (float) Math.min(0.9, 0.16 + 0.42 * ripple + 0.36 * shimmer + 0.15 * call));
        quadSize = size * (float) (1 + 0.45 * ripple);
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
