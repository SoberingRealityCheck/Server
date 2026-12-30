package dev.elysium.shapes.test;

import dev.elysium.shapes.ElysiumShapes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Checks drops, silk touch, recipes and behaviour with the whole pack loaded, prints "shapes: ..." and stops the server. */
public final class ShapesTest implements ModInitializer {
    private int bad;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try { run(server); } catch (Throwable t) { t.printStackTrace(); bad++; }
            System.out.println("shapes: " + (bad == 0 ? "ALL PASSED" : bad + " FAILED"));
            server.halt(false);
        });
    }

    private void check(boolean ok, String what) {
        if (!ok) { bad++; System.out.println("shapes: FAIL " + what); }
    }

    private void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos at = BlockPos.ZERO.above(100);
        var silk = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);

        int carried = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (!id.startsWith("elysium")) continue;
            BlockState state = block.defaultBlockState();
            if (block.asItem() == Items.AIR) { System.out.println("shapes: no item: " + id); continue; }
            ItemStack tool = tool(state);
            tool.enchant(silk, 1);
            boolean got = Block.getDrops(state, level, at, null, null, tool).stream().anyMatch(s -> s.is(block.asItem()));
            if (got) carried++;
            else System.out.println("shapes: NOT carried home with silk touch: " + id);
        }
        System.out.println("shapes: carried home with silk touch: " + carried);

        check(ElysiumShapes.SHAPES.size() == 27, "blocks with shapes: " + ElysiumShapes.SHAPES.size());
        int recipes = 0;
        for (var family : ElysiumShapes.SHAPES.entrySet()) {
            Item base = family.getKey().asItem();
            List<Item> cut = new ArrayList<>();
            for (Block shape : family.getValue()) {
                String id = BuiltInRegistries.BLOCK.getKey(shape).toString();
                BlockState state = shape.defaultBlockState();
                check(!tool(state).is(Items.STICK), id + " has no tool");
                check(count(level, state, at, shape) == 1, id + " does not drop itself");
                if (shape instanceof SlabBlock)
                    check(count(level, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE), at, shape) == 2, id + ": double slab");
                BlockState full = family.getKey().defaultBlockState();
                check(full.getLightEmission() == state.getLightEmission() && full.getDestroySpeed(level, at) == state.getDestroySpeed(level, at)
                        && full.getSoundType() == state.getSoundType() && full.getBlock().getFriction() == shape.getFriction()
                        && full.requiresCorrectToolForDrops() == state.requiresCorrectToolForDrops(), id + " does not behave like its block");
                String kind = id.substring(id.lastIndexOf('_') + 1);
                String[] pattern = kind.equals("slab") ? new String[]{"###"} : kind.equals("wall") ? new String[]{"###", "###"} : new String[]{"#  ", "## ", "###"};
                crafts(level, pattern, base, shape.asItem(), id);
                if (kind.equals("stairs")) crafts(level, new String[]{"  #", " ##", "###"}, base, shape.asItem(), id + " mirrored");
                recipes++;
                cut.add(shape.asItem());
            }
            List<Item> made = new ArrayList<>();
            for (RecipeHolder<?> r : level.recipeAccess().getRecipes())
                if (r.value() instanceof StonecutterRecipe s && s.matches(new SingleRecipeInput(new ItemStack(base)), level))
                    made.add(s.assemble(new SingleRecipeInput(new ItemStack(base))).getItem());
            for (Item i : made) check(Collections.frequency(made, i) == 1, "stonecutter makes " + i + " twice from " + base);
            check(made.containsAll(cut) == (cut.size() == 3), "stonecutter on " + base + ": " + made);
        }
        System.out.println("shapes: recipes checked to have one answer: " + recipes);

        for (String name : List.of("glowing_slag_slab", "ember_slag_stairs", "slag_slab")) {
            Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("elysium_shapes", name));
            var pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
            pig.setPos(0.5, 101, 0.5);
            float before = pig.getHealth();
            block.stepOn(level, at, block.defaultBlockState(), pig);
            check((pig.getHealth() < before) == !name.equals("slag_slab"), name + " underfoot: " + before + " -> " + pig.getHealth());
        }
    }

    private static int count(ServerLevel level, BlockState state, BlockPos at, Block shape) {
        return Block.getDrops(state, level, at, null, null, tool(state)).stream().filter(s -> s.is(shape.asItem())).mapToInt(ItemStack::getCount).sum();
    }

    private void crafts(ServerLevel level, String[] rows, Item base, Item want, String id) {
        List<ItemStack> grid = new ArrayList<>();
        for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++)
            grid.add(y < rows.length && rows[y].charAt(x) == '#' ? new ItemStack(base) : ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(3, 3, grid);
        List<String> hits = new ArrayList<>();
        boolean right = false;
        for (RecipeHolder<?> r : level.recipeAccess().getRecipes())
            if (r.value() instanceof CraftingRecipe c && c.matches(input, level)) {
                hits.add(r.id().identifier().toString());
                right |= c.assemble(input).is(want);
            }
        check(right && hits.size() == 1, id + " is crafted by " + hits);
    }

    private static ItemStack tool(BlockState s) {
        return new ItemStack(s.is(BlockTags.MINEABLE_WITH_PICKAXE) ? Items.NETHERITE_PICKAXE : s.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Items.NETHERITE_SHOVEL
                : s.is(BlockTags.MINEABLE_WITH_AXE) ? Items.NETHERITE_AXE : s.is(BlockTags.MINEABLE_WITH_HOE) ? Items.NETHERITE_HOE : Items.STICK);
    }
}
