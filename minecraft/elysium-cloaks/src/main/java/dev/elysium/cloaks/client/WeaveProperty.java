package dev.elysium.cloaks.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.elysium.cloaks.CloakItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Picks an icon by the pattern that the dye gives the worn piece. */
public record WeaveProperty() implements SelectItemModelProperty<String> {
    public static final Type<WeaveProperty, String> TYPE = Type.create(MapCodec.unit(new WeaveProperty()), Codec.STRING);

    @Override
    public String get(ItemStack stack, ClientLevel level, LivingEntity owner, int seed, ItemDisplayContext context) {
        return stack.getItem() instanceof CloakItem item ? Pattern.of(item.color(stack), item.cut.undyed).name().toLowerCase(Locale.ROOT) : null;
    }

    @Override
    public Codec<String> valueCodec() { return Codec.STRING; }

    @Override
    public Type<WeaveProperty, String> type() { return TYPE; }
}
