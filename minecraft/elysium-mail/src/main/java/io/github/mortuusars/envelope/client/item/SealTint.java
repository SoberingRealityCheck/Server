package io.github.mortuusars.envelope.client.item;

import com.mojang.serialization.MapCodec;
import io.github.mortuusars.envelope.world.item.SealedItem;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The color of the seal on a closed letter or package. */
public record SealTint() implements ItemTintSource {
    public static final MapCodec<SealTint> MAP_CODEC = MapCodec.unit(new SealTint());

    @Override
    public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
        return SealedItem.Client.getSealOverlayColor(stack, 1) | 0xFF000000;
    }

    @Override
    public MapCodec<SealTint> type() {
        return MAP_CODEC;
    }
}
