package dev.elysium.combat.client;

import dev.elysium.combat.ElysiumCombat;
import dev.elysium.combat.Jab;
import dev.elysium.combat.Spears;
import dev.elysium.combat.VaultSeenPayload;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import dev.elysium.combat.Sweep;
import dev.elysium.combat.SweepSeenPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

public final class ElysiumCombatClient implements ClientModInitializer {
    private static final DecimalFormat NUMBER = new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

    @Override
    public void onInitializeClient() {
        ClientTickEvents.START_CLIENT_TICK.register(Vaulting::start);
        ClientTickEvents.END_CLIENT_TICK.register(Sweeping::tick);
        ClientTickEvents.END_CLIENT_TICK.register(c -> ((QueuedJab) c).elysium$tickJab());
        ClientPlayNetworking.registerGlobalReceiver(VaultSeenPayload.TYPE, (payload, context) -> Vaulting.seen(payload));
        ClientPlayNetworking.registerGlobalReceiver(SweepSeenPayload.TYPE, (payload, context) -> Sweeping.begin(payload.player()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Sweep.forgetClient());
        // a small arrow over the crosshair while jumping would be a vault
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, ElysiumCombat.id("vault"), (g, delta) -> {
            if (Vaulting.ready() && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
                g.blitSprite(RenderPipelines.CROSSHAIR, ElysiumCombat.id("hud/vault"), (g.guiWidth() - 9) / 2, g.guiHeight() / 2 - 15, 9, 5);
            }
        });
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> { if (Spears.is(stack)) describe(stack, lines); });
    }

    /** Matcha writes a spear's figures into its lore: show what a jab does now, and name its moves. */
    private static void describe(ItemStack stack, List<Component> lines) {
        Jab.Stats jab = Jab.of(stack);
        lines.replaceAll(line -> figures(line, jab));
        Component use = Component.keybind("key.use"), jump = Component.keybind("key.jump");
        if (Spears.halberd(stack)) lines.add(Component.translatable("tooltip.elysium_combat.sweep", Component.keybind("key.sneak"), Component.keybind("key.attack")).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.elysium_combat.vault", use, jump).withStyle(ChatFormatting.GRAY));
    }

    private static Component figures(Component line, Jab.Stats jab) {
        MutableComponent now = null;
        if (line.getContents() instanceof TranslatableContents t) {
            String text = t.toString();
            if (t.getKey().equals("desc.kleispack.attack_damage")) now = Component.translatable(t.getKey(), NUMBER.format(jab.damage()));
            else if (t.getKey().equals("desc.kleispack.cooldown")) now = Component.translatable(t.getKey(), NUMBER.format(jab.speed()));
            else if (t.getKey().startsWith("attribute.modifier.equals.") && text.contains("attribute.name.attack_damage"))
                now = Component.translatable(t.getKey(), NUMBER.format(jab.damage()), t.getArgs()[1]);
            else if (t.getKey().startsWith("attribute.modifier.equals.") && text.contains("attribute.name.attack_speed"))
                now = Component.translatable(t.getKey(), NUMBER.format(jab.speed()), t.getArgs()[1]);
        }
        MutableComponent out = now != null ? now : MutableComponent.create(line.getContents());
        out.setStyle(line.getStyle());
        for (Component part : line.getSiblings()) out.append(figures(part, jab));
        return out;
    }
}
