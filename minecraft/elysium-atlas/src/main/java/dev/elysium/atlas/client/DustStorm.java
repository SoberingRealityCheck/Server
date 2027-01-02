package dev.elysium.atlas.client;

import dev.elysium.atlas.RegionRain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * The weather where the player stands: how much of the world's rain falls here, and how thick the dust is that blows
 * instead. A shader pack gets the dust as the Iris uniforms elysium_dust (its color, taken from the ground about, and
 * thickness) and elysium_dust_air (a place in the moving air, and how far the ground lies above the camera).
 */
public final class DustStorm {
    /** Ground is looked at on a square of spots this far apart, one spot a tick. */
    private static final int ACROSS = 5, STEP = 40;
    /** The drifting air's coordinates start again here; a shader's noise has to repeat over it. */
    private static final int PERIOD = 4096;
    private static final float EASE = 0.01f;
    /** Pale tan, for places whose ground shows no bare soil. */
    private static final float[] TAN = {0.76f, 0.63f, 0.45f};

    private static float dust, veil, before;
    private static boolean dryThunder;
    private static final float[] color = TAN.clone();
    private static final float[][] soil = new float[ACROSS * ACROSS][];
    private static final boolean[] dry = new boolean[ACROSS * ACROSS];
    private static final int[] tops = new int[ACROSS * ACROSS];
    private static int spot;
    private static double ground = Double.NaN, driftX, driftZ, lastX, lastZ;

    private DustStorm() {}

    static void tick(Minecraft game) {
        ClientLevel level = game.level;
        if (level == null || game.player == null) {
            RegionRain.localShare = RegionRain.localThunder = 1;
            dryThunder = false;
            dust = veil = before = 0;
            ground = Double.NaN;
            java.util.Arrays.fill(soil, null);
            java.util.Arrays.fill(dry, false);
            return;
        }
        if (game.isPaused()) return;
        BlockPos at = game.player.blockPosition();
        RegionRain.Kind kind = RegionRain.at(level, at);
        boolean reached = kind.wet();
        float storm = RegionRain.dust(level, at);
        dryThunder = kind == RegionRain.Kind.DRY_THUNDER;
        // over about five seconds, so borders fade
        int here = RegionRain.regionAt(level, at);
        float share = RegionRain.strength(level, here, kind), dark = !kind.stormy() ? 0 : RegionRain.severe(level, here) ? 1 : 0.45f;
        RegionRain.localShare += Math.clamp(share - RegionRain.localShare, -EASE, EASE);
        RegionRain.localThunder += Math.clamp(dark - RegionRain.localThunder, -EASE, EASE);

        look(level, at);
        // Where the rain does come, desert stays dry under it and blows too, less without thunder.
        float bare = 0;
        if (reached) {
            if (here != RegionRain.NOWHERE) {
                int n = 0;
                for (boolean one : dry) if (one) n++;
                bare = Mth.clamp(1.5f * n / dry.length - 0.25f, 0, 1) * RegionRain.dustiness(level, here);
            }
        }
        float thick = storm > 0 ? storm : bare * (kind == RegionRain.Kind.THUNDER ? 0.9f : 0.45f);
        before = dust;
        dust += Math.clamp(thick - dust, -EASE, EASE);
        veil += Math.clamp((storm > 0 ? 1 : bare) - veil, -EASE, EASE);

        lastX = driftX;
        lastZ = driftZ;
        double[] wind = Wind.at(level.getGameTime(), at.getX(), at.getY(), at.getZ(), 1);
        double speed = Math.max(1.0E-4, Math.hypot(wind[0], wind[1]));
        double pace = 0.35 + 0.4 * dust; // blocks a tick: 7 to 15 m/s
        driftX += wind[0] / speed * pace;
        driftZ += wind[1] / speed * pace;
    }

    /** One spot's ground a tick: its height, the color of its soil, and whether its biome stays dry in rain. */
    private static void look(ClientLevel level, BlockPos at) {
        spot = (spot + 1) % soil.length;
        int x = at.getX() + (spot % ACROSS - ACROSS / 2) * STEP, z = at.getZ() + (spot / ACROSS - ACROSS / 2) * STEP;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // Land not loaded yet answers with the world's floor or thereabouts.
        if (Math.abs(top - at.getY()) > 300) {
            soil[spot] = null;
            dry[spot] = false;
            tops[spot] = at.getY();
            return;
        }
        tops[spot] = top;
        BlockPos place = new BlockPos(x, top, z);
        dry[spot] = level.getBiome(place).value().getPrecipitationAt(place, level.getSeaLevel()) == Biome.Precipitation.NONE;
        soil[spot] = null;
        for (int down = 1; down <= 4 && soil[spot] == null; down++) soil[spot] = soil(level, level.getBlockState(place.below(down)), place.below(down));

        int[] sorted = tops.clone();
        java.util.Arrays.sort(sorted);
        double middle = sorted[sorted.length / 2];
        ground = Double.isNaN(ground) || Math.abs(middle - ground) > 200 ? middle : ground + (middle - ground) * 0.02;
        float[] mean = new float[3];
        int n = 0;
        for (float[] one : soil) if (one != null) { n++; for (int i = 0; i < 3; i++) mean[i] += one[i]; }
        // Fine dust is paler than the ground it comes from, and some of it comes from farther off.
        for (int i = 0; i < 3; i++) color[i] += ((n == 0 ? TAN[i] : 0.35f * TAN[i] + 0.65f * mean[i] / n) - color[i]) * 0.01f;
    }

    /** The color of bare ground, 0 to 1, or null for anything that doesn't blow. */
    private static float[] soil(ClientLevel level, BlockState state, BlockPos at) {
        if (!state.is(BlockTags.SAND) && !state.is(BlockTags.TERRACOTTA) && !state.is(BlockTags.DIRT)) return null;
        MapColor map = state.getMapColor(level, at);
        if (map == MapColor.GRASS || map == MapColor.PLANT || map == MapColor.NONE) return null;
        float r = (map.col >> 16 & 255) / 255f, g = (map.col >> 8 & 255) / 255f, b = (map.col & 255) / 255f;
        float lift = 0.8f / Math.max(0.2f, Math.max(r, Math.max(g, b)));
        return new float[] {r * lift, g * lift, b * lift};
    }

    /** What is left of the rain for a shader pack, which would draw a rainy sky over the dust. */
    public static float rainLeft() { return 1 - veil; }

    /** Clouds and lightning overhead, and no rain that lands: a shader pack must not wet the ground. */
    public static boolean dryThunder() { return dryThunder; }

    public static Vector4f uniform() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return new Vector4f(0, 0, 0, 0); // JOML's empty one has w = 1, which is full strength
        float thick = Mth.lerp(partial(), before, dust) * Math.min(1, ((RegionRain.WorldWeather) level).elysium$rain());
        return new Vector4f(color[0], color[1], color[2], thick);
    }

    public static Vector4f air() {
        Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
        float part = partial();
        return new Vector4f(wrap(eye.x - Mth.lerp(part, lastX, driftX)), wrap(eye.y), wrap(eye.z - Mth.lerp(part, lastZ, driftZ)),
                Double.isNaN(ground) ? 0 : (float) (ground - eye.y));
    }

    private static float partial() { return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false); }

    private static float wrap(double v) { return (float) (v - Math.floor(v / PERIOD) * PERIOD); }
}
