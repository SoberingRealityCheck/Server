package dev.elysium.grass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A blade that strong wind has broken off: it glides downwind, tumbling, settles, and is gone. */
final class Loose extends SingleQuadParticle {
    static volatile Material.Baked[] sprites;
    /** Wind from which blades come loose, and that at which the most fly. Living Wind has 0.05 on a calm day and 1.6 in a storm. */
    private static final float FROM = 0.75F, MOST = 1.6F;
    /** Tries a tick in a storm. Most find no tall grass, or green grass that holds. */
    private static final float TRIES = 5F;
    private static final double REACH = 18;

    private final float spin, flutter;
    private int lying;

    private Loose(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, int colour, RandomSource random) {
        super(level, x, y, z, sprite);
        setColor((colour >> 16 & 255) / 255F, (colour >> 8 & 255) / 255F, (colour & 255) / 255F);
        quadSize = Mth.lerp(random.nextFloat(), 0.10F, 0.19F);
        lifetime = 60 + random.nextInt(80);
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        spin = (random.nextFloat() - 0.5F) * 0.5F;
        flutter = random.nextFloat() * Mth.TWO_PI;
        setSize(0.05F, 0.05F);
        xd = zd = 0;
        yd = 0.08 + 0.20 * random.nextFloat() * random.nextFloat(); // a few go up over the field, where they show against the sky
    }

    static void tick(Minecraft client) {
        ClientLevel level = client.level;
        Material.Baked[] blades = sprites;
        if (level == null || blades == null || client.isPaused() || !ElysiumGrass.settings.loose || !ElysiumGrass.settings.grows()) return;
        float wind = Mth.sqrt(Wind.lie.z * Wind.lie.z + Wind.lie.w * Wind.lie.w);
        if (wind < FROM) return;
        RandomSource random = level.getRandom();
        float hard = Math.min(1F, (wind - FROM) / (MOST - FROM)), tries = TRIES * hard * hard;
        Vec3 eye = client.gameRenderer.mainCamera().position();
        for (int n = (int) tries + (random.nextFloat() < tries % 1F ? 1 : 0); n > 0; n--) {
            // more from upwind, whose blades come past the camera
            double x = eye.x + (random.nextDouble() * 2 - 1) * REACH - Wind.lie.z / wind * 0.4 * REACH, z = eye.z + (random.nextDouble() * 2 - 1) * REACH - Wind.lie.w / wind * 0.4 * REACH;
            BlockPos.MutableBlockPos at = BlockPos.containing(x, eye.y + 4, z).mutable();
            for (int down = 0; down < 12 && level.getBlockState(at).getCollisionShape(level, at).isEmpty(); down++) at.move(0, -1, 0);
            BlockState ground = level.getBlockState(at);
            if (!Worn.ground(ground) || !level.canSeeSky(at.above())) continue;
            int colour = GrassModel.loose(level, at, ground, random.nextFloat());
            if (colour != 0) client.particleEngine.add(new Loose(level, x, at.getY() + 1.3 + 0.5 * random.nextDouble(), z, blades[random.nextInt(blades.length)].sprite(), colour, random));
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime || lying > 40) {
            remove();
            return;
        }
        if (onGround) {
            lying++;
            return;
        }
        // drawn along by the wind that sways the field, a little slower than its gusts travel
        float wind = Mth.sqrt(Wind.lie.z * Wind.lie.z + Wind.lie.w * Wind.lie.w), speed = (2F + 4F * wind) / 20F / Math.max(wind, 0.01F);
        float beat = Mth.sin(age * 0.35F + flutter);
        xd += (Wind.lie.z * speed - xd) * 0.12;
        zd += (Wind.lie.w * speed - zd) * 0.12;
        yd += (-0.035 + 0.045 * beat * Math.min(wind, 1.5F) - yd) * 0.15;
        roll += spin * (0.4F + 0.6F * wind);
        move(xd, yd, zd);
    }

    /** Shrinks away at the end rather than going at a stroke. */
    @Override
    public float getQuadSize(float partial) {
        float left = Math.min(lifetime - age, 40 - lying) - partial;
        return quadSize * Mth.clamp(left / 10F, 0F, 1F) * Mth.clamp((age + partial) / 4F, 0F, 1F);
    }

    @Override
    protected Layer getLayer() {
        return Layer.OPAQUE_TERRAIN;
    }
}
