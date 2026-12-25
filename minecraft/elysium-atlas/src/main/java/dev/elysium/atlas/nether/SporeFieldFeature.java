package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * elysium_atlas:spore_field. A high vault over rolling mycelium threaded with glowing veins, filled with giant
 * mushrooms (lit from their gills), rings of launch puffs, spring buttons and mooshrooms. Each column is
 * written from the layout and its position alone, so chunks join.
 */
public final class SporeFieldFeature extends Feature<NoneFeatureConfiguration> {
    public SporeFieldFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final int ROOF = 126;
    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/spore_field"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    private record Key(long seed, SporeFields.Field field) {}
    private static final Map<Key, SporeLayout> LAYOUTS = new ConcurrentHashMap<>();

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        long seed = level.getSeed();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        SporeFields.Field last = null;
        SporeLayout layout = null;
        List<SporeLayout.Shroom> near = new ArrayList<>();
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                SporeFields.Field f = SporeFields.get().at(x, z);
                if (f == null) continue;
                if (f != last) {
                    last = f;
                    layout = LAYOUTS.computeIfAbsent(new Key(seed, f), k -> {
                        SporeLayout made = new SporeLayout(k.seed, k.field);
                        SporeLayout.Shroom e = made.shrooms.get(0);
                        org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Spore field {} elder {} {} h{} cap{} door {}; shrooms {}, puffs {} first {}, herds {}",
                                k.field, e.x(), e.z(), e.height(), (int) e.cap(), e.phase() + Math.PI, made.shrooms.size(), made.puffs.size(),
                                made.puffs.isEmpty() ? null : made.puffs.get(0), made.herds);
                        return made;
                    });
                    near.clear();
                    for (SporeLayout.Shroom s : layout.shrooms)
                        if (Math.hypot(x0 + 8 - s.x(), z0 + 8 - s.z()) < s.reach() + 12) near.add(s);
                }
                any = true;
                int floor = floor(f, layout, x, z);
                ground(level, p, f, layout, x, z, floor);
                vault(level, p, f, x, z, floor);
                flora(level, p, layout, x, z, floor);
                trunks(level, p, f, layout, x, z);
                for (SporeLayout.Shroom s : near) shroom(level, p, f, layout, s, x, z);
                // ways up go in last, so that no neighbouring stem or cap buries a foothold
                for (SporeLayout.Shroom s : near)
                    if (s.stair() && Math.hypot(x - s.x(), z - s.z()) <= s.reach()) stair(level, p, s, x, z, floor(f, layout, s.x(), s.z()));
            }
        if (any) herds(level, seed, x0, z0, layout);
        return any;
    }

    /** The ground of the field with its mounds and sinkholes. */
    static int floor(SporeFields.Field f, SporeLayout layout, int x, int z) {
        double edge = Math.min(1, Math.max(0, (0.88 - f.depth(x, z)) / 0.15));
        return hummocks(f, x, z) + (int) Math.round(layout.relief(x, z) * edge);
    }

    /** Rolling hummocks, settling back to the Nether's own ground at the rim. */
    private static int hummocks(SporeFields.Field f, int x, int z) {
        NetherMap map = NetherMap.get();
        double outer = map.floor(x, z, map.ground(x, z)) - 1;
        double wx = x + 11 * Math.sin(z / 23.0) + 5 * Math.sin((x + z) / 9.0), wz = z + 11 * Math.sin(x / 29.0) + 5 * Math.sin((x - z) / 11.0);
        double inner = 39 + 4.5 * Math.sin(wx / 31.0 + f.phase()) * Math.sin(wz / 27.0 - f.phase())
                + 1.5 * Math.sin(wx / 9.0) * Math.sin(wz / 12.0);
        double t = Math.min(1, Math.max(0, (f.depth(x, z) - 0.7) / 0.3));
        t = t * t * (3 - 2 * t);
        return (int) Math.floor(inner * (1 - t) + outer * t);
    }

    private void ground(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeFields.Field f, SporeLayout layout, int x, int z, int floor) {
        for (int y = floor - 9; y < floor - 2; y++) set(level, p.set(x, y, z), Blocks.NETHERRACK.defaultBlockState());
        for (int y = floor - 2; y < floor; y++) set(level, p.set(x, y, z), Blocks.ROOTED_DIRT.defaultBlockState());
        // the mycelium's own threads show as glowing veins running from foot to foot
        SporeLayout.Swell pit = layout.pit(x, z);
        boolean vein = pit != null && pit.depth(x, z) < 0.55 && hash(x, z, 56) < 0.12;
        for (SporeLayout.Thread t : layout.threads) if (t.covers(x, z)) { vein = true; break; }
        double soil = Math.sin((x + 9 * Math.sin(z / 13.0)) / 17.0 - f.phase()) * Math.sin((z + 9 * Math.sin(x / 11.0)) / 21.0) + (hash(x, z, 51) - 0.5) * 0.35;
        BlockState top = vein ? SporeBlocks.THREAD.defaultBlockState()
                : f.depth(x, z) > 0.9 && hash(x, z, 40) < (f.depth(x, z) - 0.9) * 10 ? Blocks.NETHERRACK.defaultBlockState()
                : (soil > 0.45 ? Blocks.MOSS_BLOCK.defaultBlockState() : soil < -0.55 ? Blocks.PODZOL.defaultBlockState() : Blocks.MYCELIUM.defaultBlockState());
        if (!vein && soil > 0.45) top = Blocks.PALE_MOSS_BLOCK.defaultBlockState();
        set(level, p.set(x, floor, z), top);
    }

    private void vault(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeFields.Field f, int x, int z, int floor) {
        int ceil = f.ceiling(x, z);
        for (int y = floor + 1; y < ceil; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
        double d = f.depth(x, z);
        if (d > 0.93) return;
        double patch = Math.sin(x / 16.0 + f.phase()) + Math.sin(z / 21.0) + Math.sin((x + z) / 8.0) * 0.5;
        BlockState skin = (patch > 0.8 ? Blocks.DYED_TERRACOTTA.purple() : patch < -0.9 ? Blocks.DYED_TERRACOTTA.black() : Blocks.DYED_TERRACOTTA.gray()).defaultBlockState();
        for (int y = ceil; y <= Math.min(ROOF, ceil + 2); y++) set(level, p.set(x, y, z), skin);
        // roof lights, and hanging threads that gather in curtains and leave other stretches bare
        double r = hash(x, z, 42), curtain = Math.sin(x / 23.0 - f.phase()) * Math.sin(z / 17.0 + f.phase());
        if (r < 0.003) set(level, p.set(x, ceil, z), SporeBlocks.GLOW_GILL.defaultBlockState());
        else if (curtain > 0.25 && r < 0.003 + 0.03 * (curtain - 0.25)) {
            int drop = 2 + (int) (hash(x, z, 43) * hash(x, z, 52) * 22);
            for (int y = ceil - 1; y > ceil - drop; y--) set(level, p.set(x, y, z), Blocks.PALE_OAK_FENCE.defaultBlockState());
            set(level, p.set(x, ceil - drop, z), (hash(x, z, 53) < 0.12 ? Blocks.SHROOMLIGHT : SporeBlocks.GLOW_GILL).defaultBlockState());
        }
    }

    /** Small mushrooms, puffs and spring buttons on the floor. */
    private void flora(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout layout, int x, int z, int floor) {
        for (SporeLayout.Spot s : layout.puffs)
            if (s.x() == x && s.z() == z) { set(level, p.set(x, floor + 1, z), SporeBlocks.PUFF.defaultBlockState()); return; }
        for (SporeLayout.Spot s : layout.buttons) {
            int dx = x - s.x(), dz = z - s.z(), size = 1 + (int) (hash(s.x(), s.z(), 44) * 3);
            int q = dx * dx + dz * dz;
            if (q > size * size) continue;
            set(level, p.set(x, floor + 1, z), SporeBlocks.SPRING_CAP.defaultBlockState());
            return;
        }
        double r = hash(x, z, 45), thick = Math.sin(x / 14.0) * Math.sin(z / 17.0) + Math.sin((x - z) / 31.0);
        p.set(x, floor, z);
        if ((level.getBlockState(p).is(Blocks.MYCELIUM) || level.getBlockState(p).is(Blocks.PODZOL)) && r < (thick > 0.5 ? 0.13 : 0.012))
            set(level, p.set(x, floor + 1, z), (hash(x >> 3, z >> 3, 46) < 0.5 ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM).defaultBlockState());
    }

    private void shroom(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeFields.Field f, SporeLayout layout, SporeLayout.Shroom s, int x, int z) {
        double fromFoot = Math.hypot(x - s.x(), z - s.z());
        if (fromFoot > s.reach()) return;
        int base = floor(f, layout, s.x(), s.z());
        int h = s.height();
        BlockState stem = (s.elder() ? Blocks.MUSHROOM_STEM : switch (s.tone()) {
            case 1 -> Blocks.DYED_TERRACOTTA.white();
            case 2 -> Blocks.DYED_TERRACOTTA.lightGray();
            case 3 -> Blocks.CALCITE;
            default -> Blocks.MUSHROOM_STEM;
        }).defaultBlockState();

        // the stem bends towards the crown, with a flared foot
        if (s.height() >= 14) roots(level, p, f, layout, s, x, z, stem);
        for (int y = floor(f, layout, x, z) - 1; y <= base + h; y++) {
            double t = Math.max(0, y - base) / (double) h;
            double cx = s.x() + s.lx() * t * t, cz = s.z() + s.lz() * t * t;
            double radius = s.girth(t, Math.atan2(z - cz, x - cx));
            double q = Math.hypot(x - cx, z - cz);
            if (q > radius) continue;
            if (s.elder() && q < radius - 2.2 && y > base + 1 && y < base + 7) continue;     // a hollow at its foot
            set(level, p.set(x, y, z), stem);
        }
        if (s.elder()) door(level, p, s, x, z, base);
        if (s.kind() == SporeLayout.Kind.SHELF) shelves(level, p, s, x, z, base);
        cap(level, p, s, x, z, base + h);
    }

    private void cap(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout.Shroom s, int x, int z, int neck) {
        double dx = x - (s.x() + s.lx()), dz = z - (s.z() + s.lz());
        double a = Math.atan2(dz, dx);
        double R = s.cap() * (s.kind() == SporeLayout.Kind.SHELF ? 0.6 : 1)
                * (1 + 0.08 * Math.sin(3 * a + s.phase()) + 0.05 * Math.sin(8 * a - s.phase()));
        double q = Math.hypot(dx, dz), u = q / R;
        if (u > 1) return;
        // top and underside of the cap above the neck, per shape
        double top, under;
        switch (s.kind()) {
            case PARASOL -> { top = 3 + R * 0.16 * (1 - u * u) + 2 * u * u * u * u; under = 0.5 + 3 * u * u * u; }
            case BELL -> { top = 2 + R * 1.5 * Math.pow(1 - u * u, 0.45) - R * 0.75; under = -R * 0.9 * u * u; }
            default -> { top = 2 + R * 0.6 * Math.sqrt(1 - u * u) - R * 0.12; under = -R * 0.18 * u * u; }
        }
        int yTop = neck + (int) Math.round(top), yUnder = neck + (int) Math.round(under);
        if (yUnder > yTop) yUnder = yTop;
        BlockState skin = skin(s.tone(), x, z);
        int thick = R < 5 ? 1 : 2;
        boolean bell = s.kind() == SporeLayout.Kind.BELL;
        for (int y = yUnder; y <= yTop; y++) {
            BlockState block;
            if (y > yTop - thick || u > 0.9 || bell && u > 0.68) block = skin;
            else if (y == yUnder && !bell) {
                // gills: fins running out from the stem, every other one lit
                int fin = (int) Math.floor((a + Math.PI) * Math.max(6, R * 1.2) / Math.PI);
                block = fin % 3 == 0 && u > 0.2 && s.tone() != 1 ? SporeBlocks.GLOW_GILL.defaultBlockState() : Blocks.MUSHROOM_STEM.defaultBlockState();
            } else if (bell) continue;
            else block = Blocks.MUSHROOM_STEM.defaultBlockState();
            set(level, p.set(x, y, z), block);
        }
        if (bell && q < 1.2) {                                             // the bell's clapper, a lamp
            int foot = neck + (int) Math.round(-R * 0.5);
            for (int y = foot; y < yTop; y++) set(level, p.set(x, y, z), (y < foot + 2 ? SporeBlocks.GLOW_GILL : Blocks.MUSHROOM_STEM).defaultBlockState());
        }
        if (s.spring() && u < 0.4 + 0.08 * Math.sin(5 * a)) set(level, p.set(x, yTop, z), SporeBlocks.SPRING_CAP.defaultBlockState());
        if (s.elder()) crown(level, p, s, x, z, yTop, dx, dz);
    }

    private static BlockState skin(int tone, int x, int z) {
        double r = Math.sin(x / 4.1 + Math.sin(z / 5.3) * 2) + Math.sin(z / 3.7 - Math.sin(x / 6.1) * 2);
        boolean spot = Math.sin(x / 2.3 + Math.sin(z / 3.1) * 2) * Math.sin(z / 2.7 + Math.sin(x / 3.7) * 2) > 0.62;
        Block b = switch (tone) {
            case 0 -> spot ? Blocks.MUSHROOM_STEM : Blocks.RED_MUSHROOM_BLOCK;           // the classic
            case 1 -> Blocks.BROWN_MUSHROOM_BLOCK;                                       // tawny, unlit
            case 2 -> spot ? Blocks.DYED_TERRACOTTA.magenta() : r < 0 ? Blocks.DYED_TERRACOTTA.purple() : Blocks.CONCRETE.purple();
            default -> spot ? Blocks.DYED_TERRACOTTA.lightBlue() : r < 0.6 ? Blocks.CALCITE : Blocks.DYED_TERRACOTTA.white();
        };
        return b.defaultBlockState();
    }

    /**
     * A way up: small bracket ledges winding round the stem, each a block above the last with a short hop between.
     * Uneven in size and spacing, so it reads as something that grew rather than a built stair.
     */
    private void stair(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout.Shroom s, int x, int z, int base) {
        for (SporeLayout.Ledge l : SporeLayout.ledges(s)) {
            double q = Math.hypot(x - l.x(), z - l.z());
            if (q > l.size()) continue;
            int y = base + l.y();
            for (int up = 1; up <= 3; up++) {
                p.set(x, y + up, z);
                if (!ledge(level.getBlockState(p))) set(level, p, Blocks.AIR.defaultBlockState());
            }
            double t = Math.min(1, l.y() / (double) s.height());
            boolean rim = Math.hypot(x - s.x() - s.lx() * t * t, z - s.z() - s.lz() * t * t) > l.path() + l.size() - 1.1;
            set(level, p.set(x, y, z), (rim ? Blocks.CALCITE : Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState());
        }
    }

    private static boolean ledge(BlockState state) {
        return state.is(Blocks.CALCITE) || state.is(Blocks.BROWN_MUSHROOM_BLOCK);
    }

    /** Roots snaking out from a grown mushroom's foot, high enough near it to clamber over. */
    private void roots(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeFields.Field f, SporeLayout layout, SporeLayout.Shroom s, int x, int z, BlockState stem) {
        double dx = x - s.x(), dz = z - s.z(), q = Math.hypot(dx, dz);
        double length = s.stem() * (s.elder() ? 5 : 3.5) + 4;
        if (q < s.stem() || q > length) return;
        int n = 3 + (int) (hash(s.x(), s.z(), 57) * 4);
        double a = Math.atan2(dz, dx) - s.phase() + 0.5 * Math.sin(q / 4.0 + s.phase());
        double step = 2 * Math.PI / n;
        double across = Math.abs(a - step * Math.round(a / step)) * q;
        double left = 1 - q / length;
        if (across > 0.5 + 1.2 * left) return;
        int floor = floor(f, layout, x, z), tall = (int) Math.round((s.elder() ? 4 : 2.2) * left);
        for (int y = floor; y <= floor + tall; y++) set(level, p.set(x, y, z), stem);
    }

    /** Fallen trunks, level from one end to the other, so they bridge the holes between. */
    private void trunks(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeFields.Field f, SporeLayout layout, int x, int z) {
        for (SporeLayout.Trunk k : layout.trunks) {
            double vx = k.x2() - k.x1(), vz = k.z2() - k.z1(), len = Math.hypot(vx, vz);
            double t = ((x - k.x1()) * vx + (z - k.z1()) * vz) / (len * len);
            if (t < 0 || t > 1) continue;
            double across = Math.abs((z - k.z1()) * vx - (x - k.x1()) * vz) / len;
            if (across > k.radius()) continue;
            double y1 = floor(f, layout, k.x1(), k.z1()), y2 = floor(f, layout, k.x2(), k.z2());
            double mid = y1 + (y2 - y1) * t + 0.4;
            double half = Math.sqrt(k.radius() * k.radius() - across * across);
            for (int y = (int) Math.round(mid - half); y <= (int) Math.round(mid + half); y++)
                set(level, p.set(x, y, z), (hash(x * 31 + y, z, 58) < 0.12 ? Blocks.BROWN_MUSHROOM_BLOCK : Blocks.MUSHROOM_STEM).defaultBlockState());
        }
    }

    /** Bracket fungi: half discs stuck out from the stem at uneven heights and bearings. */
    private void shelves(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout.Shroom s, int x, int z, int base) {
        int step = 0;
        for (int y = base + 5; y < base + s.height() - 3; y += 4 + (int) (hash(s.x(), step, 48) * 3), step++) {
            double t = (y - base) / (double) s.height();
            double cx = s.x() + s.lx() * t * t, cz = s.z() + s.lz() * t * t;
            double a = s.phase() + step * 2.4;
            double reach = s.cap() * (0.45 + 0.5 * hash(s.x(), step, 49));
            double dx = x - cx, dz = z - cz, q = Math.hypot(dx, dz);
            if (q > s.stem() + reach || q < s.stem() - 1 || (dx * Math.cos(a) + dz * Math.sin(a)) < q * 0.25) continue;
            set(level, p.set(x, y, z), q > s.stem() + reach - 1.3 ? Blocks.CALCITE.defaultBlockState() : q > s.stem() + reach - 3 ? Blocks.DYED_TERRACOTTA.orange().defaultBlockState() : Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState());
            if (q < s.stem() + reach * 0.5) set(level, p.set(x, y - 1, z), SporeBlocks.GLOW_GILL.defaultBlockState());
        }
    }

    /** The elder's foot: an arched way in, a lamp and a chest. */
    private void door(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout.Shroom s, int x, int z, int base) {
        double dx = x - s.x(), dz = z - s.z(), a = s.phase() + Math.PI;
        double along = dx * Math.cos(a) + dz * Math.sin(a), across = -dx * Math.sin(a) + dz * Math.cos(a);
        if (along > 0 && along < s.stem() * 2 + 2 && Math.abs(across) < 2)
            for (int y = base + 2; y <= base + (Math.abs(across) < 1 ? 5 : 4); y++) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
        if (Math.abs(dx) < s.stem() - 2 && Math.abs(dz) < s.stem() - 2)
            set(level, p.set(x, base + 1, z), Blocks.MYCELIUM.defaultBlockState());
        if (x == s.x() && z == s.z()) {
            chest(level, p.set(x, base + 2, z));
            set(level, p.set(x, base + 6, z), SporeBlocks.GLOW_GILL.defaultBlockState());
        }
    }

    /** On the elder's crown: a second chest among puffs. */
    private void crown(WorldGenLevel level, BlockPos.MutableBlockPos p, SporeLayout.Shroom s, int x, int z, int yTop, double dx, double dz) {
        double q = Math.hypot(dx, dz);
        if (q < 0.71) chest(level, p.set(x, yTop + 1, z));
        else if (Math.abs(q - 5) < 0.6 && hash(x, z, 50) < 0.3) set(level, p.set(x, yTop + 1, z), SporeBlocks.PUFF.defaultBlockState());
    }

    private void herds(WorldGenLevel level, long seed, int x0, int z0, SporeLayout layout) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (SporeLayout.Spot s : layout.herds) {
            RandomSource random = RandomSource.create(seed ^ s.x() * 341873128712L ^ s.z() * 132897987541L);
            boolean brown = random.nextFloat() < 0.25f;
            int n = 2 + random.nextInt(4);
            for (int k = 0; k < n; k++) {
                int x = s.x() + random.nextInt(9) - 4, z = s.z() + random.nextInt(9) - 4;
                if (x < x0 || x >= x0 + 16 || z < z0 || z >= z0 + 16) continue;
                SporeFields.Field f = SporeFields.get().at(x, z);
                if (f == null) continue;
                int y = floor(f, layout, x, z) + 1;
                if (!level.getBlockState(p.set(x, y, z)).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).isAir()) continue;
                MushroomCow cow = net.minecraft.world.entity.EntityTypes.MOOSHROOM.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
                if (cow == null) continue;
                cow.snapTo(x + 0.5, y, z + 0.5, random.nextFloat() * 360, 0);
                if (brown) cow.setComponent(net.minecraft.core.component.DataComponents.MOOSHROOM_VARIANT, MushroomCow.Variant.BROWN);
                cow.setPersistenceRequired();
                level.addFreshEntity(cow);
            }
        }
    }

    private static void chest(WorldGenLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
        RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(pos.asLong()), pos.immutable(), LOOT);
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }

    private static double hash(int x, int z, int salt) {
        return (StarCaverns.mix(x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L) >>> 11) * 0x1.0p-53;
    }
}
