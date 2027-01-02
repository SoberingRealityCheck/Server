package dev.elysium.moments;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Where, when and how often each moment happens: moments.json. Regions are EPA/RESOLVE ecoregion numbers, terms solar terms. */
final class Plan {
    /** Bugling elk: the chance is for each player at each dawn of the season, the rival's for each stag. */
    static final Set<Integer> ELK, ELK_TERMS;
    static final double ELK_CHANCE, RIVAL;
    /** Pronghorn: the chance is for each look around a player (every half minute by day); band is the share of small groups.
     *  first is the chance while they are still missing from the player's Field Guide for the region. */
    static final Set<Integer> PRONGHORN;
    static final double PRONGHORN_CHANCE, PRONGHORN_FIRST, BAND;
    /** Cranes: roosts they always use, the course of the river they may also use, and how many more places on it. */
    static final Set<Integer> CRANE_TERMS;
    static final List<int[]> ALWAYS, RIVER;
    static final int OTHERS;
    static final double FORAGE;
    /** Regions where pairs and small parties stand in wet meadows instead, and the first and last solar term of their stay. */
    static final Map<Integer, int[]> MEADOWS = new HashMap<>();
    static final double CRANE_FIRST, CRANE_AGAIN;
    /** The share of mornings on which the whole roost goes up at once. */
    static final double LIFTOFF;

    static {
        try (var in = new InputStreamReader(Plan.class.getResourceAsStream("/elysium_moments/moments.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            JsonObject elk = all.getAsJsonObject("elk"), pronghorn = all.getAsJsonObject("pronghorn"), crane = all.getAsJsonObject("crane");
            ELK = set(elk, "regions");
            ELK_TERMS = set(elk, "terms");
            ELK_CHANCE = elk.get("chance").getAsDouble();
            RIVAL = elk.get("rival").getAsDouble();
            PRONGHORN = set(pronghorn, "regions");
            PRONGHORN_CHANCE = pronghorn.get("chance").getAsDouble();
            PRONGHORN_FIRST = pronghorn.get("first").getAsDouble();
            BAND = pronghorn.get("band").getAsDouble();
            CRANE_TERMS = set(crane, "terms");
            ALWAYS = places(crane, "always");
            RIVER = places(crane, "river");
            OTHERS = crane.get("others").getAsInt();
            FORAGE = crane.get("forage").getAsDouble();
            for (var e : crane.getAsJsonObject("meadows").entrySet()) {
                JsonArray stay = e.getValue().getAsJsonArray();
                MEADOWS.put(Integer.parseInt(e.getKey()), new int[]{stay.get(0).getAsInt(), stay.get(1).getAsInt()});
            }
            CRANE_FIRST = crane.get("first").getAsDouble();
            CRANE_AGAIN = crane.get("again").getAsDouble();
            LIFTOFF = crane.get("liftoff").getAsDouble();
        } catch (IOException e) {
            throw new UncheckedIOException("moments.json", e);
        }
    }

    private static Set<Integer> set(JsonObject o, String key) {
        Set<Integer> out = new HashSet<>();
        for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsInt());
        return out;
    }

    private static List<int[]> places(JsonObject o, String key) {
        List<int[]> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray(key)) {
            JsonArray at = e.getAsJsonArray();
            out.add(new int[]{at.get(0).getAsInt(), at.get(1).getAsInt()});
        }
        return out;
    }

    private Plan() {}
}
