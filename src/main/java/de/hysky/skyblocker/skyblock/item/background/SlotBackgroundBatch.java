package de.hysky.skyblocker.skyblock.item.background;

import java.util.Arrays;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Demon: the item backgrounds of a whole group of slots as one GUI element instead of one per item. Minecraft compares every
 * new element with all the ones before it, so that makes a big difference in menus full of items.
 *
 * <p>{@link #begin} puts the (still empty) element below the items, the items' backgrounds are added while the slots are drawn,
 * and Minecraft reads it when the frame is rendered. Everything that doesn't belong to the group is drawn the normal way.
 */
public final class SlotBackgroundBatch implements GuiElementRenderState {
	private static @Nullable SlotBackgroundBatch current;

	private final GuiGraphicsExtractor graphics;
	private final Matrix3x2f pose;
	private final TextureAtlasSprite sprite;
	private final TextureSetup texture;
	private final @Nullable ScreenRectangle scissor;
	private final ScreenRectangle bounds;
	private final int x0;
	private final int y0;
	private final int x1;
	private final int y1;
	/** x, y, color */
	private int[] quads = new int[96 * 3];
	private int size;

	private SlotBackgroundBatch(GuiGraphicsExtractor graphics, Matrix3x2f pose, TextureAtlasSprite sprite, @Nullable ScreenRectangle scissor, ScreenRectangle bounds,
			int x0, int y0, int x1, int y1) {
		AbstractTexture atlas = Minecraft.getInstance().getTextureManager().getTexture(sprite.atlasLocation());
		this.graphics = graphics;
		this.pose = pose;
		this.sprite = sprite;
		this.texture = TextureSetup.singleTexture(atlas.getTextureView(), atlas.getSampler());
		this.scissor = scissor;
		this.bounds = bounds;
		this.x0 = x0;
		this.y0 = y0;
		this.x1 = x1;
		this.y1 = y1;
	}

	/** Starts a group: the rectangle all its slots are in. */
	public static void begin(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		current = null;
		if (x0 >= x1 || y0 >= y1 || !ItemBackgroundManager.anyEnabled()) return;
		Matrix3x2f pose = new Matrix3x2f(graphics.pose());
		ScreenRectangle scissor = graphics.scissorStack.peek();
		@Nullable ScreenRectangle bounds = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
		if (scissor != null) bounds = scissor.intersection(bounds);
		if (bounds == null) return;
		current = new SlotBackgroundBatch(graphics, pose, ColoredItemBackground.currentSprite(), scissor, bounds, x0, y0, x1, y1);
		graphics.guiRenderState.addGuiElement(current);
	}

	public static void end() {
		current = null;
	}

	/** False if this background isn't part of a group and has to be drawn on its own. */
	static boolean add(GuiGraphicsExtractor graphics, int x, int y, int color) {
		SlotBackgroundBatch b = current;
		if (b == null || b.graphics != graphics || x < b.x0 || y < b.y0 || x + 16 > b.x1 || y + 16 > b.y1 || !b.pose.equals(graphics.pose())) return false;
		if (b.size + 3 > b.quads.length) b.quads = Arrays.copyOf(b.quads, b.quads.length * 2);
		b.quads[b.size++] = x;
		b.quads[b.size++] = y;
		b.quads[b.size++] = color;
		return true;
	}

	@Override
	public void buildVertices(VertexConsumer out) {
		float u0 = sprite.getU0();
		float u1 = sprite.getU1();
		float v0 = sprite.getV0();
		float v1 = sprite.getV1();
		for (int i = 0; i < size; i += 3) {
			int x = quads[i];
			int y = quads[i + 1];
			int color = quads[i + 2];
			out.addVertexWith2DPose(pose, x, y).setUv(u0, v0).setColor(color);
			out.addVertexWith2DPose(pose, x, y + 16).setUv(u0, v1).setColor(color);
			out.addVertexWith2DPose(pose, x + 16, y + 16).setUv(u1, v1).setColor(color);
			out.addVertexWith2DPose(pose, x + 16, y).setUv(u1, v0).setColor(color);
		}
	}

	@Override
	public RenderPipeline pipeline() {
		return RenderPipelines.GUI_TEXTURED;
	}

	@Override
	public TextureSetup textureSetup() {
		return texture;
	}

	@Override
	public @Nullable ScreenRectangle scissorArea() {
		return scissor;
	}

	@Override
	public ScreenRectangle bounds() {
		return bounds;
	}
}
