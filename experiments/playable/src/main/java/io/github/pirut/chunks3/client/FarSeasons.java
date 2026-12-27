package io.github.pirut.chunks3.client;

import dev.elysium.earth.compat.SeasonView;
import dev.elysium.earth.compat.SnowCover;
import dev.elysium.earth.mixin.compat.seasons.ecliptic.FarFacesAccess;
import io.github.pirut.chunks3.far.Far;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What the season mixins need of Chunks3's far terrain that only its own package can reach. */
public final class FarSeasons {
    /** Heights a look with snow on it is shared over, in blocks. */
    public static final int BAND = 64;
    /** Steps, to each side of none, in which the land and the drifts help or hinder snow, and how much of SnowCover's one is. */
    private static final int LEANS = 3;
    private static final double LEAN = 1.3;

    /** How much of the snow on the ground a leafless crown seems to carry from afar. */
    private static final float TWIGS = 0.5F;
    private static final int BARK = 0xC4C0BC;

    private FarSeasons() {}

    public interface SnowyLooks { int elysium$snowy(Object faces, BlockState state, Holder<Biome> biome, boolean textured, int band); }

    static int look(FarLooks looks, FarFaces faces, BlockState state, Holder<Biome> biome, boolean textured) {
        return looks.id(faces, state, Direction.UP, biome, textured);
    }
    public static int look(Object looks, Object faces, BlockState state, Holder<Biome> biome, boolean textured) {
        return look((FarLooks) looks, (FarFaces) faces, state, biome, textured);
    }

    /** Whether a look can change with the season: tinted blocks, and leaves, since blossom gives way to them. */
    public static boolean changes(Object faces, BlockState state, int side) {
        return state.getBlock() instanceof LeavesBlock || ((FarFaces) faces).face(state, Direction.from3DDataValue(side)).tint() != -1;
    }

    public static void forgetTints(Object faces) { ((FarFacesAccess) faces).elysium$tints().clear(); }

    /**
     * The look of the top of a column that snow can lie on, or -1 for the usual look. Snow on a crown covers the sides of its
     * top leaves too, as it does near by, and from low down those are most of what shows. A larger square's sides reach
     * further down than one leaf, so they get less.
     */
    public static int topLook(Object mesh, BlockState state, Holder<Biome> biome, int cell, boolean top) {
        if (biome == null || !state.getFluidState().isEmpty() || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW)
                || !state.isSolidRender() && !(state.getBlock() instanceof LeavesBlock)) return -1;
        FarColumnMesh column = (FarColumnMesh) mesh;
        var job = column.job;
        int lean = lean(column, cell, state.getBlock() instanceof LeavesBlock);
        if (!top) lean = Math.min(LEANS, lean + Integer.numberOfTrailingZeros(column.v));
        int y = (job.bottom() * Far.SIZE + column.tops[cell] + 1) * column.v;
        return ((SnowyLooks) (Object) job.looks()).elysium$snowy(job.faces(), state, biome, job.textured(),
                Math.floorDiv(y, BAND) * (2 * LEANS + 1) + lean + LEANS);
    }

    /**
     * The lie of the land at a cell, in classes. Crowns take the slope of the whole hillside: over a wood the surface is
     * its bumpy canopy, where every edge of a crown would pass for a cliff that sheds its snow.
     */
    private static int lean(FarColumnMesh column, int cell, boolean crown) {
        int x = cell & 15, z = cell >> 4, v = column.v, reach = v <= 2 ? 2 : v <= 4 ? 1 : 0, count = 0;
        int x0 = crown ? 1 : Math.max(0, x - reach), x1 = crown ? 14 : Math.min(15, x + reach), step = crown ? 3 : 1;
        int z0 = crown ? 1 : Math.max(0, z - reach), z1 = crown ? 14 : Math.min(15, z + reach);
        double dx = 0, dz = 0;
        for (int nz = z0; nz <= z1; nz += step) for (int nx = x0; nx <= x1; nx += step) {
            int code = column.normals[nz * 16 + nx];
            double a = ((code & 63) - 32) / 31.0, b = ((code >> 6) - 32) / 31.0, up = Math.sqrt(Math.max(0.05, 1 - a * a - b * b));
            dx -= a / up;
            dz -= b / up;
            count++;
        }
        double steps = SnowCover.lean(dx / count, dz / count)
                + SnowCover.drift(Minecraft.getInstance().level, column.job.x0() + x * v + v / 2, column.job.z0() + z * v + v / 2, v);
        return Math.clamp(Math.round(steps / LEAN), -LEANS, LEANS);
    }

    /**
     * Writes a look afresh at {@code at}: its tint, and with a band (else MIN_VALUE) its snow. Up to half covered the ground
     * pales, then it is snow with some ground showing through. Leaves are that from the start: a tint only darkens, and cannot make
     * their dark texture pale.
     */
    public static void write(int[] data, int at, Object from, BlockState state, int side, Holder<Biome> biome, int band) {
        FarFaces faces = (FarFaces) from;
        state = FarFaces.shown(state, biome);
        FarFaces.Face face = faces.face(state, Direction.from3DDataValue(side));
        int tint = faces.tint(state, biome, face) & 0xFFFFFF;
        float cover = band == Integer.MIN_VALUE ? 0 : 
                SnowCover.part(SeasonView.cover(biome, Math.floorDiv(band, 2 * LEANS + 1) * BAND + BAND / 2), LEAN * (Math.floorMod(band, 2 * LEANS + 1) - LEANS));
        float gone = SnowCover.leafless(state, biome);
        if (gone > 0) { // near the camera the sun gets into a leafless crown, which makes it paler than the leaves' dark texture
            cover *= mix(1, TWIGS, gone);
            tint = mix(tint, BARK, 0.8F * gone);
        }
        if (cover >= (state.getBlock() instanceof LeavesBlock ? 0.1F : 0.5F)) {
            FarFaces.Face snow = faces.face(Blocks.SNOW_BLOCK.defaultBlockState(), Direction.UP);
            int ground = FarMesher.multiply(face.rgb(), tint);
            face = snow;
            tint = mix(ground, 0xFFFFFF, cover);
        } else if (cover > 0) tint = mix(tint, 0xFFFFFF, cover);
        data[at] = Float.floatToIntBits(face.u0());
        data[at + 1] = Float.floatToIntBits(face.v0());
        data[at + 2] = Float.floatToIntBits(face.u1());
        data[at + 3] = Float.floatToIntBits(face.v1());
        data[at + 4] = face.rgb() & 0xFFFFFF;
        data[at + 5] = tint;
    }

    private static float mix(float a, float b, float part) { return a + (b - a) * part; }

    private static int mix(int a, int b, float part) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= Math.round((a >> shift & 255) * (1 - part) + (b >> shift & 255) * part) << shift;
        return out;
    }
}
