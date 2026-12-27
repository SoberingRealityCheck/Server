package dev.elysium.grass;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The grass block's own model, with tufts standing on it. Runs on the chunk building threads. */
final class GrassModel extends WrapperBlockStateModel {
    /** Depths of snow either side of 0 over which the ground turns from straw to white, and from which on the columns beside can't matter. */
    private static final float EDGE = 6F, SURE = 30F;
    /** Height of grass up to which it hides nothing of a step behind it, and from which it hides all it can. */
    private static final float SHORT = 0.25F, HIDES = 0.60F;
    /** Share of the blades that grow round a flower, so that it isn't lost in them. */
    private static final float BESIDE_FLOWER = 0.4F;
    /** How bright the matted ground texture is on average. */
    private static final float THATCH = 0.84F;
    /** Average grey of the vanilla block top (147) over that of our blade textures (see tools/blades.py). */
    private static final float GROUND = 147F / 214F;

    /** How much wider cards are past the first ring. There are that many times fewer. */
    private static final float WIDE = 1.6F;

    /** Kept only while the benchmark runs: quads each block has now, blocks built (some more than once), nanoseconds. */
    static volatile boolean counting;
    static final Map<Long, Integer> QUADS = new ConcurrentHashMap<>();
    static final LongAdder BLOCKS = new LongAdder(), NANOS = new LongAdder();
    private static final ThreadLocal<int[]> COUNT = ThreadLocal.withInitial(() -> new int[1]);

    private final Material.Baked[] blades;
    private final Material.Baked hanging;
    private final Material.Baked thatch;
    private final Material.Baked stems;
    private final Material.Baked snow;

    GrassModel(BlockStateModel wrapped, Material.Baked[] blades, Material.Baked hanging, Material.Baked thatch, Material.Baked stems, Material.Baked snow) {
        super(wrapped);
        this.blades = blades;
        this.hanging = hanging;
        this.thatch = thatch;
        this.stems = stems;
        this.snow = snow;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        if (!counting) {
            grow(out, level, pos, state, random, cull);
            return;
        }
        COUNT.get()[0] = 0;
        long start = System.nanoTime();
        grow(out, level, pos, state, random, cull);
        NANOS.add(System.nanoTime() - start);
        BLOCKS.increment();
        QUADS.put(pos.asLong(), COUNT.get()[0]);
    }

    private void grow(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        if (!ElysiumGrass.settings.grows()) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        BlockPos above = pos.above();
        BlockState over = level.getBlockState(above);
        // open air, or a plant that lets the ground show; not snow, slabs or water
        if (!open(level, above, over) || over.is(Blocks.SNOW)) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }

        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
        int tint = source == null ? 0xFF91BD59 : source.colorInWorld(state, level, pos);
        int x = pos.getX(), z = pos.getZ();
        Region region = region(level, pos);
        if (region.cover() <= 0F) { // forest floor and desert keep the plain block
            plain(out, level, pos, state, random, cull, tint);
            return;
        }
        Meadow m = Meadow.at(x, z, tint, region);
        float[] white = white(level, state, pos);
        if (white != null) m = m.snowed((white[0] + white[1] + white[2] + white[3]) / 4F);
        int ring = Rings.ring(x, pos.getY(), z);
        float near = Rings.fade(ring), keep = Rings.keep(ring) * ElysiumGrass.settings.density;
        // Too far to tell blades apart, fewer and wider cards cover the same ground.
        boolean far = ring > 1 && ElysiumGrass.settings.wideFar;
        if (far) keep /= WIDE;
        // Where grass hides the ground anyway, fewer and wider cards again.
        float closed = Meadow.lerp(1F, ElysiumGrass.settings.closed, m.cover() * m.cover()), wide = (far ? WIDE : 1F) / (float) Math.sqrt(closed);
        keep *= closed;

