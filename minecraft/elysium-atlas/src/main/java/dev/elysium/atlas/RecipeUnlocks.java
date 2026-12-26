package dev.elysium.atlas;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Teaches the recipes that nothing else does. The vanilla book shows a recipe once an advancement grants it, and
 * several mods and Matcha ship some without one, or with one that waits for something else; the book is the only way to find them for a player without JEI. Each
 * such recipe is granted to whoever holds its most telling ingredient: the one that the fewest recipes use, so sticks
 * do not reveal everything made with sticks.
 */
public final class RecipeUnlocks {
    private static Map<Item, List<RecipeHolder<?>>> taughtBy = Map.of();
    /** What each player has held since joining or the last reload. */
    private static final Map<ServerPlayer, Set<Item>> HELD = new WeakHashMap<>();

    private RecipeUnlocks() {}

    static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(RecipeUnlocks::learn);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> learn(server));
        ServerTickEvents.END_SERVER_TICK.register(RecipeUnlocks::tick);
    }

    /** Whether the vanilla book has a page for it. */
    private static boolean inBook(Recipe<?> recipe) {
        return (recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe) && !recipe.isSpecial();
    }

    private static void learn(MinecraftServer server) {
        Set<ResourceKey<Recipe<?>>> granted = new HashSet<>();
        server.getAdvancements().getAllAdvancements().forEach(a -> granted.addAll(a.value().rewards().recipes()));
        Collection<RecipeHolder<?>> recipes = server.getRecipeManager().getRecipes();
        Map<Item, Integer> uses = new HashMap<>();
        for (RecipeHolder<?> r : recipes) {
            if (!inBook(r.value())) continue;
            Set<Item> items = new HashSet<>();
            for (Ingredient i : r.value().placementInfo().ingredients()) i.items().map(Holder::value).forEach(items::add);
            items.forEach(i -> uses.merge(i, 1, Integer::sum));
        }
        Map<Item, List<RecipeHolder<?>>> taught = new HashMap<>();
        int count = 0;
        for (RecipeHolder<?> r : recipes) {
            String from = r.id().identifier().getNamespace();
            // Vanilla and Matcha hold some recipes back on purpose. Other mods don't, and where our packs change what their
            // recipes are made of, the mod's advancement still waits for the old ingredient.
            boolean taughtElsewhere = granted.contains(r.id()) && (from.equals("minecraft") || from.equals("matcha"));
            // Matcha's debug recipes are not for players.
            if (!inBook(r.value()) || taughtElsewhere || from.equals("debug")) continue;
            Set<Item> telling = Set.of();
            int fewest = Integer.MAX_VALUE;
            for (Ingredient ingredient : r.value().placementInfo().ingredients()) {
                Set<Item> items = new HashSet<>();
                ingredient.items().map(Holder::value).forEach(items::add);
                int used = items.stream().mapToInt(uses::get).max().orElse(Integer.MAX_VALUE);
                if (used < fewest) { fewest = used; telling = items; }
            }
            if (telling.isEmpty()) continue;
            count++;
            for (Item item : telling) taught.computeIfAbsent(item, k -> new ArrayList<>()).add(r);
        }
        taughtBy = taught;
        HELD.clear();
        Atlas.LOG.info("{} recipes are learned from holding an ingredient, besides what advancements grant", count);
    }

    private static void tick(MinecraftServer server) {
        if (taughtBy.isEmpty() || server.getTickCount() % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Set<Item> held = HELD.computeIfAbsent(player, p -> new HashSet<>());
            for (ItemStack stack : player.getInventory()) {
                if (stack.isEmpty() || !held.add(stack.getItem())) continue;
                List<RecipeHolder<?>> taught = taughtBy.get(stack.getItem());
                if (taught != null) player.awardRecipes(taught);
            }
        }
    }
}
