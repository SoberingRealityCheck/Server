package dev.elysium.kitchen;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The ways to cook. seconds is how long one helping of a flavor lasts, extra the half hearts that the cooking itself adds,
 * least and most how many ingredients go in besides the vessel, makes how many come out.
 */
enum Method {
    STEW("Stew", 300, 2, 3, 5, 1, 1.6f), SKEWER("Skewer", 120, 2, 2, 3, 1, 1.2f), FLATBREAD("Flatbread", 180, 0, 2, 3, 1, 1.6f),
    TRAIL_CAKE("Trail Cake", 120, 2, 3, 5, 3, 0.8f), PRESERVE("Preserve", 300, 1, 2, 3, 1, 1.6f), TEA("Tea", 240, 0, 2, 3, 1, 1.2f);

    private static final List<String> ORDER = List.of("meat", "fish", "egg", "mushroom", "nut", "fruit", "vegetable", "starch", "other", "herb", "flower", "sweet");
    private static final int MOST_HALVES = 16, MOST_FLAVORS = 3;

    final String title;
    final int seconds, extra, least, most, makes;
    final float eating;

    Method(String title, int seconds, int extra, int least, int most, int makes, float eating) {
        this.title = title; this.seconds = seconds; this.extra = extra; this.least = least; this.most = most; this.makes = makes; this.eating = eating;
    }

    String id() { return name().toLowerCase(Locale.ROOT); }

    /** Whether these foods make this kind of dish. */
    boolean takes(List<Larder.Food> in) {
        if (in.size() < least || in.size() > most) return false;
        Set<String> kinds = in.stream().map(Larder.Food::kind).collect(Collectors.toSet());
        long distinct = in.stream().map(Larder.Food::key).distinct().count();
        return switch (this) {
            case STEW, SKEWER -> in.stream().anyMatch(Larder.Food::hearty) && (distinct > 1);
            case FLATBREAD -> distinct > 1;
            case TRAIL_CAKE -> kinds.contains("nut") && kinds.contains("fruit") && kinds.contains("sweet");
            case PRESERVE -> kinds.contains("fruit") && in.stream().allMatch(f -> Set.of("fruit", "vegetable", "herb", "flower", "nut").contains(f.kind()));
            case TEA -> distinct > 1 && in.stream().allMatch(f -> Set.of("fruit", "herb", "flower").contains(f.kind()));
        };
    }

    boolean drunk() { return this == TEA; }

    /** The dish itself: hearts are the sum of what went in, each flavor lasts by how much of it there is. */
    ItemStack make(List<Larder.Food> in, Signature signature) {
        List<Larder.Food> sorted = new ArrayList<>(in);
        sorted.sort(Comparator.<Larder.Food>comparingInt(f -> ORDER.indexOf(f.kind())).thenComparing(Larder.Food::key));
        int halves = sorted.stream().mapToInt(Larder.Food::halves).sum();
        // A skewer leaves the fire as one piece, a batch of cakes is shared out, and steeping takes only some of the good.
        halves = switch (this) { case TRAIL_CAKE -> halves / 2; case TEA -> halves / 2; case FLATBREAD -> halves + 4; default -> halves; } + extra + (signature != null ? 2 : 0);
        halves = Math.clamp(halves, 1, MOST_HALVES);

        Map<Flavor, Integer> flavors = new EnumMap<>(Flavor.class);
        for (Larder.Food f : sorted) if (f.flavor() != null) flavors.merge(f.flavor(), 1, Integer::sum);
        List<ConsumeEffect> effects = new ArrayList<>(List.of(Flavor.heal(halves)));
        List<Component> lines = new ArrayList<>(List.of(Flavor.hearts(halves)));
        flavors.entrySet().stream().sorted(Map.Entry.<Flavor, Integer>comparingByValue().reversed()).limit(MOST_FLAVORS).forEach(e -> {
            int n = e.getValue();
            boolean strong = n >= 3 && e.getKey().strong;
            // Matcha gives a second level half the time, and no dish of its own making more than ten minutes.
            float lasts = seconds * e.getKey().share() * (strong ? 0.5f : 1 + 0.5f * (n - 1)) * (signature != null ? 1.5f : 1);
            int time = Math.min(600, Math.round(lasts / 5) * 5);
            effects.add(e.getKey().give(strong ? 1 : 0, time));
            lines.add(e.getKey().label(strong ? 1 : 0, time));
        });
        Set<String> words = new LinkedHashSet<>(), named = new LinkedHashSet<>();
        for (Larder.Food f : sorted) {
            words.add(f.word());
            if (!f.kind().equals("sweet")) named.add(f.word());
        }
        lines.add(Component.literal(String.join(", ", words).toLowerCase(Locale.ROOT)).withStyle(Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withItalic(true)));

        ItemStack out = new ItemStack(ElysiumKitchen.DISHES.get(this), makes);
        out.set(DataComponents.ITEM_NAME, Component.literal(signature != null ? signature.name() : name(new ArrayList<>(named))));
        out.set(DataComponents.LORE, new ItemLore(lines));
        out.set(DataComponents.CONSUMABLE, new Consumable(eating, drunk() ? ItemUseAnimation.DRINK : ItemUseAnimation.EAT, drunk() ? sound(SoundEvents.GENERIC_DRINK) : sound(SoundEvents.GENERIC_EAT), !drunk(), effects));
        out.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), tints(sorted)));
        return out;
    }

    /** "Venison and Juniper Stew". With more in the pot, only the first two are named. */
    private String name(List<String> words) {
        if (words.isEmpty()) return title;
        String tail = this == FLATBREAD ? " on " + title : " " + title;
        return words.getFirst() + (words.size() > 1 ? " and " + words.get(1) : "") + tail;
    }

    /** Three colors for the picture: the body of the dish, its largest piece, and the rest strewn over it. */
    private static List<Integer> tints(List<Larder.Food> in) {
        Map<String, Integer> colors = new LinkedHashMap<>();
        for (Larder.Food f : in) if (!f.kind().equals("sweet")) colors.putIfAbsent(f.key(), f.tint());
        List<Integer> c = new ArrayList<>(colors.values());
        if (c.isEmpty()) c.add(0xc89a5a);
        int r = 0, g = 0, b = 0;
        for (int t : c) { r += t >> 16 & 255; g += t >> 8 & 255; b += t & 255; }
        int n = c.size();
        // A mix of many colors goes muddy, so it is brought up to the light of a single one.
        float light = Math.max(1, 200f / Math.max(1, Math.max(r, Math.max(g, b)) / n));
        r = Math.min(255, Math.round(r * light / n)); g = Math.min(255, Math.round(g * light / n)); b = Math.min(255, Math.round(b * light / n));
        return List.of(0xff000000 | r << 16 | g << 8 | b, 0xff000000 | c.getFirst(), 0xff000000 | c.getLast());
    }

    private static Holder<SoundEvent> sound(Object s) {
        if (s instanceof SoundEvent e) return BuiltInRegistries.SOUND_EVENT.wrapAsHolder(e);
        @SuppressWarnings("unchecked") Holder<SoundEvent> h = (Holder<SoundEvent>) s;
        return h;
    }
}
