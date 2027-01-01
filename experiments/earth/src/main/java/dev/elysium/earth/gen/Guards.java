package dev.elysium.earth.gen;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;

/** What the guards of a kingdom's ruins wear and carry, and the trial spawners that send them. */
final class Guards {
    /** Slots with the piece worn in each. */
    static final String[][] PARTS = {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}};

    /** The marks of a kingdom: the dye of its cloth, its trim, and the banner its captains carry, as pattern and color in turn. */
    record Colors(int dye, String metal, String pattern, String banner, String... signs) {
        /** The color of the flag at a place on it, from -1 to 1 across and from 0 at the top to 1 at the foot, as near as whole blocks allow. */
        String dyed(double u, double v) {
            String now = banner;
            double w = 2 * v - 1, side = Math.abs(u);
            for (int i = 0; i + 1 < signs.length; i += 2) if (switch (signs[i]) {
                case "circle", "skull", "flow" -> Math.hypot(u, 2.6 * w) < 0.75;
                case "rhombus" -> side + 1.4 * Math.abs(w) < 0.8;
                case "border" -> side > 0.75 || v < 0.06;
                case "stripe_center" -> side < 0.25;
                case "stripe_top" -> v < 0.2;
                case "stripe_bottom" -> v > 0.7;
                case "half_horizontal_bottom" -> v > 0.5;
                case "gradient_up" -> v > 0.65;
                case "triangle_bottom" -> v > 0.6 + 0.4 * side;
                case "triangles_bottom" -> v > 0.85 - 0.15 * Math.cos(2 * Math.PI * u);
                case "triangles_top" -> v < 0.12 + 0.1 * Math.cos(2 * Math.PI * u);
                case "cross" -> Math.abs(side - Math.abs(w)) < 0.2;
                case "stripe_downright" -> Math.abs(u - w) < 0.25;
                case "stripe_downleft" -> Math.abs(u + w) < 0.25;
                case "bricks" -> Math.floorMod((int) (v * 14), 3) == 0;
                default -> false;
            }) now = signs[i + 1];
            return now;
        }
    }
    /** One sort that a spawner may send. */
    record Post(CompoundTag who, int weight) {}

    private Guards() {}

    static CompoundTag item(String name) {
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:" + name);
        item.putInt("count", 1);
        return item;
    }

    /** A piece in the kingdom's colors. Matcha's own metals are vanilla's pieces that look different when worn. */
    static CompoundTag armor(Colors of, String set, String[] part, String look) {
        CompoundTag item = item(set + "_" + part[1]), more = new CompoundTag(), trim = new CompoundTag();
        more.putInt("minecraft:dyed_color", of.dye);
        trim.putString("material", "minecraft:" + of.metal); trim.putString("pattern", "minecraft:" + of.pattern);
        more.put("minecraft:trim", trim);
        if (look != null) { CompoundTag worn = new CompoundTag(); worn.putString("slot", part[0]); worn.putString("asset_id", look); more.put("minecraft:equippable", worn); }
        item.put("components", more);
        return item;
    }

    static ListTag signs(Colors of) {
        ListTag signs = new ListTag();
        for (int k = 0; k < of.signs.length; k += 2) { CompoundTag sign = new CompoundTag(); sign.putString("pattern", "minecraft:" + of.signs[k]); sign.putString("color", of.signs[k + 1]); signs.add(sign); }
        return signs;
    }
    static CompoundTag banner(Colors of) {
        CompoundTag item = item(of.banner + "_banner"), more = new CompoundTag();
        more.put("minecraft:banner_patterns", signs(of));
        item.put("components", more);
        return item;
    }

    /** The kingdom's flag on a pole. @param turn sixteenths of a turn */
    static void flag(Masonry pile, int x, int y, int z, int pole, Colors of, int turn) {
        for (int k = 0; k < pole; k++) pile.put(x, y + k, z, Blocks.SPRUCE_FENCE.defaultBlockState());
        pile.put(x, y + pole, z, Ruin.named(of.banner + "_banner").setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ROTATION_16, turn & 15));
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:banner");
        tag.put("patterns", signs(of));
        pile.tag(x, y + pole, z, tag);
    }

    /** Someone who leads an animal: two beings, the second on the first's lead. */
    static void led(Masonry pile, net.minecraft.util.RandomSource r, int[] at, int[] beside, int y, CompoundTag keeper, String animal) {
        int[] id = {r.nextInt(), r.nextInt(), r.nextInt(), r.nextInt()};
        CompoundTag pet = new CompoundTag(), held = new CompoundTag();
        keeper.putIntArray("UUID", id);
        keeper.putBoolean("PersistenceRequired", true);
        held.putIntArray("UUID", id);
        pet.putString("id", animal);
        pet.put("leash", held);
        pet.putBoolean("PersistenceRequired", true);
        pile.live(at[0], y, at[1], keeper);
        pile.live(beside[0], y, beside[1], pet);
    }
    /** @param build scale, how firmly it stands, and speed; or null for an ordinary one */
    static void strong(CompoundTag one, float health, double[] build) {
        ListTag all = new ListTag();
        all.add(attribute("max_health", health));
        if (build != null) { all.add(attribute("scale", build[0])); all.add(attribute("knockback_resistance", build[1])); all.add(attribute("movement_speed", build[2])); }
        one.put("attributes", all);
        one.putFloat("Health", health);
    }
    private static CompoundTag attribute(String of, double base) {
        CompoundTag a = new CompoundTag();
        a.putString("id", "minecraft:" + of);
        a.putDouble("base", base);
        return a;
    }

    /** Has a trial spawner send these in place of its own. */
    static void send(CompoundTag tag, List<Post> posts) {
        ListTag choices = new ListTag();
        for (Post p : posts) {
            CompoundTag choice = new CompoundTag(), data = new CompoundTag();
            data.put("entity", p.who);
            choice.putInt("weight", p.weight);
            choice.put("data", data);
            choices.add(choice);
        }
        for (String config : new String[]{"normal_config", "ominous_config"}) tag.getCompoundOrEmpty(config).put("spawn_potentials", choices.copy());
    }

    static void spawner(Masonry pile, int[] at, int y, int all, int atOnce, String kind, List<Post> posts) {
        CompoundTag tag = dev.elysium.atlas.site.StationSpawners.tag(kind, all, atOnce, "elysium_atlas:spawners/gate");
        tag.putString("id", "minecraft:trial_spawner");
        send(tag, posts);
        pile.put(at[0], y, at[1], Blocks.TRIAL_SPAWNER.defaultBlockState());
        pile.tag(at[0], y, at[1], tag);
    }
}
