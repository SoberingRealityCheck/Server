package dev.elysium.kitchen;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.consume_effects.RemoveStatusEffectsConsumeEffect;

import java.util.List;

/**
 * The one thing an ingredient is good for, in Matcha's words and colors. A dish stretches it from seconds to minutes. "strong"
 * is set for the effects whose second level Matcha itself uses in its food; the others only ever last longer.
 */
enum Flavor {
    REGENERATION(MobEffects.REGENERATION, 0xe85e8f, true), HASTE(MobEffects.HASTE, 0xffff55, true), STRENGTH(MobEffects.STRENGTH, 0xe65f33, true),
    SPEED(MobEffects.SPEED, 0x37cafb, true), HEALTH_BOOST(MobEffects.HEALTH_BOOST, 0xaaaaaa, true), ABSORPTION(MobEffects.ABSORPTION, 0x55ffff, false),
    RESISTANCE(MobEffects.RESISTANCE, 0x5555ff, false), FIRE_RESISTANCE(MobEffects.FIRE_RESISTANCE, 0xffaa00, false),
    NIGHT_VISION(MobEffects.NIGHT_VISION, 0x55ff55, false), WATER_BREATHING(MobEffects.WATER_BREATHING, 0x7ec9e7, false),
    CONDUIT_POWER(MobEffects.CONDUIT_POWER, 0x7ec9e7, false), JUMP_BOOST(MobEffects.JUMP_BOOST, 0xa5e04f, false),
    SLOW_FALLING(MobEffects.SLOW_FALLING, 0xf3e6c8, false), LUCK(MobEffects.LUCK, 0x00aa00, false), INVISIBILITY(MobEffects.INVISIBILITY, 0x92b7ce, false),
    CLEANSE(null, 0xaaaaaa, false), POISON(MobEffects.POISON, 0x48a53b, false), WEAKNESS(MobEffects.WEAKNESS, 0xb6a09a, false);

    /** Matcha's tag matcha:harmful, as far as food, animals and swamps give it. */
    private static final List<Holder<MobEffect>> HARMFUL = List.of(MobEffects.POISON, MobEffects.WEAKNESS, MobEffects.SLOWNESS, MobEffects.MINING_FATIGUE,
            MobEffects.NAUSEA, MobEffects.BLINDNESS, MobEffects.DARKNESS, MobEffects.WITHER, MobEffects.INFESTED, MobEffects.OOZING, MobEffects.WEAVING);

    final Holder<MobEffect> effect;
    final int color;
    final boolean strong;

    Flavor(Holder<MobEffect> effect, int color, boolean strong) { this.effect = effect; this.color = color; this.strong = strong; }

    /** The flavor of a food made by anyone, or null. Matcha heals by Regeneration III, which is not a flavor. */
    static Flavor of(ConsumeEffect e) {
        if (e instanceof RemoveStatusEffectsConsumeEffect) return CLEANSE;
        if (e instanceof ApplyStatusEffectsConsumeEffect a)
            for (MobEffectInstance i : a.effects())
                for (Flavor f : values())
                    if (f.effect != null && f.effect.equals(i.getEffect()) && !(f == REGENERATION && i.getAmplifier() >= 2)) return f;
        return null;
    }

    /** Matcha is sparing with healing over time (a minute from a jar) and spare hearts (three). */
    float share() { return switch (this) { case REGENERATION, POISON, WEAKNESS -> 0.2f; case ABSORPTION -> 0.4f; case HEALTH_BOOST -> 0.6f; default -> 1; }; }

    /** What it is called on an ingredient. */
    Component title() {
        return line(Component.translatable("tooltip.elysium_kitchen.flavor", this == CLEANSE ? Component.translatable("tooltip.elysium_kitchen.cleansing") : effect.value().getDisplayName()), color);
    }

    ConsumeEffect give(int level, int seconds) {
        if (this == CLEANSE) return new RemoveStatusEffectsConsumeEffect(HolderSet.direct(HARMFUL));
        return new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(effect, seconds * 20, level, false, false, true)));
    }

    Component label(int level, int seconds) {
        String time = String.format("%d:%02d", seconds / 60, seconds % 60);
        if (this == CLEANSE) return line(Component.translatable("desc.kleispack.cleanses_maleffect"), color);
        if (this == HEALTH_BOOST || this == ABSORPTION) return line(Component.literal("\ue030\ue030".repeat(level + 1) + " (" + time + ")"), color);
        return line(Component.translatable("effect.kleispack." + name().toLowerCase(java.util.Locale.ROOT) + (level > 0 ? "_2" : ""), time), color);
    }

    /** Matcha's healing: half a heart every 12 ticks. */
    static ConsumeEffect heal(int halves) {
        return new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.REGENERATION, halves * 12, 2, false, false, false)));
    }

    static Component hearts(int halves) { return line(Component.literal("\ue030".repeat(halves / 2) + "\ue032".repeat(halves % 2)), 0xff5555); }

    static Component line(MutableComponent text, int color) { return text.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)).withItalic(false)); }
}
