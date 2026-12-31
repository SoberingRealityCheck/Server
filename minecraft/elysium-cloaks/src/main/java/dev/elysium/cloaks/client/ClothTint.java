package dev.elysium.cloaks.client;

import com.mojang.serialization.MapCodec;
import dev.elysium.cloaks.CloakItem;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

/** The cloth of an icon: its dye as faded as on the worn piece, and a little paler, since an icon is shaded darker. */
public record ClothTint() implements ItemTintSource {
    public static final MapCodec<ClothTint> CODEC = MapCodec.unit(new ClothTint());

    @Override
    public int calculate(ItemStack stack, ClientLevel level, LivingEntity owner) {
        int color = stack.getItem() instanceof CloakItem item ? item.color(stack) : DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR);
        return 0xFF000000 | Weave.mix(Weave.faded(color), 0xFFFFFF, 0.24F);
    }

    @Override
    public MapCodec<ClothTint> type() { return CODEC; }
}
