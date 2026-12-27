package io.github.mortuusars.envelope.client.gui.screen;

import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.Config;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.mortaar.client.Minecrft;
import io.github.mortuusars.envelope.network.packet.serverbound.ServerboundItemClosedPacket;
import io.github.mortuusars.envelope.world.item.LetterItem;
import io.github.mortuusars.envelope.world.item.component.LetterContent;
import io.github.mortuusars.mortaar.util.ItemAndStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class LetterViewScreen extends Screen {
    public static final Identifier REGULAR_TEXTURE = Envelope.resource("textures/gui/letter.png");
    public static final Identifier TATTERED_TEXTURE = Envelope.resource("textures/gui/letter_tattered.png");
    public static final Identifier TATTERED_OVERLAY = Envelope.resource("textures/gui/letter_tattered_overlay.png");
    public static final Identifier SERVICE_TEXTURE = Envelope.resource("textures/gui/letter_service.png");

    protected final ItemAndStack<LetterItem> letter;
    protected final @Nullable InteractionHand hand;
    protected final boolean isTattered;
    protected final boolean isService;

    protected int imageWidth, imageHeight, leftPos, topPos;
    protected int maxTextWidth;
    protected int maxTextHeight;
    protected int maxTextLines;

    protected List<FormattedCharSequence> lines;

    public LetterViewScreen(ItemStack letter, @Nullable InteractionHand hand) {
        super(Component.empty());
        this.letter = new ItemAndStack<>(letter);
        this.hand = hand;
        this.isTattered = letter.is(Envelope.Items.TATTERED_LETTER.get());
        this.isService = letter.is(Envelope.Items.SERVICE_LETTER.get());
    }

    @Override
    public boolean isPauseScreen() {
        return Config.Server.LETTER_PAUSE.get();
    }

    @Override
    protected void init() {
        imageWidth = 176;
        imageHeight = 192;
        leftPos = (width - imageWidth) / 2;
        topPos = (height - imageHeight) / 2;
        maxTextWidth = 142;
        maxTextHeight = 144;
        maxTextLines = maxTextHeight / font.lineHeight;
        createLines(letter.getOrDefault(Envelope.DataComponents.LETTER_CONTENT, LetterContent.EMPTY).text());
    }

    protected void createLines(Component text) {
        lines = font.split(text, maxTextWidth);
        if (lines.size() > maxTextLines) {
            lines = new ArrayList<>(lines);
            int lastLineIndex = maxTextLines - 1;
            FormattedCharSequence ellipsis = CommonComponents.ELLIPSIS.getVisualOrderText();
            lines.set(lastLineIndex, FormattedCharSequence.composite(lines.get(lastLineIndex), ellipsis));
            lines.set(lastLineIndex + 1, FormattedCharSequence.composite(ellipsis, lines.get(lastLineIndex + 1)));
        }
    }

    // -- Render

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);

        final int x = leftPos + 17;
        final int y = topPos + 21;
        int textColor = isService ? 0xFF8A4F3C : 0xFF7B593D;

        for (int i = 0; i < Math.min(lines.size(), maxTextLines); i++) {
            guiGraphics.text(font, lines.get(i), x, y + i * font.lineHeight, textColor, false);
        }

        if (isTattered) {
            guiGraphics.pose().pushMatrix();
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, TATTERED_OVERLAY, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
            guiGraphics.pose().popMatrix();
        }

        @Nullable Style style = getComponentStyleAt(mouseX, mouseY);
        if (style != null && style.getHoverEvent() != null) {
            hoverEffect(guiGraphics, style, mouseX, mouseY);
        } else {
            if (lines.size() > maxTextLines
                  && mouseX >= x && mouseX < x + maxTextWidth
                  && mouseY >= y && mouseY < y + maxTextHeight) {
                List<FormattedCharSequence> leftovers = lines.stream().skip(maxTextLines).toList();
                guiGraphics.setTooltipForNextFrame(font, leftovers, mouseX, mouseY);
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.extractTransparentBackground(guiGraphics);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, getBackgroundTexture(), leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    public Identifier getBackgroundTexture() {
        if (isService) return SERVICE_TEXTURE;
        return isTattered ? TATTERED_TEXTURE : REGULAR_TEXTURE;
    }

    private void hoverEffect(GuiGraphicsExtractor guiGraphics, Style style, int mouseX, int mouseY) {
        switch (style.getHoverEvent()) {
            case HoverEvent.ShowItem(ItemStackTemplate item) -> guiGraphics.setTooltipForNextFrame(font, item.create(), mouseX, mouseY);
            case HoverEvent.ShowText(Component text) ->
                  guiGraphics.setTooltipForNextFrame(font, font.split(text, Math.max(guiGraphics.guiWidth() / 2, 200)), mouseX, mouseY);
            case null, default -> { }
        }
    }

    private @Nullable Style styleAt(FormattedCharSequence line, int x) {
        float[] width = {0};
        Style[] found = {null};
        line.accept((position, style, codepoint) -> {
            width[0] += font.width(FormattedCharSequence.codepoint(codepoint, style));
            if (x >= width[0]) return true;
            found[0] = style;
            return false;
        });
        return found[0];
    }

    @Nullable
    public Style getComponentStyleAt(double mouseX, double mouseY) {
        if (lines.isEmpty()
              || mouseX < leftPos + 17 || mouseX >= leftPos + 17 + maxTextWidth
              || mouseY < topPos + 21 || mouseY >= topPos + 21 + maxTextHeight) {
            return null;
        }

        int x = (int) mouseX - (leftPos + 17);
        int y = (int) mouseY - (topPos + 21);

        int linesCount = Math.min(lines.size(), maxTextLines);
        if (y < font.lineHeight * linesCount + linesCount) {
            int clickedLine = y / font.lineHeight;
            if (clickedLine >= 0 && clickedLine < lines.size()) {
                FormattedCharSequence text = lines.get(clickedLine);
                return styleAt(text, x);
            }

            return null;
        }

        return null;
    }

    @Override
    public void onClose() {
        super.onClose();
        if (hand != null) {
            int slot = this.hand == InteractionHand.MAIN_HAND ? Minecrft.player().getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
            new ServerboundItemClosedPacket(slot).sendToServer();
        }
    }

    // -- Input

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (Minecraft.getInstance().options.keyInventory.matches(event)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y();
        int button = event.button();
        if (button == 0) {
            @Nullable Style style = getComponentStyleAt(x, y);
            if (handleComponentClicked(style)) {
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    public boolean handleComponentClicked(@Nullable Style style) {
        if (style == null) {
            return false;
        }

        @Nullable ClickEvent clickEvent = style.getClickEvent();
        if (clickEvent == null) {
            return false;
        }

        if (clickEvent instanceof ClickEvent.RunCommand(String command)) {
            onClose();
            clickCommandAction(Minecrft.player(), command, null);
        } else {
            defaultHandleGameClickEvent(clickEvent, minecraft, this);
        }
        return true;
    }
}
