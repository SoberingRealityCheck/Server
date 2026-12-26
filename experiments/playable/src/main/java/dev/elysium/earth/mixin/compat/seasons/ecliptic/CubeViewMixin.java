package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.api.misc.client.IExtraRendererContextOwner;
import com.teamtea.eclipticseasons.api.misc.client.IMapSlice;
import com.teamtea.eclipticseasons.client.core.context.ExtraRendererContext;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import dev.elysium.earth.compat.SeasonView;
import dev.elysium.earth.compat.SnowCover;
import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes a cube's mesh view the kind Ecliptic Seasons adds its snow overlay and seasonal models for, as it does for
 * vanilla's and Sodium's own views. Each view belongs to one mesher thread.
 */
@Mixin(targets = "io.github.pirut.chunks3.client.CubeMesher$View")
abstract class CubeViewMixin implements IMapSlice, IExtraRendererContextOwner, SnowCover.Land {
    @Unique private static final int SIZE = 48, UNKNOWN = Integer.MIN_VALUE, STEP = 4, CORNERS = SIZE / STEP + 1;

    @Shadow @Final private int baseX, baseY, baseZ;
    @Shadow private Holder<Biome> biome(int x, int y, int z) { return null; }

    @Unique private int[][] elysium$tops;
    /** By block column, worked out when first asked for: where snow comes to rest, and the highest solid block. */
    @Unique private int[] elysium$rests, elysium$solids;
    /** Also by column, the ground without trees. The needs of snow, and at every fourth block what the land does to them. */
    @Unique private int[] elysium$grounds;
    @Unique private float[] elysium$needs, elysium$leans;
    @Unique private ExtraRendererContext elysium$context;
    @Unique private BlockPos.MutableBlockPos elysium$modelPos, elysium$scan;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void elysium$init(@Coerce Object snapshot, @Coerce Object field, CallbackInfo info) {
        elysium$tops = ((CubeSnapshotAccess) snapshot).elysium$tops();
        Arrays.fill(elysium$rests = new int[SIZE * SIZE], UNKNOWN);
        Arrays.fill(elysium$solids = new int[SIZE * SIZE], UNKNOWN);
        Arrays.fill(elysium$grounds = new int[SIZE * SIZE], UNKNOWN);
        Arrays.fill(elysium$needs = new float[SIZE * SIZE], Float.NaN);
        Arrays.fill(elysium$leans = new float[CORNERS * CORNERS], Float.NaN);
        elysium$context = new ExtraRendererContext();
        elysium$modelPos = new BlockPos.MutableBlockPos();
        elysium$scan = new BlockPos.MutableBlockPos();
    }

    /** The highest such block; the column's sky top when that is above the view, and just below the view when there is none in it. */
    @Unique private int elysium$highest(int[] known, BlockPos pos, Predicate<BlockState> counts) {
        int x = pos.getX() - baseX, z = pos.getZ() - baseZ;
        if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) return pos.getY();
        int cell = z * SIZE + x, y = known[cell];
        if (y != UNKNOWN) return y;
        int[] column = elysium$tops[(z >> 4) * 3 + (x >> 4)];
        int top = column == null ? UNKNOWN : column[(z & 15) << 4 | x & 15];
        if (top >= baseY + SIZE) y = top;
        else for (y = baseY + SIZE - 1; y >= baseY; y--) if (counts.test(getBlockState(elysium$scan.set(pos.getX(), y, pos.getZ())))) break;
        return known[cell] = y;
    }

    /** The sky top of a column, or the top of the view if that is lower. */
    @Unique private int elysium$sky(int x, int z) {
        int[] column = elysium$tops[(z >> 4) * 3 + (x >> 4)];
        return column == null ? baseY + SIZE - 1 : Math.clamp(column[(z & 15) << 4 | x & 15], baseY, baseY + SIZE - 1);
    }

    @Override public int elysium$top(int x, int z) { return elysium$sky(Math.clamp(x - baseX, 0, SIZE - 1), Math.clamp(z - baseZ, 0, SIZE - 1)); }

    @Override public int elysium$ground(int worldX, int worldZ) {
        int x = Math.clamp(worldX - baseX, 0, SIZE - 1), z = Math.clamp(worldZ - baseZ, 0, SIZE - 1), cell = z * SIZE + x, y = elysium$grounds[cell];
        if (y != UNKNOWN) return y;
        for (y = elysium$sky(x, z); y > baseY; y--) {
            BlockState state = getBlockState(elysium$scan.set(baseX + x, y, baseZ + z));
            if (state.blocksMotion() && !(state.getBlock() instanceof LeavesBlock) && !state.is(BlockTags.LOGS)) break;
        }
        return elysium$grounds[cell] = y;
    }

    @Unique private float elysium$lean(int cx, int cz) {
        int at = cz * CORNERS + cx;
        float lean = elysium$leans[at];
        return Float.isNaN(lean) ? elysium$leans[at] = (float) SnowCover.lean(this, baseX + cx * STEP, baseZ + cz * STEP) : lean;
    }

    @Override public float elysium$need(int worldX, int worldZ) {
        int x = Math.clamp(worldX - baseX, 0, SIZE - 1), z = Math.clamp(worldZ - baseZ, 0, SIZE - 1), cell = z * SIZE + x;
        float need = elysium$needs[cell];
        if (!Float.isNaN(need)) return need;
        int cx = x / STEP, cz = z / STEP;
        double lean = Mth.lerp2((x % STEP) / (double) STEP, (z % STEP) / (double) STEP,
                elysium$lean(cx, cz), elysium$lean(cx + 1, cz), elysium$lean(cx, cz + 1), elysium$lean(cx + 1, cz + 1));
        return elysium$needs[cell] = SnowCover.need(Minecraft.getInstance().level, worldX, worldZ, lean);
    }

    @Override public int getBlockHeight(BlockPos pos) { return elysium$highest(elysium$rests, pos, MapChecker::solidTest); }

    @Override public int getSolidBlockHeight(BlockPos pos) { return elysium$highest(elysium$solids, pos, Heightmap.Types.MOTION_BLOCKING.isOpaque()); }

    @Override public int getSurfaceFaceBiomeId(BlockPos pos) {
        Holder<Biome> biome = biome(pos.getX(), pos.getY(), pos.getZ());
        if (biome == null) biome = biome(baseX + SIZE / 2, baseY + SIZE / 2, baseZ + SIZE / 2);
        for (int reach = 4; biome != null && reach < SIZE / 2 && MapChecker.isSmallBiome(biome); reach += 4) for (int side = 0; side < 4; side++) {
            Holder<Biome> near = biome(pos.getX() + (side == 0 ? reach : side == 1 ? -reach : 0), pos.getY(), pos.getZ() + (side == 2 ? reach : side == 3 ? -reach : 0));
            if (near != null && !MapChecker.isSmallBiome(near)) { biome = near; break; }
        }
        if (biome == null) return 0;
        SeasonView.seen(biome);
        return MapChecker.biomeToId(Minecraft.getInstance().level, biome.value());
    }

    @Override public BlockPos.MutableBlockPos getModelCheckPos() { return elysium$modelPos; }
    @Override public ExtraRendererContext eclipticseasons$getContext() { return elysium$context; }
}
