package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import de.hysky.skyblocker.SkyblockerMod;

/** The buddy at one moment: works out where every part is and hands it to Minecraft as at most two pieces of geometry. */
final class DemonBuddyFigure {
	private static final Identifier WHITE = SkyblockerMod.id("textures/demon/aura_white.png");
	private static final int FULL_LIGHT = 0xF000F0;
	private static final float HALF_TURN = (float) Math.PI / 2;

	private record Piece(String shape, float x, float y, float z, float size, int color, float ry, float rz) {}

	private final DemonBuddyLook look;
	private final DemonBuddyMotion.Pose pose;
	private final List<Piece> pieces = new ArrayList<>();
	private final DemonBuddySkins.@Nullable Skin skin;

	DemonBuddyFigure(DemonBuddyLook look, String anim, double t) {
		this.look = look;
		this.pose = DemonBuddyMotion.pose(anim, t, (shape, x, y, z, size, color, ry, rz) -> {
			if (size > 0.02) pieces.add(new Piece(shape, (float) x, (float) y, (float) z, (float) size, color, (float) ry, (float) rz));
		});
		this.skin = look.mini() ? DemonBuddySkins.get(look.skin()) : null;
	}

	/** Without the block, log or dummy it works on: it stands at the real one. */
	DemonBuddyFigure withoutProp() {
		pose.prop = null;
		return this;
	}

	/** How high text over the buddy has to be (player pixels). */
	static float height(DemonBuddyLook look) {
		return (look.mini() ? 17 : look.hat().isEmpty() ? 15 : 18) + 1;
	}

	/** {@code at}: units are player pixels, y up, the buddy looks towards +z. */
	void submit(PoseStack at, SubmitNodeCollector collector, int light, boolean flat) {
		collector.submitCustomGeometry(at, RenderTypes.entityCutout(WHITE, false), (p, out) -> solid(new Matrix4f(p.pose()), out, light, flat));
		if (skin != null) {
			collector.submitCustomGeometry(at, RenderTypes.entityCutout(skin.texture(), false), (p, out) -> skin(new Matrix4f(p.pose()), out, light, skin.slim()));
		}
	}

	private Matrix4f root(Matrix4f base) {
		float w = (float) (1 / Math.sqrt(pose.sy));
		return new Matrix4f(base).translate((float) pose.x, (float) pose.y, (float) pose.z)
				.rotateY((float) pose.ry).rotateX((float) pose.rx).rotateZ((float) pose.rz).scale(w, (float) pose.sy, w);
	}

	private Matrix4f head(Matrix4f root) {
		Matrix4f h = new Matrix4f(root);
		if (look.mini()) return h.translate(0, 8.3f, 0).rotateX((float) pose.hx * 1.4f).rotateY((float) pose.hy).rotateZ((float) pose.hz * 1.4f);
		return h.rotateX((float) pose.hx).rotateY((float) pose.hy * 0.55f).rotateZ((float) pose.hz);
	}

	private Matrix4f arm(Matrix4f root, boolean left) {
		double[] r = left ? pose.armL : pose.armR;
		float x = look.mini() ? 3.4f : 5.9f;
		return new Matrix4f(root).translate(left ? x : -x, look.mini() ? 8.1f : 6.4f, 0).rotateZ((float) r[2]).rotateX((float) r[0]).rotateY((float) r[1]);
	}

	private Matrix4f foot(Matrix4f root, boolean left) {
		float x = look.mini() ? 1.25f : 2.5f;
		return new Matrix4f(root).translate(left ? x : -x, look.mini() ? 3.45f : 1.45f, 0).rotateX((float) (left ? pose.footL : pose.footR) * (look.mini() ? 1 : 0.55f));
	}

	private void solid(Matrix4f base, VertexConsumer out, int light, boolean flat) {
		boolean mini = look.mini();
		int c = look.color();
		Matrix4f root = root(base);
		Matrix4f head = head(root);
		if (!mini) {
			String k = DemonBuddyModels.kind(c);
			DemonBuddyModels.draw("body_" + pose.face + k, c, new Matrix4f(head).translate(0, 1.05f, 0), out, light, flat);
			if (look.hat().isEmpty()) DemonBuddyModels.draw("tip" + k, c, new Matrix4f(head).translate(0, 10.4f, 0).rotateZ((float) -pose.tip), out, light, flat);
			for (int i = 0; i < 2; i++) {
				DemonBuddyModels.draw("arm" + k, c, arm(root, i == 0), out, light, flat);
				DemonBuddyModels.draw("foot" + k, c, foot(root, i == 0), out, light, flat);
			}
		}
		if (!look.hat().isEmpty()) DemonBuddyModels.draw("hat_" + look.hat(), 0, new Matrix4f(head).translate(0, mini ? 7.3f : 9.9f, 0).scale(mini ? 0.66f : 1), out, light, flat);
		if (!look.face().isEmpty()) {
			DemonBuddyModels.draw("face_" + look.face(), 0, new Matrix4f(head).translate(0, mini ? 3.35f : 7.2f, mini ? 3.9f : 4.75f).scale(mini ? 0.62f : 1), out, light, flat);
		}
		if (!look.neck().isEmpty()) {
			DemonBuddyModels.draw("neck_" + look.neck() + (mini ? "_skin" : ""), 0, new Matrix4f(root).translate(0, mini ? 7.5f : 1.05f, 0).scale(mini ? 0.86f : 1), out, light, flat);
		}
		if (pose.tool != null) {
			Matrix4f t = arm(root, false).translate(0, mini ? -4.5f : -3.4f, 0.4f).rotateX(HALF_TURN);
			if (pose.tool.equals("hoe") || pose.tool.equals("pickaxe")) t.rotateY(-HALF_TURN);
			DemonBuddyModels.draw("tool_" + pose.tool, 0, t, out, light, flat);
		}
		if (pose.prop != null) DemonBuddyModels.draw("prop_" + pose.prop, 0, new Matrix4f(base).translate((float) pose.px, 0, (float) pose.pz), out, light, flat);
		if (pose.line != null) {
			double[] l = pose.line;
			DemonBuddyModels.draw("line", 0, new Matrix4f(base).translate((float) l[0], (float) l[1], (float) l[2]).scale(0.22f, (float) l[3], 0.22f), out, light, flat);
		}
		for (Piece q : pieces) {
			DemonBuddyModels.draw("fx_" + q.shape, q.color, new Matrix4f(base).translate(q.x, q.y, q.z).rotateY(q.ry).rotateZ(q.rz).scale(q.size), out, FULL_LIGHT, flat);
		}
	}

