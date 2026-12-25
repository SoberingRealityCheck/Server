package dev.elysium.atlas.city;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.core.HolderGetter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Puts a city's stashes into the world, chunk by chunk, after the ruins and the subway. The spot inside a building is
 * read from its template, so every chunk agrees on it in any order.
 *
 * A stash shows itself to an attentive player: an orange cloth (wall banner) hangs on the building's street side and a
 * scrap of the same cloth lies beside the container. Most containers are out of sight, in a covered corner or a cellar;
 * where the ruin has neither, the container is sunk into the floor and the scrap lies on it.
 */
final class StashPlacer {
    /** container: where the chest goes; rag: a floor cell beside it or null; banner: on an outer wall or null. */
    private record Spot(BlockPos container, BlockPos rag, BlockPos banner, Direction facing) {}

    /** Share of stashes that take any good spot, seen from above or not. */
    static final double IN_PLAIN_SIGHT = 0.2;

    private final City city;
    private final Stashes stashes;
    private final Map<Stashes.Stash, Spot> spots = new ConcurrentHashMap<>();

    StashPlacer(City city, long worldSeed) {
        this.city = city;
        this.stashes = Stashes.of(city, worldSeed);
        dev.elysium.atlas.Atlas.LOG.info("City {}: {} loot stashes ({} with a prize)", city.name, stashes.all.size(),
                stashes.all.stream().filter(s -> s.prize).count());
        for (var s : stashes.all)
            dev.elysium.atlas.Atlas.LOG.debug("stash {} {} {} at {} {}{}", city.name, s.kind, s.use, s.x, s.z, s.prize ? " PRIZE" : "");
    }

