package de.hysky.skyblocker.voidmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Demon's glass look for Skyblocker's plain screens (corpse profit, waypoints, speed presets …): a screen that
 * implements this gets a dark glass backdrop and its buttons are drawn as glass buttons. The screens keep all of
 * Skyblocker's own widgets and logic.
 */
public interface DemonSkin {
	/** Is the open screen one with Demon's skin? */
	static boolean active() {
		return VoidHudStyle.ENABLED && Minecraft.getInstance().gui.screen() instanceof DemonSkin skin && skin.demonSkin();
	}

	/** Whether this screen uses the skin right now (e.g. the party finder can be switched back to Skyblocker's look). */
	default boolean demonSkin() {
		return true;
	}

	/** Dark backdrop plus a glass panel behind the content (call from the screen's extractBackground). */
	static void backdrop(Screen screen, GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(0, 0, screen.width, screen.height, Glass.argb(0.55f, 0x07080C));
		Glass.floating(g, x0, y0, x1, y1, 1f);
	}

	/** A glass button in place of Minecraft's button sprite. */
	static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover, boolean active) {
		if (!active) {
			Glass.round(g, x, y, x + w, y + h, Glass.argb(0.04f, 0xFFFFFF));
			return;
		}
		Glass.round(g, x, y, x + w, y + h, hover ? Glass.argb(0.22f, Glass.accentRgb()) : Glass.argb(0.10f, 0xFFFFFF));
		Glass.rimColor(g, x, y, x + w, y + h, hover ? 0.85f : 0.22f, hover ? Glass.accentRgb() : 0xFFFFFF);
	}
}
