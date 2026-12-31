package dev.elysium.earth.gen;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Those who still live in the few cities that never fell: townsfolk with a bed each, their animals, and the soldiers who look after them. */
final class Folk {
    private Folk() {}

    /** Friendly soldiers come from the mod Guard Villagers. Without it a city has its golems only. */
    private static final Identifier GUARD = Identifier.fromNamespaceAndPath("guardvillagers", "guard");
    private static final String[] SLOTS = {"head", "chest", "legs", "feet", "offhand", "mainhand"};
    static boolean soldiers() { return BuiltInRegistries.ENTITY_TYPE.containsKey(GUARD); }

    /** Dresses a soldier as one of the kingdom's own. That mod keeps what they wear in slots of its own. @param worn by the game's names for where it is worn  @param face which people they come from, 0..6 */
    static CompoundTag soldier(CompoundTag worn, int face) {
        CompoundTag one = new CompoundTag();
        ListTag all = new ListTag();
        for (int k = 0; k < SLOTS.length; k++) if (worn.contains(SLOTS[k])) {
            CompoundTag item = worn.getCompoundOrEmpty(SLOTS[k]).copy();
            item.putByte("Slot", (byte) k);
            all.add(item);
        }
        one.putString("id", GUARD.toString());
        one.put("Inventory", all);
        one.putInt("Type", face);
        one.putBoolean("PersistenceRequired", true);
        return one;
    }

    /** @param from which people they come from  @param work their trade, or "none"  @param child whether they are one */
    static CompoundTag villager(RandomSource r, String from, String work, boolean child) {
        CompoundTag one = Ruin.being("villager", r), data = new CompoundTag();
        data.putString("type", "minecraft:" + from);
        data.putString("profession", "minecraft:" + work);
        data.putInt("level", 1);
        one.put("VillagerData", data);
        // One who has traded before keeps the trade they have.
        if (!work.equals("none")) one.putInt("Xp", 1 + r.nextInt(8));
        if (child) one.putInt("Age", -6000 - r.nextInt(18000));
        return one;
    }
    static CompoundTag animal(RandomSource r, String kind) {
        CompoundTag one = Ruin.being(kind, r);
        if (r.nextInt(5) == 0) one.putInt("Age", -12000);
        one.putBoolean("PersistenceRequired", true);
        return one;
    }

    /** A bed with its foot at a place, if there is room for both halves. */
    static boolean bed(Masonry pile, int[] foot, int y, double way, String color) {
        Direction to = Direction.fromYRot(Math.toDegrees(way) - 90);
        int hx = foot[0] + to.getStepX(), hz = foot[1] + to.getStepZ();
        if (!room(pile, foot[0], y, foot[1]) || !room(pile, hx, y, hz)) return false;
        BlockState bed = Ruin.named(color + "_bed").setValue(BedBlock.FACING, to);
        pile.put(foot[0], y, foot[1], bed.setValue(BedBlock.PART, BedPart.FOOT));
        pile.put(hx, y, hz, bed.setValue(BedBlock.PART, BedPart.HEAD));
        return true;
    }
    private static boolean room(Masonry pile, int x, int y, int z) { BlockState here = pile.get(x, y, z); return (here == null || here.isAir()) && pile.solid(x, y - 1, z); }

    static BlockState fire() { return Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true); }
    /** A lantern on a post. */
    static void lamp(Masonry pile, int x, int y, int z, BlockState post) {
        for (int k = 0; k < 3; k++) if (pile.get(x, y + k, z) != null) return;
        pile.put(x, y, z, post); pile.put(x, y + 1, z, post);
        pile.put(x, y + 2, z, Blocks.LANTERN.defaultBlockState());
    }
}
