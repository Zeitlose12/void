package de.hysky.skyblocker.voidmod;

import java.awt.Color;
import java.util.Locale;
import java.util.function.IntConsumer;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * A small colour picker for Demon's windows: a saturation/brightness field, a hue strip, the hex code
 * and "Fertig". Click or drag in the field and the strip; the colour is applied right away.
 */
public final class DemonColorPicker {
	public static final int W = 132;
	public static final int H = 92;
	private static final int FIELD = 96;
	private static final int FIELD_H = 60;
	private static final int CELL = 4;
	private final IntConsumer apply;
	private final Runnable close;
	private float hue;
	private float sat;
	private float bri;
	private int x;
	private int y;
	private int dragging;

	public DemonColorPicker(int rgb, IntConsumer apply, Runnable close) {
		float[] hsb = Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
		this.hue = hsb[0];
		this.sat = hsb[1];
		this.bri = hsb[2];
		this.apply = apply;
		this.close = close;
	}

	public int rgb() {
		return Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
	}

	public void draw(GuiGraphicsExtractor g, Font font, DemonCanvas canvas, int mx, int my, int px, int py) {
		this.x = px;
		this.y = py;
		Glass.panel(g, px, py, px + W, py + H, 1f);
		int fx = px + 6;
		int fy = py + 6;
		for (int i = 0; i < FIELD / CELL; i++) {
			for (int j = 0; j < FIELD_H / CELL; j++) {
				float s = i / (float) (FIELD / CELL - 1);
				float b = 1f - j / (float) (FIELD_H / CELL - 1);
				g.fill(fx + i * CELL, fy + j * CELL, fx + i * CELL + CELL, fy + j * CELL + CELL, 0xFF000000 | (Color.HSBtoRGB(hue, s, b) & 0xFFFFFF));
			}
		}
		int kx = fx + Math.round(sat * (FIELD - 1));
		int ky = fy + Math.round((1 - bri) * (FIELD_H - 1));
		g.outline(kx - 2, ky - 2, 5, 5, 0xFFFFFFFF);
		int hx = fx + FIELD + 6;
		for (int j = 0; j < FIELD_H; j += 2) {
			g.fill(hx, fy + j, hx + 12, fy + j + 2, 0xFF000000 | (Color.HSBtoRGB(j / (float) FIELD_H, 1f, 1f) & 0xFFFFFF));
		}
		int hy = fy + Math.round(hue * (FIELD_H - 1));
		g.fill(hx - 1, hy - 1, hx + 13, hy + 1, 0xFFFFFFFF);
		int by = fy + FIELD_H + 6;
		g.fill(fx, by, fx + 14, by + 12, 0xFF000000 | rgb());
		g.text(font, Component.literal(String.format(Locale.ROOT, "#%06X", rgb())), fx + 18, by + 2, Glass.TEXT, false);
		canvas.button(g, font, mx, my, px + W - 46, by - 1, 40, 14, "Fertig", true, close);
		canvas.hit(fx, fy, fx + FIELD, fy + FIELD_H, () -> dragging = 1);
		canvas.hit(hx, fy, hx + 12, fy + FIELD_H, () -> dragging = 2);
	}

	/** Called with window coordinates on click and drag; true while the picker uses the mouse. */
	public boolean mouse(int mx, int my, boolean pressed) {
		if (pressed) {
			if (DemonCanvas.over(mx, my, x + 6, y + 6, x + 6 + FIELD, y + 6 + FIELD_H)) dragging = 1;
			else if (DemonCanvas.over(mx, my, x + FIELD + 12, y + 6, x + FIELD + 24, y + 6 + FIELD_H)) dragging = 2;
		}
		if (dragging == 1) {
			sat = clamp((mx - x - 6) / (float) (FIELD - 1));
			bri = 1 - clamp((my - y - 6) / (float) (FIELD_H - 1));
		} else if (dragging == 2) {
			hue = clamp((my - y - 6) / (float) (FIELD_H - 1));
		} else {
			return false;
		}
		apply.accept(rgb());
		return true;
	}

	public void release() {
		dragging = 0;
	}

	public boolean contains(int mx, int my) {
		return DemonCanvas.over(mx, my, x, y, x + W, y + H);
	}

	private static float clamp(float v) {
		return Math.max(0f, Math.min(1f, v));
	}
}
