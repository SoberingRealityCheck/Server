package folk.sisby.antique_atlas.util;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

public class DrawUtil {
	public static void texture(GuiGraphicsExtractor context, Identifier texture, int x, int y, int u, int v, int width, int height, int textureWidth, int textureHeight) {
		texture(context, texture, x, y, u, v, width, height, textureWidth, textureHeight, 0xFFFFFFFF);
	}

	public static void texture(GuiGraphicsExtractor context, Identifier texture, int x, int y, int u, int v, int width, int height, int textureWidth, int textureHeight, int argb) {
		context.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight, argb);
	}

	public static void drawCenteredWithRotation(GuiGraphicsExtractor context, Identifier texture, double x, double y, float scale, int textureWidth, int textureHeight, float rotation, int argb) {
		context.pose().pushMatrix();
		context.pose().translate((float) x, (float) y);
		context.pose().scale(scale, scale);
		context.pose().rotate((float) Math.toRadians(180 + rotation));
		context.pose().translate(-textureWidth / 2f, -textureHeight / 2f);
		texture(context, texture, 0, 0, 0, 0, textureWidth, textureHeight, textureWidth, textureHeight, argb);
		context.pose().popMatrix();
	}

	public static void fill(GuiGraphicsExtractor context, int x1, int y1, int x2, int y2, float alpha, float[] color) {
		context.fill(x1, y1, x2, y2, ARGB.colorFromFloat(alpha, color[0], color[1], color[2]));
	}

	public static int tint(float[] color) {
		return color == null ? 0xFFFFFFFF : ARGB.colorFromFloat(1, color[0], color[1], color[2]);
	}
}
