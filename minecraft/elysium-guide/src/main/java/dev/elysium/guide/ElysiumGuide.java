package dev.elysium.guide;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public final class ElysiumGuide implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("elysium_guide");
    public static AttachmentType<Progress> PROGRESS;
    /** The places each player has been told the name of, kept with the player on the server. */
    static AttachmentType<List<String>> WELCOMED;

    @Override
    public void onInitialize() {
        Guide.load();
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id("guidebook"));
        Registry.register(BuiltInRegistries.ITEM, key, new GuidebookItem(new Item.Properties().setId(key).stacksTo(1)));
        PROGRESS = AttachmentRegistry.create(id("progress"), b -> b.persistent(Progress.CODEC).copyOnDeath()
                .initializer(Progress::fresh).syncWith(Progress.STREAM, AttachmentSyncPredicate.targetOnly()));
        WELCOMED = AttachmentRegistry.create(id("welcomed"), b -> b.persistent(Codec.STRING.listOf()).copyOnDeath());
        PayloadTypeRegistry.clientboundPlay().register(Net.Focus.TYPE, Net.Focus.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Captured.TYPE, Net.Captured.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Here.TYPE, Net.Here.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Welcome.TYPE, Net.Welcome.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(Recorder::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Recorder.forget(handler.getPlayer()));
        LOG.info("guidebook: {} chapters, {} animal skins", Guide.CHAPTERS.size(), Guide.SKINS.size());
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_guide", path); }
}
