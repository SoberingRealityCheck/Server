package dev.elysium.forage;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.guide.Regions;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the tool decides about a wild plant's drops. Shears cut its useful part, which depends on the species that the block
 * stands for in this ecoregion (uses.json, written by tools/uses.py from the plant database). Silk touch takes any plant
 * whole. Every other tool leaves the drops alone, and so do shears on a plant with no use.
 */
final class Harvest {
    /** A useful part of one species. The item says what it is good for, the names only what it was. */
    record Part(Item item, String name, String latin) {
        ItemStack stack(int count) {
            ItemStack out = new ItemStack(item, count);
            out.set(DataComponents.ITEM_NAME, Component.literal(name));
            out.set(DataComponents.LORE, out.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).withLineAdded(Component.literal(latin)
                    .withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY).withItalic(true))));
            return out;
        }
    }

    /** The species behind a block, with their weights out of the total. part is null for those of no use. */
    private record Share(int weight, Part part) {}
    private record Cut(int least, int most, boolean water) {}

    private static final Map<Item, Cut> CUTS = new HashMap<>();
    private static final Map<Block, List<Share>> EVERYWHERE = new HashMap<>();
    private static final Map<Integer, Map<Block, List<Share>>> REGIONS = new HashMap<>();
    private static final int BANK = 3;

    /** The other half of a tall plant that a tool has just dealt with, and when. It drops nothing more. */
    private static BlockPos spent;
    private static long spentAt;

    static void load() {
        try (var in = new InputStreamReader(Harvest.class.getResourceAsStream("/elysium_forage/uses.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            for (var e : all.getAsJsonObject("items").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                JsonArray n = o.getAsJsonArray("amount");
                CUTS.put(item(e.getKey()), new Cut(n.get(0).getAsInt(), n.get(1).getAsInt(), o.get("water").getAsBoolean()));
            }
            List<Part> parts = all.getAsJsonArray("parts").asList().stream().map(p -> p.getAsJsonObject())
                    .map(p -> new Part(item(p.get("item").getAsString()), p.get("name").getAsString(), p.get("latin").getAsString())).toList();
            read(all.getAsJsonObject("everywhere"), parts, EVERYWHERE);
            for (var e : all.getAsJsonObject("regions").entrySet())
                read(e.getValue().getAsJsonObject(), parts, REGIONS.computeIfAbsent(Integer.parseInt(e.getKey()), k -> new HashMap<>()));
        } catch (Exception e) {
            throw new IllegalStateException("elysium_forage: cannot read uses.json", e);
        }
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(ElysiumForage.ID, name)).orElseThrow(() -> new IllegalArgumentException("no item " + name));
    }

    private static void read(JsonObject from, List<Part> parts, Map<Block, List<Share>> into) {
        for (var e : from.entrySet())
            BuiltInRegistries.BLOCK.getOptional(Identifier.parse(e.getKey())).ifPresent(block -> into.put(block, e.getValue().getAsJsonArray().asList().stream().map(row -> {
                int part = row.getAsJsonArray().get(1).getAsInt();
                return new Share(row.getAsJsonArray().get(0).getAsInt(), part < 0 ? null : parts.get(part));
            }).toList()));
    }

    /** Every block that is this plant somewhere. */
    static Set<Block> blocks(Item item) {
        Set<Block> out = new HashSet<>();
        for (var table : REGIONS.values()) collect(table, item, out);
        collect(EVERYWHERE, item, out);
        return out;
    }

    private static void collect(Map<Block, List<Share>> table, Item item, Set<Block> out) {
        table.forEach((block, shares) -> { if (shares.stream().anyMatch(s -> s.part() != null && s.part().item() == item)) out.add(block); });
    }

    /** What shears would cut from the plant here, or null. The same plant gives the same answer every time. */
    static Part at(Level level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        BlockPos foot = foot(pos, state);
        int region;
        try {
            region = Regions.at(level, foot.getX(), foot.getZ());
        } catch (RuntimeException e) {                             // the map of this place is still loading
            region = 0;
        }
        List<Share> shares = REGIONS.getOrDefault(region, Map.of()).getOrDefault(block, EVERYWHERE.get(block));
        if (shares == null) return null;
        int total = 0;
        for (Share s : shares) total += s.weight();
        int pick = RandomSource.create(foot.asLong() * 31 + 7).nextInt(total);
        for (Share s : shares)
            if ((pick -= s.weight()) < 0) return s.part() == null || CUTS.get(s.part().item()).water() && !water(level, foot) ? null : s.part();
        return null;
    }

    private static BlockPos foot(BlockPos pos, BlockState state) {
        return state.hasProperty(DoublePlantBlock.HALF) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    private static boolean water(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-BANK, -2, -BANK), pos.offset(BANK, 1, BANK)))
            if (level.isLoaded(p) && level.getFluidState(p).is(FluidTags.WATER)) return true;
        return false;
    }

    static void register() {
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            BlockState state = context.getOptionalParameter(LootContextParams.BLOCK_STATE);
            if (state == null || !wild(state.getBlock())) return;
            // Berries picked from a plant that stays, by a player or a glare, come without a place.
            var origin = context.getOptionalParameter(LootContextParams.ORIGIN);
            if (origin == null) return;
            ServerLevel level = context.getLevel();
            BlockPos pos = BlockPos.containing(origin);
            ItemInstance tool = context.getOptionalParameter(LootContextParams.TOOL);
            if (tool == null || tool.is(Items.AIR)) {
                // The other half falls by itself, and has been accounted for.
                if (pos.equals(spent) && level.getGameTime() == spentAt) { drops.clear(); spent = null; }
                return;
            }
            ItemStack plant;
            if (EnchantmentHelper.getItemEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), tool) > 0) {
                plant = state.getCloneItemStack(level, pos, false);
                if (plant.isEmpty()) return;
                // A tuft of petals or clover knows how many it is.
                if (drops.stream().anyMatch(d -> ItemStack.isSameItem(d, plant))) return;
            } else if (tool.typeHolder().value() instanceof ShearsItem) {
                Part part = at(level, pos, state);
                if (part == null) return;
                Cut cut = CUTS.get(part.item());
                plant = part.stack(cut.least() + context.getRandom().nextInt(cut.most() - cut.least() + 1));
            } else return;
            drops.clear();
            drops.add(plant);
            if (state.hasProperty(DoublePlantBlock.HALF)) {
                spent = state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos.above();
                spentAt = level.getGameTime();
            }
        });
    }

    /** Plants that grow by themselves. Crops keep their own rules, and leaves have always known both tools. */
    private static boolean wild(Block block) {
        return (block instanceof VegetationBlock || block instanceof GrowingPlantBlock || block instanceof VineBlock || EVERYWHERE.containsKey(block))
                && !(block instanceof CropBlock || block instanceof StemBlock || block instanceof NetherWartBlock || block instanceof LeavesBlock)
                && !block.asItem().components().has(DataComponents.CONSUMABLE);
    }

    private Harvest() {}
}
