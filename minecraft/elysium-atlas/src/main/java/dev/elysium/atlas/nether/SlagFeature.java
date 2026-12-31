package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * elysium_atlas:slag_terraces. The dumping grounds of the old works: benched heaps of slag with slumps to climb,
 * pours running down them, a broken tipping line with its ladle cars, cracked stacks, blowing vents and a
 * crust over burnt-out hollows. Each column is written from the layout and its position alone, so chunks join.
 */
public final class SlagFeature extends Feature<NoneFeatureConfiguration> {
    public SlagFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/slag_terraces"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    private record Key(long seed, SlagFields.Field field) {}
    private static final Map<Key, SlagLayout> LAYOUTS = new ConcurrentHashMap<>();

    /** Forget the drawn fields, when another world is loaded. */
    public static void clear() { LAYOUTS.clear(); }

    /** One chunk column being written. */
    private static final class Column {
        final WorldGenLevel level;
        final SlagLayout layout;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        final int x, z, natural, top;

        Column(WorldGenLevel level, SlagLayout layout, int x, int z, int natural, int top) {
            this.level = level; this.layout = layout; this.x = x; this.z = z; this.natural = natural; this.top = top;
        }

        void set(int y, BlockState s) {
            if (y > 2 && y < 125 && !level.getBlockState(p.set(x, y, z)).is(Blocks.BEDROCK)) level.setBlock(p.set(x, y, z), s, 2 | 16);
        }

        void set(int y, Block b) { set(y, b.defaultBlockState()); }

        void air(int y) { set(y, Blocks.AIR); }

