package de.hysky.skyblocker.voidmod;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Demon's frosted-glass look, drawn with plain fills so it costs next to nothing:
 * a see-through dark body with rounded corners (like Light), a light rim, a soft highlight along the top edge.
 * The accent colour and how strong the glass is come from Settings → Look.
 */
public final class Glass {
	public static final int TEXT = 0xFFF2F4F8;
	public static final int TEXT_DIM = 0xA6F2F4F8;
	public static final int GOLD = 0xFFFAC775;
	/** The accent colours to pick from (Settings → Look). */
	public static final String[] ACCENTS = {"TEAL", "VIOLET", "RED", "GOLD", "SILVER"};
	private static final int[] ACCENT_RGB = {0x5DCAA5, 0xB78CFF, 0xFF5A5A, 0xFAC775, 0xD8DCE4};

	private Glass() {}

	/** The accent colour (opaque ARGB). */
	public static int accent() {
		return 0xFF000000 | accentRgb();
	}

	/** The accent colour as RGB. */
	public static int accentRgb() {
		return accentRgb(VoidSettings.get().accent);
	}

	public static int accentRgb(String name) {
		for (int i = 0; i < ACCENTS.length; i++) if (ACCENTS[i].equals(name)) return ACCENT_RGB[i];
		return ACCENT_RGB[0];
	}

	/** Colour of Tab-list things in the HUD editor: purple, or teal when the accent itself is purple. */
	public static int tabColor() {
		return "VIOLET".equals(VoidSettings.get().accent) ? 0x5DCAA5 : 0xB78CFF;
	}

	/** A lighter accent for hovered text (opaque ARGB). */
	public static int accentLight() {
		int c = accentRgb();
		int r = ((c >> 16) & 255) + (255 - ((c >> 16) & 255)) * 45 / 100;
		int gg = ((c >> 8) & 255) + (255 - ((c >> 8) & 255)) * 45 / 100;
		int b = (c & 255) + (255 - (c & 255)) * 45 / 100;
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	/** Body opacity of windows (Settings → Look → Glass strength: 0 = very see-through, 1 = solid). */
	private static float body() {
		float s = Math.max(0f, Math.min(1f, VoidSettings.get().glassStrength));
		return 0.22f + 0.66f * s;
	}

	/** Floating panels (style C) instead of one window with a sidebar (style A). */
	public static boolean floatingMenu() {
		return "FLOATING".equals(VoidSettings.get().menuStyle);
	}

	/** Bazaar / Auction House / Supercraft in floating panels (follows the menu unless set on its own). */
	public static boolean floatingShops() {
		String s = VoidSettings.get().shopStyle;
		return "MENU".equals(s) ? floatingMenu() : "FLOATING".equals(s);
	}

	/** A filled box with rounded corners (radius 3, like Light). */
	public static void round(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int c) {
		if (x1 - x0 < 8 || y1 - y0 < 8) {
			g.fill(x0 + 1, y0, x1 - 1, y1, c);
			g.fill(x0, y0 + 1, x0 + 1, y1 - 1, c);
			g.fill(x1 - 1, y0 + 1, x1, y1 - 1, c);
			return;
		}
		g.fill(x0 + 3, y0, x1 - 3, y0 + 1, c);
		g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 3, c);
		g.fill(x0, y0 + 3, x1, y1 - 3, c);
		g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 1, c);
		g.fill(x0 + 3, y1 - 1, x1 - 3, y1, c);
	}

	/** A floating panel for style C: its own rounded glass with a soft shadow. */
	public static void floating(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha) {
		round(g, x0 + 1, y0 + 2, x1 + 1, y1 + 2, argb(0.18f * alpha, 0x000000));
		panel(g, x0, y0, x1, y1, alpha);
	}

	public static int argb(float alpha, int rgb) {
		int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/** A window or panel: rounded see-through glass, a light rim and a soft highlight along the top. */
	public static void panel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha) {
		// see-through neutral grey glass (no blue tint): the world shows through
		round(g, x0, y0, x1, y1, argb(body() * alpha, 0x1E2026));
		g.fill(x0 + 4, y0 + 1, x1 - 4, y0 + 2, argb(0.09f * alpha, 0xFFFFFF));
		rim(g, x0, y0, x1, y1, 0.16f * alpha);
	}

	/** A tile inside a panel (cards, rows, buttons): a rounded flat fill, a thin line only on hover. */
	public static void tile(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha, boolean hover) {
		round(g, x0, y0, x1, y1, argb((hover ? 0.12f : 0.06f) * alpha, 0xFFFFFF));
		if (hover) rim(g, x0, y0, x1, y1, 0.16f * alpha);
	}

	/** A clean 1px divider line. */
	public static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(x0, y0, x1, y1, argb(0.08f, 0xFFFFFF));
	}

	/** A 1px border with rounded corners (radius 3). */
	public static void rim(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha) {
		rimColor(g, x0, y0, x1, y1, alpha, 0xFFFFFF);
	}

	/** A coloured 1px border with rounded corners (accent outlines). */
	public static void rimColor(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha, int rgb) {
		int c = argb(alpha, rgb);
		if (x1 - x0 < 8 || y1 - y0 < 8) {
			g.fill(x0 + 1, y0, x1 - 1, y0 + 1, c);
			g.fill(x0 + 1, y1 - 1, x1 - 1, y1, c);
			g.fill(x0, y0 + 1, x0 + 1, y1 - 1, c);
			g.fill(x1 - 1, y0 + 1, x1, y1 - 1, c);
			return;
		}
		g.fill(x0 + 3, y0, x1 - 3, y0 + 1, c);
		g.fill(x0 + 3, y1 - 1, x1 - 3, y1, c);
		g.fill(x0, y0 + 3, x0 + 1, y1 - 3, c);
		g.fill(x1 - 1, y0 + 3, x1, y1 - 3, c);
		g.fill(x0 + 1, y0 + 1, x0 + 3, y0 + 2, c);
		g.fill(x0 + 1, y0 + 2, x0 + 2, y0 + 3, c);
		g.fill(x1 - 3, y0 + 1, x1 - 1, y0 + 2, c);
		g.fill(x1 - 2, y0 + 2, x1 - 1, y0 + 3, c);
		g.fill(x0 + 1, y1 - 2, x0 + 3, y1 - 1, c);
		g.fill(x0 + 1, y1 - 3, x0 + 2, y1 - 2, c);
		g.fill(x1 - 3, y1 - 2, x1 - 1, y1 - 1, c);
		g.fill(x1 - 2, y1 - 3, x1 - 1, y1 - 2, c);
	}

	/** A small on/off switch, 18 x 10. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, float alpha) {
		g.fill(x + 1, y, x + 17, y + 10, argb(alpha, on ? accentRgb() : 0x4A4D5A));
		g.fill(x, y + 1, x + 18, y + 9, argb(alpha, on ? accentRgb() : 0x4A4D5A));
		int k = on ? x + 9 : x + 1;
		g.fill(k + 1, y + 1, k + 7, y + 9, argb(alpha, 0xFFFFFF));
		g.fill(k, y + 2, k + 8, y + 8, argb(alpha, 0xFFFFFF));
	}
}
