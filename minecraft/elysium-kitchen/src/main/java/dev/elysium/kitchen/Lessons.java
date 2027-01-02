package dev.elysium.kitchen;

import com.google.gson.JsonParser;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Guide;
import dev.elysium.guide.Progress;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Recipe;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which recipes the recipe book gives away, by what the player has recorded in the Field Guide. lessons.json holds for every
 * recipe a list of needs, all to be met; a need is a list of a plant's genus or an animal's kind, any of which will do; "*" is anything at all.
 * A region's best dishes are learned instead by how much of its chapter is filled in. Everything can be cooked all along.
 */
final class Lessons {
    private static final Map<Identifier, List<Set<String>>> NEEDS = new LinkedHashMap<>();
    private static final Map<String, String> GENUS = new HashMap<>();
    private static final Map<UUID, Integer> SEEN = new HashMap<>();

    static void load() {
        try (var in = new InputStreamReader(Lessons.class.getResourceAsStream("/elysium_kitchen/lessons.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet())
                NEEDS.put(Identifier.parse(e.getKey()), e.getValue().getAsJsonArray().asList().stream()
                        .map(n -> (Set<String>) new HashSet<>(n.getAsJsonArray().asList().stream().map(a -> a.getAsString()).toList())).toList());
        } catch (Exception e) {
            throw new IllegalStateException("elysium_kitchen: cannot read lessons.json", e);
        }
        for (Signature s : Signature.ALL) s.earned().forEach((eco, percent) -> Guide.reward(eco, new Guide.Reward(percent, s::picture, s.sketch())));
    }

    static void forget() { SEEN.clear(); GENUS.clear(); }

    /** "Pinus" for a pinyon, "deer" for a mule deer of any region. */
    private static String kind(String species) {
        if (GENUS.isEmpty()) for (var chapter : Guide.CHAPTERS.values())
            for (var s : chapter.species()) if (!s.animal() && !s.latin().isEmpty()) GENUS.putIfAbsent(s.id(), s.latin().split(" ")[0]);
        String genus = GENUS.get(species);
        return genus != null ? genus : species.substring(species.indexOf(':') + 1).split("/")[0];
    }

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Progress progress = ((AttachmentTarget) player).getAttached(ElysiumGuide.PROGRESS);
            int count = progress == null ? 0 : progress.species().size();
            if (count == SEEN.getOrDefault(player.getUUID(), 0)) continue;
            SEEN.put(player.getUUID(), count);
            Set<String> known = new HashSet<>();
            for (String s : progress.species().keySet()) known.add(kind(s));
            List<ResourceKey<Recipe<?>>> learned = new ArrayList<>();
            NEEDS.forEach((recipe, needs) -> {
                if (needs.stream().allMatch(any -> any.contains("*") || any.stream().anyMatch(known::contains))) learned.add(ResourceKey.create(Registries.RECIPE, recipe));
            });
            for (Signature s : Signature.ALL) s.earned().forEach((eco, percent) -> {
                Guide.Chapter chapter = Guide.CHAPTERS.get(eco);
                if (chapter != null && chapter.percent(progress) >= percent)
                    learned.add(ResourceKey.create(Registries.RECIPE, Identifier.withDefaultNamespace("zz_kitchen/dish/" + s.id())));
            });
            if (!learned.isEmpty()) player.awardRecipesByKey(learned);
        }
    }

    private Lessons() {}
}