        // The top of the block becomes matted grass in the field's own average
        // colour, so far fields match near ones. Deep in tall grass it is dark.
        out.pushTransform(quad -> quad.cullFace() != Direction.UP);
        super.emitQuads(out, level, pos, state, random, cull);
        out.popTransform();
        int straw = shade(tint, GROUND * m.light() * Meadow.lerp(1F, 0.55F, m.cover() * near), 0.18F * m.bleach(), m.dry(), 0F);
        int ground = frost(m, 1F, straw);
        if (white != null) {
            cover(out, white, mix(straw, 0xFF000000, 1F - THATCH));
        } else {
            out.square(Direction.UP, 0F, 0F, 1F, 1F, 0F).color(straw, straw, straw, straw);
            out.materialBake(thatch, MutableQuadView.BAKE_LOCK_UV).tintIndex(-1).cullFace(Direction.UP).emit();
        }

        if (ElysiumGrass.settings.steps) {
            for (Direction side : Direction.Plane.HORIZONTAL) hang(out, level, pos, side, tint, m, near, ground);
        }
        if (keep <= 0F) return;
        boolean bunch = bunches(level, pos, over);
        if (!bunch && !over.isAir() && !over.canBeReplaced()) keep *= BESIDE_FLOWER;
        int light = light(level, above);
        // Beside the camera, solid blades: the graphics chip skips what is hidden behind them.
        int stalks = ring == 0 ? ElysiumGrass.settings.stems : 0;
        int most = (int) Math.ceil(m.cards());
        for (int i = 0; i < most; i++) {
            // the last card is there by chance; far away, each drops out at its own distance
            if (Meadow.hash(x, z, 100 + i) >= (m.cards() - i) || Meadow.hash(x, z, 200 + i) >= keep) continue;
            card(out, m, x, z, i, light, tint, near, wide, stalks);
        }
        if (bunch) {
            // a grass plant: a few cards standing above the rest
            Meadow plant = m.taller(over.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) ? 1.7F : 1.25F);
            for (int i = 0; i < 3; i++) {
                if (i == 0 || Meadow.hash(x, z, 290 + i) < keep) card(out, plant, x, z, 80 + i, light, tint, near, wide, stalks);
            }
        }
        for (int i = 0; keep > 1F && i < (int) (most * (keep - 1F)); i++) card(out, m, x, z, 50 + i, light, tint, 1F, wide, stalks);
    }

    /** The block without tall grass on it. Ecliptic Seasons' own snow does not reach a wrapped block, so it is drawn here as well. */
    private void plain(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull, int tint) {
        float[] white = white(level, state, pos);
        if (white == null) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        out.pushTransform(quad -> quad.cullFace() != Direction.UP);
        if (white[0] + white[1] + white[2] + white[3] > 2F) {
            BlockState snowy = state.setValue(BlockStateProperties.SNOWY, true);
            ((FabricBlockStateModel) Bloom.model(snowy)).emitQuads(out, level, pos, snowy, random, cull);
        } else {
            super.emitQuads(out, level, pos, state, random, cull);
        }
        out.popTransform();
        cover(out, white, shade(tint, 147F / 255F / vanillaTop(), 0F, 0F, 0F));
    }

    /** The top of the block under snow. The snow texture is plain white, so it can take the ground's colour where the snow thins out. */
    private void cover(QuadEmitter out, float[] white, int ground) {
        out.square(Direction.UP, 0F, 0F, 1F, 1F, 0F);
        for (int v = 0; v < 4; v++) out.color(v, mix(ground, 0xFFFFFFFF, corner(white, out.x(v), out.z(v))));
        out.materialBake(snow, MutableQuadView.BAKE_LOCK_UV).tintIndex(-1).cullFace(Direction.UP).emit();
    }

    /** The mean grey of the vanilla block top over that of the one in use, or 0 until it is asked for. */
    private static volatile float vanilla;

    /** Asks for the block top's brightness anew: the resource packs may have changed. */
    static void forgetTop() { vanilla = 0F; }

    /** Near ground is drawn with our own texture, which stands for vanilla's block top, but far land with the pack's own (Matcha's is brighter). */
    private static float vanillaTop() {
        float known = vanilla;
        if (known != 0F) return known;
        known = 1F;
        var file = Minecraft.getInstance().getResourceManager().getResource(Identifier.withDefaultNamespace("textures/block/grass_block_top.png"));
        if (file.isPresent()) try (InputStream in = file.get().open(); NativeImage top = NativeImage.read(in)) {
            long sum = 0;
            for (int y = 0; y < top.getHeight(); y++) for (int x = 0; x < top.getWidth(); x++) {
                int c = top.getPixel(x, y);
                sum += (c >> 16 & 255) + (c >> 8 & 255) + (c & 255);
            }
            known = Math.clamp(147F * 3F * top.getWidth() * top.getHeight() / Math.max(1, sum), 0.5F, 2F);
        } catch (IOException e) {
            ElysiumGrass.LOG.warn("The grass block's texture could not be read; far fields may differ in brightness", e);
        }
        return vanilla = known;
    }

    /** The tint that gives the block top in use the colour of a whole field of this biome's grass, seen from afar. */
    static int farTint(BlockState state, Holder<Biome> biome, int tint) {
        if (!ElysiumGrass.settings.grows() || !state.is(Blocks.GRASS_BLOCK) || state.getValue(BlockStateProperties.SNOWY)) return tint;
        Region region = biome.unwrapKey().map(k -> Region.of(k.identifier())).orElse(Region.PLAIN);
        if (region.cover() <= 0F) return tint;
        int r = 0, g = 0, b = 0;
        for (int i = 0; i < 64; i++) { // the average over a few of the field's sweeps
            Meadow m = Meadow.at((i & 7) * 23, (i >> 3) * 23, tint, region);
            int one = shade(tint, m.light() * vanillaTop(), 0.18F * m.bleach(), m.dry(), 0F);
            r += one >> 16 & 255;
            g += one >> 8 & 255;
            b += one & 255;
        }
        return r / 64 << 16 | g / 64 << 8 | b / 64;
    }

    /** Whose grass grows here. Looked up a few blocks off, so two regions' grass mingles where they meet. */
    private static Region region(BlockAndTintGetter level, BlockPos pos) {
        FabricBlockGetter biomes = (FabricBlockGetter) level;
        if (!biomes.hasBiomes()) return Region.PLAIN;
        int x = pos.getX(), z = pos.getZ();
        BlockPos near = pos.offset(Math.round(10F * Meadow.noise(x, z, 3F, 16)) - 5, 0, Math.round(10F * Meadow.noise(x, z, 3F, 17)) - 5);
        return biomes.getBiomeFabric(near).unwrapKey().map(k -> Region.of(k.identifier())).orElse(Region.PLAIN);
    }

    static Holder<Biome> biome(BlockAndTintGetter level, BlockPos pos) {
        FabricBlockGetter biomes = (FabricBlockGetter) level;
        return biomes.hasBiomes() ? biomes.getBiomeFabric(pos) : null;
    }

    /** Whether the plant standing on this block is drawn as a bunch of our blades, by the block itself. */
    static boolean bunches(BlockAndTintGetter level, BlockPos ground, BlockState plant) {
        return ElysiumGrass.settings.plants && ElysiumGrass.settings.grows() && (plant.is(Blocks.SHORT_GRASS) || plant.is(Blocks.TALL_GRASS) || !Tall.is(plant) && Bloom.look(plant, ground.above(), biome(level, ground)) != Bloom.Look.FLOWER)
                && level.getBlockState(ground).is(Blocks.GRASS_BLOCK) && Rings.keep(Rings.ring(ground.getX(), ground.getY(), ground.getZ())) > 0F
                && region(level, ground).cover() > 0F;
    }

    /** Air or a plant to walk through. Flowers and saplings can't be built over as grass can, but show the ground as well. */
    private static boolean open(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return state.isAir() || state.getFluidState().isEmpty() && (state.canBeReplaced() || state.getBlock() instanceof VegetationBlock) && state.getCollisionShape(level, pos).isEmpty();
    }

    /** The grass block is solid, so its own light is 0. Use the air's beside it. */
    static int light(BlockAndTintGetter level, BlockPos air) {
        return LightCoordsUtil.pack(level.getBrightness(LightLayer.BLOCK, air), level.getBrightness(LightLayer.SKY, air));
    }

    /**
     * Grass hanging over an open side, so a one-block step reads as a slope and
     * not as a dark wall. One card a side, at any distance, since steps are few
     * and show from far away. Where grass is thin or short the card would show as a board
     * of strands, so there it is matted ground like the top of the block, and under snow a smooth bank.
     */
    private void hang(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, Direction side, int tint, Meadow m, float near, int ground) {
        BlockPos beside = pos.relative(side);
        if (!open(level, beside, level.getBlockState(beside)) && !Moss.is(level.getBlockState(beside))) return;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        // On a single step even the shortest blades reach the ground, and the
        // rest goes under it, or stops at bare rock. On a cliff or a bank it is only a fringe.
        BlockState floor = level.getBlockState(beside.below());
        boolean grass = floor.is(Blocks.GRASS_BLOCK), step = grass || floor.isSolidRender();
        float drop = grass ? 1.7F : step ? 1.2F : Meadow.lerp(0.45F, 0.85F, Meadow.hash(x + y * 7, z, 1100 + side.get2DDataValue()));
        float nx = side.getStepX(), nz = side.getStepZ(), rx = nz, rz = -nx; // r: to the right, seen from outside
        int light = light(level, beside);
        float bright = GROUND * m.light() * Meadow.lerp(1F, 0.75F, m.cover() * near);
        int foot = frost(m, 0.8F, shade(tint, bright, 0F, m.dry(), 0F)), tip = frost(m, 0.3F, shade(tint, bright * 0.9F, 0F, m.dry(), 0F));
        boolean bank = step && m.snow() > 0.5F, bare = bank || step && m.cover() * Meadow.clamp((m.height() - SHORT) / (HIDES - SHORT)) < 0.55F + 0.2F * Meadow.hash(x, z, 1120);
        if (bare) {
            foot = ground;
            tip = mix(ground, 0xFF000000, 0.12F);
        }
        for (int v = 0; v < 4; v++) {
            boolean low = v == 0 || v == 3;
            float r = v < 2 ? -0.5F : 0.5F;
            // Neighbours share their corners, so no gap opens between them. The foot
            // of every other corner stands out, which turns each card a little off the
            // block's axis: the shader tells it from a block face by that.
            int cx = Math.round(x + 0.5F + nx * 0.5F + rx * r), cz = Math.round(z + 0.5F + nz * 0.5F + rz * r);
            float o = 0.502F + (low ? ((cx + cz & 1) == 0 ? 0F : 0.12F) + drop * 0.25F + 0.02F * Meadow.hash(cx, cz, 1110) : 0F);
            // the texture's solid end (v = 1) is at the top edge of the block
            int corner = low ? (v == 0 ? 1 : 2) : (v == 1 ? 0 : 3);
            // round an outer corner of the ground, reach out to the next side's card
            Direction along = r < 0F ? side.getClockWise() : side.getCounterClockWise();
            if (open(level, pos.relative(along), level.getBlockState(pos.relative(along)))) r = r < 0F ? -o : o;
            out.pos(corner, 0.5F + nx * o + rx * r, low ? 1F - drop : 1F, 0.5F + nz * o + rz * r);
            out.uv(corner, v < 2 ? 0F : 1F, low ? 0F : 1F).color(corner, low ? tip : foot).lightmap(corner, light).normal(corner, 0F, 1F, 0F);
        }
        finish(out, bank ? snow : bare ? thatch : hanging);
        if (step && near * m.cover() > 0.1F) climb(out, m, x, z, side, light, tint, near);
    }

    /** Rows of blades up the face of a step, one behind the other like thatch, so a hillside has no bare bands. */
    private void climb(QuadEmitter out, Meadow m, int x, int z, Direction side, int light, int tint, float near) {
        float nx = side.getStepX(), nz = side.getStepZ(), rx = nz, rz = -nx;
        for (int row = 0; row < 3; row++) {
            int salt = 1200 + 40 * side.get2DDataValue() + 10 * row;
            if (Meadow.hash(x, z, salt) > (0.35F + near) * Math.min(1F, 1.5F * m.cover())) continue;
            boolean dead = Meadow.hash(x, z, salt + 1) < m.straw();
            float y = 0.30F * row - 0.02F, h = Math.min(1.1F, m.height() * (0.7F + 0.6F * Meadow.hash(x, z, salt + 2)));
            float o = 0.86F - 0.12F * row, lean = 0.05F + 0.15F * Meadow.hash(x, z, salt + 3), turn = Meadow.hash(x, z, salt + 4) < 0.5F ? 0.03F : -0.03F;
            float slip = 0.3F * (Meadow.hash(x, z, salt + 5) - 0.5F);
            int foot = frost(m, 0.6F, shade(tint, GROUND * m.light() * 0.6F, 0F, 0.6F * m.straw(), 0F));
            int top = frost(m, 0.5F * Meadow.hash(x, z, salt + 7), shade(tint, m.light() * (dead ? 0.90F : 0.80F), 0F, dead ? 0.85F : 0.35F * m.straw(), dead ? Meadow.hash(x, z, salt + 6) * 0.6F : 0F));
            for (int v = 0; v < 4; v++) {
                boolean high = v == 0 || v == 3;
                float r = v < 2 ? -0.55F : 0.55F, out1 = o + (v < 2 ? -turn : turn) + (high ? lean : 0F);
                out.pos(v, 0.5F + nx * out1 + rx * (r + slip), high ? y + h : y, 0.5F + nz * out1 + rz * (r + slip));
                out.uv(v, v < 2 ? 0F : 1F, high ? 0F : 1F).color(v, high ? top : foot).lightmap(v, light).normal(v, 0F, 1F, 0F);
            }
            finish(out, blades[(dead ? 2 : 0) + (row & 1)]);
        }
    }

    private void card(QuadEmitter out, Meadow m, int x, int z, int i, int light, int tint, float near, float wide, int stalks) {
        float a = Meadow.hash(x, z, 300 + i) * (float) Math.PI;
        // Stay off the block's axes, so the shader can tell a blade from a block face.
        float off = a % (float) (Math.PI / 2);
        if (off < 0.12F) a += 0.12F;
        else if (off > Math.PI / 2 - 0.12F) a -= 0.12F;
        float half = 0.5F * wide * m.width() * (0.8F + 0.4F * Meadow.hash(x, z, 400 + i));
        float dx = (float) Math.cos(a) * half, dz = (float) Math.sin(a) * half;
        float cx = 0.15F + 0.7F * Meadow.hash(x, z, 500 + i), cz = 0.15F + 0.7F * Meadow.hash(x, z, 600 + i);
        // tufts sink into the ground as they thin out, so none pops in at full height
        float h = Math.min(Math.max(1.35F, m.height()), m.height() * (0.60F + 0.8F * Meadow.hash(x, z, 700 + i)) * (0.55F + 0.45F * near));
        float lx = (Meadow.hash(x, z, 800 + i) - 0.5F) * 2F * m.lean(), lz = (Meadow.hash(x, z, 900 + i) - 0.5F) * 2F * m.lean();

        // each card is green or dry; some dry ones are the pinkish brown of ripe seed heads
        boolean dead = Meadow.hash(x, z, 1050 + i) < m.straw();
        float straw = dead ? 0.75F + 0.25F * Meadow.hash(x, z, 1060 + i) : 0.35F * m.straw();
        float ripe = dead ? Meadow.smooth(2F * (Meadow.hash(x, z, 1070 + i) + m.seedHeads()) - 1.5F) : 0F;
        float bright = m.light() * (dead ? 0.90F : 0.72F + 0.2F * Meadow.hash(x, z, 1000 + i));
        // where grass closes over the ground, little light gets down to the feet
        int foot = frost(m, 0.75F, shade(tint, GROUND * m.light() * Meadow.lerp(1F, 0.45F, m.cover() * near), 0F, 0.6F * straw, 0F));
        int top = frost(m, 0.6F * Meadow.hash(x, z, 1090 + i), shade(tint, bright, 0.18F * m.bleach(), straw, ripe));
        if (stalks > 0) {
            stand(out, x, z, i, stalks, cx, cz, dx, dz, lx, lz, h, dead, light, foot, top);
            return;
        }
        int tip = Sway.mark(top, h); // the feet stay put
        Material.Baked blade = blades[(dead ? 2 : 0) + (Meadow.hash(x, z, 1080 + i) < 0.5F ? 0 : 1)];
        for (int side = 0; side < 2; side++) { // both sides, since block faces are drawn from the front only
            float s = side == 0 ? 1F : -1F;
            out.pos(0, cx - dx * s + lx, 1F + h, cz - dz * s + lz).uv(0, 0F, 0F).color(0, tip);
            out.pos(1, cx - dx * s, 1F, cz - dz * s).uv(1, 0F, 1F).color(1, foot);
            out.pos(2, cx + dx * s, 1F, cz + dz * s).uv(2, 1F, 1F).color(2, foot);
            out.pos(3, cx + dx * s + lx, 1F + h, cz + dz * s + lz).uv(3, 1F, 0F).color(3, tip);
            for (int v = 0; v < 4; v++) out.lightmap(v, light).normal(v, 0F, 1F, 0F);
            finish(out, blade);
        }
    }

    /** One tuft as solid tapering blades. Half the width at the foot, little at the tips; dry ones keep a thicker seed head. */
    private void stand(QuadEmitter out, int x, int z, int i, int stalks, float cx, float cz, float dx, float dz, float lx, float lz, float h, boolean dead, int light, int foot, int top) {
        float wide = 0.5F / stalks, end = dead ? 0.5F : 0.3F;
        for (int k = 0; k < stalks; k++) {
            int salt = 2000 + 256 * i + 8 * k;
            float at = 2F * (k + Meadow.hash(x, z, salt)) / stalks - 1F, tall = h * (0.42F + 0.55F * Meadow.hash(x, z, salt + 1));
            // off the tuft's line, and each leaning its own way, so no row shows
            float side = 0.3F * (Meadow.hash(x, z, salt + 2) - 0.5F), own = 0.5F * (Meadow.hash(x, z, salt + 3) - 0.5F), out1 = 0.4F * (Meadow.hash(x, z, salt + 4) - 0.5F);
            float fx = cx + dx * at - dz * side, fz = cz + dz * at + dx * side, share = tall / h;
            float tx = fx + lx * share + (dx * own - dz * out1) * share, tz = fz + lz * share + (dz * own + dx * out1) * share;
            int tint = mix(foot, top, share), tip = Sway.mark(tint, tall);
            float u = ((dead ? 4 : 0) + (int) (4F * Meadow.hash(x, z, salt + 5))) / 8F;
            for (int face = 0; face < 2; face++) {
                float s = face == 0 ? wide : -wide;
                out.pos(0, tx - dx * s * end, 1F + tall, tz - dz * s * end).uv(0, u + 0.03F, 0.02F).color(0, tip);
                out.pos(1, fx - dx * s, 1F, fz - dz * s).uv(1, u + 0.03F, 0.98F).color(1, foot);
                out.pos(2, fx + dx * s, 1F, fz + dz * s).uv(2, u + 0.095F, 0.98F).color(2, foot);
                out.pos(3, tx + dx * s * end, 1F + tall, tz + dz * s * end).uv(3, u + 0.095F, 0.02F).color(3, tip);
                for (int v = 0; v < 4; v++) out.lightmap(v, light).normal(v, 0F, 1F, 0F);
                finish(out, stems, ChunkSectionLayer.SOLID);
            }
        }
    }

    /**
     * How white the block's top is at its corners (west to east, then north to south), 0 to 1, or null for no snow. A corner
     * is the average of the four columns that meet there, so that blocks side by side agree and a patch ends softly.
     */
    static float[] white(BlockAndTintGetter level, BlockState state, BlockPos pos) {
        float own = depth(level, state, pos);
        if (own <= -SURE || Float.isNaN(own)) return null;
        if (own >= SURE) return new float[] {1F, 1F, 1F, 1F};
        float[] near = new float[9], white = new float[4];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 9; i++) near[i] = i == 4 ? own : depth(level, state, at.setWithOffset(pos, i % 3 - 1, 0, i / 3 - 1));
        float most = 0F;
        for (int c = 0; c < 4; c++) {
            int first = (c & 1) + (c >> 1) * 3, count = 0;
            float sum = 0F;
            for (int i : new int[] {first, first + 1, first + 3, first + 4}) {
                if (Float.isNaN(near[i])) continue;
                sum += near[i];
                count++;
            }
            white[c] = Meadow.smooth((sum / count + EDGE) / (2F * EDGE));
            most = Math.max(most, white[c]);
        }
        return most > 0F ? white : null;
    }

    static float corner(float[] white, float x, float z) {
        return white[(x > 0.5F ? 1 : 0) + (z > 0.5F ? 2 : 0)];
    }

    /** Snow at a column, below 0 where it is short of lying, or NaN under a higher block, which says nothing of the ground beside it. */
    private static float depth(BlockAndTintGetter level, BlockState state, BlockPos pos) {
        BlockPos above = pos.above();
        if (level.getBlockState(above).isSolidRender()) return Float.NaN;
        return Snow.raw(level, state, pos, biome(level, pos), level.getBrightness(LightLayer.SKY, above));
    }

    /** Snow caught in the blades. */
    private static int frost(Meadow m, float by, int colour) {
        return m.snow() > 0F ? mix(colour, 0xFFF4F8FF, by * m.snow()) : colour;
    }

    static int mix(int a, int b, float t) {
        int c = 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) c |= Math.round(Meadow.lerp(a >> shift & 255, b >> shift & 255, t)) << shift;
        return c;
    }

    private static void finish(QuadEmitter out, Material.Baked sprite) {
        finish(out, sprite, ChunkSectionLayer.CUTOUT);
    }

    private static void finish(QuadEmitter out, Material.Baked sprite, ChunkSectionLayer layer) {
        if (counting) COUNT.get()[0]++;
        out.materialBake(sprite, MutableQuadView.BAKE_NORMALIZED);
        out.cullFace(null).chunkLayer(layer).tintIndex(-1).diffuseShade(false).ambientOcclusion(TriState.FALSE).emit();
    }

    /**
     * The region's grass tint at a brightness. Bleaching takes blue away; straw
     * swaps the hue for dead grass of the same brightness, so it doesn't glare.
     * Ripe moves straw towards the pinkish brown of bluestem seed heads.
     */
    private static int shade(int tint, float v, float lessBlue, float straw, float ripe) {
        float r = (tint >> 16 & 255) / 255F, g = (tint >> 8 & 255) / 255F, b = (tint & 255) / 255F;
        float dr = Meadow.lerp(0.86F, 0.80F, ripe), dg = Meadow.lerp(0.72F, 0.56F, ripe), db = Meadow.lerp(0.50F, 0.48F, ripe);
        float same = (0.3F * r + 0.6F * g + 0.1F * b) / (0.3F * dr + 0.6F * dg + 0.1F * db);
        r = Meadow.lerp(r, dr * same, straw);
        g = Meadow.lerp(g, dg * same, straw);
        b = Meadow.lerp(b, db * same, straw) * (1F - lessBlue);
        return 0xFF000000 | channel(r * v) << 16 | channel(g * v) << 8 | channel(b * v);
    }

    private static int channel(float c) {
        return Math.clamp(Math.round(c * 255F), 0, 255);
    }

    /** No shared geometry: every position is different. */
    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }
}
