package dev.elysium.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.elysium.guide.WorkshopPage.Card;
import dev.elysium.guide.WorkshopPage.Out;
import dev.elysium.guide.WorkshopPage.Slot;
import dev.elysium.guide.WorkshopPage.Step;
import dev.elysium.crafting.Engineering;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The recipes the vanilla recipe book cannot show, those of Create's machines, the smithing table and the mail, and those
 * of our own three stations, so that a player can read them without standing at one. They are read from the
 * running server's recipe files, so whatever the pack's datapacks changed is what the book says. workshop.json names
 * the machines; what a player gets to see of them is worked out here from what they have held and seen.
 *
 * <p>Create is not a dependency: its recipes are read by the field names of their files.
 */
final class Workshop {
    /** Longest list of alternatives sent for one ingredient. */
    private static final int OPTIONS = 12;
    private static final String TEMPLATE = "template/";
    private static final boolean STATIONS = FabricLoader.getInstance().isModLoaded("elysium_crafting");

    /** The crafting recipes made at our own tables. Kept apart, so that the book also works without that mod. */
    private static final class Stations {
        /** A page of a station's recipe book, as elysium_crafting:machines, or nothing for the crafting table. */
        static String kind(RecipeHolder<?> recipe) { return Engineering.only(recipe) ? "elysium_crafting:" + Engineering.page(recipe) : ""; }

        /** Colours and ages of one thing share a name, as they share a button in the station's own book. */
        static String family(Identifier recipe, JsonObject r) {
            String own = Engineering.group(recipe, r.has("group") ? r.get("group").getAsString() : "");
            return own.isEmpty() ? recipe.toString() : own;
        }
    }

    /** What a player has to have held: one of these keys, see {@link #keys}. For a fluid, a container of it. */
    private record Need(Map<String, ItemStack> options, int count, boolean kept, int fluid, Set<String> fluids) {}

    private record Entry(String id, String type, String heat, List<Need> in, List<Out> out, Set<String> makes, int width,
                         List<Integer> grid, List<Step> steps, int loops, Set<String> templates, Recipe<?> trim, String family) {}

    private record Machine(String id, Block block, List<String> types) {}

    private static final List<Machine> MACHINES = new ArrayList<>();
    private static final Map<Block, String> BY_BLOCK = new HashMap<>();
    private static final Map<String, String> BY_ITEM = new HashMap<>();
    private static final Map<String, String> PAGE_OF_TYPE = new HashMap<>();
    private static JsonObject tools = new JsonObject(), containers = new JsonObject();

    private static List<ItemStack> pigments = List.of();
    private static List<Entry> entries = List.of();
    private static Set<String> templates = Set.of();
    /** Counts recipe reloads, so that pages already sent are known to be old. */
    static int edition;

    /** The page a block opens when looked at, or null. */
    static String page(Block block) { return BY_BLOCK.get(block); }

