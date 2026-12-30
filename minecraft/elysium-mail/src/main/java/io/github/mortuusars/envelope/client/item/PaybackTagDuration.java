package io.github.mortuusars.envelope.client.item;

import com.mojang.serialization.MapCodec;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.PaybackDuration;
import io.github.mortuusars.envelope.world.item.component.PaybackRequest;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Item model property: 0 for a short payback time, 1 for medium, 2 for long. */
public record PaybackTagDuration() implements RangeSelectItemModelProperty {
    public static final MapCodec<PaybackTagDuration> MAP_CODEC = MapCodec.unit(new PaybackTagDuration());

    @Override
    public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
        PaybackRequest request = stack.get(Envelope.DataComponents.PAYBACK_TAG_CONTENTS);
        return (request != null ? request.duration() : PaybackDuration.MEDIUM).ordinal();
    }

    @Override
    public MapCodec<PaybackTagDuration> type() {
        return MAP_CODEC;
    }
}
