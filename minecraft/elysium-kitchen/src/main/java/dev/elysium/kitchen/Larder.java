package dev.elysium.kitchen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.UseRemainder;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What any item brings to a dish. Hearts and flavor are read off the item itself, so every food of Matcha's or of a mod added
 * later already works; larder.json only adds what an item can't say: its kind, a short word for the dish's name, its color,
 * and the flavor of things Matcha gives none.
 */
final class Larder {
    record Food(String key, String kind, String word, int halves, Flavor flavor, int tint) {
        /** Enough by itself to be what the meal is made of. */
        boolean hearty() { return Set.of("meat", "fish", "egg", "mushroom", "starch").contains(kind) || kind.equals("other") && halves >= 4; }
    }

    private record Entry(String kind, String word, int halves, Flavor flavor, int tint) {}
    private static final Map<String, Entry> TABLE = new HashMap<>();
    private static final Map<String, String> NAMES = new HashMap<>();
    private static final List<String> COOKED = List.of("Cooked ", "Baked ", "Grilled ", "Steamed ", "Braised ", "Roasted ", "Charred ", "Dried ", "Fried ", "Large ");
    static MinecraftServer server;

    static void load() {
        try (var in = new InputStreamReader(Larder.class.getResourceAsStream("/elysium_kitchen/larder.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                TABLE.put(e.getKey(), new Entry(o.get("kind").getAsString(), o.get("word").getAsString(), o.get("halves").getAsInt(),
                        o.has("flavor") ? Flavor.valueOf(o.get("flavor").getAsString().toUpperCase(java.util.Locale.ROOT)) : null, Integer.parseInt(o.get("tint").getAsString().substring(1), 16)));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_kitchen: cannot read larder.json", e);
        }
        try (var in = new InputStreamReader(Larder.class.getResourceAsStream("/elysium_kitchen/names.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) NAMES.put(e.getKey(), e.getValue().getAsString());
        } catch (Exception e) {
            throw new IllegalStateException("elysium_kitchen: cannot read names.json", e);
        }
    }

    /** The flavors that the label of another mod's food should show as well. */
    static Flavor taste(Identifier item) { return TABLE.containsKey(item.toString()) ? TABLE.get(item.toString()).flavor() : null; }

    /** Matcha makes its dishes out of other items and tells them apart by their model. */
    private static String key(ItemStack stack) {
        Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem()), model = stack.get(DataComponents.ITEM_MODEL);
        return model == null || model.equals(item) ? item.toString() : model.toString();
    }

    /** The stack as an ingredient, or null if it can't go into a dish. */
    static Food of(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof DishItem) return null;
        String key = key(stack);
        Entry e = TABLE.get(key);
        Consumable eaten = stack.get(DataComponents.CONSUMABLE);
        if (e == null && (eaten == null || stack.is(Items.POTION) || stack.is(Items.OMINOUS_BOTTLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE) || cooks(stack))) return null;
        // A whole meal in a bowl is no ingredient. Jars and bottles are.
        UseRemainder left = stack.get(DataComponents.USE_REMAINDER);
        if (e == null && left != null && left.convertInto().item().value() == Items.BOWL) return null;
        int halves = 0;
        Flavor flavor = null;
        if (eaten != null) for (ConsumeEffect c : eaten.onConsumeEffects()) {
            if (c instanceof ClearAllStatusEffectsConsumeEffect) flavor = Flavor.CLEANSE;
            if (c instanceof ApplyStatusEffectsConsumeEffect a)
                for (var i : a.effects()) if (i.getEffect().equals(MobEffects.REGENERATION) && i.getAmplifier() >= 2) halves += Math.round(i.getDuration() / (i.getAmplifier() == 2 ? 12f : 7.5f));
            if (flavor == null) flavor = Flavor.of(c);
        }
        if (e == null) {
            if (halves == 0) return null;
            return new Food(key, "other", plain(stack.getItemName()), halves, flavor, flavor == null ? 0xa8713c : flavor.color);
        }
        return new Food(key, e.kind(), e.word(), Math.max(halves, e.halves()), e.flavor() != null ? e.flavor() : flavor, e.tint());
    }

    /** The flavor of a listed ingredient, if its label doesn't show it. */
    static Flavor untold(ItemStack stack) {
        Entry e = stack.isEmpty() ? null : TABLE.get(key(stack));
        if (e == null || e.flavor() == null) return null;
        for (var line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines())
            if (line.getContents() instanceof TranslatableContents t && t.getKey().contains("kleispack") || line.getString().matches(".*\\d:\\d\\d.*")) return null;
        return e.flavor();
    }

    /** The words of what somebody tastes in it: every ingredient of a dish, or the ingredient itself. */
    static List<String> tastes(ItemStack stack) {
        List<String> in = stack.get(ElysiumKitchen.MADE_OF);
        if (in != null) return in;
        Entry e = stack.isEmpty() ? null : TABLE.get(key(stack));
        return e == null ? List.of() : List.of(e.word());
    }

    /** As {@link #of}, but raw meat and the like count as what the campfire makes of them. */
    static Food roasted(ItemStack stack) {
        Food food = of(stack);
        if (food != null || server == null || stack.isEmpty()) return food;
        return cooked(stack).map(Larder::of).orElse(null);
    }

    private static boolean cooks(ItemStack stack) { return server != null && cooked(stack).isPresent(); }

    private static java.util.Optional<ItemStack> cooked(ItemStack stack) {
        var input = new SingleRecipeInput(stack);
        return server.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, input, server.overworld()).map(r -> r.value().assemble(input));
    }

    /** Matcha's names are in its resource pack, which a server doesn't have, so names.json holds them. */
    private static String plain(Component title) {
        String name = title.getContents() instanceof TranslatableContents t && NAMES.containsKey(t.getKey()) ? NAMES.get(t.getKey()) : title.getString();
        for (String c : COOKED) if (name.startsWith(c)) name = name.substring(c.length());
        return name;
    }

    private Larder() {}
}
