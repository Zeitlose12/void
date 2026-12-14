package de.hysky.skyblocker.voidmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Demon: the slayer boss bar as a glass panel on top of the screen (name, health bar, percent). */
public final class DemonBossBar {
	private DemonBossBar() {}

	public static void draw(GuiGraphicsExtractor g, Component name, float progress) {
		Font font = Minecraft.getInstance().font;
		int w = Math.max(200, font.width(name) + 24);
		int x = g.guiWidth() / 2 - w / 2;
		int y = 3;
		int h = 26;
		Glass.round(g, x, y, x + w, y + h, Glass.argb(0.62f, 0x12141E));
		Glass.rim(g, x, y, x + w, y + h, 0.2f);
		g.centeredText(font, name, g.guiWidth() / 2, y + 4, 0xFFFFFFFF);
		float p = Math.max(0f, Math.min(1f, progress));
		int bx = x + 8;
		int bw = w - 16;
		int by = y + 15;
		DemonBars.track(g, bx, by, bw, false);
		int color = p > 0.5f ? 0xFFFF5A5A : p > 0.2f ? 0xFFFFAA00 : 0xFFFFE066;
		DemonBars.fill(g, bx + 1, by + 1, Math.round((bw - 2) * p), color);
	}
}
