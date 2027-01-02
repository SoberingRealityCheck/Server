package dev.elysium.striders;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Lanterns on the tips of the antlers and ribbons round the horns, in the order they were hung. Kept and sent as text: "minecraft:lantern minecraft:soul_lantern #2f55a8". */
public record Finery(List<Block> lanterns, List<Integer> ribbons) {
    public static final int LANTERNS = 10, RIBBONS = 4;
    public static final int UNDYED = 0xE4DCC8;
    public static final Finery NONE = new Finery(List.of(), List.of());

    public static Finery read(String text) {
        List<Block> lanterns = new ArrayList<>();
        List<Integer> ribbons = new ArrayList<>();
        for (String s : text.split(" ")) {
            if (s.startsWith("#") && ribbons.size() < RIBBONS) {
                try { ribbons.add(Integer.parseInt(s.substring(1), 16) & 0xFFFFFF); } catch (NumberFormatException e) { /* not one of ours */ }
            } else if (lanterns.size() < LANTERNS) {
                Block b = Optional.ofNullable(Identifier.tryParse(s)).flatMap(BuiltInRegistries.BLOCK::getOptional).orElse(Blocks.AIR);
                if (b != Blocks.AIR) lanterns.add(b);
            }
        }
        return new Finery(List.copyOf(lanterns), List.copyOf(ribbons));
    }

    public String write() {
        StringBuilder out = new StringBuilder();
        for (Block b : lanterns) out.append(out.isEmpty() ? "" : " ").append(BuiltInRegistries.BLOCK.getKey(b));
        for (int c : ribbons) out.append(out.isEmpty() ? "" : " ").append(String.format("#%06x", c));
        return out.toString();
    }

    /** With this hung on it too, or null where it isn't something to hang or there is no room. */
    public Finery with(ItemStack stack) {
        if (stack.is(ElysiumStriders.RIBBON)) return ribbons.size() == RIBBONS ? null : new Finery(lanterns, plus(ribbons, DyedItemColor.getOrDefault(stack, UNDYED) & 0xFFFFFF));
        if (!(stack.getItem() instanceof BlockItem i) || !i.getBlock().defaultBlockState().is(BlockTags.LANTERNS) || lanterns.size() == LANTERNS) return null;
        return new Finery(plus(lanterns, i.getBlock()), ribbons);
    }

    public boolean empty() { return lanterns.isEmpty() && ribbons.isEmpty(); }

    /** Lanterns come off first, the last one hung before the rest. */
    public Finery less() {
        return lanterns.isEmpty() ? new Finery(lanterns, ribbons.subList(0, ribbons.size() - 1)) : new Finery(lanterns.subList(0, lanterns.size() - 1), ribbons);
    }

    public ItemStack last() { List<ItemStack> all = items(); return lanterns.isEmpty() ? all.getLast() : all.get(lanterns.size() - 1); }

    public List<ItemStack> items() {
        List<ItemStack> out = new ArrayList<>();
        for (Block b : lanterns) { Item i = b.asItem(); out.add(new ItemStack(i == Items.AIR ? Items.LANTERN : i)); }
        for (int c : ribbons) {
            ItemStack r = new ItemStack(ElysiumStriders.RIBBON);
            if (c != UNDYED) r.set(DataComponents.DYED_COLOR, new DyedItemColor(c));
            out.add(r);
        }
        return out;
    }

    private static <T> List<T> plus(List<T> a, T b) { List<T> out = new ArrayList<>(a); out.add(b); return List.copyOf(out); }
}
