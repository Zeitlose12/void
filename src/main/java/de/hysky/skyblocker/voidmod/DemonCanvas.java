package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix3x2fStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * A fixed-size drawing area for Demon's windows, scaled up so text is bigger than in vanilla menus but stays
 * sharp: the scale is picked so that GUI scale x our scale is a whole number of screen pixels. Everything is
 * drawn and clicked in the window's own coordinates (0,0 = top left of the window).
 */
public final class DemonCanvas {
	public final int w;
	public final int h;
	public float scale = 1;
	public float ox;
	public float oy;
	private final List<Hit> hits = new ArrayList<>();

	private record Hit(int ax, int ay, int bx, int by, Runnable action) {}

	public DemonCanvas(int w, int h) {
		this.w = w;
		this.h = h;
	}

	/** Centre the window on a screen of this (GUI) size and pick the scale. */
	public void layout(int screenW, int screenH) {
		int gui = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		float fit = Math.min((screenW - 12f) / w, (screenH - 12f) / h);
		float wanted = Math.min(fit, 2f);
		int pixels = (int) Math.floor(gui * wanted + 1e-4);
		float s = pixels / (float) gui;
		if (s < 1f) s = Math.min(1f, fit);
		scale = s;
		ox = (screenW - w * scale) / 2f;
		oy = (screenH - h * scale) / 2f;
	}

	public void begin(GuiGraphicsExtractor g) {
		hits.clear();
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(ox, oy);
		pose.scale(scale, scale);
	}

	public void end(GuiGraphicsExtractor g) {
		g.pose().popMatrix();
	}

	public int x(double screenX) {
		return (int) Math.floor((screenX - ox) / scale);
	}

	public int y(double screenY) {
		return (int) Math.floor((screenY - oy) / scale);
	}

	public boolean inside(double screenX, double screenY) {
		int x = x(screenX);
		int y = y(screenY);
		return x >= 0 && y >= 0 && x < w && y < h;
	}

	public void hit(int ax, int ay, int bx, int by, Runnable action) {
		hits.add(new Hit(ax, ay, bx, by, action));
	}

	/** Runs the topmost click target under the mouse; true if there was one. */
	public boolean click(double screenX, double screenY) {
		int x = x(screenX);
		int y = y(screenY);
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit hit = hits.get(i);
			if (x >= hit.ax && x < hit.bx && y >= hit.ay && y < hit.by) {
				hit.action.run();
				return true;
			}
		}
		return false;
	}

	public static boolean over(int mx, int my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	/** Shortens text with "…" until it fits. */
	public static String fit(Font font, String text, int width) {
		if (font.width(text) <= width) return text;
		String t = text;
		while (t.length() > 1 && font.width(t + "…") > width) t = t.substring(0, t.length() - 1);
		return t + "…";
	}

	/** Splits text into lines that fit (also on line breaks, so no "LF" boxes show up). */
	public static List<String> wrap(Font font, String text, int width) {
		List<String> out = new ArrayList<>();
		for (String para : text.replace("\r", "").split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String next = line.isEmpty() ? word : line + " " + word;
				if (font.width(next) > width && !line.isEmpty()) {
					out.add(line.toString());
					line = new StringBuilder(word);
				} else {
					line = new StringBuilder(next);
				}
			}
			out.add(line.toString());
		}
		return out;
	}

	/** A glass button; returns its right edge. */
	public int button(GuiGraphicsExtractor g, Font font, int mx, int my, int x, int y, int w, int h, String label, boolean accent, Runnable action) {
		boolean hover = over(mx, my, x, y, x + w, y + h);
		Glass.tile(g, x, y, x + w, y + h, 1f, hover || accent);
		if (accent) Glass.rim(g, x, y, x + w, y + h, 0.6f);
		g.centeredText(font, Component.literal(fit(font, label, w - 6)), x + w / 2, y + (h - 8) / 2, accent ? Glass.ACCENT : Glass.TEXT);
		hit(x, y, x + w, y + h, action);
		return x + w;
	}
}
