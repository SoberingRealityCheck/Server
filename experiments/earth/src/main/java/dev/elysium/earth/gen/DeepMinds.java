package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Built;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * What lies under each great city in place of vanilla's ancient city: a buried computer ({@link Mind}), deep under the
 * deepest thing the town above has, in the middle of the city's deep dark.
 */
final class DeepMinds implements Built {
    /** Blocks between a chamber's ceiling and the lowest ground over it, and between that ground and the trunk's top. */
    static final int COVER = 87, SHORT = 28;
    /** The furthest any part can lie from a middle, along x or z. */
    private static final int REACH = 180;

    record Placed(Mind mind, int x, int z, int floor) {}

    private final List<DeepCities.Deep> deeps;
    private final Noise noise;
    private final IntBinaryOperator ground;
    private final ConcurrentHashMap<String, Placed> placed = new ConcurrentHashMap<>();

    DeepMinds(DeepCities cities, Noise noise, IntBinaryOperator ground) {
        this.deeps = cities.all();
        this.noise = noise;
        this.ground = ground;
    }

    /** The computer under a city. Throws while the land over it is not at hand, and is asked again. */
    Placed under(DeepCities.Deep d) {
        Placed known = placed.get(d.name());
        if (known != null) return known;
        int lowest = Integer.MAX_VALUE;
        for (int j = -2; j <= 2; j++) for (int i = -2; i <= 2; i++) lowest = Math.min(lowest, ground.applyAsInt(d.x() + i * 80, d.z() + j * 80));
        long seed = Double.doubleToLongBits(noise.hash(d.x(), d.z(), 174)) * 0x9E3779B97F4A7C15L;
        // The height is the seed's, and the trunk's length follows from it.
        int high = new Mind(seed, 0).height();
        Mind mind = new Mind(seed, high + COVER - SHORT);
        Placed made = new Placed(mind, d.x(), d.z(), lowest - COVER - high);
        Placed first = placed.putIfAbsent(d.name(), made);
        if (first != null) return first;
        org.slf4j.LoggerFactory.getLogger("elysium_earth").info("A buried computer under {}: middle {} {}, chamber floor at {}, {} high", d.name(), d.x(), d.z(), made.floor, high);
        return made;
    }

    private DeepCities.Deep near(int x0, int z0, int x1, int z1) {
        for (DeepCities.Deep d : deeps) if (x0 <= d.x() + REACH && x1 >= d.x() - REACH && z0 <= d.z() + REACH && z1 >= d.z() - REACH) return d;
        return null;
    }

    @Override public int skyTop(int x, int z) { return NOTHING; }

    @Override public int top(int x0, int z0, int x1, int z1) {
        DeepCities.Deep d = near(x0, z0, x1, z1);
        if (d == null) return NOTHING;
        Placed p = under(d);
        return p.mind.touches(x0 - p.x, z0 - p.z, x1 - p.x, z1 - p.z) ? p.floor + p.mind.trunkTop() : NOTHING;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        DeepCities.Deep d = near(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15);
        if (d == null) return;
        Placed p = under(d);
        if ((cy << 4) + 15 < p.floor - 6 || !p.mind.touches((cx << 4) - p.x, (cz << 4) - p.z, (cx << 4) + 15 - p.x, (cz << 4) + 15 - p.z)) return;
        for (int j = 0; j < 16; j++) for (int k = 0; k < 16; k++) for (int i = 0; i < 16; i++) {
            BlockState state = p.mind.at((cx << 4) + i - p.x, (cy << 4) + j - p.floor, (cz << 4) + k - p.z);
            if (state == null) continue;
            section.setBlockState(i, j, k, state, false);
            CompoundTag part = Works.entity(state, (cx << 4) + i, (cy << 4) + j, (cz << 4) + k);
            if (part != null) blockEntities.add(part);
        }
        if (Greeble.projects()) for (Mind.Projector c : p.mind.projectors()) {
            int x = p.x + c.x(), y = p.floor + c.y(), z = p.z + c.z();
            if (x >> 4 == cx && y >> 4 == cy && z >> 4 == cz) blockEntities.add(projector(x, y, z));
        }
        for (Mind.Cache c : p.mind.caches()) {
            int x = p.x + c.x(), y = p.floor + c.y(), z = p.z + c.z();
            if (x >> 4 == cx && y >> 4 == cy && z >> 4 == cz) blockEntities.add(contents(c, c == p.mind.caches().get(0), x, y, z));
        }
    }

    private static CompoundTag projector(int x, int y, int z) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        tag.putString("id", Greeble.PROJECTOR.toString());
        return tag;
    }

    private CompoundTag contents(Mind.Cache c, boolean first, int x, int y, int z) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        if (c.machine()) {
            // Named outright, not through a loot table, so that a pack without the gear mod only loses the item.
            tag.putString("id", "minecraft:barrel");
            CompoundTag item = new CompoundTag();
            item.putByte("Slot", (byte) 13);
            item.putString("id", "elysium_gear:thinking_machine");
            item.putInt("count", 1);
            ListTag items = new ListTag();
            items.add(item);
            if (first) {
                // The one reward of Silver Bullion (prismarine crystals in Matcha), past the Rot Warden and the Longlegs.
                CompoundTag silver = new CompoundTag();
                silver.putByte("Slot", (byte) 12);
                silver.putString("id", "minecraft:prismarine_crystals");
                silver.putInt("count", 5 + (int) (4 * noise.hash(x, z, 176)));
                items.add(silver);
            }
            tag.put("Items", items);
        } else {
            tag.putString("id", "minecraft:chest");
            tag.putString("LootTable", "minecraft:chests/ancient_city");
            tag.putLong("LootTableSeed", Double.doubleToLongBits(noise.hash(x, z, 175 + y)));
        }
        return tag;
    }

    /** All of it is underground. */
    @Override public int farthest() { return -1; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {}
}
