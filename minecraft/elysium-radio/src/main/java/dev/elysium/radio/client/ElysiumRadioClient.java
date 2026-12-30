package dev.elysium.radio.client;

import com.mojang.serialization.MapCodec;
import com.zurrtum.create.client.AllBlockEntityBehaviours;
import com.zurrtum.create.client.foundation.blockEntity.behaviour.audio.KineticAudioBehaviour;
import com.zurrtum.create.client.foundation.blockEntity.behaviour.tooltip.KineticTooltipBehaviour;
import dev.elysium.radio.ElysiumRadio;
import dev.elysium.radio.Meter;
import dev.elysium.radio.WalkieTalkie;
import dev.elysium.radio.mixin.ConditionsAccessor;
import dev.elysium.radio.mixin.RangesAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class ElysiumRadioClient implements ClientModInitializer {
    /** Holding the button. Read by voice chat's microphone thread. */
    public static volatile boolean talking;
    private static volatile int bars;
    private static volatile boolean hearing;

    /** Model property elysium_radio:needle: 0 to 4, or 0 when switched off. */
    public record Needle() implements RangeSelectItemModelProperty {
        static final MapCodec<Needle> CODEC = MapCodec.unit(new Needle());
        @Override public float get(ItemStack stack, ClientLevel level, ItemOwner owner, int seed) { return WalkieTalkie.channel(stack) == WalkieTalkie.OFF ? 0 : bars; }
        @Override public MapCodec<Needle> type() { return CODEC; }
    }

    /** Model property elysium_radio:glowing: the tube lights while a voice goes out or comes in. */
    public record Glowing() implements ConditionalItemModelProperty {
        static final MapCodec<Glowing> CODEC = MapCodec.unit(new Glowing());
        @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity holder, int seed, ItemDisplayContext context) {
            return WalkieTalkie.channel(stack) != WalkieTalkie.OFF && (holder != null && holder.isUsingItem() && holder.getUseItem() == stack
                    || hearing && (holder == null || holder == net.minecraft.client.Minecraft.getInstance().player));
        }
        @Override public MapCodec<Glowing> type() { return CODEC; }
    }

    @Override public void onInitializeClient() {
        RangesAccessor.mapper().put(ElysiumRadio.id("needle"), Needle.CODEC);
        ConditionsAccessor.mapper().put(ElysiumRadio.id("glowing"), Glowing.CODEC);
        BlockEntityRendererRegistry.register(ElysiumRadio.TRANSMITTER_ENTITY, TransmitterRenderer::new);
        AllBlockEntityBehaviours.add(ElysiumRadio.TRANSMITTER_ENTITY, KineticAudioBehaviour::new, KineticTooltipBehaviour::new);
        ClientPlayNetworking.registerGlobalReceiver(Meter.TYPE, (meter, context) -> { bars = meter.bars(); hearing = meter.hearing(); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { bars = 0; hearing = false; talking = false; });
        ClientTickEvents.END_CLIENT_TICK.register(client -> talking = client.player != null && client.player.isUsingItem() && client.player.getUseItem().is(ElysiumRadio.WALKIE_TALKIE));
    }
}