	// ---- the Mini-Me: Minecraft's skin layout on small boxes ----

	private void skin(Matrix4f base, VertexConsumer out, int light, boolean slim) {
		Matrix4f root = root(base);
		int w = slim ? 3 : 4;
		both(head(root).scale(0.92f).translate(0, 4, 0), out, light, 8, 8, 8, 0, 0, 32, 0, 0.5f);
		both(new Matrix4f(root).translate(0, 3.4f, 0).scale(0.6f, 0.42f, 0.72f).translate(0, 6, 0), out, light, 8, 12, 4, 16, 16, 16, 32, 0.25f);
		both(arm(root, false).scale(0.5f, 0.4f, 0.62f).translate(0, -6, 0), out, light, w, 12, 4, 40, 16, 40, 32, 0.25f);
		both(arm(root, true).scale(0.5f, 0.4f, 0.62f).translate(0, -6, 0), out, light, w, 12, 4, 32, 48, 48, 48, 0.25f);
		both(foot(root, false).scale(0.55f, 0.29f, 0.68f).translate(0, -6, 0), out, light, 4, 12, 4, 0, 16, 0, 32, 0.24f);
		both(foot(root, true).scale(0.55f, 0.29f, 0.68f).translate(0, -6, 0), out, light, 4, 12, 4, 16, 48, 0, 48, 0.24f);
	}

	/** A box and the second skin layer a little around it. */
	private static void both(Matrix4f m, VertexConsumer out, int light, int w, int h, int d, int u, int v, int u2, int v2, float more) {
		box(m, out, light, w, h, d, u, v, 0);
		box(m, out, light, w, h, d, u2, v2, more);
	}

	private static void box(Matrix4f m, VertexConsumer out, int light, int w, int h, int d, int u, int v, float more) {
		float x = w / 2f + more;
		float y = h / 2f + more;
		float z = d / 2f + more;
		face(m, out, light, -x, y, z, x, y, z, x, -y, z, -x, -y, z, u + d, v + d, w, h, 0, 0, 1);
		face(m, out, light, x, y, -z, -x, y, -z, -x, -y, -z, x, -y, -z, u + 2 * d + w, v + d, w, h, 0, 0, -1);
		face(m, out, light, -x, y, -z, -x, y, z, -x, -y, z, -x, -y, -z, u, v + d, d, h, -1, 0, 0);
		face(m, out, light, x, y, z, x, y, -z, x, -y, -z, x, -y, z, u + d + w, v + d, d, h, 1, 0, 0);
		face(m, out, light, -x, y, -z, x, y, -z, x, y, z, -x, y, z, u + d, v, w, d, 0, 1, 0);
		face(m, out, light, -x, -y, z, x, -y, z, x, -y, -z, -x, -y, -z, u + d + w, v, w, d, 0, -1, 0);
	}

	/** Corners: top left, top right, bottom right, bottom left as seen from outside; the texture part starts at u, v. */
	private static void face(Matrix4f m, VertexConsumer out, int light, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
			float dx, float dy, float dz, int u, int v, int w, int h, float nx, float ny, float nz) {
		Vector3f n = m.transformDirection(nx, ny, nz, new Vector3f()).normalize();
		Vector3f p = new Vector3f();
		float u0 = u / 64f;
		float v0 = v / 64f;
		float u1 = (u + w) / 64f;
		float v1 = (v + h) / 64f;
		corner(out, m.transformPosition(dx, dy, dz, p), u0, v1, light, n);
		corner(out, m.transformPosition(cx, cy, cz, p), u1, v1, light, n);
		corner(out, m.transformPosition(bx, by, bz, p), u1, v0, light, n);
		corner(out, m.transformPosition(ax, ay, az, p), u0, v0, light, n);
	}

	private static void corner(VertexConsumer out, Vector3f p, float u, float v, int light, Vector3f n) {
		out.addVertex(p.x, p.y, p.z, 0xFFFFFFFF, u, v, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
	}
}
