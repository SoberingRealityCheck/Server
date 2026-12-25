package folk.sisby.antique_atlas.util;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Collects quads that share a texture and submits them as one GUI element.
 * The GUI renderer compares each new element with the ones before it, so one element per tile is too slow for a full map.
 */
public class DrawBatcher implements AutoCloseable {
	private static final int STRIDE = 9; // x, y, width, height, u, v, region width, region height, argb

	protected final GuiGraphicsExtractor context;
	protected final Identifier texture;
	protected final float textureWidth;
	protected final float textureHeight;
	protected final IntArrayList quads = new IntArrayList();
	protected int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;

	public DrawBatcher(GuiGraphicsExtractor context, Identifier texture, int textureWidth, int textureHeight) {
		this.context = context;
		this.texture = texture;
		this.textureWidth = textureWidth;
		this.textureHeight = textureHeight;
	}

	public void add(int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight, int argb) {
		int[] quad = {x, y, width, height, u, v, regionWidth, regionHeight, argb};
		quads.addElements(quads.size(), quad);
		minX = Math.min(minX, x);
		minY = Math.min(minY, y);
		maxX = Math.max(maxX, x + width);
		maxY = Math.max(maxY, y + height);
	}

	@Override
	public void close() {
		if (quads.isEmpty()) return;
		AbstractTexture loaded = Minecraft.getInstance().getTextureManager().getTexture(texture);
		Matrix3x2f pose = new Matrix3x2f(context.pose());
		ScreenRectangle scissor = context.scissorStack.peek();
		ScreenRectangle bounds = new ScreenRectangle(minX, minY, maxX - minX, maxY - minY).transformMaxBounds(pose);
		if (scissor != null) bounds = scissor.intersection(bounds);
		context.guiRenderState.addGuiElement(new Quads(TextureSetup.singleTexture(loaded.getTextureView(), loaded.getSampler()), pose, quads.toIntArray(), textureWidth, textureHeight, scissor, bounds));
	}

	private record Quads(TextureSetup textureSetup, Matrix3x2fc pose, int[] data, float textureWidth, float textureHeight, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public void buildVertices(VertexConsumer vertices) {
			for (int i = 0; i < data.length; i += STRIDE) {
				int x1 = data[i], y1 = data[i + 1], x2 = x1 + data[i + 2], y2 = y1 + data[i + 3], argb = data[i + 8];
				float u1 = data[i + 4] / textureWidth, u2 = (data[i + 4] + data[i + 6]) / textureWidth;
				float v1 = data[i + 5] / textureHeight, v2 = (data[i + 5] + data[i + 7]) / textureHeight;
				vertices.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(argb);
				vertices.addVertexWith2DPose(pose, x1, y2).setUv(u1, v2).setColor(argb);
				vertices.addVertexWith2DPose(pose, x2, y2).setUv(u2, v2).setColor(argb);
				vertices.addVertexWith2DPose(pose, x2, y1).setUv(u2, v1).setColor(argb);
			}
		}
	}
}
