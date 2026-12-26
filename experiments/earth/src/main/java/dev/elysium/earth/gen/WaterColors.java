package dev.elysium.earth.gen;

import com.google.gson.JsonParser;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** Sets the water colours in data/water_colors.json. Done in code because datapacks, Matcha's among them, load after a mod's own data. */
public final class WaterColors implements ModInitializer {
    @Override public void onInitialize() {
        for (var e : JsonParser.parseString(Regions.text("water_colors.json")).getAsJsonObject().entrySet()) {
            if (e.getKey().startsWith("_")) continue;
            Identifier biome = Identifier.parse(e.getKey());
            int color = Integer.parseInt(e.getValue().getAsString().substring(1), 16);
            BiomeModifications.create(Identifier.fromNamespaceAndPath("elysium_earthgen", "water_" + biome.getPath()))
                .add(ModificationPhase.POST_PROCESSING, BiomeSelectors.includeByKey(ResourceKey.create(Registries.BIOME, biome)),
                    context -> context.getEffects().setWaterColor(color));
        }
    }
}
