package dev.elysium.grass;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ElysiumGrass implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("elysium_grass");
    static Settings settings;

    @Override
    @SuppressWarnings("unchecked")
    public void onInitializeClient() {
        settings = Settings.load();
        ModelLoadingPlugin.register(plugin -> GrassModel.forgetTop());
        ModelLoadingPlugin.register(plugin -> plugin.modifyBlockModelAfterBake().register((model, context) -> {
            if (Sway.moves(context.state())) return new Sway(model, context.state(), frosted(context), tall(context));
            if (Blossom.is(context.state())) return new Blossom(model);
            if (context.state().getBlock() instanceof LeavesBlock) {
                Material.Baked[] fans = new Material.Baked[4];
                for (int i = 0; i < fans.length; i++) fans[i] = sprite(context, "twigs_" + i);
                return new Twigs(model, context.state(), fans);
            }
            if (Moss.is(context.state())) return new Moss(model, context.state(), vanilla(context, "snow"));
            if (settings.density <= 0F || !context.state().is(Blocks.GRASS_BLOCK) || context.state().getValue(BlockStateProperties.SNOWY)) return model;
            return grass(model, context);
        }));
        // around The Roads More Travelled's own model of its worn block, which picks among its textures and must do so first
        ModelLoadingPlugin.register(plugin -> plugin.modifyBlockModelAfterBake().register(ModelModifier.WRAP_LAST_PHASE, (model, context) ->
                settings.density <= 0F || !Worn.is(context.state()) || context.state().getValue(BlockStateProperties.SNOWY) ? model : grass(model, context)));
        ClientCommandRegistrationCallback.EVENT.register((commands, context) -> commands.register(ClientCommands.literal("grass").executes(c -> {
            settings.on = !settings.on;
            settings.save();
            c.getSource().getClient().levelExtractor.allChanged();
            Rings.redraw();
            // the 1:1 world works out its far land's colours afresh
            if (FabricLoader.getInstance().getObjectShare().get("elysium:far_colours") instanceof Runnable far) far.run();
            c.getSource().sendFeedback(Component.literal(settings.on ? "Tall grass is on" : "Tall grass is off"));
            return 1;
        })));
        // the camera is settled by then, and no render pass is open yet
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            Wind.update();
            WindBuffer.upload();
        });
        // Chunks3 draws the land past the loaded cubes itself, and asks what colour a field is
        if (settings.density > 0F) FabricLoader.getInstance().getObjectShare().put("chunks3:far_tint", (Function<Object[], Integer>) ask ->
                GrassModel.farTint((BlockState) ask[0], (Holder<Biome>) ask[1], (Integer) ask[2]));
        // and, where blossom is over or a path is only half worn, which block to draw instead
        FabricLoader.getInstance().getObjectShare().put("chunks3:far_state", (BiFunction<BlockState, Holder<Biome>, BlockState>) (state, biome) -> Blossom.far(Worn.far(state), biome));
        // and whether a crown is bare here now, or in leaf and so drawn as usual
        FabricLoader.getInstance().getObjectShare().put("chunks3:near_model", (BiFunction<BlockStateModel, Holder<Biome>, BlockStateModel>) Twigs::near);
        // and how much of the sky is seen through it
        FabricLoader.getInstance().getObjectShare().put("chunks3:sky_through", (BiFunction<BlockState, Holder<Biome>, Float>) Twigs::bare);
        // Tufts belong to the grass block, and cast no shadow under Illuminate. Chunks3 then need not draw them for one.
        FabricLoader.getInstance().getObjectShare().put("chunks3:no_shadow", (Predicate<BlockState>) state -> !settings.shadows && Worn.ground(state));
        if (settings.density > 0F) ClientTickEvents.END_CLIENT_TICK.register(Rings::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Loose::tick);
    }

    private static BlockStateModel grass(BlockStateModel model, ModelModifier.AfterBakeBlock.Context context) {
        Material.Baked[] blades = new Material.Baked[4], tufts = new Material.Baked[4];
        for (int i = 0; i < blades.length; i++) {
            blades[i] = sprite(context, "blades_" + i);
            tufts[i] = sprite(context, "tuft_" + i);
        }
        Loose.sprites = new Material.Baked[] {sprite(context, "loose_0"), sprite(context, "loose_1")};
        return new GrassModel(model, blades, tufts, sprite(context, "thatch"), sprite(context, "stems"),
                vanilla(context, "snow"), vanilla(context, "grass_block_snow"));
    }

    private static List<Drift.Frosted> frosted(ModelModifier.AfterBakeBlock.Context context) {
        var materials = context.baker().materials();
        return Drift.FROSTED.getOrDefault(Bloom.name(context.state().getBlock()), Map.of()).entrySet().stream()
                .map(e -> new Drift.Frosted(materials.get(new Material(Identifier.parse(e.getKey())), () -> "elysium_grass").sprite(),
                        materials.get(new Material(Identifier.parse(e.getValue())), () -> "elysium_grass").sprite())).toList();
    }

    private static Material.Baked[] tall(ModelModifier.AfterBakeBlock.Context context) {
        // tags such as the flowers' are not known yet while models are baked, so for any plant of two blocks
        if (!context.state().hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return null;
        List<Material.Baked> all = new ArrayList<>();
        for (String kind : Tall.KINDS) for (int i = 0; i < 2; i++) for (String half : List.of("top", "bottom")) all.add(sprite(context, "tall_" + kind + "_" + i + "_" + half));
        return all.toArray(Material.Baked[]::new);
    }

    private static Material.Baked vanilla(ModelModifier.AfterBakeBlock.Context context, String name) {
        return context.baker().materials().get(new Material(Identifier.withDefaultNamespace("block/" + name)), () -> "elysium_grass");
    }

    private static Material.Baked sprite(ModelModifier.AfterBakeBlock.Context context, String name) {
        return context.baker().materials().get(new Material(Identifier.fromNamespaceAndPath("elysium_grass", "block/" + name)), () -> "elysium_grass");
    }
}
