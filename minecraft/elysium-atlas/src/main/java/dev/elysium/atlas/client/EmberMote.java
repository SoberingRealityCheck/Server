package dev.elysium.atlas.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A gold spark off a bonfire, behaving like something small and alive. Most of the time it circles the fire and darts
 * about. Every few seconds all the sparks of one fire break off together and stream the way the bonfire points, twice
 * over, then settle again. Only the direction is told, never how far.
 */
public class EmberMote extends SingleQuadParticle {
    /** Ticks a call lasts, and the ticks between calls: each fire keeps its own beat in this range. */
    private static final int CALL = 40, BEAT = 100, SPREAD = 50;

    private final double wayX, wayZ;
    private final float size;
    private final TextureAtlasSprite sprite;
    private final long beat, offset;
    private final float spin, orbit, phase, swirl;
    /** The point circled; it is carried off by each call. */
    private double homeX, homeZ;
    private double dartX, dartY, dartZ;
    private int nextDart;

    protected EmberMote(ClientLevel level, double x, double y, double z, double wayX, double wayZ, TextureAtlasSprite sprite, RandomSource random) {
        super(level, x, y, z, sprite);
        this.sprite = sprite;
        this.wayX = wayX;
        this.wayZ = wayZ;
        long fire = Mth.getSeed(BlockPos.containing(x, y - 0.5, z));
        beat = BEAT + Math.floorMod(fire >>> 8, (long) SPREAD);
        offset = Math.floorMod(fire >>> 24, beat) + random.nextInt(5);     // a few ticks apart, so a call ripples
        homeX = Math.floor(x) + 0.5;
        homeZ = Math.floor(z) + 0.5;
        spin = random.nextFloat() < 0.8F ? 1 : -1;                          // mostly one way round, a few against
        orbit = 0.12F + 0.45F * random.nextFloat();
        swirl = 0.03F + 0.04F * random.nextFloat();
        phase = random.nextFloat() * Mth.TWO_PI;
        lifetime = 75 + random.nextInt(65);       // they hang about
        size = 0.055F + 0.05F * random.nextFloat();
        quadSize = size;
        hasPhysics = false;
        xd = (random.nextDouble() - 0.5) * 0.05;
        yd = 0.03 + 0.025 * random.nextDouble();
        zd = (random.nextDouble() - 0.5) * 0.05;
        // Estus gold, as lib/light/estus.glsl of Illuminate has it in sRGB, some nearly white
        float pale = random.nextFloat() < 0.2F ? 0.6F : 0.0F;
        setColor(1.0F, 0.86F + 0.12F * pale, 0.2F + 0.55F * pale);
    }

    /** How hard the fire is calling now, 0 to 1: two swells with a breath between. */
    private double call() {
        long at = Math.floorMod(level.getGameTime() + offset, beat) - (beat - CALL);
        if (at < 0 || wayX == 0 && wayZ == 0) return 0;
        double wave = Math.sin(at * Math.PI * 2 / CALL);
        return Math.min(1, 1.5 * wave * wave);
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
        if (--nextDart <= 0) {
            nextDart = 3 + random.nextInt(9);
            dartX = (random.nextDouble() - 0.5) * 0.13;
            dartY = (random.nextDouble() - 0.4) * 0.09;
            dartZ = (random.nextDouble() - 0.5) * 0.13;
        }
        dartX *= 0.8;
        dartY *= 0.8;
        dartZ *= 0.8;

        // circling: round the home point, on a ring that breathes and widens as the spark climbs
        double rx = x - homeX, rz = z - homeZ, r = Math.max(0.05, Math.hypot(rx, rz));
        double ring = orbit * (1 + age / 45.0) * (1 + 0.45 * Math.sin(age * 0.21 + phase));
        double in = (ring - r) * 0.09;
        double toX = (-rz * spin * swirl + rx * in) / r + dartX;
        double toZ = (rx * spin * swirl + rz * in) / r + dartZ;
        double toY = 0.013 + 0.012 * Math.sin(age * 0.2 + phase * 2) + dartY;   // no weight: it floats

        double call = age > 8 ? call() : 0;
        if (call > 0) {
            double weave = Math.sin(age * 0.55 + phase) * 0.04;            // across the way, so the stream snakes
            toX = Mth.lerp(call, toX, wayX * 0.14 - wayZ * weave);
            toZ = Mth.lerp(call, toZ, wayZ * 0.14 + wayX * weave);
            toY = Mth.lerp(call, toY, 0.012 + dartY * 0.3);
        }
        xd += (toX - xd) * 0.28;
        yd += (toY - yd) * 0.28;
        zd += (toZ - zd) * 0.28;
        homeX += call * xd + wayX * 0.003;
        homeZ += call * zd + wayZ * 0.003;
        move(xd, yd, zd);

        float spent = (float) age / lifetime;
        quadSize = size * (float) (1 + 0.35 * call)                             // steady: Estus never flickers
                * (1 - 0.6F * spent * spent);
        setAlpha(Math.min(1, 3 * (1 - spent)));
        // a short tail behind a spark in a hurry
        if (xd * xd + yd * yd + zd * zd > 0.0006) {
            for (int i = 1; i <= 3; i++) {                   // a thread drawn out behind
                Minecraft.getInstance().particleEngine.add(new Tail(level, x - xd * i * 0.6, y - yd * i * 0.6, z - zd * i * 0.6,
                        sprite, this, quadSize * (1 - 0.22F * i), alpha * (0.7F - 0.18F * i)));
            }
        }
    }

    @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }

    /** Where a spark just was, fading in a few ticks. */
    private static final class Tail extends SingleQuadParticle {
        private final float from;

        private Tail(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, EmberMote of, float size, float from) {
            super(level, x, y, z, sprite);
            this.from = from;
            lifetime = 7;
            quadSize = size;
            hasPhysics = false;
            setColor(of.rCol, of.gCol, of.bCol);
            setAlpha(from);
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) remove();
            else setAlpha(from * (1 - (float) age / (lifetime + 1)));
        }

        @Override public int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
        @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
    }
}
