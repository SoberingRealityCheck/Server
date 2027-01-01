import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

/** For Stage's `call`: what the pictures cannot show. */
public final class Check {
    public static String run(ServerPlayer p, String what) {
        var level = p.level();
        var near = p.getBoundingBox().inflate(80);
        AbstractHorse h = level.getEntitiesOfClass(AbstractHorse.class, near, AbstractHorse::isTamed).stream().min(java.util.Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (what.startsWith("note ")) return "== " + what.substring(5);
        switch (what) {
            case "monsters": return level.getEntitiesOfClass(LivingEntity.class, near, e -> e instanceof net.minecraft.world.entity.monster.zombie.Husk).stream().map(e -> e.getType() + " " + e.getHealth() + String.format(" at %.1f %.1f, rider at %.1f %.1f", e.getX(), e.getZ(), p.getX(), p.getZ())).toList().toString();
            case "far": return h == null ? "no mount" : String.format("%.1f blocks away", h.distanceTo(p));
            case "save": {                               // a full bag, written out and read back into a second animal
                SlotAccess slot = h.getSlot(500 + 8);
                if (slot == null) return "FAIL no ninth slot";
                slot.set(new ItemStack(Items.DIAMOND, 7));
                ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) h).setAttached(dev.elysium.mounts.ElysiumMounts.TRUST, 0.4f);
                TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                h.saveWithoutId(out);
                AbstractHorse two = (AbstractHorse) h.getType().create(level, EntitySpawnReason.LOAD);
                two.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
                return "trust " + dev.elysium.mounts.ElysiumMounts.trust(two) + ", read back " + two.getSlot(500 + 8).get() + ", speed " + h.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) + ", wearing " + two.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET);
            }
            case "state": return dev.elysium.mounts.client.Rider.state() + String.format(" | at %.1f %.1f %.1f", p.getX(), p.getY(), p.getZ());
            case "dust": { var u = level.getBlockState(net.minecraft.core.BlockPos.containing(h.getX(), h.getY() - 0.2, h.getZ())); return u + " shovel " + u.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL) + " raining here " + level.isRainingAt(h.blockPosition()) + " client " + net.minecraft.client.Minecraft.getInstance().level.isRainingAt(h.blockPosition()) + " colour " + Integer.toHexString(u.getMapColor(level, h.blockPosition()).col) + " particles " + net.minecraft.client.Minecraft.getInstance().particleEngine.countParticles(); }
            case "where": return level.dimension().identifier() + " " + p.blockPosition().toShortString() + " riding " + p.getVehicle();
            case "floor": return "on " + level.getBlockState(net.minecraft.core.BlockPos.containing(h.getX(), h.getY() - 0.2, h.getZ())).getBlock() + String.format(" took %s", dev.elysium.mounts.client.Rider.state().replaceAll(".*(took .).*(clear \\S+ rough \\S+).*", "$1 $2"));
            case "riders": return p.level().players().stream().map(o -> o.getPlainTextName() + " on " + (o.getVehicle() == null ? "nothing" : o.getVehicle().getType().toShortString() + String.format(" trust %.3f at %.1f %.1f", dev.elysium.mounts.ElysiumMounts.trust((net.minecraft.world.entity.animal.equine.AbstractHorse) o.getVehicle()), o.getX(), o.getZ()))).toList().toString();
            case "strider": return p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Strider.class, p.getBoundingBox().inflate(40)).stream().map(e -> String.format("strider y %.3f on lava %b", e.getY(), e.onGround())).toList().toString();
            case "prayers": return prayers(p);
            case "tire": return dev.elysium.mounts.client.Rider.tire();
            case "trust": ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) h).setAttached(dev.elysium.mounts.ElysiumMounts.TRUST, 0.55f); return "trust 0.55";
            case "ostler": return ostler(p);
            case "offers": return offers(p);
            case "hurt": { float was = h.getHealth(); h.invulnerableTime = 0; h.hurtServer(level, level.damageSources().generic(), 10); return "10 harm took " + (was - h.getHealth()); }
            case "kill": h.kill(level); return "killed";
            case "dropped": return level.getEntitiesOfClass(ItemEntity.class, near).stream().map(e -> e.getItem().toString()).toList().toString();
        }
        return "?";
    }

    /** Every prayer: made at a crafting table from its recipe, and put on what it is for by an anvil, and not on the other. */
    private static String prayers(ServerPlayer p) {
        var level = p.level();
        var out = new StringBuilder();
        boolean free = p.getAbilities().instabuild;
        p.getAbilities().instabuild = false;                                                               // in creative an anvil joins anything
        for (String n : new String[]{"long_wind", "wave_rider", "kinship", "warhorse", "shelter"}) {
            var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, dev.elysium.mounts.ElysiumMounts.id("blessing/" + n));
            var recipe = (net.minecraft.world.item.crafting.ShapedRecipe) level.getServer().getRecipeManager().byKey(key).orElseThrow().value();
            var grid = new java.util.ArrayList<ItemStack>();
            for (var i : recipe.getIngredients()) grid.add(i.map(x -> new ItemStack(x.items().findFirst().orElseThrow())).orElse(ItemStack.EMPTY));
            var input = net.minecraft.world.item.crafting.CraftingInput.of(recipe.getWidth(), recipe.getHeight(), grid);
            var found = level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, level).orElseThrow();
            ItemStack made = found.value().assemble(input);
            out.append(n).append(": ").append(found.id().identifier()).append(" ").append(made.getHoverName().getString());
            for (var on : new net.minecraft.world.item.Item[]{Items.SADDLE, dev.elysium.mounts.ElysiumMounts.IRON_SHOES}) {
                var anvil = new net.minecraft.world.inventory.AnvilMenu(0, p.getInventory());
                anvil.getSlot(0).set(new ItemStack(on));
                anvil.getSlot(1).set(made.copy());
                anvil.createResult();
                out.append(" | ").append(on).append(" -> ").append(anvil.getSlot(2).getItem().getEnchantments().keySet().stream().map(e -> e.value().description().getString()).toList());
            }
            out.append("\n  ");
        }
        p.getAbilities().instabuild = free;
        return out.toString();
    }

    /** Every villager's offers as saved, and what a Hero of the Village gives for them at most. */
    private static String offers(ServerPlayer p) {
        var out = new StringBuilder();
        for (var v : p.level().getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class, p.getBoundingBox().inflate(40))) {
            var kept = ((dev.elysium.mounts.mixin.VillagerOffersAccessor) v).elysium_mounts$offers();
            out.append("\n  ").append(v.getName().getString()).append(" ").append(v.getVillagerData().profession().getRegisteredName()).append(" level ").append(v.getVillagerData().level()).append(" xp ").append(v.getVillagerXp());
            if (kept == null) { out.append(": none yet"); continue; }
            for (var o : kept) {
                int full = o.getCostA().getCount(), least = full - Math.max((int) Math.floor((0.3 + 0.0625 * 4) * full), 1);
                out.append("\n    ").append(o.getCostA()).append(" (hero ").append(Math.max(least, 1)).append(") + ").append(o.getCostB()).append(" -> ").append(o.getResult()).append(" used ").append(o.getUses()).append("/").append(o.getMaxUses());
            }
        }
        return out.toString();
    }

    private static String ostler(ServerPlayer p) {
        var v = p.level().getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class, p.getBoundingBox().inflate(40)).stream().findFirst().orElse(null);
        if (v == null) return "no villager";
        var out = new StringBuilder(v.getVillagerData().profession().getRegisteredName() + " " + v.getVillagerData().level());
        for (int l = 2; l <= 5; l++) {
            v.getOffers();
            v.setVillagerData(v.getVillagerData().withLevel(l));
            try { var m = net.minecraft.world.entity.npc.villager.Villager.class.getDeclaredMethod("updateTrades", net.minecraft.server.level.ServerLevel.class); m.setAccessible(true); m.invoke(v, p.level()); }
            catch (ReflectiveOperationException e) { return out + " " + e; }
        }
        for (var o : v.getOffers()) out.append("\n  ").append(o.getCostA()).append(" + ").append(o.getCostB()).append(" -> ").append(o.getResult()).append(" ").append(o.getResult().getHoverName().getString());
        return out.toString();
    }
}
