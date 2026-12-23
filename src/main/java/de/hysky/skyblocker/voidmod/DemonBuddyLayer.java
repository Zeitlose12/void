package de.hysky.skyblocker.voidmod;

import java.util.List;
import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;

/** Draws a player's buddy next to them, together with the player. It follows a little behind instead of being glued on. */
public final class DemonBuddyLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** One player pixel in blocks. */
	private static final double PIXEL = 0.9375 / 16;
	/** How far beside you, and how far behind while moving (player pixels). */
	private static final double BESIDE = 17;
	private static final double BEHIND = 7;

	public DemonBuddyLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (DemonAuras.inMenu || state.isInvisible || state.isSpectator) return;
		UUID id = ((DemonBadges.Holder) state).demon$badgePlayer();
		DemonBuddyLook look = DemonBuddies.lookFor(id);
		if (look == null || id == null) return;
		// the pose is tilted in these cases, the buddy would lie on its side
		if (state.deathTime > 0 || state.hasPose(Pose.SLEEPING) || state.isFallFlying || state.swimAmount > 0) return;
		Minecraft mc = Minecraft.getInstance();
		boolean own = mc.player != null && id.equals(mc.player.getUUID());
		DemonBuddies.Mind m = DemonBuddies.mind(id);
		follow(m, state, look, own && DemonBuddies.reacting());
		DemonBuddies.Now now = DemonBuddies.now(id, own);
		DemonBuddyFigure figure = new DemonBuddyFigure(look, now.anim(), now.t());

		pose.pushPose();
		// from the player model's space (upside down, turned with the body) to player pixels along the world's axes, feet at 0
		pose.translate(0.0f, 1.501f, 0.0f);
		pose.mulPose(new Matrix4f().rotationX((float) Math.PI));
		pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
		pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(state.bodyRot)));
		// a sneaking player is drawn two pixels lower
		pose.translate((float) ((m.x - state.x) / PIXEL), (float) ((m.y - state.y) / PIXEL) + (state.isCrouching ? 2.13f : 0), (float) ((m.z - state.z) / PIXEL));
		float size = look.size() / 100f;
		if (own) text(mc, pose, collector, light, DemonBuddyFigure.height(look) * size + 2);
		pose.scale(size, size, size);
		pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(-m.yaw)));
		figure.submit(pose, collector, light, false);
		pose.popPose();
	}

	private static void follow(DemonBuddies.Mind m, AvatarRenderState state, DemonBuddyLook look, boolean toCamera) {
		long now = System.nanoTime() / 1_000_000;
		double yaw = Math.toRadians(state.bodyRot);
		boolean moving = m.doing.equals("walk") || m.doing.equals("sprint") || m.doing.equals("sneak");
		double side = (look.left() ? BESIDE : -BESIDE) * PIXEL;
		double back = (moving ? -BEHIND : 1) * PIXEL;
		double x = state.x + Math.cos(yaw) * side - Math.sin(yaw) * back;
		double z = state.z + Math.sin(yaw) * side + Math.cos(yaw) * back;
		// it looks where you look; only for a short reaction it turns to the camera
		float want = toCamera ? Minecraft.getInstance().gameRenderer.mainCamera().yRot() + 180 : state.bodyRot;
		double dx = x - m.x;
		double dy = state.y - m.y;
		double dz = z - m.z;
		long ms = now - m.seen;
		m.seen = now;
		// first time, after a warp or when it fell too far behind: be there at once
		if (ms > 1000 || ms < 0 || dx * dx + dy * dy + dz * dz > 25) {
			m.x = x;
			m.y = state.y;
			m.z = z;
			m.yaw = want;
			return;
		}
		double k = 1 - Math.exp(-ms * 0.009);
		m.x += dx * k;
		m.y += dy * (1 - Math.exp(-ms * 0.014));
		m.z += dz * k;
		m.yaw += Mth.wrapDegrees(want - m.yaw) * (float) (1 - Math.exp(-ms * 0.012));
	}

	/** Your lines over the buddy, always facing you. Only you see them. */
	private static void text(Minecraft mc, PoseStack pose, SubmitNodeCollector collector, int light, float y) {
		List<DemonBuddyText.Shown> lines = DemonBuddyText.lines(DemonBuddies.settings(), true, false);
		if (lines.isEmpty()) return;
		pose.pushPose();
		pose.translate(0, y, 0);
		pose.mulPose(new Matrix4f().rotation(mc.gameRenderer.mainCamera().rotation()));
		float s = (float) (0.02 / PIXEL);
		pose.scale(s, -s, s);
		Font font = mc.font;
		int bright = Math.max(light >> 4 & 15, 10) << 4 | (light >> 20 & 15) << 20;
		for (int i = 0; i < lines.size(); i++) {
			DemonBuddyText.Shown l = lines.get(i);
			collector.submitText(pose, -font.width(l.text()) / 2f, (i - lines.size()) * 12, l.text().getVisualOrderText(), false, Font.DisplayMode.NORMAL, bright, 0xFFFFFFFF, l.dark() ? 0xB00E0B16 : 0, 0);
		}
		pose.popPose();
	}
}
