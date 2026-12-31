package dev.elysium.earth.gen;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Something to brush out of the ground: a block of loose gravel, and the table its find comes from (bake/dig_finds.py). */
public record Buried(int x, int y, int z, String table) {
    static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState(), LOOSE = Blocks.SUSPICIOUS_GRAVEL.defaultBlockState(), BED = Blocks.COARSE_DIRT.defaultBlockState();

    /** What the block keeps beside its state. The seed follows from the place, so a world always holds the same. */
    CompoundTag tag(Noise noise) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:brushable_block");
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        tag.putString("LootTable", "elysium_earth:archaeology/" + table);
        tag.putLong("LootTableSeed", (long) (noise.hash(x * 31L + y, z, 809) * Long.MAX_VALUE));
        return tag;
    }

    /** Lays finds into the ground of a cube, each on firm soil: loose gravel over a cave would fall, and the find be lost. */
    public static void lay(List<Buried> all, Noise noise, LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        for (Buried b : all) {
            if (b.x >> 4 != cx || b.z >> 4 != cz) continue;
            if (b.y - 1 >> 4 == cy && !section.getBlockState(b.x & 15, b.y - 1 & 15, b.z & 15).isSolidRender()) section.setBlockState(b.x & 15, b.y - 1 & 15, b.z & 15, BED, false);
            if (b.y >> 4 != cy) continue;
            section.setBlockState(b.x & 15, b.y & 15, b.z & 15, LOOSE, false);
            blockEntities.add(b.tag(noise));
        }
    }

    /** A ragged patch of gravel in the turf about each find: what gives it away. */
    static BlockState patch(List<Buried> all, Noise noise, int px, int pz) {
        for (Buried b : all) {
            int dx = Math.abs(px - b.x), dz = Math.abs(pz - b.z);
            if (dx + dz == 0 || dx <= 2 && dz <= 2 && noise.hash(px, pz, 811) > 0.18 + 0.28 * Math.hypot(dx, dz)) return GRAVEL;
        }
        return null;
    }
}
