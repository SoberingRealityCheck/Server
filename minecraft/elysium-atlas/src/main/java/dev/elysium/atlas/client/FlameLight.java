package dev.elysium.atlas.client;

import dev.elysium.atlas.bonfire.KindledCampfireBlock;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL20;

/**
 * Tells the shader pack where the nearby flames are and how bright each is this moment, so their light can flicker.
 * The blocks are asked of the level one by one, which also finds those in the cubic world. A program that declares
 * {@code elysiumFlames} gets them when it is bound; Illuminate does. A bonfire's Estus holds still and is left out.
 *
 * The rhythms, strengths and packing follow Firelight 1.0.4 by comedy01 (MIT, github.com/comedy01/Firelight), which
 * does this for the game's own shaders and is the reference for how it should look.
 */
public final class FlameLight {
    private static final int MOST = 64, ACROSS = 24, UP = 16, EVERY = 10, PERIOD = 600;

    /** Each kind's three rhythms (per second), how far it moves, and how much deeper its now-and-then gutter goes. */
    private enum Kind {
        TORCH(5, 11, 23, 0.11f, 1.4f), SOUL(3, 7, 13, 0.06f, 0.8f), LANTERN(4, 9, 17, 0.06f, 1.0f),
        CANDLE(6, 13, 29, 0.14f, 1.6f), CAMPFIRE(4, 9, 19, 0.15f, 1.2f), FIRE(7, 15, 31, 0.20f, 1.0f),
        FURNACE(1, 3, 7, 0.05f, 0.6f);

        final int slow, middle, quick;
        final float amplitude, dip;

        Kind(int slow, int middle, int quick, float amplitude, float dip) {
            this.slow = slow;
            this.middle = middle;
            this.quick = quick;
            this.amplitude = amplitude;
            this.dip = dip;
        }
    }

    private record Flame(BlockPos at, int level, Kind kind, int seed) {}

    private static List<Flame> near = List.of();
    private static final Int2ObjectOpenHashMap<int[]> PROGRAMS = new Int2ObjectOpenHashMap<>();
    private static final float[] SOURCES = new float[MOST * 4];
    private static final List<Flame> found = new ArrayList<>();
    private static BlockPos centre = BlockPos.ZERO;
    private static int layer;
    /** Seconds set by a picture job, so that frames saved slower than real time still play back right; else -1. */
    public static float clock = -1;

    private FlameLight() {}

    /** A few layers of the box each tick, so the search never costs a frame; the list turns over twice a second. */
    public static void tick(Minecraft game) {
        if (game.level == null || game.player == null) {
            near = List.of();
            found.clear();
            layer = 0;
            return;
        }
        if (layer == 0) centre = game.player.blockPosition();
        int top = Math.min(layer + (2 * UP + 1 + EVERY - 1) / EVERY, 2 * UP + 1);
        for (BlockPos at : BlockPos.betweenClosed(centre.offset(-ACROSS, layer - UP, -ACROSS), centre.offset(ACROSS, top - 1 - UP, ACROSS))) {
            BlockState state = game.level.getBlockState(at);
            int level = state.getLightEmission();
            if (level == 0) continue;
            Kind kind = kind(state);
            if (kind != null) found.add(new Flame(at.immutable(), level, kind, seed(at)));
        }
        layer = top;
        if (layer <= 2 * UP) return;
        layer = 0;
        found.sort(Comparator.comparingDouble(f -> f.at.distSqr(centre)));
        near = List.copyOf(found.subList(0, Math.min(MOST, found.size())));
        found.clear();
    }

    private static Kind kind(BlockState state) {
        var block = state.getBlock();
        if (block instanceof RedstoneTorchBlock || block instanceof RedstoneWallTorchBlock || block instanceof KindledCampfireBlock) return null;
        if (state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH) || state.is(Blocks.SOUL_LANTERN)
                || state.is(Blocks.SOUL_CAMPFIRE) || state.is(Blocks.SOUL_FIRE)) return Kind.SOUL;
        if (block instanceof CampfireBlock) return Kind.CAMPFIRE;
        if (block instanceof BaseFireBlock) return Kind.FIRE;
        if (block instanceof AbstractCandleBlock) return Kind.CANDLE;
        if (block instanceof BaseTorchBlock) return Kind.TORCH;
        if (block instanceof AbstractFurnaceBlock) return Kind.FURNACE;
        return block instanceof LanternBlock ? Kind.LANTERN : null;
    }

    /** Called as each shader program is bound. */
    public static void onUse(int program) {
        if (program == 0) return;
        int[] at = PROGRAMS.get(program);
        if (at == null) {
            at = new int[] {GL20.glGetUniformLocation(program, "elysiumFlameCount"),
                    GL20.glGetUniformLocation(program, "elysiumFlames")};
            PROGRAMS.put(program, at);
        }
        if (at[0] < 0) return;
        Minecraft game = Minecraft.getInstance();
        Vec3 eye = game.gameRenderer.mainCamera().position();
        float time = clock >= 0 ? clock % PERIOD : (float) (System.nanoTime() / 1.0e9 % PERIOD);
        List<Flame> flames = near;
        for (int i = 0; i < flames.size(); i++) {
            Flame flame = flames.get(i);
            SOURCES[i * 4] = (float) (flame.at.getX() + 0.5 - eye.x);
            SOURCES[i * 4 + 1] = (float) (flame.at.getY() + 0.5 - eye.y);
            SOURCES[i * 4 + 2] = (float) (flame.at.getZ() + 0.5 - eye.z);
            // the light level and this moment's flicker in one number
            SOURCES[i * 4 + 3] = flame.level * 8 + 4 + Math.clamp(flicker(flame.kind, flame.seed, time), -3.99f, 3.99f);
        }
        GL20.glUniform1i(at[0], flames.size());
        if (!flames.isEmpty()) GL20.glUniform4fv(at[1], SOURCES);
    }

    /** How far the flame is from its usual brightness, as a share of its light. */
    private static float flicker(Kind kind, int seed, float time) {
        float sway = 0.5f * noise(seed, time * kind.slow, kind.slow * PERIOD)
                + 0.3f * noise(seed + 101, time * kind.middle, kind.middle * PERIOD)
                + 0.2f * noise(seed + 202, time * kind.quick, kind.quick * PERIOD);
        float g = Math.clamp((noise(seed + 303, time, PERIOD) - 0.35f) / 0.55f, 0f, 1f);
        return kind.amplitude * (sway - kind.dip * g * g * (3 - 2 * g));
    }

    private static int hash(int h) {
        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        h *= 0x846ca68b;
        return h ^ h >>> 16;
    }

    private static int seed(BlockPos at) {
        return hash(at.getX() * 73856093 ^ at.getY() * 19349663 ^ at.getZ() * 83492791) & 1023;
    }

    /** Smooth noise, -1 to 1, repeating after {@code period} steps. */
    private static float noise(int seed, float t, int period) {
        float floor = (float) Math.floor(t), f = t - floor;
        int i = Math.floorMod((int) floor, period);
        f = f * f * (3 - 2 * f);
        float a = lattice(seed, i), b = lattice(seed, (i + 1) % period);
        return a + (b - a) * f;
    }

    private static float lattice(int seed, int i) {
        return (hash(i * 0x9e3779b9 ^ seed) & 65535) / 65535f * 2 - 1;
    }

    /** A deleted program's number is used again. */
    public static void forget(int program) { PROGRAMS.remove(program); }
}
