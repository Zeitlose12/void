package de.hysky.skyblocker.voidmod;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Void's Liquid Glass look, drawn with plain fills so it costs next to nothing:
 * a see-through dark body, a light rim, a soft highlight along the top edge.
 */
public final class Glass {
	public static final int TEXT = 0xFFF2F4F8;
	public static final int TEXT_DIM = 0xA6F2F4F8;
	public static final int ACCENT = 0xFF5DCAA5;
	public static final int GOLD = 0xFFFAC775;

	private Glass() {}

	public static int argb(float alpha, int rgb) {
		int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/** A window or panel. */
	public static void panel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha) {
		// see-through neutral grey glass (no blue tint, not too dark): the world shows through
		g.fill(x0 + 1, y0, x1 - 1, y1, argb(0.46f * alpha, 0x1E2026));
		g.fill(x0, y0 + 1, x0 + 1, y1 - 1, argb(0.46f * alpha, 0x1E2026));
		g.fill(x1 - 1, y0 + 1, x1, y1 - 1, argb(0.46f * alpha, 0x1E2026));
		rim(g, x0, y0, x1, y1, 0.16f * alpha);
	}

	/** A tile inside a panel (cards, rows, buttons): a flat fill, a thin line only on hover. */
	public static void tile(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha, boolean hover) {
		int c = argb((hover ? 0.12f : 0.06f) * alpha, 0xFFFFFF);
		g.fill(x0 + 1, y0, x1 - 1, y1, c);
		g.fill(x0, y0 + 1, x0 + 1, y1 - 1, c);
		g.fill(x1 - 1, y0 + 1, x1, y1 - 1, c);
		if (hover) rim(g, x0, y0, x1, y1, 0.16f * alpha);
	}

	/** A clean 1px divider line. */
	public static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(x0, y0, x1, y1, argb(0.08f, 0xFFFFFF));
	}

	/** A 1px border with cut corners, so the shape reads as rounded. */
	public static void rim(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha) {
		int c = argb(alpha, 0xFFFFFF);
		g.fill(x0 + 2, y0, x1 - 2, y0 + 1, c);
		g.fill(x0 + 2, y1 - 1, x1 - 2, y1, c);
		g.fill(x0, y0 + 2, x0 + 1, y1 - 2, c);
		g.fill(x1 - 1, y0 + 2, x1, y1 - 2, c);
		g.fill(x0 + 1, y0 + 1, x0 + 2, y0 + 2, c);
		g.fill(x1 - 2, y0 + 1, x1 - 1, y0 + 2, c);
		g.fill(x0 + 1, y1 - 2, x0 + 2, y1 - 1, c);
		g.fill(x1 - 2, y1 - 2, x1 - 1, y1 - 1, c);
	}

	/** A small on/off switch, 18 x 10. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, float alpha) {
		g.fill(x + 1, y, x + 17, y + 10, argb(alpha, on ? 0x5DCAA5 : 0x4A4D5A));
		g.fill(x, y + 1, x + 18, y + 9, argb(alpha, on ? 0x5DCAA5 : 0x4A4D5A));
		int k = on ? x + 9 : x + 1;
		g.fill(k + 1, y + 1, k + 7, y + 9, argb(alpha, 0xFFFFFF));
		g.fill(k, y + 2, k + 8, y + 8, argb(alpha, 0xFFFFFF));
	}
}
