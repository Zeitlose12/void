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
	public int w;
	public int h;
	public float scale = 1;
	public float ox;
	public float oy;
	/** Most screen pixels per window unit (keeps a window from getting huge on big screens). */
	public int maxPixels = 3;
	/** Largest size relative to Minecraft's GUI scale (1 = exactly Minecraft's size, like Light). */
	public float maxScale = 1f;
	/** Extra size the user chose (below 1: smaller than Minecraft's GUI size, not snapped to whole pixels). */
	public float userScale = 1f;
	private final List<Hit> hits = new ArrayList<>();
	private final long openedAt = System.currentTimeMillis();
	private boolean animate = true;
	private boolean begun;
	private int scissors;
	private static boolean loggedFailure;

	private record Hit(int ax, int ay, int bx, int by, Runnable action) {}

	public DemonCanvas(int w, int h) {
		this.w = w;
		this.h = h;
	}

	/** A new window size (e.g. a smaller window for a menu with few buttons); call {@link #layout} after. */
	public void resize(int newW, int newH) {
		w = newW;
		h = newH;
	}

	/** Centre the window on a screen of this (GUI) size and pick the scale. */
	public void layout(int screenW, int screenH) {
		int gui = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		float fit = Math.min((screenW - 12f) / w, (screenH - 12f) / h);
		float wanted = Math.min(fit, 2f);
		int pixels = Math.min(maxPixels, (int) Math.floor(gui * wanted + 1e-4));
		// like Light: drawn in Minecraft's own GUI size, never blown up
		pixels = Math.min(pixels, Math.max(1, (int) Math.round(gui * maxScale)));
		float s = pixels / (float) gui;
		if (s < 1f) s = Math.min(1f, fit);
		if (userScale > 0f && userScale < 1f) s = Math.min(s * userScale, fit);
		scale = s;
		ox = (screenW - w * scale) / 2f;
		oy = (screenH - h * scale) / 2f;
	}

	/** No pop-in animation (e.g. when Hypixel swaps one recipe menu for the next). */
	public void noAnimation() {
		animate = false;
	}

	public void begin(GuiGraphicsExtractor g) {
		hits.clear();
		rightHits.clear();
		clips.clear();
		offX = 0;
		offY = 0;
		offDepth = 0;
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		begun = true;
		// short, soft pop-in when a window opens (120 ms)
		float t = animate ? Math.min(1f, (System.currentTimeMillis() - openedAt) / 120f) : 1f;
		float pop = 0.96f + 0.04f * (1f - (1f - t) * (1f - t));
		pose.translate(ox + w * scale * (1f - pop) / 2f, oy + h * scale * (1f - pop) / 2f);
		pose.scale(scale * pop, scale * pop);
	}

	public void end(GuiGraphicsExtractor g) {
		if (!begun) return;
		g.pose().popMatrix();
		begun = false;
	}

	/** A part of the window drawn in its own coordinates (e.g. a page inside the menu frame). */
	private int offX;
	private int offY;
	private int offDepth;

	public void pushOffset(GuiGraphicsExtractor g, int dx, int dy) {
		g.pose().pushMatrix();
		g.pose().translate(dx, dy);
		offDepth++;
		offX += dx;
		offY += dy;
	}

	public void popOffset(GuiGraphicsExtractor g, int dx, int dy) {
		if (offDepth <= 0) return;
		g.pose().popMatrix();
		offDepth--;
		offX -= dx;
		offY -= dy;
	}

	/** Visible areas (scissors): click targets are cut to them, so nothing hidden can be clicked. */
	private final java.util.ArrayDeque<int[]> clips = new java.util.ArrayDeque<>();

	public void scissor(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.enableScissor(x0, y0, x1, y1);
		scissors++;
		clips.push(new int[]{x0 + offX, y0 + offY, x1 + offX, y1 + offY});
	}

	public void unscissor(GuiGraphicsExtractor g) {
		if (scissors <= 0) return;
		g.disableScissor();
		scissors--;
		if (!clips.isEmpty()) clips.pop();
	}

	/**
	 * Draws a Demon window so that an error can never crash the game: on an error the drawing state is
	 * cleaned up, the error is logged once, and false is returned so the window can close or fall back.
	 */
	public boolean safe(GuiGraphicsExtractor g, Runnable body) {
		try {
			body.run();
			return true;
		} catch (RuntimeException e) {
			while (scissors > 0) unscissor(g);
			clips.clear();
			while (offDepth > 0) {
				g.pose().popMatrix();
				offDepth--;
			}
			offX = 0;
			offY = 0;
			end(g);
			if (!loggedFailure) com.mojang.logging.LogUtils.getLogger().warn("[Demon] A Demon window hit an error and was closed instead of crashing", e);
			loggedFailure = true;
			return false;
		}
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
		ax += offX;
		ay += offY;
		bx += offX;
		by += offY;
		int[] c = clips.peek();
		if (c != null) {
			ax = Math.max(ax, c[0]);
			ay = Math.max(ay, c[1]);
			bx = Math.min(bx, c[2]);
			by = Math.min(by, c[3]);
			if (bx <= ax || by <= ay) return;
		}
		hits.add(new Hit(ax, ay, bx, by, action));
	}

	/** A target for the right mouse button (no clip, no offset: for fixed buttons). */
	private final List<Hit> rightHits = new ArrayList<>();

	public void rightHit(int ax, int ay, int bx, int by, Runnable action) {
		rightHits.add(new Hit(ax + offX, ay + offY, bx + offX, by + offY, action));
	}

	/** Runs the topmost right-click target under the mouse; true if there was one. */
	public boolean clickRight(double screenX, double screenY) {
		int x = x(screenX);
		int y = y(screenY);
		for (int i = rightHits.size() - 1; i >= 0; i--) {
			Hit hit = rightHits.get(i);
			if (x >= hit.ax && x < hit.bx && y >= hit.ay && y < hit.by) {
				hit.action.run();
				return true;
			}
		}
		return false;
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

	/** Shortens a text component with "…" until it fits, keeping its colour. */
	public static net.minecraft.network.chat.Component fitComponent(Font font, net.minecraft.network.chat.Component text, int width) {
		if (font.width(text) <= width) return text;
		net.minecraft.network.chat.Style style = text.getStyle();
		if (style.getColor() == null) {
			for (net.minecraft.network.chat.Component part : text.getSiblings()) {
				if (part.getStyle().getColor() != null) {
					style = part.getStyle();
					break;
				}
			}
		}
		return net.minecraft.network.chat.Component.literal(fit(font, text.getString(), width)).withStyle(style);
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

	/** A button just wide enough for its text (at least minW); returns its right edge. */
	public int fitButton(GuiGraphicsExtractor g, Font font, int mx, int my, int x, int y, int minW, int h, String label, boolean accent, Runnable action) {
		return button(g, font, mx, my, x, y, Math.max(minW, font.width(label) + 14), h, label, accent, action);
	}

	/** A glass button; returns its right edge. */
	public int button(GuiGraphicsExtractor g, Font font, int mx, int my, int x, int y, int w, int h, String label, boolean accent, Runnable action) {
		boolean hover = over(mx, my, x, y, x + w, y + h);
		Glass.tile(g, x, y, x + w, y + h, 1f, hover || accent);
		if (accent) Glass.rim(g, x, y, x + w, y + h, 0.6f);
		g.centeredText(font, Component.literal(fit(font, label, w - 6)), x + w / 2, y + (h - 8) / 2, accent ? Glass.accent() : Glass.TEXT);
		hit(x, y, x + w, y + h, action);
		return x + w;
	}
}
