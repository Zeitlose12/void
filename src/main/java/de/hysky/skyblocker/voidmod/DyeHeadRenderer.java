package de.hysky.skyblocker.voidmod;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

import de.hysky.skyblocker.annotations.Init;

/** Draws one item in real 3D, turned as you like, into a small part of the screen (the drops in {@link DyeShatter} and {@link DropLooks}). */
public final class DyeHeadRenderer extends PictureInPictureRenderer<DyeHeadRenderer.State> {
	/** {@code scale}: size of one block in GUI pixels; {@code dx, dy}: how far off the middle of the area, in GUI pixels. */
	public record State(ItemStackRenderState item, float pitch, float yaw, float roll, float scale, float dx, float dy, int x0, int y0, int x1, int y1,
			@Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {}

	private DyeHeadRenderer() {}

	@Init
	public static void init() {
		PictureInPictureRendererRegistry.register(_ -> new DyeHeadRenderer());
	}

	@Override
	public Class<State> getRenderStateClass() {
		return State.class;
	}

	@Override
	protected void renderToTexture(State state, PoseStack matrices, SubmitNodeCollector collector) {
		Minecraft.getInstance().gameRenderer.lighting().setupFor(state.item().usesBlockLight() ? Lighting.Entry.ITEMS_3D : Lighting.Entry.ITEMS_FLAT);
		matrices.pushPose();
		matrices.translate(state.dx() / state.scale(), state.dy() / state.scale(), 0);
		matrices.scale(1, -1, -1);
		matrices.mulPose(new Matrix4f().rotation(new Quaternionf().rotationZ(state.roll()).rotateX(state.pitch()).rotateY(state.yaw())));
		state.item().submit(matrices, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
		matrices.popPose();
	}

	@Override
	protected float getTranslateY(int height, int guiScale) {
		return height / 2f;
	}

	@Override
	protected String getTextureLabel() {
		return "demon dye";
	}
}
