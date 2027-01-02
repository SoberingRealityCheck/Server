package dev.elysium.guide;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
    static AttachmentType<Learned> LEARNED;

    @Override
    public void onInitialize() {
        Guide.load();
        Study.load();
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id("guidebook"));
        Registry.register(BuiltInRegistries.ITEM, key, new GuidebookItem(new Item.Properties().setId(key).stacksTo(1)));
        PROGRESS = AttachmentRegistry.create(id("progress"), b -> b.persistent(Progress.CODEC).copyOnDeath()
                .initializer(Progress::fresh).syncWith(Progress.STREAM, AttachmentSyncPredicate.targetOnly()));
        WELCOMED = AttachmentRegistry.create(id("welcomed"), b -> b.persistent(Codec.STRING.listOf()).copyOnDeath());
        LEARNED = AttachmentRegistry.create(id("learned"), b -> b.persistent(Learned.CODEC).copyOnDeath());
        PayloadTypeRegistry.clientboundPlay().registerLarge(Net.Pages.TYPE, Net.Pages.CODEC, 8 << 20);
        PayloadTypeRegistry.serverboundPlay().register(Net.Read.TYPE, Net.Read.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Net.Glimpse.TYPE, Net.Glimpse.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Focus.TYPE, Net.Focus.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Captured.TYPE, Net.Captured.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Here.TYPE, Net.Here.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Net.Welcome.TYPE, Net.Welcome.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(Recorder::tick);
        ServerTickEvents.END_SERVER_TICK.register(Apprentice::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(Workshop::load);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> { Workshop.load(server); Apprentice.reload(); });
        ServerPlayNetworking.registerGlobalReceiver(Net.Read.TYPE, (p, ctx) -> Apprentice.read(ctx.player()));
        ServerPlayNetworking.registerGlobalReceiver(Net.Glimpse.TYPE, (p, ctx) -> Recorder.glimpse(ctx.player(), p));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Locals.carry(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Recorder.forget(handler.getPlayer());
            Apprentice.forget(handler.getPlayer());
        });
        LOG.info("guidebook: {} chapters, {} animal skins", Guide.CHAPTERS.size(), Guide.SKINS.size());
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_guide", path); }
}
