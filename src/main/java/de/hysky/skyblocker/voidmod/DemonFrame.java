package de.hysky.skyblocker.voidmod;

import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The frame of the /demon menu, shared by its pages (settings, RNG Drops): style A is one glass window with a
 * header bar and a sidebar (like Light), style C three floating panels with gaps (sidebar, header, content).
 * Everything is in the window's own coordinates of a {@link DemonCanvas} of {@link #W} x {@link #H}.
 */
public final class DemonFrame {
	public static final int W = 640;
	public static final int H = 400;
	public static final int SIDE = 138;
	public static final int HEADER = 28;
	private static final int GAP = 8;

	/** One entry of the sidebar. {@code bottom} entries sit at the bottom under a line (RNG Drops, Settings…). */
	public record Item(String key, String label, @Nullable ItemStack icon, boolean bottom, Runnable action) {}

	private DemonFrame() {}

	public static boolean floating() {
		return Glass.floatingMenu();
	}

	/** Content area: left, top, right, bottom. */
	public static int left() {
		return floating() ? SIDE + GAP + 10 : SIDE + 10;
	}

	public static int top() {
		return floating() ? HEADER + 8 + GAP + 8 : HEADER + 8;
	}

	public static int right() {
		return floating() ? W - 12 : W - 12;
	}

	public static int bottom() {
		return H - 8;
	}

	/** Where the header's search field is: x0, y0, x1, y1. */
	public static int[] searchBox() {
		return floating() ? new int[]{W - 196, 11, W - 30, 25} : new int[]{W - 196, 7, W - 30, 21};
	}

	/** Draws the window(s), the header (title, where you are, close) and the sidebar. */
	public static void draw(GuiGraphicsExtractor g, Font ui, DemonCanvas canvas, int mx, int my, String page, String subtitle,
			List<Item> items, String activeKey, Runnable close) {
		int accent = Glass.accentRgb();
		if (floating()) {
			// sidebar panel with the name on top
			Glass.floating(g, 0, 0, SIDE, H, 1f);
			Component name = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
			g.text(ui, name, 12, 11, Glass.accent(), true);
			g.text(ui, Component.literal(version()), 16 + ui.width(name), 11, Glass.TEXT_DIM, true);
			String on = DemonOnline.label();
			int room = SIDE - 6 - (20 + ui.width(name) + ui.width(version()));
			// "· 1 online", or shorter "· 1 on" / "· 1" when the version is long (v100, v100.1)
			if (!on.isEmpty() && ui.width(on) > room) on = on.replace(" online", " on");
			if (!on.isEmpty() && ui.width(on) > room) on = on.replace(" on", "");
			if (!on.isEmpty() && ui.width(on) <= room) {
				g.text(ui, Component.literal(on), 20 + ui.width(name) + ui.width(version()), 11, 0xFF97C459, true);
			}
			// header panel: page name and what it is
			Glass.floating(g, SIDE + GAP, 0, W, HEADER + 8, 1f);
			Component pageName = Component.literal(page).withStyle(ChatFormatting.BOLD);
			g.text(ui, pageName, SIDE + GAP + 12, 7, Glass.TEXT, true);
			credits(g, ui, SIDE + GAP + 18 + ui.width(pageName), 7);
			g.text(ui, Component.literal(subtitle), SIDE + GAP + 12, 19, Glass.TEXT_DIM, true);
			// content panel
			Glass.floating(g, SIDE + GAP, HEADER + 8 + GAP, W, H, 1f);
			closeButton(g, ui, canvas, mx, my, W - 24, 11, close);
			sidebar(g, ui, canvas, mx, my, items, activeKey, 0, 28, SIDE, H - 6, true);
		} else {
			Glass.panel(g, 0, 0, W, H, 1f);
			// header bar with an accent line under it
			Glass.round(g, 1, 1, W - 1, HEADER, Glass.argb(0.06f, 0xFFFFFF));
			g.fill(1, HEADER, W - 1, HEADER + 1, Glass.argb(0.55f, accent));
			Component title = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
			g.text(ui, title, 12, 10, Glass.accent(), true);
			int vx = 16 + ui.width(title);
			g.text(ui, Component.literal(version()), vx, 10, Glass.TEXT_DIM, true);
			String on = DemonOnline.label();
			if (!on.isEmpty()) {
				g.text(ui, Component.literal(on), vx + ui.width(version()) + 4, 10, 0xFF97C459, true);
				vx += ui.width(on) + 4;
			}
			int px = vx + ui.width(version()) + 8;
			Component pageText = Component.literal("› " + page);
			g.text(ui, pageText, px, 10, Glass.TEXT_DIM, true);
			credits(g, ui, px + ui.width(pageText) + 8, 10);
			closeButton(g, ui, canvas, mx, my, W - 24, 7, close);
			// sidebar in its own soft box
			Glass.round(g, 6, HEADER + 7, SIDE, H - 7, Glass.argb(0.035f, 0xFFFFFF));
			sidebar(g, ui, canvas, mx, my, items, activeKey, 6, HEADER + 11, SIDE, H - 11, false);
		}
	}

	private static @org.jspecify.annotations.Nullable String version;

	/** "v46" from the mod version (…+demon.46). */
	static String version() {
		if (version == null) {
			String v = de.hysky.skyblocker.SkyblockerMod.VERSION;
			int i = v.lastIndexOf("demon.");
			String n = i >= 0 ? v.substring(i + 6) : v;
			// "62+26.2" (the jar adds the Minecraft version) -> "62"
			int plus = n.indexOf('+');
			version = "v" + (plus > 0 ? n.substring(0, plus) : n);
		}
		return version;
	}

