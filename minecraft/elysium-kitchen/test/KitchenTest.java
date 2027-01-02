import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

import java.util.ArrayList;
import java.util.List;

/** For elysium-moments/test/run.py: --with this file, then `call KitchenTest cook|eat|fire|give|book|held ...`. */
public class KitchenTest {
    static ItemStack stack(String id) {
        if (id.equals("water")) {
            ItemStack w = new ItemStack(net.minecraft.world.item.Items.POTION);
            w.set(DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.WATER));
            return w;
        }
        Identifier name = Identifier.parse(id);
        if (name.getNamespace().equals("matcha")) {                       // a Matcha item that only its model tells apart
            ItemStack m = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:green_dye")));
            m.set(DataComponents.ITEM_MODEL, name);
            return m;
        }
        Item item = BuiltInRegistries.ITEM.getOptional(name).orElse(null);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    static String tell(ItemStack s) {
        StringBuilder out = new StringBuilder(s.getCount() + "x " + s.getHoverName().getString() + " [" + s.getItem() + "]");
        for (var line : s.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) out.append(" | ").append(line.getString().replace("\ue030", "<3").replace("\ue032", "<half"));
        return out.toString();
    }

    public static Object run(ServerPlayer p, String rest) {
        ServerLevel level = p.level();
        var recipes = level.getServer().getRecipeManager();
        String[] a = rest.split("\\s+");
        List<String> ids = List.of(a).subList(1, a.length);
        switch (a[0]) {
            case "cook" -> {                                              // cook ITEM ...: on a crafting table, and over the fire if it is a skewer
                List<ItemStack> in = new ArrayList<>();
                for (String id : ids) { ItemStack s = stack(id); if (s.isEmpty()) return "NO ITEM " + id; in.add(s); }
                while (in.size() < 9) in.add(ItemStack.EMPTY);
                CraftingInput grid = CraftingInput.of(3, 3, in);
                var r = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElse(null);
                if (r == null) return rest + " = nothing";
                ItemStack out = r.value().assemble(grid);
                String by = r.id().identifier().toString(), raw = "";
                if (out.getItem().toString().equals("elysium_kitchen:raw_skewer")) {
                    raw = tell(out) + " -> ";
                    var fire = new SingleRecipeInput(out);
                    out = recipes.getRecipeFor(RecipeType.CAMPFIRE_COOKING, fire, level).map(f -> f.value().assemble(fire)).orElse(ItemStack.EMPTY);
                }
                p.getInventory().add(out.copy());
                return rest + " = " + raw + tell(out) + " by " + by + ", leaves " + r.value().getRemainingItems(grid).stream().filter(i -> !i.isEmpty()).toList();
            }
            case "eat" -> {                                               // eat SLOT: what it does to a poisoned player, and what is left
                p.removeAllEffects();
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 999));
                ItemStack s = p.getInventory().getItem(Integer.parseInt(a[1])).copy();
                String what = tell(s);
                return what + ": left " + s.finishUsingItem(level, p) + ", " + p.getActiveEffects().stream().map(e -> e.getDescriptionId() + " " + (e.getAmplifier() + 1) + " " + e.getDuration()).toList();
            }
            case "give" -> { for (String id : ids) p.getInventory().add(stack(id)); return rest; }
            case "label" -> { StringBuilder out = new StringBuilder(); for (String id : ids) out.append("\n    ").append(tell(stack(id))); return out; }
            case "table" -> {                                             // opens a crafting table with the recipe book beside it
                level.setBlock(p.blockPosition().below(), net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
                p.getRecipeBook().getBookSettings().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, true);
                p.getRecipeBook().sendInitialRecipeBook(p);
                var at = net.minecraft.world.inventory.ContainerLevelAccess.create(level, p.blockPosition().below());
                p.openMenu(new net.minecraft.world.SimpleMenuProvider((i, inv, who) -> new net.minecraft.world.inventory.CraftingMenu(i, inv, at), net.minecraft.network.chat.Component.literal("Crafting")));
                return "ok";
            }
            case "fire" -> {                                              // fire on|look: a raw skewer from slot 0 on a lit campfire and in a furnace
                var camp = p.blockPosition().east(2); var oven = p.blockPosition().west(2);
                if (ids.contains("on")) {
                    level.setBlock(camp, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState(), 3);
                    level.setBlock(oven, net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState(), 3);
                    ItemStack raw = p.getInventory().getItem(0);
                    ((net.minecraft.world.level.block.entity.CampfireBlockEntity) level.getBlockEntity(camp)).placeFood(level, p, raw.copy());
                    var f = (net.minecraft.world.level.block.entity.FurnaceBlockEntity) level.getBlockEntity(oven);
                    f.setItem(0, raw.copyWithCount(1)); f.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL));
                    return tell(raw) + " on " + camp + " and " + oven;
                }
                var f = (net.minecraft.world.level.block.entity.FurnaceBlockEntity) level.getBlockEntity(oven);
                return "furnace " + tell(f.getItem(2)) + "; beside the fire " + level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(6)).stream().map(e -> tell(e.getItem())).toList();
            }
            case "raw" -> {                                               // raw ITEM ...: the raw skewer itself
                List<ItemStack> in = new ArrayList<>();
                for (String id : ids) in.add(stack(id));
                while (in.size() < 9) in.add(ItemStack.EMPTY);
                CraftingInput grid = CraftingInput.of(3, 3, in);
                p.getInventory().setItem(0, recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow().value().assemble(grid));
                return tell(p.getInventory().getItem(0));
            }
            case "pantry" -> {                                            // every food that isn't listed but goes into a dish by its own hearts
                try {
                    Class<?> larder = Class.forName("dev.elysium.kitchen.Larder");
                    var of = larder.getDeclaredMethod("of", ItemStack.class);
                    var table = larder.getDeclaredField("TABLE");
                    of.setAccessible(true); table.setAccessible(true);
                    var listed = ((java.util.Map<?, ?>) table.get(null)).keySet();
                    var all = new java.util.TreeSet<String>();
                    List<ItemStack> stacks = new ArrayList<>();
                    for (Item i : BuiltInRegistries.ITEM) stacks.add(new ItemStack(i));
                    for (var r : recipes.getRecipes()) for (var d : r.value().display())
                        if (d.result() instanceof net.minecraft.world.item.crafting.display.SlotDisplay.ItemStackSlotDisplay s) stacks.add(s.stack().create());
                    for (ItemStack s : stacks) {
                        Object food = of.invoke(null, s);
                        if (food != null && food.toString().contains("kind=other")) all.add(food.toString().replace("Food[key=", "").replace("kind=other, ", "").replaceAll(", tint.*", ""));
                    }
                    return ids.isEmpty() ? listed.size() + " listed; others: " + String.join("; ", all) : all.stream().filter(s -> ids.stream().anyMatch(s::contains)).toList();
                } catch (ReflectiveOperationException e) { return e.toString(); }
            }
            case "learn" -> {                                             // learn SPECIES ...: writes them into the Field Guide
                var to = (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) p;
                var progress = to.getAttachedOrCreate(dev.elysium.guide.ElysiumGuide.PROGRESS);
                for (String id : ids) progress = progress.withSpecies(id, 429);
                to.setAttached(dev.elysium.guide.ElysiumGuide.PROGRESS, progress);
                return ids;
            }
            case "chapter" -> {                                           // chapter ECO PERCENT [back]: records its entries, last ones first with back, up to that share
                int eco = Integer.parseInt(ids.getFirst()), upTo = Integer.parseInt(ids.get(1));
                var to = (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) p;
                var progress = to.getAttachedOrCreate(dev.elysium.guide.ElysiumGuide.PROGRESS);
                if (!progress.regions().contains(eco)) progress = progress.withRegion(eco);
                var chapter = dev.elysium.guide.Guide.CHAPTERS.get(eco);
                int added = 0;
                var all = ids.size() > 2 ? chapter.species().reversed() : chapter.species();
                for (var s : all) {
                    if (chapter.percent(progress) >= upTo) break;
                    if (progress.species().containsKey(s.id())) continue;
                    progress = progress.withSpecies(s.id(), eco);
                    added++;
                }
                to.setAttached(dev.elysium.guide.ElysiumGuide.PROGRESS, progress);
                return added + " recorded, " + chapter.percent(progress) + "% with " + progress.species().size() + " of " + chapter.species().size();
            }
            case "restart" -> {                                           // as after a restart: nothing is remembered of who was taught what
                try {
                    var forget = Class.forName("dev.elysium.kitchen.Lessons").getDeclaredMethod("forget");
                    forget.setAccessible(true);
                    forget.invoke(null);
                } catch (ReflectiveOperationException e) { return e.toString(); }
                return "ok";
            }
            case "spawns" -> {                                            // what biomes with TEXT in their id can spawn
                StringBuilder out = new StringBuilder();
                level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).listElements().filter(b -> ids.stream().anyMatch(b.getRegisteredName()::contains)).forEach(b -> {
                    out.append("\n  ").append(b.getRegisteredName()).append(":");
                    for (var c : net.minecraft.world.entity.MobCategory.values()) if (c != net.minecraft.world.entity.MobCategory.MONSTER)
                        for (var s : b.value().getMobSettings().getMobs(c).unwrap()) out.append(" ").append(BuiltInRegistries.ENTITY_TYPE.getKey(s.value().type())).append("=").append(s.weight());
                });
                return out;
            }
            case "clear" -> { p.getInventory().clearContent(); return "ok"; }
            case "book" -> {                                              // which of our recipes the player's book shows
                List<String> shown = new ArrayList<>();
                int all = 0;
                for (var r : recipes.getRecipes()) if (r.id().identifier().getPath().startsWith("zz_kitchen/") || r.id().identifier().getPath().equals("flour_from_wild_grain")) {
                    all++;
                    if (p.getRecipeBook().contains(r.id())) shown.add(r.id().identifier().getPath().replace("zz_kitchen/", ""));
                }
                return shown.size() + " of " + all + ": " + shown;
            }
            case "loot" -> {                                              // loot ENTITY N
                var type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(a[1]));
                var sum = new java.util.TreeMap<String, Integer>();
                for (int i = 0; i < Integer.parseInt(a[2]); i++) {
                    var e = (net.minecraft.world.entity.LivingEntity) type.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    e.setPos(p.position());
                    var table = level.getServer().reloadableRegistries().getLootTable(e.getLootTable().orElseThrow());
                    var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level).withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, e)
                            .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, e.position())
                            .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(p))
                            .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY);
                    table.getRandomItems(params, s -> sum.merge(s.getItem().toString(), s.getCount(), Integer::sum));
                }
                return rest + " " + sum;
            }
            default -> { return "?"; }
        }
    }
}
