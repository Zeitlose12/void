package de.hysky.skyblocker.voidmod;

import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Utils;

/**
 * Your buddy in first person: small, floating at the edge of your view. It lags a little behind when you look around, and
 * flies over to the block or mob you are hitting yourself. Only a picture on your screen, nothing happens in the game.
 */
public final class DemonBuddyHud {
	/** GUI pixels per player pixel at 100 %. */
	private static final float UNIT = 1.5f;
	/** Half the picture in player pixels - room for tools and sparks. */
	private static final int HALF = 26;
	private static float swayX;
	private static float swayY;
	private static float lastYaw;
	private static float lastPitch;
	private static long lastAt;
	/** The flight to what you hit: 0 = at its place, 1 = there; what it flies to, and where that was on the screen. */
	private static float way;
	private static @Nullable Vec3 goal;
	private static float goalX;
	private static float goalY;
	private static float goalSize = 1;
	private static float turn;
	/** Seconds of a small round through the air, one every so often. */
	private static final double ROUND = 2.4;
	private static final double EVERY = 13;

	private DemonBuddyHud() {}

	@Init
	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, SkyblockerMod.id("demon_buddy"), (g, _) -> {
			Minecraft mc = Minecraft.getInstance();
			DemonBuddySettings s = DemonBuddies.settings();
			if (!s.on || !s.showHud || mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.player.isSpectator()) return;
			Screen screen = mc.gui.screen();
			if (screen != null && !(screen instanceof ChatScreen)) return;
			if (s.hideDungeons && Utils.isInDungeons()) return;
			long ms = sway(mc);
			if (s.hudFly) fly(g, s, mc, ms);
			else draw(g, s, DemonBuddies.mine(false), swayX, swayY);
		});
	}

	/** Returns the milliseconds since the last frame. */
	private static long sway(Minecraft mc) {
		long now = System.nanoTime() / 1_000_000;
		long ms = now - lastAt;
		lastAt = now;
		float yaw = mc.gameRenderer.mainCamera().yRot();
		float pitch = mc.gameRenderer.mainCamera().xRot();
		float dy = Mth.wrapDegrees(yaw - lastYaw);
		float dp = pitch - lastPitch;
		lastYaw = yaw;
		lastPitch = pitch;
		if (ms < 0 || ms > 500) {
			swayX = 0;
			swayY = 0;
			way = 0;
			goal = null;
			return 0;
		}
		float back = (float) Math.exp(-ms * 0.008);
		swayX = Mth.clamp((swayX - dy * 0.35f) * back, -16, 16);
		swayY = Mth.clamp((swayY - dp * 0.35f) * back, -10, 10);
		return ms;
	}

	private static float ease(float u) {
		return u * u * (3 - 2 * u);
	}

	private static void fly(GuiGraphicsExtractor g, DemonBuddySettings s, Minecraft mc, long ms) {
		Vec3 target = DemonBuddies.target(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		int side = s.hudX > 0.5f ? 1 : -1;
		boolean there = false;
		if (target != null) {
			// from block to block it glides instead of jumping
			goal = goal == null || goal.distanceToSqr(target) > 100 ? target : goal.lerp(target, 1 - Math.exp(-ms * 0.014));
		}
		if (goal != null) there = project(g, mc, s, goal, side);
		boolean go = target != null && there;
		way = Mth.clamp(way + (go ? ms / 380f : -ms / 600f), 0, 1);
		if (way <= 0 && !go) goal = null;
		float u = ease(way);

		// at its place: a slow drift, and now and then a small round through the air
		float k = s.hudSize / 100f;
		double t = System.currentTimeMillis() % 3_600_000 / 1000.0;
		double driftX = Math.sin(t * 0.55) * 5 * k;
		double driftY = Math.sin(t * 0.83 + 1) * 3 * k;
		float want = -0.45f * side;
		double round = t % EVERY / ROUND;
		if (round < 1) {
			double a = ease((float) round) * Math.PI * 2;
			driftX -= side * (1 - Math.cos(a)) * 16 * k;
			driftY -= Math.sin(a) * 13 * k;
			want = round < 0.5 ? -1.05f * side : 1.05f * side;
		}
		float[] at = place(g.guiWidth(), g.guiHeight(), s);
		float x = Mth.lerp(u, at[0] + swayX + (float) driftX, goalX);
		// a small bow on the way
		float y = Mth.lerp(u, at[1] + swayY + (float) driftY, goalY) - (float) Math.sin(u * Math.PI) * 16 * k;
		DemonBuddies.Now now = DemonBuddies.mine(false);
		boolean flying = go ? way < 0.8f : way > 0.12f;
		if (flying) now = new DemonBuddies.Now("run", t);
		if (way > 0.02f) want = go ? -1.15f * side : 1.05f * side;
		turn += (want - turn) * (float) (1 - Math.exp(-ms * 0.012));
		// in steps, else every frame would need a new picture
		float yaw = Math.round(turn * 20) / 20f;
		float size = Math.round(Mth.lerp(u, 1, goalSize) * 20) / 20f;
		draw(g, s, now, x, y, yaw, size, !go || flying);
	}

	/** Works out where it hovers beside the thing you hit; false if that is not in front of you. */
	private static boolean project(GuiGraphicsExtractor g, Minecraft mc, DemonBuddySettings s, Vec3 goal, int side) {
		Camera camera = mc.gameRenderer.mainCamera();
		Vector3fc left = camera.leftVector();
		Vector3fc ahead = camera.forwardVector();
		double off = -side * (DemonBuddies.targetHalf() + 0.4);
		Vec3 p = goal.add(left.x() * off - ahead.x() * 0.4, left.y() * off - ahead.y() * 0.4, left.z() * off - ahead.z() * 0.4);
		Vec3 from = p.subtract(camera.position());
		double far = from.x * ahead.x() + from.y * ahead.y() + from.z * ahead.z();
		if (far < 0.4) return false;
		Vec3 on = mc.gameRenderer.projectPointToScreen(p);
		if (Math.abs(on.x) > 1.3 || Math.abs(on.y) > 1.3) return false;
		float half = 11 * UNIT * s.hudSize / 100f;
		goalX = Mth.clamp((float) ((on.x + 1) / 2 * g.guiWidth()), half, Math.max(half, g.guiWidth() - half));
		goalY = Mth.clamp((float) ((1 - on.y) / 2 * g.guiHeight()), half, Math.max(half, g.guiHeight() - half));
		// smaller when it is far away
		goalSize = (float) Mth.clamp(3.4 / far, 0.55, 1);
		return true;
	}

	/** Where its middle is and half its size on the screen. */
	static float[] place(int width, int height, DemonBuddySettings s) {
		float k = s.hudSize / 100f;
		float half = 11 * UNIT * k;
		return new float[]{Mth.clamp(s.hudX * width, half, Math.max(half, width - half)), Mth.clamp(s.hudY * height, half, Math.max(half, height - half)), half};
	}

	/** At its place, moved a little. */
	static void draw(GuiGraphicsExtractor g, DemonBuddySettings s, DemonBuddies.Now now, float dx, float dy) {
		float[] at = place(g.guiWidth(), g.guiHeight(), s);
		draw(g, s, now, at[0] + dx, at[1] + dy, s.hudX > 0.5f ? -0.45f : 0.45f, 1, true);
	}

	private static void draw(GuiGraphicsExtractor g, DemonBuddySettings s, DemonBuddies.Now now, float px, float py, float yaw, float size, boolean prop) {
		Minecraft mc = Minecraft.getInstance();
		float full = UNIT * s.hudSize / 100f;
		float unit = full * size;
		int gui = Math.max(1, mc.getWindow().getGuiScale());
		double bob = Math.sin(System.currentTimeMillis() % 3_600_000 / 900.0) * 1.5;
		// whole screen pixels, so it stays sharp
		float x = Math.round(px * gui) / (float) gui;
		float y = Math.round((py + bob) * gui) / (float) gui;
		// half the pictures are enough at this size
		int fps = Math.min(30, s.fps);
		double t = fps <= 0 ? 1.3 : Math.floor(now.t() * fps) / fps;
		DemonBuddyPip.hud(g, new DemonBuddyPip.Figure(s.look(), now.anim(), t, 0, 9 * unit, unit, yaw, 0.14f, prop), x, y, Math.max(8, Math.round(HALF * full)));
		if (!s.hudText) return;
		float k = Math.max(0.5f, Math.min(1f, 0.6f * s.hudSize / 100f));
		g.pose().pushMatrix();
		g.pose().translate(x, y + 11 * unit);
		g.pose().scale(k, k);
		int ty = 2;
		for (DemonBuddyText.Shown l : DemonBuddyText.lines(s, true, false, false)) {
			int w = mc.font.width(l.text());
			if (l.dark()) Glass.round(g, -w / 2 - 4, ty - 2, w - w / 2 + 4, ty + 10, 0xBC0E0B16);
			g.text(mc.font, l.text(), -w / 2, ty, 0xFFFFFFFF, true);
			ty += 13;
		}
		g.pose().popMatrix();
	}
}
