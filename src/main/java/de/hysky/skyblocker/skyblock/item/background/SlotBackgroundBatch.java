package de.hysky.skyblocker.skyblock.item.background;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import de.hysky.skyblocker.utils.render.state.gui.GuiCustomShapeRenderState;

/**
 * Demon: the item backgrounds of a whole group of slots as one GUI element instead of one per item. Minecraft compares every
 * new element with all the ones before it, so that makes a big difference in menus full of items.
 *
 * <p>{@link #begin} puts the (still empty) element below the items, the items' backgrounds are added while the slots are drawn,
 * and Minecraft reads it when the frame is rendered. Everything that doesn't belong to the group is drawn the normal way.
 */
public final class SlotBackgroundBatch {
	private static @Nullable SlotBackgroundBatch current;

	private final GuiGraphicsExtractor graphics;
	private final Matrix3x2f pose;
	private final IntArrayList quads = new IntArrayList(96 * 3);
	private final int x0;
	private final int y0;
	private final int x1;
	private final int y1;

	private SlotBackgroundBatch(GuiGraphicsExtractor graphics, Matrix3x2f pose, int x0, int y0, int x1, int y1) {
		this.graphics = graphics;
		this.pose = pose;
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
		TextureAtlasSprite sprite = ColoredItemBackground.currentSprite();
		AbstractTexture atlas = Minecraft.getInstance().getTextureManager().getTexture(sprite.atlasLocation());
		SlotBackgroundBatch batch = new SlotBackgroundBatch(graphics, pose, x0, y0, x1, y1);
		graphics.guiRenderState.addGuiElement(new GuiCustomShapeRenderState.Sprites(RenderPipelines.GUI_TEXTURED,
				TextureSetup.singleTexture(atlas.getTextureView(), atlas.getSampler()), pose, batch.quads,
				sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1(), scissor, bounds));
		current = batch;
	}

	public static void end() {
		current = null;
	}

	/** False if this background isn't part of a group and has to be drawn on its own. */
	static boolean add(GuiGraphicsExtractor graphics, int x, int y, int color) {
		SlotBackgroundBatch b = current;
		if (b == null || b.graphics != graphics || x < b.x0 || y < b.y0 || x + 16 > b.x1 || y + 16 > b.y1 || !b.pose.equals(graphics.pose())) return false;
		b.quads.add(x);
		b.quads.add(y);
		b.quads.add(color);
		return true;
	}
}