    static void load(MinecraftServer server) {
        if (MACHINES.isEmpty()) machines();
        DynamicOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        pigments = pigments(server, ops);
        List<Entry> read = new ArrayList<>();
        Set<String> found = new LinkedHashSet<>();
        int failed = 0;
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            Identifier id = holder.id().identifier();
            String kind = BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()).toString();
            if (kind.equals("minecraft:crafting") && STATIONS) kind = Stations.kind(holder);
            boolean wanted = kind.equals("minecraft:smithing") || kind.equals("create:sequenced_assembly") || PAGE_OF_TYPE.containsKey(kind);
            if (!wanted || id.getNamespace().equals("debug")) continue;     // Matcha's debug recipes are not for players
            var file = server.getResourceManager().getResource(id.withPath(p -> "recipe/" + p + ".json"));
            if (file.isEmpty()) continue;                                   // made up by code, such as brewing in a basin
            try (Reader in = new InputStreamReader(file.get().open(), StandardCharsets.UTF_8)) {
                Entry e = entry(id, kind, JsonParser.parseReader(in).getAsJsonObject(), holder.value(), ops);
                if (e == null) continue;
                read.add(e);
                found.addAll(e.templates);
            } catch (Exception e) {
                if (failed++ < 5) ElysiumGuide.LOG.warn("workshop: cannot read recipe {}", id, e);
            }
        }
        // Rarely used tools first: a copper block for every axe or honeycomb would bury the rest of the deployer's page.
        Map<String, Integer> uses = new HashMap<>();
        for (Entry e : read) uses.merge(common(e), 1, Integer::sum);
        read.sort(Comparator.<Entry>comparingInt(e -> uses.get(common(e))).thenComparing(e -> e.family == null ? e.id : e.id.substring(e.id.lastIndexOf('/') + 1)));
        entries = List.copyOf(read);
        templates = Set.copyOf(found);
        edition++;
        ElysiumGuide.LOG.info("workshop: {} recipes on {} machines and {} smithing templates, {} unreadable",
                entries.size(), MACHINES.size(), templates.size(), failed);
    }

    private static String common(Entry e) {
        return e.type + (e.in.size() < 2 || e.family != null ? "" : e.in.get(e.in.size() - 1).options.keySet());
    }

    private static void machines() {
        JsonObject book;
        try (Reader in = new InputStreamReader(Workshop.class.getResourceAsStream("/elysium_guide/workshop.json"), StandardCharsets.UTF_8)) {
            book = JsonParser.parseReader(in).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read workshop.json", e);
        }
        tools = book.getAsJsonObject("tools");
        containers = book.getAsJsonObject("containers");
        for (JsonElement el : book.getAsJsonArray("pages")) {
            JsonObject p = el.getAsJsonObject();
            String id = p.get("id").getAsString();
            Block block = null;
            if (p.has("block")) {
                Identifier name = Identifier.parse(p.get("block").getAsString());
                block = BuiltInRegistries.BLOCK.getOptional(name).orElse(null);
                if (block == null) continue;                                // its mod is not installed
                BY_BLOCK.put(block, id);
                BY_ITEM.put(name.toString(), id);
            }
            List<String> types = new ArrayList<>();
            for (JsonElement t : p.getAsJsonArray("types")) types.add(t.getAsString());
            types.forEach(t -> PAGE_OF_TYPE.put(t, id));
            MACHINES.add(new Machine(id, block, types));
        }
    }

    // ---- reading recipe files

    private static Entry entry(Identifier id, String kind, JsonObject r, Recipe<?> recipe, DynamicOps<JsonElement> ops) {
        String type = Identifier.parse(r.get("type").getAsString()).toString(), family = null;
        if (kind.startsWith("elysium_crafting:")) {
            family = Stations.family(id, r);
            type = kind;
        } else if (r.has("address")) {
            type = r.get("address").getAsString();                           // the mail: who it goes to decides what comes back
            if (!PAGE_OF_TYPE.containsKey(type)) return null;
        }
        List<Need> in = new ArrayList<>();
        List<Out> out = new ArrayList<>();
        Set<String> makes = new HashSet<>(), forms = new LinkedHashSet<>();
        List<Integer> grid = new ArrayList<>();
        List<Step> steps = new ArrayList<>();
        int width = 0, loops = 1;

        if (r.has("sequence")) {
            in.add(item(r.get("ingredient"), 1, false, ops));
            for (JsonElement el : r.getAsJsonArray("sequence")) {
                JsonObject s = el.getAsJsonObject();
                String page = PAGE_OF_TYPE.get(Identifier.parse(s.get("type").getAsString()).toString());
                if (page == null) return null;
                Need adds = s.has("fluid_ingredient") ? fluid(s.getAsJsonObject("fluid_ingredient"), ops)
                        : s.has("target") ? item(s.get("ingredient"), 1, keeps(s), ops) : null;
                int slot = -1;
                if (adds != null && (slot = in.indexOf(adds)) < 1) { slot = in.size(); in.add(adds); }
                steps.add(new Step(page, slot));
            }
            loops = r.has("loops") ? r.get("loops").getAsInt() : 1;
        } else if (type.startsWith("minecraft:smithing")) {
            if (r.has("template")) {
                Need form = item(r.get("template"), 1, false, ops);
                in.add(form);
                forms.addAll(form.options.keySet());
            }
            in.add(item(r.get("base"), 1, false, ops));
            if (r.has("addition")) {
                Need add = item(r.get("addition"), 1, false, ops);
                in.add(recipe instanceof SmithingTrimRecipe ? pigments(add) : add);
            }
        } else if (r.has("pattern")) {
            Map<String, Integer> slots = new HashMap<>(), counts = new HashMap<>();
            List<String> keys = new ArrayList<>();
            for (JsonElement row : r.getAsJsonArray("pattern")) {
                String line = row.getAsString();
                width = Math.max(width, line.length());
                for (String c : line.split("")) {
                    if (c.isBlank()) { grid.add(-1); continue; }
                    counts.merge(c, 1, Integer::sum);
                    grid.add(slots.computeIfAbsent(c, k -> { keys.add(k); return keys.size() - 1; }));
                }
            }
            for (String k : keys) in.add(item(r.getAsJsonObject("key").get(k), counts.get(k), false, ops));
        } else {
            if (r.has("target")) in.add(item(r.get("target"), 1, false, ops));
            if (r.has("ingredient")) in.add(item(r.get("ingredient"), 1, keeps(r), ops));
            if (r.has("ingredients")) {
                Map<JsonElement, Integer> same = new LinkedHashMap<>();
                for (JsonElement i : r.getAsJsonArray("ingredients")) {
                    boolean sized = i.isJsonObject() && i.getAsJsonObject().has("ingredient") && i.getAsJsonObject().has("count");
                    same.merge(sized ? i.getAsJsonObject().get("ingredient") : i, sized ? i.getAsJsonObject().get("count").getAsInt() : 1, Integer::sum);
                }
                same.forEach((i, n) -> in.add(item(i, n, false, ops)));
            }
            if (r.has("fluid_ingredient")) in.add(fluid(r.getAsJsonObject("fluid_ingredient"), ops));
            if (r.has("fluid_ingredients")) for (JsonElement f : r.getAsJsonArray("fluid_ingredients")) in.add(fluid(f.getAsJsonObject(), ops));
            if (tools.has(type)) in.add(item(tools.get(type), 1, true, ops));
        }

        for (String key : new String[]{"result", "results"}) for (JsonElement o : many(r.get(key))) out.add(result(o, ops));
        for (String key : new String[]{"fluid_result", "fluid_results"}) {
            for (JsonElement el : many(r.get(key))) {
                JsonObject f = el.getAsJsonObject();
                String name = Identifier.parse(f.get("id").getAsString()).toString();
                makes.add(name);
                ItemStack shown = held(name, f, ops).values().stream().findFirst().orElse(ItemStack.EMPTY);
                out.add(new Out(shown, 1, f.get("amount").getAsInt()));
            }
        }
        // Create's copying and dyeing, or the post's copying of letters: done by code.
        if (in.isEmpty() || out.isEmpty() && !(recipe instanceof SmithingTrimRecipe)) return null;
        String heat = r.has("heat_requirement") ? r.get("heat_requirement").getAsString() : "none";
        return new Entry(id.toString(), type, heat, in, out, makes, width, grid, steps, loops, forms, recipe instanceof SmithingTrimRecipe ? recipe : null, family);
    }

    private static boolean keeps(JsonObject r) { return r.has("keep_held_item") && r.get("keep_held_item").getAsBoolean(); }

    private static Iterable<JsonElement> many(JsonElement e) {
        return e == null ? List.of() : e.isJsonArray() ? e.getAsJsonArray() : List.of(e);
    }

    private static Out result(JsonElement e, DynamicOps<JsonElement> ops) {
        JsonObject o;
        if (e.isJsonPrimitive()) { o = new JsonObject(); o.add("id", e); } else o = e.getAsJsonObject().deepCopy();
        JsonElement chance = o.remove("chance");
        return new Out(ItemStack.CODEC.parse(ops, o).getOrThrow(), chance == null ? 1 : chance.getAsFloat(), 0);
    }

    private static Need item(JsonElement e, int count, boolean kept, DynamicOps<JsonElement> ops) {
        Map<String, ItemStack> options = new LinkedHashMap<>();
        Ingredient.CODEC.parse(ops, e).getOrThrow().items().forEach(i -> options.put(name(i.value()), new ItemStack(i.value())));
        return new Need(options, count, kept, 0, Set.of());
    }

    /**
     * What can color a trim: an item that says which material it stands for. Matcha's trim colors are all one item told
     * apart by that, and other things it makes from the same item are no use here.
     */
    private static Need pigments(Need any) {
        Map<String, ItemStack> options = new LinkedHashMap<>();
        any.options.forEach((name, stack) -> {
            if (stack.has(DataComponents.PROVIDES_TRIM_MATERIAL)) options.put(name, stack);
        });
        for (ItemStack p : pigments)
            if (any.options.containsKey(name(p.getItem()))) options.put(keys(p).getLast(), p);
        return new Need(options, 1, false, 0, Set.of());
    }

    /** Items that some datapack turns into a trim material by changing their components. */
    private static List<ItemStack> pigments(MinecraftServer server, DynamicOps<JsonElement> ops) {
        List<ItemStack> out = new ArrayList<>();
        server.getResourceManager().listResources("item_modifier", p -> p.getPath().endsWith(".json")).forEach((id, file) -> {
            try (Reader in = new InputStreamReader(file.open(), StandardCharsets.UTF_8)) {
                JsonElement m = JsonParser.parseReader(in);
                if (!m.isJsonObject() || !m.getAsJsonObject().has("components")) return;
                JsonObject parts = m.getAsJsonObject().getAsJsonObject("components");
                if (!parts.has("minecraft:provides_trim_material")) return;
                for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.TRIM_MATERIALS)) {
                    if (item.value().components().has(DataComponents.PROVIDES_TRIM_MATERIAL)) continue;
                    JsonObject stack = new JsonObject();
                    stack.addProperty("id", name(item.value()));
                    stack.add("components", parts);
                    out.add(ItemStack.CODEC.parse(ops, stack).getOrThrow());
                }
            } catch (Exception e) {
                ElysiumGuide.LOG.warn("workshop: cannot read trim color {}", id, e);
            }
        });
        return out;
    }

    private static Need fluid(JsonObject f, DynamicOps<JsonElement> ops) {
        Set<String> names = new LinkedHashSet<>();
        if (f.has("fluid_tag")) {
            var tag = TagKey.create(Registries.FLUID, Identifier.parse(f.get("fluid_tag").getAsString().replace("#", "")));
            for (Holder<Fluid> h : BuiltInRegistries.FLUID.getTagOrEmpty(tag)) names.add(BuiltInRegistries.FLUID.getKey(h.value()).toString());
        } else names.add(Identifier.parse(f.get("fluid").getAsString()).toString());
        Map<String, ItemStack> options = new LinkedHashMap<>();
        for (String n : names) options.putAll(held(n, f, ops));
        return new Need(options, 1, false, f.get("amount").getAsInt(), names);
    }

    /** The containers a fluid can be held in, by key. */
    private static Map<String, ItemStack> held(String fluid, JsonObject f, DynamicOps<JsonElement> ops) {
        Map<String, ItemStack> out = new LinkedHashMap<>();
        if (f.has("components") && f.getAsJsonObject("components").has("minecraft:potion_contents")) {
            PotionContents p = PotionContents.CODEC.parse(ops, f.getAsJsonObject("components").get("minecraft:potion_contents")).getOrThrow();
            ItemStack bottle = new ItemStack(Items.POTION);
            bottle.set(DataComponents.POTION_CONTENTS, p);
            keys(bottle).stream().filter(k -> k.contains("#")).forEach(k -> out.put(k, bottle));
            return out;
        }
        if (containers.has(fluid)) for (JsonElement c : containers.getAsJsonArray(fluid)) {
            String key = c.getAsString();
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(key.split("#")[0])).ifPresent(i -> {
                ItemStack s = new ItemStack(i);
                if (key.contains("#")) BuiltInRegistries.POTION.get(Identifier.parse(key.split("#")[1]))
                        .ifPresent(p -> s.set(DataComponents.POTION_CONTENTS, new PotionContents(p)));
                out.put(key, s);
            });
        }
        Item bucket = BuiltInRegistries.FLUID.getValue(Identifier.parse(fluid)).getBucket();
        if (bucket instanceof BucketItem && bucket != Items.BUCKET) out.putIfAbsent(name(bucket), new ItemStack(bucket));
        return out;
    }

    private static String name(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    /** What holding this stack counts as: its item, and for a potion or trim color also which one it is. */
    static List<String> keys(ItemStack stack) {
        String item = name(stack.getItem());
        if (stack.has(DataComponents.PROVIDES_TRIM_MATERIAL) && !stack.getItem().components().has(DataComponents.PROVIDES_TRIM_MATERIAL)) {
            var material = stack.get(DataComponents.PROVIDES_TRIM_MATERIAL);
            return List.of(item, item + "#" + material.unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
        }
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion == null || potion.potion().isEmpty()) return List.of(item);
        return List.of(item, item + "#" + potion.potion().get().getRegisteredName());
    }

    // ---- what one player may see

    /** The pages open to a player who has held these keys and seen these machines. */
    static List<WorkshopPage> open(Set<String> held, Set<String> seen) {
        Set<String> pages = new HashSet<>(seen);
        BY_ITEM.forEach((item, page) -> { if (held.contains(item)) pages.add(page); });
        // A fluid made in a basin may never be held, so a recipe already on a page makes its fluid known too.
        Set<String> fluids = new HashSet<>();
        Set<Entry> known = new LinkedHashSet<>();
        for (boolean more = true; more; ) {
            more = false;
            for (Entry e : entries) {
                if (known.contains(e) || !reachable(e, pages, held) || !e.in.stream().allMatch(n -> knows(n, held, fluids))) continue;
                known.add(e);
                more |= fluids.addAll(e.makes);
            }
        }
        List<WorkshopPage> out = new ArrayList<>();
        for (Machine m : MACHINES) {
            List<Card> cards = new ArrayList<>();
            Set<String> families = new HashSet<>();
            for (String type : m.types)
                for (Entry e : known)
                    if (e.templates.isEmpty() && e.type.equals(type) && (e.family == null || families.add(e.family))) cards.add(card(e, held));
            for (Entry e : known) if (e.steps.stream().anyMatch(s -> s.page().equals(m.id))) cards.add(card(e, held));
            if (m.block == null ? !cards.isEmpty() : pages.contains(m.id))
                out.add(new WorkshopPage(m.id, m.block == null ? ItemStack.EMPTY : new ItemStack(m.block), cards));
        }
        for (String t : templates.stream().sorted().toList()) {
            if (!held.contains(t)) continue;
            if (entries.stream().noneMatch(e -> e.templates.contains(t) && e.trim == null)) continue;      // one that only trims armor has no work to list
            List<Card> cards = known.stream().filter(e -> e.templates.contains(t)).map(e -> card(e, held)).toList();
            out.add(new WorkshopPage(TEMPLATE + t, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(t))), cards));
        }
        return out;
    }

    /** Whether the player has met every machine a recipe needs. */
    private static boolean reachable(Entry e, Set<String> pages, Set<String> held) {
        if (!e.steps.isEmpty()) return e.steps.stream().allMatch(s -> pages.contains(s.page()));
        if (!e.templates.isEmpty()) return e.templates.stream().anyMatch(held::contains);
        String page = PAGE_OF_TYPE.get(e.type);
        return page.equals("hand") || pages.contains(page);
    }

    private static boolean knows(Need n, Set<String> held, Set<String> fluids) {
        return n.options.keySet().stream().anyMatch(held::contains) || n.fluids.stream().anyMatch(fluids::contains);
    }

    private static Card card(Entry e, Set<String> held) {
        List<Slot> in = new ArrayList<>();
        for (Need n : e.in) {
            List<ItemStack> shown = n.options.entrySet().stream().filter(o -> held.contains(o.getKey())).map(Map.Entry::getValue).limit(OPTIONS).toList();
            if (shown.isEmpty()) shown = n.options.values().stream().limit(1).toList();      // a fluid known from another recipe
            in.add(new Slot(shown, n.count, n.kept, n.fluid));
        }
        List<Out> out = e.out;
        if (e.trim != null) out = List.of(new Out(trimmed(e, in), 1, 0));
        return new Card(e.id, e.steps.isEmpty() ? e.type : "create:sequenced_assembly", e.heat, in, out, e.width, e.grid, e.steps, e.loops);
    }

    /** A trim has no result of its own: show it on the first piece of armor in the player's list. */
    private static ItemStack trimmed(Entry e, List<Slot> in) {
        ItemStack base = in.get(1).options().getFirst();
        ItemStack made = ((SmithingTrimRecipe) e.trim).assemble(new SmithingRecipeInput(in.get(0).options().getFirst(), base, in.get(2).options().getFirst()));
        return made.isEmpty() ? base : made;
    }

    private Workshop() {}
}