    boolean place(WorldGenLevel level, BoundingBox chunk) {
        boolean any = false;
        for (Stashes.Stash s : stashes.inChunk(chunk.minX(), chunk.minZ())) {
            Spot spot = s.lot == null ? station(s) : spots.computeIfAbsent(s, k -> find(level.holderLookup(Registries.BLOCK), k));
            if (chunk.isInside(spot.container)) {
                container(level, s, spot);
                any = true;
                if (s.lot == null) dev.elysium.atlas.Atlas.LOG.info("Stash {} {} at {}{}", city.name, s.kind, spot.container.toShortString(), s.prize ? " PRIZE" : "");
                else dev.elysium.atlas.Atlas.LOG.info("Stash {} {} {} at {} banner {}{}", city.name, s.kind, s.use, spot.container.toShortString(),
                        spot.banner == null ? "-" : spot.banner.toShortString() + " " + spot.facing, s.prize ? " PRIZE" : "");
            }
            if (spot.rag != null && chunk.isInside(spot.rag) && level.getBlockState(spot.rag).isAir()
                    && (spot.rag.below().equals(spot.container) || level.getBlockState(spot.rag.below()).isSolidRender()))
                level.setBlock(spot.rag, block("orange_carpet"), 2);
            if (spot.banner != null && chunk.isInside(spot.banner) && level.getBlockState(spot.banner).isAir())
                level.setBlock(spot.banner, block("orange_wall_banner").setValue(BlockStateProperties.HORIZONTAL_FACING, spot.facing), 2);
        }
        return any;
    }

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState();
    }

    /** Barrels and copper chests of every age, in proportions that suit what the building was. */
    private static BlockState containerFor(Stashes.Stash s, boolean wet) {
        double r = Stashes.unit(Stashes.mix(s.seed, 20));
        double barrel = switch (s.use) { case HOME -> 0.35; case SHOP, INDUSTRIAL -> 0.65; case STATION -> 0.3; default -> 0.15; };
        double wood = s.use == Stashes.Use.HOME ? 0.3 : 0.05;
        Direction side = Direction.Plane.HORIZONTAL.stream().toList().get((int) (Stashes.unit(Stashes.mix(s.seed, 21)) * 4));
        if (!wet && r < barrel)   // a barrel cannot hold water, so drowned stashes are always chests
            return block("barrel").setValue(BlockStateProperties.FACING, Stashes.unit(Stashes.mix(s.seed, 22)) < 0.6 ? Direction.UP : side);
        String name = !wet && r < barrel + wood ? "chest"
                : List.of("copper_chest", "exposed_copper_chest", "weathered_copper_chest", "oxidized_copper_chest", "oxidized_copper_chest")
                        .get((int) (Stashes.unit(Stashes.mix(s.seed, 23)) * 5));
        BlockState b = block(name).setValue(BlockStateProperties.HORIZONTAL_FACING, side);
        return b.setValue(BlockStateProperties.WATERLOGGED, wet);
    }

    private void container(WorldGenLevel level, Stashes.Stash s, Spot spot) {
        BlockPos p = spot.container;
        boolean wet = level.getBlockState(p).getFluidState().isSourceOfType(net.minecraft.world.level.material.Fluids.WATER)
                || level.getBlockState(p.above()).getFluidState().isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);
        if (level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty())   // the subway may cut under it
            level.setBlock(p.below(), block("cobblestone"), 2);
        level.setBlock(p, containerFor(s, wet), 2);
        if (level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity be)
            be.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", s.table())),
                    Stashes.mix(s.seed, 24));
    }

    private Spot station(Stashes.Stash s) {
        BlockPos p = new BlockPos(s.x, s.y, s.z);
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (city.sub(s.x + d.getStepX(), s.z + d.getStepZ()) != 0) return new Spot(p, p.relative(d), null, d);
        return new Spot(p, null, null, Direction.NORTH);
    }

    private static boolean solid(BlockState b) {
        return b != null && !(b.getBlock() instanceof LeavesBlock) && b.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private Spot find(HolderGetter<Block> blocks, Stashes.Stash s) {
        City.Lot l = s.lot;
        City.Template t = city.templates.get(l.template());
        StructureTemplate st = city.template(l.template(), blocks);
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.values()[l.rotation() & 3]).setMirror(Mirror.NONE);
        BoundingBox at0 = st.getBoundingBox(settings, BlockPos.ZERO);
        BlockPos pos = new BlockPos(l.x0() - at0.minX(), l.baseY() - t.groundY(), l.z0() - at0.minZ());
        Map<BlockPos, BlockState> cells = new HashMap<>();
        for (var info : ((dev.elysium.atlas.mixin.StructureTemplateAccessor) st).elysium$palettes().get(0).blocks())
            cells.put(StructureTemplate.calculateRelativePosition(settings, info.pos()).offset(pos), info.state());
        // most stashes are hidden; the rest sit under open sky where the building allows, so a look from above pays now and then
        boolean hidden = Stashes.unit(Stashes.mix(s.seed, 33)) >= IN_PLAIN_SIGHT;
        // the container: air over a full block; hidden ones want a roof, a corner and, below a tower's top, to be low; the others want open sky
        BlockPos best = null;
        double bestScore = -1e9, level = Stashes.unit(Stashes.mix(s.seed, 30)) * 10;
        boolean sheltered = false;
        for (var e : cells.entrySet()) {
            BlockPos p = e.getKey();
            if (!e.getValue().isAir() || !solid(cells.get(p.below())) || solid(cells.get(p.above()))) continue;
            int walls = 0, roof = 0, open = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState n = cells.get(p.relative(d));
                if (solid(n)) walls++;
                else if (n != null && n.isAir()) open++;
            }
            for (int up = 2; up <= 6 && roof == 0; up++) if (solid(cells.get(p.above(up)))) roof = 1;
            boolean cover = roof == 1 && walls >= 2;
            boolean sky = true;
            for (int up = 2; up <= 64 && sky; up++) sky = !solid(cells.get(p.above(up)));
            int y = p.getY() - l.baseY();
            double height = switch (s.kind) {
                case TOP -> 0.5 * y;
                case DEEP -> -1.5 * y;
                default -> hidden ? -1.2 * y : -0.8 * Math.abs(y - level);
            };
            double score = 3 * Math.min(walls, 2) - (open == 0 ? 6 : 0) + height
                    + (hidden ? 4 * roof + (cover ? 12 : 0) : sky ? 30 : 0)
                    + 5 * Stashes.unit(Stashes.mix(s.seed, p.getX(), p.getY(), p.getZ()));
            if (score > bestScore || score == bestScore && best != null && p.compareTo(best) < 0) {
                best = p; bestScore = score; sheltered = cover;
            }
        }
        if (best == null) best = new BlockPos(s.x, l.baseY(), s.z);   // nothing but rubble: the middle of the lot
        BlockPos container = best, rag = null;
        if (hidden && !sheltered) {   // no cover to be had: under the floor, with the scrap of cloth lying on top
            container = best.below();
            rag = best;
        } else {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = best.relative(d);
                BlockState n = cells.get(q);
                if (n != null && n.isAir() && solid(cells.get(q.below()))) { rag = q; break; }
            }
        }
        return banner(s, container, rag, cells);
    }

    /** The sign outside: the first wall found a few blocks up, looking in from a side of the lot, streets first. */
    private Spot banner(Stashes.Stash s, BlockPos container, BlockPos rag, Map<BlockPos, BlockState> cells) {
        City.Lot l = s.lot;
        List<Direction> sides = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        sides.sort(java.util.Comparator.comparingDouble(d -> {
            int x = d.getStepX() < 0 ? l.x0() - 2 : d.getStepX() > 0 ? l.x1() + 2 : s.x;
            int z = d.getStepZ() < 0 ? l.z0() - 2 : d.getStepZ() > 0 ? l.z1() + 2 : s.z;
            int k = city.kind(x, z);
            return (k == City.ROAD || k == City.BROADWAY ? 0 : 1) + Stashes.unit(Stashes.mix(s.seed, 31, d.ordinal()));
        }));
        int water = city.seaLevelY;
        for (Direction d : sides) {
            boolean alongX = d.getAxis() == Direction.Axis.Z;
            int len = alongX ? l.x1() - l.x0() + 1 : l.z1() - l.z0() + 1;
            int start = (int) (Stashes.unit(Stashes.mix(s.seed, 32, d.ordinal())) * len);
            for (int i = 0; i < len; i++) {
                int along = (alongX ? l.x0() : l.z0()) + (start + i) % len;
                for (int up = 2; up <= 7; up++) {
                    int y = Math.max(l.baseY(), water) + up;
                    for (int in = 0; in < 3; in++) {
                        int x = alongX ? along : d.getStepX() > 0 ? l.x1() - in : l.x0() + in;
                        int z = alongX ? d.getStepZ() > 0 ? l.z1() - in : l.z0() + in : along;
                        BlockPos wall = new BlockPos(x, y, z);
                        if (!solid(cells.get(wall))) continue;
                        BlockPos out = wall.relative(d);
                        BlockState b = cells.get(out), under = cells.get(out.below());
                        if ((b == null || b.isAir()) && (under == null || under.isAir())) return new Spot(container, rag, out, d);
                        break;
                    }
                }
            }
        }
        return new Spot(container, rag, null, Direction.NORTH);
    }
}
