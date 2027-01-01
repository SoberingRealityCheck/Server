package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;

/**
 * One of the after age's kingdoms: the stone it built with, its flag, and who of its people still stand guard. Whose land a place
 * is in is read from a coarse map (data/kingdoms.gz), and the edges of its cells are frayed so that no border runs straight.
 */
public final class Kingdom {
    private static final int CELL = 8000, WEST = -4_400_000, NORTH = -4_000_000, COLUMNS = 1125, ROWS = 1000;
    private static final byte[] MAP = map();
    private static final List<Kingdom> ALL = read();

    final String name;
    /** Whether its people are still there: its soldiers are nobody's enemies, and its cities are kept up. */
    final boolean lives;
    final GateHall.Stone[] stones;
    final Guards.Colors colors;
    private final JsonObject data;

    private Kingdom(String name, JsonObject data) {
        this.name = name; this.data = data; lives = data.has("lives");
        JsonArray of = data.getAsJsonArray("stone"), trim = data.getAsJsonArray("trim");
        stones = new GateHall.Stone[of.size()];
        for (int i = 0; i < stones.length; i++) {
            JsonObject s = of.get(i).getAsJsonObject();
            stones[i] = GateHall.Stone.of(s.get("wall").getAsString(), s.get("worn").getAsString(), s.get("rubble").getAsString(), s.get("trim").getAsString(), s.get("carved").getAsString(), s.get("beam").getAsString());
        }
        colors = new Guards.Colors(Integer.parseInt(data.get("dye").getAsString(), 16), trim.get(0).getAsString(), trim.get(1).getAsString(), data.get("banner").getAsString(),
                data.getAsJsonArray("signs").asList().stream().map(e -> e.getAsString()).toArray(String[]::new));
    }

    private static byte[] map() {
        try (var in = new GZIPInputStream(Kingdom.class.getResourceAsStream("/elysium_earth/kingdoms.gz"))) {
            byte[] all = in.readAllBytes();
            if (all.length != ROWS * COLUMNS) throw new IllegalStateException("the kingdoms' map has " + all.length + " cells");
            return all;
        } catch (IOException broken) { throw new UncheckedIOException(broken); }
    }
    private static List<Kingdom> read() {
        try (var in = new InputStreamReader(Kingdom.class.getResourceAsStream("/elysium_earth/kingdoms.json"), StandardCharsets.UTF_8)) {
            List<Kingdom> all = new ArrayList<>();
            JsonParser.parseReader(in).getAsJsonObject().getAsJsonObject("kingdoms").asMap().forEach((name, one) -> all.add(new Kingdom(name, one.getAsJsonObject())));
            return List.copyOf(all);
        } catch (IOException broken) { throw new UncheckedIOException(broken); }
    }

    static Kingdom named(String name) { return ALL.stream().filter(k -> k.name.equals(name)).findFirst().orElse(null); }

    /** Whose land it is, or null at sea and beyond the map. */
    static Kingdom at(Noise noise, int x, int z) { return of(noise, x, z, 0); }
    /** Who else laid claim to it, or null. */
    static Kingdom rival(Noise noise, int x, int z) { return of(noise, x, z, 4); }
    private static Kingdom of(Noise noise, int x, int z, int shift) {
        int i = Math.floorDiv((int) (x + 5000 * noise.at(x, z, 9000, 771)) - WEST, CELL), j = Math.floorDiv((int) (z + 5000 * noise.at(x, z, 9000, 772)) - NORTH, CELL);
        int who = i < 0 || j < 0 || i >= COLUMNS || j >= ROWS ? 0 : MAP[j * COLUMNS + i] >> shift & 15;
        return who == 0 || who > ALL.size() ? null : ALL.get(who - 1);
    }

    // Who still guards it ------------------------------------------------------------------------

    /** The game's own piece under each metal: as strong as its kind, never stronger than iron. */
    private static String piece(String metal) { return switch (metal) { case "steel", "iron" -> "iron"; case "hepatizon", "shakudo", "copper" -> "copper"; case "electrum" -> "golden"; default -> metal; }; }
    private static String look(String metal) { return switch (metal) { case "steel", "hepatizon", "shakudo", "electrum" -> "matcha:" + metal; default -> null; }; }

