package folk.sisby.antique_atlas.gui;

import folk.sisby.antique_atlas.AntiqueAtlas;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class TextBookmarkButton extends BookmarkButton {
	public static final Identifier RULER_TEXTURE_RIGHT = AntiqueAtlas.id("textures/gui/ruler_right.png");
	public static final int SHORT_WIDTH = 20;
	protected Component label;

	public TextBookmarkButton(Component title, Component label) {
		super(RULER_TEXTURE_RIGHT, title, null, null, null, 32, 32, false, false);
		this.clickSound = null;
		this.label = label;
	}

	public void setLabel(Component label) {
		this.label = label;
	}

	@Override
	public void renderTooltip(GuiGraphicsExtractor context, int mouseX, int mouseY, float partialTick, boolean mouseOver) {
		boolean isExtended = mouseOver || isSelected();
		float scale = Math.min(1, (SHORT_WIDTH - 2F) / font.width(label)); // "512m" is wider than the tab
		context.pose().pushMatrix();
		context.pose().translate(getGuiX() + (SHORT_WIDTH - font.width(label) * scale) / 2 + (isExtended ? 3 : 0), getGuiY() + 9 - 4 * scale);
		context.pose().scale(scale, scale);
		context.text(font, label, 0, 0, 0xFF000000, false);
		context.pose().popMatrix();
		if (!label.getString().equals("1c")) super.renderTooltip(context, mouseX, mouseY, partialTick, mouseOver);
	}
}
