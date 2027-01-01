package dev.elysium.kitchen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** What a player has tasted, by the larder's words. An ingredient shows its flavor only to whoever has eaten it, alone or in a dish. */
public final class Palate {
    private static AttachmentType<List<String>> TASTED;

    static void load() {
        TASTED = AttachmentRegistry.create(ElysiumKitchen.id("tasted"), b -> b.persistent(Codec.STRING.listOf()).copyOnDeath()
                .syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).cast(), AttachmentSyncPredicate.targetOnly()));
    }

    public static void taste(ServerPlayer player, ItemStack eaten) {
        List<String> known = ((AttachmentTarget) player).getAttachedOrElse(TASTED, List.of()), now = new ArrayList<>(known);
        for (String word : Larder.tastes(eaten)) if (!now.contains(word)) now.add(word);
        if (now.size() > known.size()) ((AttachmentTarget) player).setAttached(TASTED, List.copyOf(now));
    }

    /** The mark of an ingredient's flavor, or null if its label has it already or the player doesn't know it yet. */
    public static Component mark(Player player, ItemStack stack) {
        Flavor flavor = player == null ? null : Larder.untold(stack);
        return flavor != null && ((AttachmentTarget) player).getAttachedOrElse(TASTED, List.of()).containsAll(Larder.tastes(stack)) ? flavor.mark() : null;
    }

    private Palate() {}
}
