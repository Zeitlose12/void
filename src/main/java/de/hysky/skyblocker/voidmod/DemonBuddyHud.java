package de.hysky.skyblocker.voidmod;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Utils;

/** Your buddy in first person: small, floating at the edge of your view. It lags a little behind when you look around. */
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
			sway(mc);
			draw(g, s, DemonBuddies.mine(false), swayX, swayY);
		});
	}

	private static void sway(Minecraft mc) {
		if (mc.player == null) return;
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
			return;
		}
		float back = (float) Math.exp(-ms * 0.008);
		swayX = Mth.clamp((swayX - dy * 0.35f) * back, -16, 16);
		swayY = Mth.clamp((swayY - dp * 0.35f) * back, -10, 10);
	}

	/** Where its middle is and half its size on the screen. */
	static float[] place(int width, int height, DemonBuddySettings s) {
		float k = s.hudSize / 100f;
		float half = 11 * UNIT * k;
		return new float[]{Mth.clamp(s.hudX * width, half, Math.max(half, width - half)), Mth.clamp(s.hudY * height, half, Math.max(half, height - half)), half};
	}

	static void draw(GuiGraphicsExtractor g, DemonBuddySettings s, DemonBuddies.Now now, float dx, float dy) {
		Minecraft mc = Minecraft.getInstance();
		float[] at = place(g.guiWidth(), g.guiHeight(), s);
		float unit = UNIT * s.hudSize / 100f;
		int gui = Math.max(1, mc.getWindow().getGuiScale());
		double bob = Math.sin(System.currentTimeMillis() % 3_600_000 / 900.0) * 1.5;
		// whole screen pixels, so it stays sharp
		float x = Math.round((at[0] + dx) * gui) / (float) gui;
		float y = Math.round((at[1] + dy + bob) * gui) / (float) gui;
		// half the pictures are enough at this size
		int fps = Math.min(30, s.fps);
		double t = fps <= 0 ? 1.3 : Math.floor(now.t() * fps) / fps;
		DemonBuddyPip.hud(g, new DemonBuddyPip.Figure(s.look(), now.anim(), t, 0, 9 * unit, unit, s.hudX > 0.5f ? -0.45f : 0.45f, 0.14f), x, y, Math.max(8, Math.round(HALF * unit)));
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
