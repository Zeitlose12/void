package de.hysky.skyblocker.voidmod;

import java.util.Arrays;

import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;

import de.hysky.skyblocker.utils.render.state.gui.GuiCustomShapeRenderState;

/**
 * Demon: many plain rectangles (slot tiles) as one GUI element. Minecraft compares every new element with all the ones
 * before it, so hundreds of single tiles make the whole menu slow. Looks exactly like the same {@code fill} calls.
 */
public final class SlotTiles {
	private float[] points = new float[64 * 8];
	private int[] colors = new int[64 * 4];
	private int corners;
	private int x0 = Integer.MAX_VALUE;
	private int y0 = Integer.MAX_VALUE;
	private int x1 = Integer.MIN_VALUE;
	private int y1 = Integer.MIN_VALUE;

	public void fill(int left, int top, int right, int bottom, int color) {
		if (left >= right || top >= bottom) return;
		if (corners + 4 > colors.length) {
			points = Arrays.copyOf(points, points.length * 2);
			colors = Arrays.copyOf(colors, colors.length * 2);
		}
		// the same corner order as fill
		corner(left, top, color);
		corner(left, bottom, color);
		corner(right, bottom, color);
		corner(right, top, color);
		x0 = Math.min(x0, left);
		y0 = Math.min(y0, top);
		x1 = Math.max(x1, right);
		y1 = Math.max(y1, bottom);
	}

	private void corner(int x, int y, int color) {
		points[corners * 2] = x;
		points[corners * 2 + 1] = y;
		colors[corners++] = color;
	}

	/** Hands everything over as one element; the object must not be used again. */
	public void draw(GuiGraphicsExtractor g) {
		if (corners == 0) return;
		Matrix3x2f pose = new Matrix3x2f(g.pose());
		ScreenRectangle scissor = g.scissorStack.peek();
		@Nullable ScreenRectangle bounds = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
		if (scissor != null) bounds = scissor.intersection(bounds);
		if (bounds == null) return;
		g.guiRenderState.addGuiElement(new GuiCustomShapeRenderState.Mesh(RenderPipelines.GUI, TextureSetup.noTexture(), pose, points, colors, corners,
				scissor, bounds));
	}
}