	/** Small credits line, cut short before the search box. */
	private static void credits(GuiGraphicsExtractor g, Font ui, int x, int y) {
		int max = searchBox()[0] - 10 - x;
		if (max < 30) return;
		g.text(ui, Component.literal(DemonCanvas.fit(ui, "by Grundsteuer · based on Skyblocker", max)), x, y, 0xFF6E7380, true);
	}

	private static void closeButton(GuiGraphicsExtractor g, Font ui, DemonCanvas canvas, int mx, int my, int x, int y, Runnable close) {
		boolean h = DemonCanvas.over(mx, my, x, y, x + 16, y + 14);
		Glass.round(g, x, y, x + 16, y + 14, Glass.argb(h ? 0.20f : 0.08f, h ? 0xFF5A5A : 0xFFFFFF));
		g.centeredText(ui, Component.literal("✕"), x + 8, y + 3, Glass.TEXT);
		canvas.hit(x, y, x + 16, y + 14, close);
	}

	/** A group title in the sidebar ("Skyblocker features", "Demon tools" …): only text, no click. */
	public static Item header(String label, boolean bottom) {
		return new Item("#" + label, label, null, bottom, () -> {});
	}

	private static boolean isHeader(Item i) {
		return i.key.startsWith("#");
	}

	private static final int HEADER_ROW = 12;

	private static void sidebar(GuiGraphicsExtractor g, Font ui, DemonCanvas canvas, int mx, int my, List<Item> items, String activeKey,
			int x0, int y0, int x1, int y1, boolean floating) {
		int top = 0;
		int topHeaders = 0;
		int bottom = 0;
		int bottomHeaders = 0;
		for (Item i : items) {
			if (i.bottom) {
				if (isHeader(i)) bottomHeaders++;
				else bottom++;
			} else if (isHeader(i)) {
				topHeaders++;
			} else {
				top++;
			}
		}
		int brow = floating ? 19 : 16;
		int bottomH = bottom * brow + bottomHeaders * HEADER_ROW;
		int room = y1 - y0 - bottomH - 10 - topHeaders * HEADER_ROW;
		// rows get a bit tighter when there are many categories, so everything always fits
		int row = Math.max(13, Math.min(floating ? 20 : 17, top == 0 ? 17 : room / top));
		int y = y0;
		for (Item i : items) {
			if (i.bottom) continue;
			if (isHeader(i)) {
				y = groupTitle(g, ui, i.label, x0, y);
				continue;
			}
			entry(g, ui, canvas, mx, my, i, i.key.equals(activeKey), x0, y, x1, row, floating);
			y += row;
		}
		int by = y1 - bottomH;
		g.fill(x0 + 8, by - 5, x1 - 8, by - 4, Glass.argb(0.12f, 0xFFFFFF));
		for (Item i : items) {
			if (!i.bottom) continue;
			if (isHeader(i)) {
				by = groupTitle(g, ui, i.label, x0, by);
				continue;
			}
			entry(g, ui, canvas, mx, my, i, i.key.equals(activeKey), x0, by, x1, brow, floating);
			by += brow;
		}
	}

	private static int groupTitle(GuiGraphicsExtractor g, Font ui, String label, int x0, int y) {
		g.pose().pushMatrix();
		g.pose().translate(x0 + 10, y + 3);
		g.pose().scale(0.75f, 0.75f);
		g.text(ui, Component.literal(label), 0, 0, 0xFF7C8190, false);
		g.pose().popMatrix();
		return y + HEADER_ROW;
	}

	private static void entry(GuiGraphicsExtractor g, Font ui, DemonCanvas canvas, int mx, int my, Item item, boolean active,
			int x0, int y, int x1, int row, boolean floating) {
		int h = row - 2;
		boolean hover = DemonCanvas.over(mx, my, x0 + 4, y, x1 - 4, y + h);
		int accent = Glass.accentRgb();
		if (active) {
			if (floating) {
				Glass.round(g, x0 + 5, y, x1 - 5, y + h, Glass.argb(0.14f, 0xFFFFFF));
			} else {
				Glass.round(g, x0 + 4, y, x1 - 4, y + h, Glass.argb(0.18f, accent));
				Glass.rimColor(g, x0 + 4, y, x1 - 4, y + h, 0.55f, accent);
				g.fill(x0 + 4, y + 3, x0 + 6, y + h - 3, Glass.accent());
			}
		} else if (hover) {
			Glass.round(g, x0 + 4, y, x1 - 4, y + h, Glass.argb(0.07f, 0xFFFFFF));
		}
		int textX = x0 + 12;
		if (item.icon != null) {
			int ix = x0 + 10;
			int iy = y + (h - 10) / 2;
			if (floating) Glass.round(g, ix - 2, iy - 2, ix + 12, iy + 12, Glass.argb(active ? 0.35f : 0.08f, active ? accent : 0xFFFFFF));
			g.pose().pushMatrix();
			g.pose().translate(ix, iy);
			g.pose().scale(0.625f, 0.625f);
			g.item(item.icon, 0, 0);
			g.pose().popMatrix();
			textX = x0 + (floating ? 30 : 26);
		}
		int color = active ? (floating ? Glass.TEXT : Glass.accentLight()) : hover ? Glass.TEXT : Glass.TEXT_DIM;
		g.text(ui, Component.literal(DemonCanvas.fit(ui, item.label, x1 - 8 - textX)), textX, y + (h - 8) / 2 + 1, color, true);
		canvas.hit(x0 + 4, y, x1 - 4, y + h, item.action);
	}
}
