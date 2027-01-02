package dev.elysium.mounts;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import dev.elysium.mounts.mixin.VillagerOffersAccessor;

import java.util.Optional;

import com.google.common.collect.ImmutableSet;

/** What a mount's shoes and saddle can be blessed with, and the ostler who sells it. The data files say the rest (tools/make.py). */
public final class Prayers {
    /** Horseshoes: a gallop takes half the wind; it runs over water for as long as it keeps moving. */
    public static final ResourceKey<Enchantment> LONG_WIND = key("long_wind"), WAVE_RIDER = key("wave_rider");
    /** Saddles: it hears the whistle from anywhere (Afar), trusts its rider sooner and is calmer; it tramples harder and fears nothing. A third, shelter, is data alone. */
    public static final ResourceKey<Enchantment> KINSHIP = key("kinship"), WARHORSE = key("warhorse");

    private Prayers() {}

    private static ResourceKey<Enchantment> key(String name) { return ResourceKey.create(Registries.ENCHANTMENT, ElysiumMounts.id(name)); }

    public static boolean has(AbstractHorse mount, ResourceKey<Enchantment> prayer) {
        var worn = mount.getItemBySlot(prayer == LONG_WIND || prayer == WAVE_RIDER ? EquipmentSlot.FEET : EquipmentSlot.SADDLE);
        if (worn.isEmpty() || !worn.isEnchanted()) return false;
        return mount.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(prayer).map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, worn) > 0).orElse(false);
    }

    /** The ostler works at a hay bale. */
    static void ostler() {
        var id = ElysiumMounts.id("ostler");
        PoiHelper.register(id, 1, 1, Blocks.HAY_BLOCK);
        ResourceKey<PoiType> bale = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, id);
        var trades = new Int2ObjectOpenHashMap<ResourceKey<TradeSet>>();
        for (int level = 1; level <= 5; level++) trades.put(level, ResourceKey.create(Registries.TRADE_SET, ElysiumMounts.id("ostler/level_" + level)));
        Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, id, new VillagerProfession(Component.translatable("entity.elysium_mounts.villager.ostler"),
                t -> t.is(bale), t -> t.is(bale), ImmutableSet.of(), ImmutableSet.of(), SoundEvents.HORSE_SADDLE.value(), trades));
    }

    /**
     * A villager keeps its offers as they were when it learned them, so a price changed in the data would never reach an ostler at work.
     * One that loads with an old price gets today's for the same goods. What was sold since it last restocked still counts.
     */
    static void reprice(Entity e, ServerLevel level) {
        if (!(e instanceof Villager v) || !v.getVillagerData().profession().is(ElysiumMounts.id("ostler"))) return;
        var offers = ((VillagerOffersAccessor) v).elysium_mounts$offers();
        if (offers == null || offers.isEmpty()) return;
        var context = new LootContext.Builder(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, v.position())
                .withParameter(LootContextParams.THIS_ENTITY, v).withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, Unit.INSTANCE)
                .create(LootContextParamSets.VILLAGER_TRADE)).create(Optional.empty());
        var sets = level.registryAccess().lookupOrThrow(Registries.TRADE_SET);
        for (var key : v.getVillagerData().profession().value().tradeSetsByLevel().values()) {
            var set = sets.getOptional(key);
            if (set.isEmpty()) continue;
            for (var trade : set.get().getTrades()) {
                MerchantOffer now = trade.value().getOffer(context);
                if (now != null) offers.replaceAll(old -> sameGoods(old, now) && !samePrice(old, now) ? new MerchantOffer(now.getItemCostA(), now.getItemCostB(),
                        now.getResult(), Math.min(old.getUses(), now.getMaxUses()), now.getMaxUses(), now.getXp(), now.getPriceMultiplier(), old.getDemand()) : old);
            }
        }
    }

    private static boolean sameGoods(MerchantOffer a, MerchantOffer b) {
        return a.getItemCostA().item().equals(b.getItemCostA().item()) && a.getItemCostB().map(ItemCost::item).equals(b.getItemCostB().map(ItemCost::item))
                && ItemStack.isSameItemSameComponents(a.getResult(), b.getResult());
    }

    private static boolean samePrice(MerchantOffer a, MerchantOffer b) {
        return a.getItemCostA().count() == b.getItemCostA().count() && a.getItemCostB().map(ItemCost::count).equals(b.getItemCostB().map(ItemCost::count))
                && a.getResult().getCount() == b.getResult().getCount();
    }
}
