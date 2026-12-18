package de.hysky.skyblocker.voidmod;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Demon's look for Skyblocker's status bars (health, mana, defense, XP …): a rounded dark glass track with a
 * rounded fill and a soft highlight. Icons, text, colours and positions stay Skyblocker's. Switch in
 * /demon → Settings → "Status bars".
 */
public final class DemonBars {
	private DemonBars() {}

	public static boolean active() {
		return "DEMON".equals(VoidSettings.get().barStyle);
	}

	/** Dungeon map in Demon's look (switch in /demon → Settings). */
	public static boolean map() {
		return VoidHudStyle.ENABLED && "DEMON".equals(VoidSettings.get().mapStyle);
	}

	/** Party finder in Demon's look (switch in /demon → Settings). */
	public static boolean partyFinder() {
		return VoidHudStyle.ENABLED && "DEMON".equals(VoidSettings.get().partyFinderStyle);
	}

	/** The empty track (7 px high, like Skyblocker's). */
	public static void track(GuiGraphicsExtractor g, int x, int y, int w, boolean ghost) {
		if (w <= 2) return;
		float a = ghost ? 0.3f : 1f;
		g.fill(x + 1, y, x + w - 1, y + 7, Glass.argb(0.62f * a, 0x12141E));
		g.fill(x, y + 1, x + 1, y + 6, Glass.argb(0.62f * a, 0x12141E));
		g.fill(x + w - 1, y + 1, x + w, y + 6, Glass.argb(0.62f * a, 0x12141E));
		// thin glass rim on top and bottom
		g.fill(x + 1, y, x + w - 1, y + 1, Glass.argb(0.16f * a, 0xFFFFFF));
		g.fill(x + 1, y + 6, x + w - 1, y + 7, Glass.argb(0.08f * a, 0xFFFFFF));
	}

	/** The filled part (5 px high) in the bar's colour, rounded at both ends, with a light top line. */
	public static void fill(GuiGraphicsExtractor g, int x, int y, int w, int argb) {
		if (w <= 0) return;
		if (w <= 2) {
			g.fill(x, y + 1, x + w, y + 4, argb);
			return;
		}
		g.fill(x + 1, y, x + w - 1, y + 5, argb);
		g.fill(x, y + 1, x + 1, y + 4, argb);
		g.fill(x + w - 1, y + 1, x + w, y + 4, argb);
		int alpha = argb >>> 24;
		g.fill(x + 1, y, x + w - 1, y + 1, ((alpha * 45 / 100) << 24) | 0xFFFFFF);
	}
}
