package de.hysky.skyblocker.voidmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Void's look for the fancy tab HUD widgets: a glass tile with a small coloured dot and the title in
 * the corner instead of Skyblocker's line borders. Only the frame changes - everything inside a widget
 * (player names with their own colours and gradients, bars, icons) is drawn by Skyblocker as before.
 */
public final class VoidHudStyle {
	/** Void always uses the glass look; set to false to get Skyblocker's frames back. */
	public static final boolean ENABLED = true;

	private VoidHudStyle() {}

	public static void frame(GuiGraphicsExtractor g, int w, int h, Component title, int color, boolean drawTitle, float opacity, boolean background) {
		if (background && opacity > 0) {
			float a = Math.min(1f, opacity / 0.75f);
			float dark = VoidSettings.get().hudBackground * a;
			g.fill(1, 0, w - 1, h, Glass.argb(dark, 0x12141E));
			g.fill(0, 1, 1, h - 1, Glass.argb(dark, 0x12141E));
			g.fill(w - 1, 1, w, h - 1, Glass.argb(dark, 0x12141E));
			Glass.rim(g, 0, 0, w, h, 0.18f * a);
			g.fill(3, 1, w - 3, 2, Glass.argb(0.14f * a, 0xFFFFFF));
		}
		if (drawTitle) {
			Font font = Minecraft.getInstance().font;
			g.fill(5, 4, 8, 7, 0xFF000000 | color);
			g.fill(4, 5, 9, 6, 0xFF000000 | color);
			g.text(font, title, 12, 2, 0xFF000000 | color, false);
		}
	}
}
