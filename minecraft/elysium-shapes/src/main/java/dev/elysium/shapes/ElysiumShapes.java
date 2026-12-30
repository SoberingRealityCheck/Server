package dev.elysium.shapes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Registers elysium_shapes:<block>_<shape> for every block in families.json. Each shape copies its full block's
 * properties, so hardness, sound, light and slipperiness follow it. tools/gen_assets.py reads the same list for the
 * models, drops, tags and recipes.
 */
public final class ElysiumShapes implements ModInitializer {
    public static final String MOD_ID = "elysium_shapes";
    /** Full block to its shapes. */
    public static final Map<Block, List<Block>> SHAPES = new LinkedHashMap<>();

    @Override
    public void onInitialize() {
        Map<Identifier, List<String>> waiting = new LinkedHashMap<>();
        for (Map.Entry<Identifier, List<String>> e : families().entrySet()) {
            if (BuiltInRegistries.BLOCK.containsKey(e.getKey())) register(e.getKey(), BuiltInRegistries.BLOCK.getValue(e.getKey()), e.getValue());
            else waiting.put(e.getKey(), e.getValue());
        }
        // Fabric does not promise that a mod starts after those it depends on.
        RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((raw, id, block) -> {
            List<String> shapes = waiting.remove(id);
            if (shapes != null) register(id, block, shapes);
        });
    }

    private static Map<Identifier, List<String>> families() {
        Map<Identifier, List<String>> out = new LinkedHashMap<>();
        try (InputStream in = ElysiumShapes.class.getResourceAsStream("/elysium_shapes/families.json")) {
            JsonObject all = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> family : all.entrySet()) {
                JsonObject f = family.getValue().getAsJsonObject();
                List<String> shapes = f.getAsJsonArray("shapes").asList().stream().map(JsonElement::getAsString).toList();
                f.getAsJsonArray("bases").forEach(b -> out.put(Identifier.parse(b.getAsString()), shapes));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static void register(Identifier baseId, Block base, List<String> shapes) {
        List<Block> made = new ArrayList<>();
        for (String shape : shapes) {
            Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, baseId.getPath() + "_" + shape);
            Function<BlockBehaviour.Properties, Block> make = switch (shape) {
                case "stairs" -> p -> new Shapes.Stairs(base, p);
                case "slab" -> p -> new Shapes.Slab(base, p);
                case "wall" -> p -> new WallBlock(p.forceSolidOn());
                default -> throw new IllegalArgumentException("no shape " + shape + " for " + baseId);
            };
            Block block = Registry.register(BuiltInRegistries.BLOCK, id,
                    make.apply(BlockBehaviour.Properties.ofFullCopy(base).setId(ResourceKey.create(Registries.BLOCK, id))));
            Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block,
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
            made.add(block);
        }
        SHAPES.put(base, List.copyOf(made));
    }
}
