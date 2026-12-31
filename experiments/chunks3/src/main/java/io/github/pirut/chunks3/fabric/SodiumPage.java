package io.github.pirut.chunks3.fabric;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.client.FarSettings;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.EnumOptionBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** The distant land's page in Sodium's video settings. Only Sodium loads this class. */
public final class SodiumPage implements ConfigEntryPoint {
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Cubic.MOD_ID, path); }

    @Override public void registerConfigLate(ConfigBuilder builder) {
        builder.registerOwnModOptions().addPage(builder.createOptionPage().setName(Component.literal("Distant land"))
                .addOptionGroup(builder.createOptionGroup()
                        .addOption(builder.createIntegerOption(id("far_detail"))
                                .setName(Component.literal("Detail"))
                                .setTooltip(Component.literal("How far out distant land keeps its finer blocks. More looks sharper and costs frame rate; less is faster. New land comes in over a while."))
                                .setImpact(OptionImpact.HIGH)
                                .setRange(FarSettings.LEAST, FarSettings.MOST, FarSettings.STEP)
                                .setDefaultValue(FarSettings.USUAL)
                                .setValueFormatter(percent -> Component.literal(percent + "%"))
                                .setBinding(FarSettings::detail, FarSettings::detail)
                                .setStorageHandler(FarSettings::save))
                        .addOption(builder.createEnumOption(id("far_zoom"), FarSettings.Zoom.class)
                                .setName(Component.literal("Sharpen when zoomed"))
                                .setTooltip(Component.literal("Looking through a spyglass or a zoom, the land in view gets finer, down to single blocks. Extra sharp goes a step further and takes longer to load."))
                                .setImpact(OptionImpact.LOW)
                                .setDefaultValue(FarSettings.Zoom.ON)
                                .setElementNameProvider(EnumOptionBuilder.nameProviderFrom(Component.literal("Off"), Component.literal("On"), Component.literal("Extra sharp")))
                                .setBinding(FarSettings::zoom, FarSettings::zoom)
                                .setStorageHandler(FarSettings::save))));
    }
}
