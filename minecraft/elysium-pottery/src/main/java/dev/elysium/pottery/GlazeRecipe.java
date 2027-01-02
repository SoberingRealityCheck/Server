package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import dev.elysium.pottery.clay.Glaze;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** A bowl, and up to eight of anything that melts or colours. */
public final class GlazeRecipe extends CustomRecipe {
    private static final GlazeRecipe ONE = new GlazeRecipe();
    public static final RecipeSerializer<GlazeRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(ONE), StreamCodec.unit(ONE));

    private static List<ItemStack> materials(CraftingInput in) {
        int bowls = 0;
        for (ItemStack s : in.items()) { if (s.is(Items.BOWL)) bowls++; else if (!s.isEmpty() && !Glazing.material(s)) return List.of(); }
        return bowls == 1 ? in.items().stream().filter(s -> !s.isEmpty() && !s.is(Items.BOWL)).toList() : List.of();
    }
    @Override public boolean matches(CraftingInput in, Level level) { return in.ingredientCount() >= 2 && !materials(in).isEmpty(); }
    @Override public ItemStack assemble(CraftingInput in) { return bowl(Glazing.mix(materials(in))); }

    public static ItemStack bowl(Glaze g) {
        ItemStack out = new ItemStack(ElysiumPottery.GLAZE_ITEM);
        out.set(ElysiumPottery.GLAZE, g);
        out.set(DataComponents.DYED_COLOR, new DyedItemColor(Glazing.color(g)));
        return out;
    }
    @Override public RecipeSerializer<GlazeRecipe> getSerializer() { return SERIALIZER; }
}
