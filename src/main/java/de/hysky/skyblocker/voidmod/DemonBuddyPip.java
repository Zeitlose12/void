package de.hysky.skyblocker.voidmod;

import java.util.List;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

import de.hysky.skyblocker.annotations.Init;

/**
 * Buddies on the screen: drawn into their own small picture. The picture is only drawn again when its {@code key} changes, so
 * next to the inventory it costs nothing between two steps of the animation.
 */
public final class DemonBuddyPip<T extends DemonBuddyPip.Picture> extends PictureInPictureRenderer<T> {
	/** One buddy: x, y = its feet from the middle of the picture, scale = screen pixels (GUI) per player pixel, yaw and tilt in radians. */
	public record Figure(DemonBuddyLook look, String anim, double t, float x, float y, float scale, float yaw, float tilt, boolean prop) {
		public Figure(DemonBuddyLook look, String anim, double t, float x, float y, float scale, float yaw, float tilt) {
			this(look, anim, t, x, y, scale, yaw, tilt, true);
		}
	}

	public interface Picture extends PictureInPictureRenderState {
		List<Figure> figures();

		Object key();
	}

	/** The one big buddy. */
	public record Main(List<Figure> figures, Object key, int x0, int y0, int x1, int y1, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements Picture {
		@Override
		public float scale() {
			return 1;
		}
	}

	/** The small ones in the outfit list. */
	public record Small(List<Figure> figures, Object key, int x0, int y0, int x1, int y1, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements Picture {
		@Override
		public float scale() {
			return 1;
		}
	}

	/** The one on the HUD; {@code pose} moves it by parts of a pixel without drawing it again. */
	public record Hud(List<Figure> figures, Object key, int x0, int y0, int x1, int y1, Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements Picture {
		@Override
		public float scale() {
			return 1;
		}
	}

	private final Class<T> type;
	private @Nullable Object drawn;

	private DemonBuddyPip(Class<T> type) {
		this.type = type;
	}

	@Init
	public static void init() {
		PictureInPictureRendererRegistry.register(_ -> new DemonBuddyPip<>(Main.class));
		PictureInPictureRendererRegistry.register(_ -> new DemonBuddyPip<>(Small.class));
		PictureInPictureRendererRegistry.register(_ -> new DemonBuddyPip<>(Hud.class));
	}

	/** Puts a picture on the screen; the rectangle is in real GUI pixels (no scaled pose). */
	static void show(GuiGraphicsExtractor g, boolean small, List<Figure> figures, int x0, int y0, int x1, int y1) {
		if (x1 <= x0 || y1 <= y0) return;
		ScreenRectangle scissor = g.scissorStack.peek();
		ScreenRectangle bounds = PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor);
		if (bounds == null) return;
		Object key = List.of(figures, DemonBuddySkins.version());
		g.guiRenderState.addPicturesInPictureState(small ? new Small(figures, key, x0, y0, x1, y1, scissor, bounds) : new Main(figures, key, x0, y0, x1, y1, scissor, bounds));
	}

	/** A figure around this point of the HUD, {@code half}: half the size of its picture (GUI pixels). */
	static void hud(GuiGraphicsExtractor g, Figure figure, float x, float y, int half) {
		int x0 = (int) Math.floor(x) - half;
		int y0 = (int) Math.floor(y) - half;
		Matrix3x2f pose = new Matrix3x2f().translate(x - (float) Math.floor(x), y - (float) Math.floor(y));
		ScreenRectangle bounds = new ScreenRectangle(x0, y0, half * 2 + 1, half * 2 + 1);
		List<Figure> one = List.of(figure);
		g.guiRenderState.addPicturesInPictureState(new Hud(one, List.of(one, DemonBuddySkins.version()), x0, y0, x0 + half * 2, y0 + half * 2, pose, null, bounds));
	}

	@Override
	public Class<T> getRenderStateClass() {
		return type;
	}

	@Override
	protected boolean textureIsReadyToBlit(T state) {
		return state.key().equals(drawn);
	}

	@Override
	protected void renderToTexture(T state, PoseStack pose, SubmitNodeCollector collector) {
		drawn = state.key();
		Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
		for (Figure f : state.figures()) {
			pose.pushPose();
			pose.translate(f.x(), f.y(), 0);
			// y up and towards the viewer
			pose.scale(f.scale(), -f.scale(), -f.scale());
			pose.mulPose(new Matrix4f().rotationX(f.tilt()).rotateY(f.yaw()));
			DemonBuddyFigure figure = new DemonBuddyFigure(f.look(), f.anim(), f.t());
			(f.prop() ? figure : figure.withoutProp()).submit(pose, collector, 0xF000F0, true);
			pose.popPose();
		}
	}

	@Override
	protected float getTranslateY(int height, int guiScale) {
		return height / 2f;
	}

	@Override
	protected String getTextureLabel() {
		return "demon buddy";
	}
}
