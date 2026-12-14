package de.hysky.skyblocker.voidmod;

import org.joml.Matrix3x2fStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Demon: the slayer boss bar as a glass panel (name, health bar). Where it sits and how big it is can be changed in
 * /demon → Slayers → "Boss bar · Move".
 */
public final class DemonBossBar {
	static final Component SAMPLE = Component.literal("☠ Inferno Demonlord IV 47M❤");

	private DemonBossBar() {}

	/** Width and height of the panel for this name (before scaling). */
	static int[] size(Component name) {
		Font font = Minecraft.getInstance().font;
		return new int[]{Math.max(200, font.width(name) + 24), 26};
	}

	static float scale() {
		return Math.max(0.6f, Math.min(2f, VoidSettings.get().bossScale));
	}

	public static void draw(GuiGraphicsExtractor g, Component name, float progress) {
		VoidSettings.Data d = VoidSettings.get();
		int[] size = size(name);
		float s = scale();
		float cx = d.bossX * g.guiWidth();
		float top = d.bossY * g.guiHeight();
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - size[0] * s / 2f, top);
		pose.scale(s, s);
		panel(g, name, progress, size[0], size[1]);
		pose.popMatrix();
	}

	private static void panel(GuiGraphicsExtractor g, Component name, float progress, int w, int h) {
		Font font = Minecraft.getInstance().font;
		Glass.round(g, 0, 0, w, h, Glass.argb(0.62f, 0x12141E));
		Glass.rim(g, 0, 0, w, h, 0.2f);
		g.centeredText(font, name, w / 2, 4, 0xFFFFFFFF);
		float p = Math.max(0f, Math.min(1f, progress));
		int bw = w - 16;
		DemonBars.track(g, 8, 15, bw, false);
		int color = p > 0.5f ? 0xFFFF5A5A : p > 0.2f ? 0xFFFFAA00 : 0xFFFFE066;
		DemonBars.fill(g, 9, 16, Math.round((bw - 2) * p), color);
	}
}
