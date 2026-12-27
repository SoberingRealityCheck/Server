package io.github.mortuusars.envelope.util.component;

import net.minecraft.util.random.Weighted;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.network.chat.ComponentSerialization;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.Codec;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;

public record ComponentProvider(WeightedList<Component> list) {
    private static final Codec<Weighted<Component>> ENTRY_CODEC = RecordCodecBuilder.create(i -> i.group(
          ComponentSerialization.CODEC.optionalFieldOf("component", Component.empty()).forGetter(Weighted::value),
          ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("weight", 1).forGetter(Weighted::weight)
    ).apply(i, Weighted::new));

    public static final Codec<ComponentProvider> CODEC = ENTRY_CODEC.listOf()
          .xmap(entries -> new ComponentProvider(WeightedList.of(entries)), provider -> provider.list().unwrap());

    public static final ComponentProvider EMPTY = new ComponentProvider(WeightedList.of());

    public static ComponentProvider of(Component component) {
        return new ComponentProvider(WeightedList.of(component));
    }

    public Component get(RandomSource randomSource) {
        return list.getRandom(randomSource).orElse(CommonComponents.EMPTY);
    }
}
