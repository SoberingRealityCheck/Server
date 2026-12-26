package io.github.pirut.chunks3.client;

import dev.elysium.earth.compat.SeasonView;
import dev.elysium.earth.mixin.compat.seasons.ecliptic.FarFacesAccess;
import io.github.pirut.chunks3.far.Far;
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

    /** The look of the top of a column that snow can lie on, or -1 for the usual look. */
    public static int topLook(Object mesh, BlockState state, Holder<Biome> biome, int cell) {
        if (biome == null || !state.getFluidState().isEmpty() || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW)
                || !state.isSolidRender() && !(state.getBlock() instanceof LeavesBlock)) return -1;
        FarColumnMesh column = (FarColumnMesh) mesh;
        var job = column.job;
        int y = (job.bottom() * Far.SIZE + column.tops[cell] + 1) * column.v;
        return ((SnowyLooks) (Object) job.looks()).elysium$snowy(job.faces(), state, biome, job.textured(), Math.floorDiv(y, BAND));
    }

    /**
     * Writes a look afresh at {@code at}: its tint, and with a band (else MIN_VALUE) its snow. Up to half covered the ground
     * pales, then it is snow with some ground showing through.
     */
    public static void write(int[] data, int at, Object from, BlockState state, int side, Holder<Biome> biome, int band) {
        FarFaces faces = (FarFaces) from;
        state = FarFaces.shown(state, biome);
        FarFaces.Face face = faces.face(state, Direction.from3DDataValue(side));
        int tint = faces.tint(state, biome, face) & 0xFFFFFF;
        float cover = band == Integer.MIN_VALUE ? 0 : SeasonView.cover(biome, band * BAND + BAND / 2);
        if (cover >= 0.5F) {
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

    private static int mix(int a, int b, float part) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= Math.round((a >> shift & 255) * (1 - part) + (b >> shift & 255) * part) << shift;
        return out;
    }
}
