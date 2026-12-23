package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Pose;

import de.hysky.skyblocker.SkyblockerMod;

/** Draws the aura around a player, as one more layer of the player model (like capes), with Minecraft's own render types. */
public final class DemonAuraLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Identifier WHITE = SkyblockerMod.id("textures/demon/aura_white.png");
	private static final Identifier GLOW = SkyblockerMod.id("textures/demon/aura_glow.png");
	private static final Identifier SEAL = SkyblockerMod.id("textures/demon/aura_seal.png");
	private static final Identifier WATER = SkyblockerMod.id("textures/demon/aura_water.png");
	private static final int FULL_LIGHT = 0xF000F0;

	public DemonAuraLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	private record Piece(DemonAuraMotion.Model model, int color, float x, float y, float z, float rx, float ry, float rz, float scale) {}

	private record Glow(float x, float y, float z, float size, int color) {}

	private record Flat(float y, float size, float turn, int color) {}

	/** Everything of one aura at this moment. */
	private static final class Picture implements DemonAuraMotion.Out {
		final List<Piece> pieces = new ArrayList<>();
		final List<Glow> glows = new ArrayList<>();
		final List<Flat> lights = new ArrayList<>(1);
		final List<Flat> seals = new ArrayList<>(1);
		final List<Flat> waters = new ArrayList<>(1);

		@Override
		public void piece(DemonAuraMotion.Model model, int color, double x, double y, double z, double rx, double ry, double rz, double scale) {
			if (scale > 0.01) pieces.add(new Piece(model, color, (float) x, (float) y, (float) z, (float) rx, (float) ry, (float) rz, (float) scale));
		}

		@Override
		public void glow(double x, double y, double z, double size, double alpha, int color) {
			int c = argb(alpha, color);
			if (c >>> 24 > 2) glows.add(new Glow((float) x, (float) y, (float) z, (float) size, c));
		}

		@Override
		public void flat(DemonAuraMotion.Flat kind, double y, double size, double turn, double alpha, int color) {
			List<Flat> list = switch (kind) {
				case LIGHT -> lights;
				case SEAL -> seals;
				case WATER -> waters;
			};
			list.add(new Flat((float) y, (float) size, (float) turn, argb(alpha, color)));
		}
	}

	private static int argb(double alpha, int rgb) {
		return (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | rgb & 0xFFFFFF;
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		boolean menu = DemonAuras.inMenu;
		DemonAuras.Look look = menu ? ((DemonBadges.Holder) state).demon$auraPreview() : DemonAuras.lookFor(((DemonBadges.Holder) state).demon$badgePlayer());
		if (look == null || state.isInvisible || state.isSpectator) return;
		// lying down, swimming or flying with an Elytra: the aura would lie on its side
		if (state.deathTime > 0 || state.hasPose(Pose.SLEEPING) || state.isFallFlying || state.swimAmount > 0) return;
		float amount = look.amount() / 100f;
		if (!menu) {
			// fewer pieces further away, nothing where you couldn't see it anyway
			double d = state.distanceToCameraSq;
			if (d > 48 * 48) return;
			if (d > 24 * 24) amount *= 0.35f;
			else if (d > 12 * 12) amount *= 0.65f;
		}
		// the same clock for everyone, so all see the same picture
		double t = (System.currentTimeMillis() % 3_600_000L) / 1000.0 * (look.speed() / 100.0);
		Picture p = new Picture();
		DemonAuraMotion.draw(look.id(), t, amount, look.amount() / 100.0, look.size() / 100.0, look.color(), p);

		pose.pushPose();
		// from the player model's space (upside down, feet at 1.5) to player pixels with the feet at 0
		pose.translate(0.0f, 1.501f, 0.0f);
		pose.mulPose(new Matrix4f().rotationX((float) Math.PI)); // a matrix, because 26.2 and 26.3 both take one
		pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
		// doesn't swing around when you turn - only the moon stays at your back
		if (!menu && !"HUNTRESS".equals(look.id())) pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(state.bodyRot)));

		if (!p.waters.isEmpty()) flats(pose, collector, RenderTypes.entityTranslucent(WATER, false), p.waters, soft(light), false);
		if (!p.lights.isEmpty()) flats(pose, collector, RenderTypes.eyes(GLOW), p.lights, FULL_LIGHT, true);
		if (!p.seals.isEmpty()) flats(pose, collector, RenderTypes.eyes(SEAL), p.seals, FULL_LIGHT, true);
		if (!p.pieces.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.entityCutout(WHITE, false), (at, out) -> {
				Matrix4f m = new Matrix4f();
				int dim = soft(light);
				for (Piece q : p.pieces) {
					m.set(at.pose()).translate(q.x, q.y, q.z).rotateY(q.ry).rotateX(q.rx).rotateZ(q.rz).scale(q.scale);
					DemonAuraModels.draw(q.model, q.color, m, out, q.model.bright ? FULL_LIGHT : dim, menu);
				}
			});
		}
		if (!p.glows.isEmpty()) {
			collector.submitCustomGeometry(pose, RenderTypes.eyes(GLOW), (at, out) -> glows(at.pose(), out, p.glows, menu));
		}
		pose.popPose();
	}

	/** Never darker than block light 6, so an aura can be seen at night. */
	private static int soft(int light) {
		int block = light >> 4 & 15;
		int sky = light >> 20 & 15;
		return Math.max(block, 6) << 4 | sky << 20;
	}

	/** Soft round lights that always face you. */
	private static void glows(org.joml.Matrix4fc pose, VertexConsumer out, List<Glow> glows, boolean menu) {
		Vector3f right = new Vector3f(1, 0, 0);
		Vector3f up = new Vector3f(0, 1, 0);
		if (!menu) {
			Quaternionf cam = Minecraft.getInstance().gameRenderer.mainCamera().rotation();
			cam.transform(right);
			cam.transform(up);
		}
		float pixel = new Vector3f(pose.m00(), pose.m01(), pose.m02()).length();
		Vector3f c = new Vector3f();
		for (Glow g : glows) {
			pose.transformPosition(g.x, g.y, g.z, c);
			float h = g.size * pixel / 2;
			square(out, c, right.x * h, right.y * h, right.z * h, up.x * h, up.y * h, up.z * h, g.color, FULL_LIGHT, 0, 1, 0, menu);
		}
	}

	/** {@code bothSides}: the water's render type shows both sides anyway - twice at the same place would flicker. */
	private static void flats(PoseStack pose, SubmitNodeCollector collector, RenderType type, List<Flat> flats, int light, boolean bothSides) {
		collector.submitCustomGeometry(pose, type, (at, out) -> {
			Vector3f c = new Vector3f();
			Vector3f a = new Vector3f();
			Vector3f b = new Vector3f();
			Vector3f n = new Vector3f();
			for (Flat f : flats) {
				at.pose().transformPosition(0, f.y, 0, c);
				float h = f.size / 2;
				float cos = (float) Math.cos(f.turn) * h;
				float sin = (float) Math.sin(f.turn) * h;
				at.pose().transformDirection(cos, 0, -sin, a);
				at.pose().transformDirection(-sin, 0, -cos, b);
				at.pose().transformDirection(0, 1, 0, n).normalize();
				square(out, c, a.x, a.y, a.z, b.x, b.y, b.z, f.color, light, n.x, n.y, n.z, bothSides);
			}
		});
	}

	/** A square around c with half edges a and b; {@code both}: from both sides. */
	private static void square(VertexConsumer out, Vector3f c, float ax, float ay, float az, float bx, float by, float bz, int color, int light,
			float nx, float ny, float nz, boolean both) {
		int none = OverlayTexture.NO_OVERLAY;
		out.addVertex(c.x - ax - bx, c.y - ay - by, c.z - az - bz, color, 0, 1, none, light, nx, ny, nz);
		out.addVertex(c.x + ax - bx, c.y + ay - by, c.z + az - bz, color, 1, 1, none, light, nx, ny, nz);
		out.addVertex(c.x + ax + bx, c.y + ay + by, c.z + az + bz, color, 1, 0, none, light, nx, ny, nz);
		out.addVertex(c.x - ax + bx, c.y - ay + by, c.z - az + bz, color, 0, 0, none, light, nx, ny, nz);
		if (!both) return;
		out.addVertex(c.x - ax + bx, c.y - ay + by, c.z - az + bz, color, 0, 0, none, light, nx, ny, nz);
		out.addVertex(c.x + ax + bx, c.y + ay + by, c.z + az + bz, color, 1, 0, none, light, nx, ny, nz);
		out.addVertex(c.x + ax - bx, c.y + ay - by, c.z + az - bz, color, 1, 1, none, light, nx, ny, nz);
		out.addVertex(c.x - ax - bx, c.y - ay - by, c.z - az - bz, color, 0, 1, none, light, nx, ny, nz);
	}
}