    private CompoundTag who(String post) {
        JsonObject of = data.getAsJsonObject(post), wear = of.getAsJsonObject("wear");
        CompoundTag one = new CompoundTag(), worn = new CompoundTag(), none = new CompoundTag();
        one.putString("id", "minecraft:" + of.get("kind").getAsString());
        for (String[] part : Guards.PARTS) if (wear.has(part[0])) {
            String metal = wear.get(part[0]).getAsString();
            worn.put(part[0], metal.equals("banner") ? Guards.banner(colors) : Guards.armor(colors, piece(metal), part, look(metal)));
        }
        worn.put("mainhand", Guards.item(of.get("hand").getAsString()));
        if (of.has("off")) worn.put("offhand", Guards.item(of.get("off").getAsString()));
        for (String slot : worn.keySet()) none.putFloat(slot, 0);
        one.put("equipment", worn);
        one.put("drop_chances", none);
        return one;
    }

    private List<Guards.Post> posts(boolean archers) { return List.of(new Guards.Post(who("fighter"), archers ? 2 : 5), new Guards.Post(who("archer"), archers ? 5 : 2), new Guards.Post(who("captain"), 1)); }
    /** Has a trial spawner send its guards. */
    public void send(CompoundTag spawner, boolean archers) { Guards.send(spawner, posts(archers)); }
    /** One of its stones, drawn by a number from 0 to 1: the walling; then worn, trim and rubble. */
    public net.minecraft.world.level.block.state.BlockState[][] stone(double roll) {
        GateHall.Stone s = stones[(int) (roll * stones.length)];
        return new net.minecraft.world.level.block.state.BlockState[][]{s.wall(), {s.worn(), s.trim(), s.rubble()}};
    }
    /** The color of its cloth. */
    public String cloth() { return colors.banner(); }

    /** Its guards in one of its cities. @param weights of the fighters, archers, captains and giants among them */
    void keepers(Masonry pile, int x, int y, int z, int all, int atOnce, int[] weights) {
        List<Guards.Post> posts = new ArrayList<>();
        String[] of = {"fighter", "archer", "captain", "fighter"};
        if (lives) { watch(pile, x, y, z, Math.max(1, Math.min(3, all / 2)), weights); return; }
        for (int k = 0; k < of.length; k++) if (weights[k] > 0) {
            CompoundTag one = who(of[k]);
            if (k == 3) Guards.strong(one, 60, new double[]{1.5, 0.6, 0.2});
            posts.add(new Guards.Post(one, weights[k]));
        }
        Guards.spawner(pile, new int[]{x, z}, y, all, atOnce, data.getAsJsonObject("fighter").get("kind").getAsString(), posts);
    }
    /** One of them who is there from the start, and stays. */
    CompoundTag standing(String post) {
        if (lives && Folk.soldiers()) return Folk.soldier(who(post).getCompoundOrEmpty("equipment"), FACES.getOrDefault(name, 0));
        CompoundTag one = who(post); one.putBoolean("PersistenceRequired", true); return one;
    }
    /** What its people look like, by the numbers of the soldiers' mod: plains, desert, savanna, swamp, jungle, taiga, snow. */
    private static final java.util.Map<String, Integer> FACES = java.util.Map.of("umrith", 0, "tealloch", 6, "kigume", 5);
    /** Its soldiers in one of its own cities, awake and friendly. */
    private void watch(Masonry pile, int x, int y, int z, int all, int[] weights) {
        if (!Folk.soldiers()) return;
        RandomSource r = RandomSource.create(x * 341873128712L ^ z * 132897987541L ^ y);
        int sum = weights[0] + weights[1] + weights[2];
        for (int n = 0; n < all; n++) {
            int k = sum == 0 ? 99 : r.nextInt(sum);
            pile.live(x, y, z, standing(k < weights[0] ? "fighter" : k < weights[0] + weights[1] ? "archer" : "captain"));
        }
    }
    /**
     * Who holds a ruin on its land. Where the kingdom lives on, that is raiders from next door: from whoever else claims the land,
     * or, where they live on too, from the fallen kingdom its data names.
     */
    static Kingdom holder(Kingdom whose, Kingdom rival) { return whose == null || !whose.lives ? whose : rival != null && !rival.lives ? rival : named(whose.data.get("raiders").getAsString()); }

    /** Its guards in place of the nameless dead. @param archers whether most of them shoot */
    void guards(Masonry pile, RandomSource r, int x, int y, int z, boolean archers) {
        int all = 4 + r.nextInt(4), atOnce = 2 + r.nextInt(2);
        Guards.spawner(pile, new int[]{x, z}, y, all, atOnce, data.getAsJsonObject("fighter").get("kind").getAsString(), posts(archers));
    }
}
