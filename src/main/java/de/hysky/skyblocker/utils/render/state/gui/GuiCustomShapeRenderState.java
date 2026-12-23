package de.hysky.skyblocker.utils.render.state.gui;

import java.util.Collections;
import java.util.List;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;


/**
 * Similar to {@link net.minecraft.client.gui.render.state.ColoredRectangleRenderState}
 */
public record GuiCustomShapeRenderState(
		RenderPipeline pipeline,
		TextureSetup textureSetup,
		Matrix3x2f matrix,
		List<Vector2f> inputVertices,
		int color,
		@Nullable ScreenRectangle scissorArea,
		@Nullable ScreenRectangle bounds) implements GuiElementRenderState {
	public GuiCustomShapeRenderState(
			RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose, List<Vector2f> inputVertices, int color, @Nullable ScreenRectangle scissorArea
	) {
		this(pipeline, textureSetup, pose, inputVertices, color, scissorArea, createBounds(inputVertices, pose, scissorArea));
	}

	@Nullable
	private static ScreenRectangle createBounds(List<Vector2f> inputVertices, Matrix3x2f pose, @Nullable ScreenRectangle scissorArea) {
		int x0 = Collections.max(inputVertices.stream().map(vertex -> (int) vertex.x).toList());
		int x1 = Collections.min(inputVertices.stream().map(vertex -> (int) vertex.x).toList());
		int y0 = Collections.max(inputVertices.stream().map(vertex -> (int) vertex.y).toList());
		int y1 = Collections.min(inputVertices.stream().map(vertex -> (int) vertex.y).toList());
		ScreenRectangle screenRect = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
		return scissorArea != null ? scissorArea.intersection(screenRect) : screenRect;
	}

	@Override
	public void buildVertices(VertexConsumer vertexConsumer) {
		for (Vector2f vector : inputVertices) {
			vertexConsumer.addVertexWith2DPose(this.matrix(), vector.x(), vector.y()).setColor(color);
		}
	}

	/**
	 * Demon: many coloured quads as one element (one draw call): {@code points} holds x, y per corner, {@code colors} one
	 * ARGB color per corner, both filled up to {@code corners}.
	 */
	public record Mesh(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f matrix, float[] points, int[] colors, int corners,
			@Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer vertexConsumer) {
			for (int i = 0; i < corners; i++) {
				vertexConsumer.addVertexWith2DPose(this.matrix(), points[i * 2], points[i * 2 + 1]).setColor(colors[i]);
			}
		}
	}

	/** Demon: many 16x16 sprites of one texture as one element. {@code quads} (x, y, ARGB color) may be filled until the frame is rendered. */
	public record Sprites(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f matrix, it.unimi.dsi.fastutil.ints.IntArrayList quads,
			float u0, float u1, float v0, float v1, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			for (int i = 0; i < quads.size(); i += 3) {
				int x = quads.getInt(i);
				int y = quads.getInt(i + 1);
				int color = quads.getInt(i + 2);
				out.addVertexWith2DPose(matrix, x, y).setUv(u0, v0).setColor(color);
				out.addVertexWith2DPose(matrix, x, y + 16).setUv(u0, v1).setColor(color);
				out.addVertexWith2DPose(matrix, x + 16, y + 16).setUv(u1, v1).setColor(color);
				out.addVertexWith2DPose(matrix, x + 16, y).setUv(u1, v0).setColor(color);
			}
		}
	}
}
