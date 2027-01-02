package dev.elysium.walkers.client.ponder;

import com.zurrtum.create.client.ponder.api.registration.PonderPlugin;
import com.zurrtum.create.client.ponder.api.registration.PonderSceneRegistrationHelper;
import com.zurrtum.create.client.ponder.api.registration.PonderTagRegistrationHelper;
import com.zurrtum.create.client.ponder.foundation.PonderIndex;
import dev.elysium.walkers.ElysiumWalkers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ItemLike;

/** Our pages in Create's Ponder. Only touched when Create is there. The words are repeated in the language file: test/ponder.py writes them. */
public final class WalkersPonder implements PonderPlugin {
    private static final Identifier WALKERS = ElysiumWalkers.id("walkers");

    public static void register() { PonderIndex.addPlugin(new WalkersPonder()); }

    @Override public String getModId() { return ElysiumWalkers.id("x").getNamespace(); }

    private static Identifier key(ItemLike i) { return BuiltInRegistries.ITEM.getKey(i.asItem()); }

    @Override public void registerScenes(PonderSceneRegistrationHelper<Identifier> ids) {
        PonderSceneRegistrationHelper<ItemLike> all = ids.withKeyFunction(WalkersPonder::key);
        all.forComponents(ElysiumWalkers.CONNECTOR).addStoryBoard("strider", Scenes::building, WALKERS).addStoryBoard("signals", Scenes::signals);
        all.forComponents(ElysiumWalkers.JOINT).addStoryBoard("bench", Scenes::modes, WALKERS).addStoryBoard("shapes", Scenes::shapes).addStoryBoard("strider", Scenes::building);
        all.forComponents(ElysiumWalkers.FEET[0], ElysiumWalkers.FEET[1], ElysiumWalkers.FEET[2], ElysiumWalkers.FEET[3]).addStoryBoard("goat", Scenes::feet, WALKERS).addStoryBoard("strider", Scenes::building);
        all.forComponents(ElysiumWalkers.CONTROLS).addStoryBoard("crow", Scenes::piloting, WALKERS).addStoryBoard("digger", Scenes::byHand);
        all.forComponents(ElysiumWalkers.POSITIONER).addStoryBoard("crane", Scenes::posing, WALKERS);
        all.forComponents(ElysiumWalkers.REMOTE).addStoryBoard("beetle", Scenes::remote, WALKERS);
        all.forComponents(ElysiumWalkers.WIRE_MOUNT, ElysiumWalkers.CORD).addStoryBoard("lamp", Scenes::cord, WALKERS);
        all.forComponents(ElysiumWalkers.AMETHYST_LINK, ElysiumWalkers.TUNING_FORK).addStoryBoard("turret", Scenes::amethyst, WALKERS);
    }

    @Override public void registerTags(PonderTagRegistrationHelper<Identifier> ids) {
        PonderTagRegistrationHelper<ItemLike> all = ids.withKeyFunction(WalkersPonder::key);
        all.registerTag(WALKERS).addToIndex().item(ElysiumWalkers.CONNECTOR).title("Walkers").description("Parts for machines that walk on legs of your own making").register();
        all.addToTag(WALKERS).add(ElysiumWalkers.CONNECTOR).add(ElysiumWalkers.JOINT).add(ElysiumWalkers.FEET[0]).add(ElysiumWalkers.FEET[1]).add(ElysiumWalkers.FEET[2]).add(ElysiumWalkers.FEET[3])
                .add(ElysiumWalkers.CONTROLS).add(ElysiumWalkers.POSITIONER).add(ElysiumWalkers.REMOTE).add(ElysiumWalkers.WIRE_MOUNT).add(ElysiumWalkers.CORD).add(ElysiumWalkers.AMETHYST_LINK).add(ElysiumWalkers.TUNING_FORK);
    }
}
