package io.github.mortuusars.envelope.client.gui.tooltip;

import io.github.mortuusars.envelope.EnvelopeClient;
import io.github.mortuusars.mortaar.client.Minecrft;
import io.github.mortuusars.envelope.world.item.component.seal.SealSymbol;
import io.github.mortuusars.envelope.world.item.component.seal.ShadingPalette;
import io.github.mortuusars.mortaar.resources.Resource;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceKey;
import io.github.mortuusars.envelope.util.compat.EitherHolder;

import java.util.Optional;

public class SealDieTooltipComponent implements ClientTooltipComponent {
    protected final SealSymbol symbol;

    public SealDieTooltipComponent(SealSymbol symbol) {
        this.symbol = symbol;
    }

    public SealDieTooltipComponent(Optional<EitherHolder<SealSymbol>> symbolHolder) {
        this(getSymbol(symbolHolder));
    }

    private static SealSymbol getSymbol(Optional<EitherHolder<SealSymbol>> symbolHolder) {
        return symbolHolder
              .flatMap(eitherHolder -> eitherHolder.unwrap(Minecrft.registryAccess()))
              .orElseGet(() -> {
                  ResourceKey<SealSymbol> key = SealSymbol.firstCharOrDefault(Minecrft.player());
                  return Resource.getOrThrow(key, Minecrft.registryAccess());
              })
              .value();
    }

    @Override
    public int getWidth(Font font) {
        return 31;
    }

    @Override
    public int getHeight(Font font) {
        return 31;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor guiGraphics) {
        EnvelopeClient.getSealRenderer().renderDie(symbol, ShadingPalette.IRON_DIE, guiGraphics, x - 1, y - 1);
    }
}
