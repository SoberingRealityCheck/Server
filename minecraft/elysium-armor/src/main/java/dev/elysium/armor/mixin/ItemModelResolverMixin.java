package dev.elysium.armor.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.armor.ItemLooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Armor icons in our colours, with their cloth in the item's dye. */
@Mixin(ItemModelResolver.class)
public abstract class ItemModelResolverMixin {
    @Shadow
    private ItemModel getItemModel(Identifier id) { throw new AssertionError(); }

    @ModifyExpressionValue(method = "appendItemLayers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;", ordinal = 0))
    private Object elysium$ours(Object model) { return model instanceof Identifier id ? ItemLooks.worn(id) : model; }

    @Inject(method = "appendItemLayers", at = @At("TAIL"))
    private void elysium$cloth(ItemStackRenderState out, ItemStack item, ItemDisplayContext context, Level level, ItemOwner owner, int seed, CallbackInfo ci) {
        if (!item.has(DataComponents.DYED_COLOR)) return;
        Identifier model = item.get(DataComponents.ITEM_MODEL), cloth = model == null ? null : ItemLooks.cloth(model);
        if (cloth != null) getItemModel(cloth).update(out, item, (ItemModelResolver) (Object) this, context, level instanceof ClientLevel c ? c : null, owner, seed);
    }
}