        void chest(int y) {
            set(y, Blocks.CHEST);
            RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), p.set(x, y, z), LOOT);
        }

        /** A stable draw for this column (and height). */
        double roll(int y, int channel) { return layout.value(x + y * 7919, z - y * 104729, channel); }
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        long seed = level.getSeed();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        NetherMap map = NetherMap.get();
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                SlagFields.Field f = SlagFields.get().at(x, z);
                if (f == null) { any |= spoil(level, x, z); continue; }
                double ground = map.ground(x, z);
                if (ground < 0) continue;
                // the frozen line was here first: it runs through the heaps in its own cutting
                if (IceLine.get().nearest(x, z) != null) continue;
                SlagLayout layout = LAYOUTS.computeIfAbsent(new Key(seed, f), k -> {
                    SlagLayout made = new SlagLayout(k.seed, k.field);
                    org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Slag field {} plan {} yard {} stacks {} ladles {} hollows {} vents {}",
                            k.field, made.plan, made.yard, made.stacks, made.ladles, made.hollows, made.vents);
                    return made;
                });
                int natural = (int) Math.floor(map.floor(x, z, ground));
                Column c = new Column(level, layout, x, z, natural, layout.top(x, z, natural));
                any = true;
                heap(c);
                yard(c);
                for (SlagLayout.Hollow h : layout.hollows) hollow(c, h);
                for (SlagLayout.Vent v : layout.vents)
                    if (v.x() == x && v.z() == z) c.set(c.top - 1, SlagBlocks.VENT.defaultBlockState().setValue(SlagBlocks.Vent.POWER, v.power()).setValue(SlagBlocks.Vent.STEADY, v.power() > 3));
                for (SlagLayout.Fallen t : layout.fallen) fallen(c, t);
                rail(c);
                for (SlagLayout.Ladle l : layout.ladles) ladle(c, l);
                for (SlagLayout.Stack s : layout.stacks) stack(c, s);
                spill(c);
            }
        return any;
    }

    /** Between the works the causeways are strewn with the same slag, thinning toward the edge of the country. */
    private static boolean spoil(WorldGenLevel level, int x, int z) {
        double fade = NetherLand.get().fade(NetherLand.Kind.SLAG, x, z, 70), g = NetherMap.get().ground(x, z);
        double patch = 0.7 * NetherLand.noise(x / 10.0, z / 10.0, 184) + 0.3 * NetherLand.hash(x, z, 185);
        if (fade <= 0 || g < 0.5 || patch > 0.15 + 0.8 * fade || IceLine.get().nearest(x, z) != null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int top = (int) Math.ceil(NetherMap.get().floor(x, z, g)) - 1;
        if (top < NetherMap.LAVA_Y || !level.getBlockState(p.set(x, top + 1, z)).isAir()) return false;
        double kind = NetherLand.noise(x / 17.0, z / 17.0, 186);
        Block skin = kind > 0.68 ? SlagBlocks.CLINKER : kind < 0.28 ? SlagBlocks.RUST : SlagBlocks.SLAG;
        for (int y = top; y > top - 3; y--) {
            BlockState there = level.getBlockState(p.set(x, y, z));
            if (!there.isAir() && there.getFluidState().isEmpty() && !KEEP.contains(there.getBlock())) level.setBlock(p, skin.defaultBlockState(), 2);
        }
        return true;
    }

    // ----- the heap -----

    private static boolean overLava(Column c) { return c.natural < NetherMap.LAVA_Y && c.top <= NetherMap.LAVA_Y; }

    private static void heap(Column c) {
        if (overLava(c)) return;
        double depth = c.layout.field.depth(c.x, c.z), edge = Math.max(0, Math.min(1, (1 - depth) / 0.3));
        // a wide, uneven vault over the works, closing down to the Nether's own caves at the rim
        double vault = 92 + 22 * c.layout.noise(c.x / 37.0, c.z / 37.0, 20) + 4 * c.layout.noise(c.x / 7.0, c.z / 7.0, 21);
        int ceiling = (int) Math.min(122, c.top + (vault - c.top) * Math.sqrt(edge));
        // under a hanging city only the rock is cleared, never the city
        boolean city = HangingCities.get().at(c.x, c.z) != null;
        for (int y = Math.max(c.top, NetherMap.LAVA_Y); y < ceiling; y++) {
            BlockState was = c.level.getBlockState(c.p.set(c.x, y, c.z));
            if (was.isAir() || KEEP.contains(was.getBlock())) continue;
            if (!city || was.is(BlockTags.NETHER_CARVER_REPLACEABLES)) c.air(y);
        }
        // lava in the roof would pour down the new vault in long straight threads: seal it
        for (int y = ceiling; y < ceiling + 3 && y < 124; y++)
            if (!c.level.getFluidState(c.p.set(c.x, y, c.z)).isEmpty()) c.set(y, Blocks.NETHERRACK);
        // under the feather edge only the skin changes, so the field fades into the land
        int from = Math.max(3, Math.min(c.natural, c.top) - (depth > 0.9 ? 1 : 3));
        if (depth > 0.86 && c.layout.noise(c.x / 5.0, c.z / 5.0, 22) < (depth - 0.86) / 0.14) return;
        int pour = c.layout.pours.getOrDefault(SlagLayout.key(c.x, c.z), 0);
        for (int y = from; y < c.top; y++) c.set(y, stratum(c, y, pour));
        if (pour != 0) return;
        // the flats are pale with ash, so that every bench reads against the dark face below it
        double ash = c.layout.noise(c.x / 8.0, c.z / 8.0, 23);
        c.set(c.top - 1, ash > 0.87 ? SlagBlocks.GLASSY : ash > 0.17 || c.roll(0, 23) < 0.6 ? SlagBlocks.SLAG : SlagBlocks.CLINKER);
        double stain = c.layout.noise(c.x / 19.0, c.z / 19.0, 57);
        if (stain > 0.72 && c.roll(0, 58) < (stain - 0.72) * 4)
            c.set(c.top - 1, c.layout.metal == 0 ? SlagBlocks.COPPER : c.layout.metal == 1 ? SlagBlocks.TEMPERED : SlagBlocks.SULPHUR);
        for (SlagLayout.Vent v : c.layout.vents) {               // sulphur crusts the ground round every vent
            double d = Math.hypot(c.x - v.x(), c.z - v.z()) + 3 * (c.layout.noise(c.x / 3.0, c.z / 3.0, 59) - 0.5);
            if (d < 3.5 && c.roll(0, 60) < 1.1 - d / 4) c.set(c.top - 1, SlagBlocks.SULPHUR);
        }
        // parts of the heap never went out: seams glow in the faces and where the ground has cracked
        double seam = Math.abs(c.layout.noise(c.x / 13.0, c.z / 13.0, 50) - 0.5), alive = c.layout.noise(c.x / 34.0, c.z / 34.0, 51);
        if (alive > 0.66 && seam < 0.018 && c.roll(0, 53) < 0.55) {
            c.set(c.top - 1, SlagBlocks.GLOWING);
            c.set(c.top - 2, SlagBlocks.EMBER);
        }
    }

    /** Tipped in layers that lie at a slant: grey slag, black clinker, rust, with metal caught in some. */
    private static BlockState stratum(Column c, int y, int pour) {
        if (pour != 0 && y >= c.top - 5) {
            double r = c.roll(y, 24);
            if (pour == SlagLayout.POUR_HOT)
                return (r < 0.55 ? SlagBlocks.GLOWING : r < 0.85 ? SlagBlocks.EMBER : SlagBlocks.GLASSY).defaultBlockState();
            // cold runs keep the colours they were quenched with
            double skin = c.layout.noise(c.x / 5.0, c.z / 5.0 + y / 3.0, 54);
            return (skin > 0.55 ? SlagBlocks.TEMPERED : r < 0.85 ? SlagBlocks.GLASSY : SlagBlocks.CLINKER).defaultBlockState();
        }
        double dip = 0.11 * ((c.x - c.layout.field.x()) * Math.cos(c.layout.field.phase()) + (c.z - c.layout.field.z()) * Math.sin(c.layout.field.phase()));
        int band = (int) Math.floor((y + dip + 7 * c.layout.noise(c.x / 29.0, c.z / 29.0, 25)) / 2.0);
        if (c.layout.noise(c.x / 3.0 + y * 1.7, c.z / 3.0 - y * 2.3, 26) > 0.83 && c.roll(y, 27) < 0.35) return SlagBlocks.SEAMED.defaultBlockState();
        double kind = c.layout.value(band, 0, 28) + 0.25 * (c.layout.noise(c.x / 6.0, c.z / 6.0 + y, 29) - 0.5);
        // one layer in five is still alight inside, and shows as a broken red line along the faces
        if (Math.floorMod(band, 5) == c.layout.hotLayer && c.layout.noise(c.x / 21.0, c.z / 21.0, 55) > 0.55) {
            double heat = c.layout.noise(c.x / 3.0, c.z / 3.0 + y, 56);
            if (heat > 0.42) return (heat > 0.66 ? SlagBlocks.GLOWING : SlagBlocks.EMBER).defaultBlockState();
        }
        Block colour = switch (c.layout.metal) { case 0 -> SlagBlocks.COPPER; case 1 -> SlagBlocks.TEMPERED; default -> SlagBlocks.SULPHUR; };
        // the colour of what was smelted runs through some layers, with a trace of the others
        if (kind > 0.43 && kind < 0.57) return colour.defaultBlockState();
        return (kind < 0.26 ? SlagBlocks.SLAG : kind < 0.76 ? SlagBlocks.CLINKER : SlagBlocks.RUST).defaultBlockState();
    }

    private static void spill(Column c) {
        for (SlagLayout.Point s : c.layout.spills)
            if (s.x() == c.x && s.z() == c.z) {
                c.set(c.top, Blocks.LAVA);
                c.level.scheduleTick(c.p.set(c.x, c.top, c.z), Fluids.LAVA, 0);
            }
    }

    // ----- the casting yard -----

    private static void yard(Column c) {
        SlagLayout.Yard y = c.layout.yard;
        int dx = c.x - y.x(), dz = c.z - y.z();
        if (Math.abs(dx) > y.halfX() || Math.abs(dz) > y.halfZ() || overLava(c) || c.layout.field.depth(c.x, c.z) > 0.8) return;
        boolean rim = Math.abs(dx) == y.halfX() || Math.abs(dz) == y.halfZ();
        double worn = c.layout.noise(c.x / 4.0, c.z / 4.0, 30);
        if (worn < 0.78)
            c.set(c.top - 1, worn < 0.3 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : worn < 0.6 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.BLACKSTONE);
        int row = Math.floorDiv(dz + y.halfZ(), y.pitch()), lane = Math.floorMod(dz + y.halfZ(), y.pitch());
        if (!rim && lane >= 1 && lane <= 2 && Math.floorMod(dx + y.halfX(), 8) != 0) {      // the moulds
            double what = c.layout.value(row, Math.floorDiv(dx + y.halfX(), 8), 31);
            if (what < 0.22) c.set(c.top - 1, Blocks.LAVA);
            else if (what < 0.5) c.set(c.top - 1, SlagBlocks.GLASSY);
            else {
                c.air(c.top - 1);
                c.set(c.top - 2, SlagBlocks.CLINKER);
                if (what > 0.9 && lane == 1 && Math.floorMod(dx, 3) == 0)
                    c.set(c.top - 2, what > 0.97 ? Blocks.RAW_GOLD_BLOCK : what > 0.94 ? Blocks.RAW_COPPER_BLOCK : Blocks.RAW_IRON_BLOCK);
            }
        }
        // what is left of the gantry crane: four legs, a beam, and hooks on chains
        boolean post = Math.abs(dx) == y.halfX() && Math.abs(dz) == 3;
        boolean beam = Math.abs(dz) == 3 && c.layout.noise(dx / 6.0, dz, 32) < 0.68;
        if (post) for (int h = 0; h < 9; h++) c.set(c.top + h, SlagBlocks.PLATE);
        if (beam) {
            c.set(c.top + 9, SlagBlocks.PLATE);
            if (dz == 3 && c.roll(0, 33) < 0.08) {
                int drop = 2 + (int) (c.roll(1, 33) * 5);
                for (int h = 1; h <= drop; h++) c.set(c.top + 9 - h, Blocks.IRON_CHAIN);
                c.set(c.top + 8 - drop, c.roll(2, 33) < 0.5 ? Blocks.ANVIL.defaultBlockState() : SlagBlocks.PLATE.defaultBlockState());
            }
        }
    }

    // ----- burnt-out hollows -----

    private static void hollow(Column c, SlagLayout.Hollow h) {
        int dx = c.x - h.x(), dz = c.z - h.z();
        double d = Math.hypot(dx, dz) + 1.6 * (c.layout.noise(c.x / 3.0, c.z / 3.0, 34) - 0.5);
        if (d > h.radius() + 1) return;
        int floor = h.y() - 1 - h.depth();
        if (d > h.radius()) {                                  // metal shows in the walls
            for (int y = floor; y < h.y() - 1; y++) if (c.roll(y, 35) < 0.3) c.set(y, SlagBlocks.SEAMED);
            return;
        }
        for (int y = floor + 1; y < c.top; y++) c.air(y);
        if (d < 1.3) c.air(h.y() - 1);                          // the crust has fallen in here: the tell
        else c.set(h.y() - 1, SlagBlocks.CRUST);
        c.set(floor, c.roll(0, 36) < 0.3 ? SlagBlocks.SEAMED : c.roll(0, 36) > 0.9 ? SlagBlocks.GLOWING : SlagBlocks.CLINKER);
        if (dx == 0 && dz == 0) c.set(floor, SlagBlocks.VENT.defaultBlockState().setValue(SlagBlocks.Vent.STEADY, false));   // the way back out
        else if (dx == h.radius() - 1 && dz == 0 && c.layout.value(h.x(), h.z(), 37) < 0.6) c.chest(floor + 1);
    }

    // ----- the tipping line -----

    private static void rail(Column c) {
        SlagLayout.Rail r = c.layout.railAt.get(SlagLayout.key(c.x, c.z));
        if (r == null) return;
        for (int y = r.y() + 1; y < r.y() + 6; y++) c.air(y);            // the cutting it ran through
        c.set(r.y(), SlagBlocks.PLATE);
        if (r.rail())
            c.set(r.y() + 1, Blocks.RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE, r.alongX() ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH));
        int foot = overLava(c) ? NetherMap.LAVA_Y - 8 : c.top;
        if (r.leg()) for (int y = foot; y < r.y(); y++) c.set(y, SlagBlocks.PLATE);
        else if (r.y() - foot > 3 && c.roll(0, 38) < 0.05)               // bracing gone loose
            for (int y = r.y() - 1; y > r.y() - 4; y--) c.set(y, Blocks.IRON_CHAIN);
    }

    // ----- ladle cars -----

    private static void ladle(Column c, SlagLayout.Ladle l) {
        int dx = c.x - l.x(), dz = c.z - l.z(), R = l.radius();
        if (Math.abs(dx) > R + 7 || Math.abs(dz) > R + 7) return;
        BlockState metal = switch (l.fill()) {
            case IRON -> Blocks.RAW_IRON_BLOCK.defaultBlockState();
            case COPPER -> Blocks.RAW_COPPER_BLOCK.defaultBlockState();
            case GOLD -> Blocks.RAW_GOLD_BLOCK.defaultBlockState();
            case HOT -> SlagBlocks.GLOWING.defaultBlockState();
            case EMPTY -> null;
        };
        // along and across the way the pot faces
        int a = switch (l.heading()) { case 0 -> dx; case 1 -> dz; case 2 -> -dx; default -> -dz; };
        int b = switch (l.heading()) { case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx; };
        if (l.pose() == SlagLayout.Pose.TIPPED) {
            for (int h = -R; h <= R; h++) {
                double d = Math.hypot(b, h);
                if (a < -R || a > R || d > R - (a < 0 ? (-a) * 0.3 : 0)) continue;
                int y = l.y() + R - 1 + h;
                boolean shell = d > R - 1.3 - (a < 0 ? (-a) * 0.3 : 0) || a == -R;
                if (shell) { if (c.roll(y, 39) > 0.07) c.set(y, SlagBlocks.PLATE); }
                else if (h < 0 && metal != null && a < 1) c.set(y, metal);
                else c.air(y);
            }
            // what ran out of its mouth
            if (a > R && a <= R + 6 && Math.abs(b) < R - (a - R) * 0.4 + c.layout.noise(c.x / 2.0, c.z / 2.0, 40) * 2 - 1)
                c.set(c.top - 1, l.fill() == SlagLayout.Fill.HOT ? SlagBlocks.GLOWING : a > R + 4 && metal != null && c.roll(0, 40) < 0.2 ? metal.getBlock() : SlagBlocks.GLASSY);
            return;
        }
        int base = l.y() - (l.pose() == SlagLayout.Pose.SUNK ? 3 : 0);
        double d = Math.hypot(dx, dz);
        if (l.pose() == SlagLayout.Pose.UPRIGHT && Math.abs(a) <= R && Math.abs(b) <= R - 1) {      // the bogie
            c.set(base, Math.abs(b) == R - 1 && Math.abs(a) % 2 == 1 ? Blocks.POLISHED_BLACKSTONE : SlagBlocks.PLATE);
        }
        for (int h = 1; h <= R + 3; h++) {
            double rad = R - 1.4 + h * 2.0 / (R + 3);
            if (d > rad) continue;
            int y = base + h;
            boolean shell = d > rad - 1.1 || h == 1;
            if (shell) { if (h == 1 || c.roll(y, 41) > 0.08) c.set(y, h == R + 3 || h == 2 ? SlagBlocks.TEMPERED.defaultBlockState() : SlagBlocks.PLATE.defaultBlockState()); }
            else if (metal != null && h <= 3 + (int) (c.roll(0, 42) * 2)) c.set(y, h <= 3 ? metal : SlagBlocks.CLINKER.defaultBlockState());
            else c.air(y);
        }
    }

    // ----- stacks -----

    private static BlockState brick(Column c, int y, double angle) {
        double r = c.roll(y, 43), soot = c.layout.noise(angle * 2.5, y / 5.0, 44);
        if (y % 9 == 0) return SlagBlocks.TEMPERED.defaultBlockState();                // iron hoops, blued by the heat
        return (soot > 0.66 ? (r < 0.6 ? Blocks.NETHER_BRICKS : Blocks.CRACKED_NETHER_BRICKS)
                : soot < 0.3 ? Blocks.MUD_BRICKS : r < 0.08 ? Blocks.GRANITE : Blocks.BRICKS).defaultBlockState();
    }

    /** The weakest draught that still lifts past the gallery, five under the top of the stack. */
    private static int draught(int height) {
        int[] reach = {30, 38, 48};
        for (int i = 0; i < reach.length; i++) if (reach[i] >= height - 1) return 4 + i;
        return 6;
    }

    private static void stack(Column c, SlagLayout.Stack s) {
        int dx = c.x - s.x(), dz = c.z - s.z();
        double base = s.lookout() ? Math.max(4.6, s.radius()) : s.radius(), d = Math.hypot(dx, dz);
        if (d > base + 3) return;
        double angle = Math.atan2(dz, dx);
        // the top broke off unevenly
        int crown = s.height() - (int) (10 * c.layout.noise(angle * 2 + s.phase(), s.x(), 45));
        boolean door = Math.abs(Math.IEEEremainder(angle - s.phase(), 2 * Math.PI)) < 1.3 / base;
        for (int h = -3; h <= s.height(); h++) {
            double rad = base * (1 - 0.32 * Math.max(0, h) / (double) Math.max(28, s.height()));
            int y = s.base() + h;
            if (d > rad) {                                                             // fallen bricks round the foot
                if (h >= 0 && h < 2 && d < rad + 3 && c.roll(y, 46) < 0.18 - 0.08 * h && y == c.top + h) c.set(y, brick(c, y, angle));
                continue;
            }
            if (d > rad - 1.4) {
                boolean breach = c.layout.noise(angle * 2.2 + h * 0.13, h / 4.0 + s.phase(), 47) > 0.8;
                boolean window = s.lookout() && h >= s.height() - 5 && h < s.height() - 2 && Math.floorMod((int) Math.round(angle * 4), 3) == 0;
                if (h > crown && !(s.lookout() && h <= s.height() - 2) || window || door && h >= 0 && h < 3 || breach && h > 6) c.air(y);
                else c.set(y, brick(c, y, angle));
            } else if (h == -1) {
                c.set(y, dx == 0 && dz == 0 && s.lookout() ? SlagBlocks.VENT.defaultBlockState().setValue(SlagBlocks.Vent.POWER, draught(s.height())).setValue(SlagBlocks.Vent.STEADY, draught(s.height()) > 3)
                        : SlagBlocks.CLINKER.defaultBlockState());
            } else if (h >= 0) {
                int gallery = s.height() - 6;
                if (s.lookout() && h == gallery && d > 1.6) c.set(y, SlagBlocks.PLATE);             // the gallery
                else if (s.lookout() && h == gallery + 1 && d > rad - 2.4 && dx == (int) Math.round(-Math.cos(s.phase()) * (rad - 2)) && dz == (int) Math.round(-Math.sin(s.phase()) * (rad - 2))) c.chest(y);
                else if (s.smoking() && h == crown - 12 && d < 1) c.set(y, Blocks.HAY_BLOCK);
                else if (s.smoking() && h == crown - 11 && d < 1)
                    c.set(y, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE, true));
                else c.air(y);
            }
        }
    }

    private static void fallen(Column c, SlagLayout.Fallen t) {
        double vx = Math.cos(t.angle()), vz = Math.sin(t.angle());
        double along = (c.x - t.x()) * vx + (c.z - t.z()) * vz, across = (c.x - t.x()) * -vz + (c.z - t.z()) * vx;
        if (along < 0 || along > t.length() || Math.abs(across) > t.radius() || overLava(c)) return;
        if (c.layout.noise(along / 6.0 + t.phase(), t.phase(), 48) > 0.74) return;       // snapped into lengths
        double radius = t.radius() * (1 - 0.25 * along / t.length());
        int mid = c.top + (int) radius - 2;
        for (int h = (int) -radius; h <= radius; h++) {
            double d = Math.hypot(across, h);
            if (d > radius) continue;
            int y = mid + h;
            if (d > radius - 1.2) { if (c.layout.noise(along / 3.0, (across + h * 2) / 3.0, 49) < 0.78) c.set(y, brick(c, y, along / 5)); }
            else if (y >= c.top) c.air(y);
        }
    }
}
