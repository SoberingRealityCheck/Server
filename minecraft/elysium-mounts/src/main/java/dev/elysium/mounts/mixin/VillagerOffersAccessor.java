package dev.elysium.mounts.mixin;

import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The offers as they are. Asking a villager with getOffers makes up new ones if it has none yet. */
@Mixin(AbstractVillager.class)
public interface VillagerOffersAccessor {
    @Accessor("offers") MerchantOffers elysium_mounts$offers();
}
