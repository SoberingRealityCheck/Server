package dev.elysium.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;

/**
 * Which recipes belong to the Engineering Table. They stay ordinary crafting recipes, so mechanical crafters and
 * vanilla's crafter still make them; only the crafting table and the player's own grid leave them out.
 *
 * <p>Any mod can add its recipes: data/ANY_NAMESPACE/engineering/ANY_NAME.json in its jar, {"tab": ["start of a recipe
 * id", ...]}. The longest start that fits a recipe decides. The tab "crafting" leaves a recipe at the crafting table.
 * Read from the jars at startup on both sides, so nothing has to be sent to players.
 */
public final class Engineering {
    private Engineering() {}

    private static final String STAYS = "crafting";
    private static final Map<String, String> RULES = new TreeMap<>();
    private static final Map<Identifier, Optional<String>> TABS = new ConcurrentHashMap<>();

    private static final String COLOURS = "light_blue|light_gray|white|orange|magenta|yellow|lime|pink|gray|cyan|purple|blue|brown|green|red|black";
    private static final Pattern DYED = Pattern.compile("(?:" + COLOURS + ")_(.+?)(?:_from_.+|_clear)?");
    private static final Pattern AGED = Pattern.compile("(?:waxed_)?(?:exposed_|weathered_|oxidized_)?(copper_(?:shingle|tile).*?)(?:_from_.+)?");

    static void load() {
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) for (Path root : mod.getRootPaths()) {
            for (Path file : files(root.resolve("data"))) {
                try {
                    for (Map.Entry<String, JsonElement> tab : JsonParser.parseString(Files.readString(file)).getAsJsonObject().entrySet()) {
                        if (!tab.getKey().equals(STAYS) && !ElysiumCrafting.TABS.containsKey(tab.getKey())) throw new IllegalArgumentException("no tab named " + tab.getKey());
                        for (JsonElement start : (JsonArray) tab.getValue()) RULES.put(start.getAsString(), tab.getKey());
                    }
                } catch (IOException | RuntimeException e) {
                    ElysiumCrafting.LOG.error("Skipping {} of {}", file, mod.getMetadata().getId(), e);
                }
            }
        }
    }

    private static List<Path> files(Path data) {
        List<Path> found = new ArrayList<>();
        if (!Files.isDirectory(data)) return found;
        try (var spaces = Files.newDirectoryStream(data)) {
            for (Path space : spaces) {
                Path folder = space.resolve("engineering");
                if (Files.isDirectory(folder)) try (var rules = Files.newDirectoryStream(folder, "*.json")) { rules.forEach(found::add); }
            }
        } catch (IOException e) {
            ElysiumCrafting.LOG.error("Can't look through {}", data, e);
        }
        return found;
    }

    /** The tab a recipe id is listed under, or nothing if it belongs to the crafting table. */
    static Optional<String> tab(Identifier recipe) {
        return TABS.computeIfAbsent(recipe, id -> {
            String name = id.toString(), best = "", tab = STAYS;
            for (Map.Entry<String, String> rule : RULES.entrySet()) {
                if (name.startsWith(rule.getKey()) && rule.getKey().length() > best.length()) { best = rule.getKey(); tab = rule.getValue(); }
            }
            return tab.equals(STAYS) ? Optional.empty() : Optional.of(tab);
        });
    }

    /** Recipes worked out in code (dyeing a toolbox, copying a clipboard) have no page in the book, so they work at both tables. */
    public static boolean fits(RecipeHolder<?> recipe, boolean engineeringTable) {
        boolean listed = tab(recipe.id().identifier()).isPresent();
        return engineeringTable ? listed : !listed || recipe.value().isSpecial();
    }

    /** Whether only the Engineering Table makes this. */
    public static boolean only(RecipeHolder<?> recipe) { return !fits(recipe, false); }

    /** The page of the book for a recipe that {@link #only} we make. */
    public static String page(RecipeHolder<?> recipe) { return tab(recipe.id().identifier()).orElseThrow(); }

    /** One button in the book for all sixteen colours, or all ages of copper, however they are made. */
    public static String group(Identifier recipe, String own) {
        if (!own.isEmpty()) return own;
        String name = recipe.getPath().substring(recipe.getPath().lastIndexOf('/') + 1);
        for (Pattern family : new Pattern[]{DYED, AGED}) {
            Matcher m = family.matcher(name);
            if (m.matches()) return "engineering/" + recipe.getNamespace() + "/" + m.group(1);
        }
        return own;
    }

    /** The same recipe, naming our table as the place to make it. */
    public static RecipeDisplay here(RecipeDisplay display) {
        SlotDisplay table = new SlotDisplay.ItemSlotDisplay(ElysiumCrafting.TABLE_ITEM);
        return switch (display) {
            case ShapedCraftingRecipeDisplay d -> new ShapedCraftingRecipeDisplay(d.width(), d.height(), d.ingredients(), d.result(), table);
            case ShapelessCraftingRecipeDisplay d -> new ShapelessCraftingRecipeDisplay(d.ingredients(), d.result(), table);
            default -> display;
        };
    }
}
