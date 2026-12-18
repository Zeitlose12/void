package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.LayerConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.ScreenConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetManager;
import de.hysky.skyblocker.skyblock.tabhud.util.PlayerListManager;
import de.hysky.skyblocker.skyblock.tabhud.widget.HudWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.TabHudWidget;
import de.hysky.skyblocker.utils.Location;
import de.hysky.skyblocker.utils.Utils;

/**
 * Demon's HUD editor panel on the left of Skyblocker's editor (all its features stay: drag, resize, hide,
 * remove, options): every widget with an on/off switch, Compact or Free, and HUD / Tab list.
 * The HUD is the same on every island (closing the editor copies it everywhere, except widgets marked "only on
 * this island"); the Tab list is set per island - pick the island at the top, or copy one island to all.
 */
public final class VoidHud {
	private static final int PANEL_W = 150;
	private static final int TRACK_W = 50;

	private VoidHud() {}

	private static int tabTicks;

	@Init
	public static void init() {
		// while Tab is held: refresh the tab widgets 5x a second, so animated names (SBO gradients) keep moving
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || !mc.options.keyPlayerList.isDown() || !Utils.isOnSkyblock()) return;
			if (++tabTicks % 4 == 0) PlayerListManager.updateListNow();
		});
		ScreenEvents.AFTER_INIT.register((_, screen, _, height) -> {
			if (!(screen instanceof WidgetsConfigurationScreen editor)) return;
			islandList = false;
			ScreenEvents.afterExtract(screen).register((_, g, mouseX, mouseY, _) -> drawPanel(g, editor, height, mouseX, mouseY));
			ScreenMouseEvents.allowMouseClick(screen).register((_, event) -> !clickPanel(editor, height, event.x(), event.y(), event.button()));
			ScreenMouseEvents.allowMouseScroll(screen).register((_, mouseX, mouseY, _, scrollY) -> {
				if (islandList) return false;
				if (!overPanel(editor, height, mouseX, mouseY)) return true;
				scroll = Math.max(0, scroll + (scrollY < 0 ? 1 : -1));
				return false;
			});
			ScreenEvents.remove(screen).register(_ -> sync(editor.getCurrentLocation()));
		});
	}

	private static boolean collapsed;
	private static int scroll;

	private static int top() {
		return 22;
	}

	private static boolean overPanel(WidgetsConfigurationScreen editor, int height, double mx, double my) {
		if (editor.voidSidePanelLeft()) return false;
		int w = collapsed ? COLLAPSED_W : PANEL_W;
		return mx >= 4 && mx < 4 + w && my >= top() && my < height - 4;
	}

	private static void drawPanel(GuiGraphicsExtractor g, WidgetsConfigurationScreen editor, int height, int mx, int my) {
		if (editor.voidSidePanelLeft()) return;
		Font font = Minecraft.getInstance().font;
		VoidSettings.Data d = VoidSettings.get();
		int x0 = 4;
		int y0 = top();
		if (collapsed) {
			boolean ch = mx >= x0 && mx < x0 + COLLAPSED_W && my >= y0 && my < y0 + 28;
			Glass.panel(g, x0, y0, x0 + COLLAPSED_W, y0 + 28, 1f);
			if (ch) Glass.round(g, x0 + 2, y0 + 2, x0 + COLLAPSED_W - 2, y0 + 26, Glass.argb(0.14f, 0xFFFFFF));
			bigArrow(g, font, "▸", x0 + COLLAPSED_W / 2, y0 + 8, ch);
			return;
		}
		editor.voidSnapshot();
		int x1 = x0 + PANEL_W;
		int y1 = height - 4;
		Glass.panel(g, x0, y0, x1, y1, 1f);
		g.text(font, Component.literal("Edit HUD").withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 8, Glass.TEXT, false);
		// fold the list away: a proper button, not a tiny arrow
		boolean fh = mx >= x1 - 24 && mx < x1 - 4 && my >= y0 + 3 && my < y0 + 19;
		Glass.round(g, x1 - 24, y0 + 3, x1 - 4, y0 + 19, Glass.argb(fh ? 0.22f : 0.10f, 0xFFFFFF));
		bigArrow(g, font, "◂", x1 - 14, y0 + 6, fh);

		// Kompakt | Frei
		int sy = y0 + 22;
		int half = (PANEL_W - 16) / 2;
		g.fill(x0 + 8, sy, x1 - 8, sy + 14, Glass.argb(0.08f, 0xFFFFFF));
		g.fill(d.hudCompact ? x0 + 9 : x0 + 8 + half, sy + 1, d.hudCompact ? x0 + 8 + half : x1 - 9, sy + 13, Glass.argb(0.22f, 0xFFFFFF));
		g.centeredText(font, Component.literal("Compact"), x0 + 8 + half / 2, sy + 3, d.hudCompact ? Glass.TEXT : Glass.TEXT_DIM);
		g.centeredText(font, Component.literal("Free"), x0 + 8 + half + half / 2, sy + 3, d.hudCompact ? Glass.TEXT_DIM : Glass.TEXT);

		// HUD: the same everywhere / Tab list: which island
		int oy = sy + 20;
		boolean tabLayer = editor.voidLayer() == WidgetManager.ScreenLayer.MAIN_TAB;
		if (tabLayer) {
			boolean ih = mx >= x0 + 8 && mx < x1 - 8 && my >= oy && my < oy + 14;
			g.fill(x0 + 8, oy, x1 - 8, oy + 14, Glass.argb(ih || islandList ? 0.16f : 0.08f, 0xFFFFFF));
			Glass.rimColor(g, x0 + 8, oy, x1 - 8, oy + 14, 0.6f, Glass.tabColor());
			String isl = "Island: " + editor.getCurrentLocation().toString();
			while (isl.length() > 9 && font.width(isl) > PANEL_W - 34) isl = isl.substring(0, isl.length() - 2) + "…";
			g.text(font, Component.literal(isl), x0 + 12, oy + 3, Glass.TEXT, false);
			g.text(font, Component.literal(islandList ? "▴" : "▾"), x1 - 16, oy + 3, Glass.TEXT, false);
		} else {
			g.text(font, Component.literal("● Same on every island"), x0 + 8, oy + 3, Glass.accentLight(), false);
		}

		// background darkness slider
		int by = oy + 18;
		g.text(font, Component.literal("Background"), x0 + 8, by + 2, Glass.TEXT, false);
		int tx0 = x1 - 8 - TRACK_W;
		g.fill(tx0, by + 5, tx0 + TRACK_W, by + 7, Glass.argb(0.18f, 0xFFFFFF));
		g.fill(tx0, by + 5, tx0 + Math.round(TRACK_W * d.hudBackground), by + 7, Glass.accent());
		int knob = tx0 + Math.round(TRACK_W * d.hudBackground);
		g.fill(knob - 2, by + 2, knob + 2, by + 10, 0xFFFFFFFF);
		g.text(font, Component.literal(Math.round(d.hudBackground * 100) + "%"), tx0 - 26, by + 2, Glass.TEXT_DIM, false);

		// selected widget: only on this island
		HudWidget selected = editor.voidSelectedWidget();
		// what you edit: the HUD (always on screen) or the Tab list (while holding Tab) - big and clear
		boolean tab = editor.voidLayer() == WidgetManager.ScreenLayer.MAIN_TAB;
		int ey = oy + 36;
		g.text(font, Component.literal("You are editing:"), x0 + 8, ey, Glass.TEXT_DIM, false);
		int ly = ey + 11;
		int lhalf = (PANEL_W - 16) / 2;
		g.fill(x0 + 8, ly, x1 - 8, ly + 18, Glass.argb(0.08f, 0xFFFFFF));
		int ax0 = tab ? x0 + 8 + lhalf : x0 + 9;
		int ax1 = tab ? x1 - 9 : x0 + 8 + lhalf;
		int col = tab ? Glass.tabColor() : Glass.accentRgb();
		g.fill(ax0, ly + 1, ax1, ly + 17, Glass.argb(0.35f, col));
		Glass.rim(g, ax0, ly + 1, ax1, ly + 17, 0.5f);
		g.centeredText(font, Component.literal("HUD").withStyle(tab ? ChatFormatting.RESET : ChatFormatting.BOLD), x0 + 8 + lhalf / 2, ly + 5, tab ? Glass.accentLight() : Glass.TEXT);
		g.centeredText(font, Component.literal("Tab list").withStyle(tab ? ChatFormatting.BOLD : ChatFormatting.RESET), x0 + 8 + lhalf + lhalf / 2, ly + 5, tab ? Glass.TEXT : 0xFFC9B0FF);
		boolean oh = mx >= x0 + 8 && mx < x1 - 8 && my >= ly + 21 && my < ly + 33;
		g.text(font, Component.literal("More options ›"), x0 + 8, ly + 23, oh ? Glass.accent() : Glass.TEXT_DIM, false);

		int listTop = listTop(oy);
		if (selected != null && !tabLayer) {
			boolean only = d.hudIslandOnly.contains(selected.getInternalID());
			g.text(font, Component.literal("Only on this island"), x0 + 8, listTop + 2, Glass.TEXT, false);
			Glass.toggle(g, x1 - 26, listTop + 1, only, 1f);
			listTop += 16;
		}
		g.fill(x0 + 6, listTop, x1 - 6, listTop + 1, Glass.argb(0.14f, 0xFFFFFF));
		listTop += 4;

		// widget list in two groups: HUD features and info from Hypixel's tab list
		int resetY = y1 - 20;
		if (tabLayer) {
			// copy this island's tab list to every island (click twice)
			int cy = resetY - 18;
			boolean chh = mx >= x0 + 8 && mx < x1 - 8 && my >= cy && my < cy + 14;
			boolean armed = copyArmedAt > 0 && System.currentTimeMillis() - copyArmedAt < 4000;
			g.fill(x0 + 8, cy, x1 - 8, cy + 14, Glass.argb(chh ? 0.20f : 0.08f, armed ? 0xFF5A5A : 0xFFFFFF));
			g.centeredText(font, Component.literal(armed ? "Click again to copy" : "Copy to all islands"), (x0 + x1) / 2, cy + 3, armed ? 0xFFFF9B9B : Glass.TEXT_DIM);
		}
		boolean resetHover = mx >= x0 + 8 && mx < x1 - 8 && my >= resetY && my < resetY + 14;
		g.fill(x0 + 8, resetY, x1 - 8, resetY + 14, Glass.argb(resetHover ? 0.22f : 0.10f, 0xFFFFFF));
		g.centeredText(font, Component.literal("↺ Reset"), (x0 + x1) / 2, resetY + 3, Glass.TEXT);
		List<Row> rows = rows(editor, listTop, resetY - 4 - (tabLayer ? 18 : 0));
		for (Row row : rows) {
			int ry = row.y;
			if (row.widget == null) {
				int c = row.tabGroup ? Glass.tabColor() : Glass.accentRgb();
				boolean active = row.tabGroup == tab;
				boolean hh = mx >= x0 + 4 && mx < x1 - 4 && my >= ry && my < ry + row.h;
				if (hh && !active) g.fill(x0 + 4, ry, x1 - 4, ry + row.h, Glass.argb(0.06f, 0xFFFFFF));
				g.fill(x0 + 8, ry + 1, x0 + 10, ry + 9, Glass.argb(1f, c));
				g.text(font, Component.literal(row.tabGroup ? "Tab list" : "HUD").withStyle(ChatFormatting.BOLD), x0 + 14, ry + 1, Glass.argb(1f, c), false);
				String sub = row.tabGroup ? (active ? "Only while holding Tab" : "Click to edit the Tab list") : (active ? "Always on screen" : "Click to edit the HUD");
				g.text(font, Component.literal(sub), x0 + 8, ry + 12, Glass.TEXT_DIM, false);
				continue;
			}
			HudWidget w = row.widget;
			boolean dim = row.tabGroup != tab;
			boolean h = mx >= x0 + 4 && mx < x1 - 4 && my >= ry && my < ry + 14;
			if (h) g.fill(x0 + 4, ry, x1 - 4, ry + 14, Glass.argb(0.08f, 0xFFFFFF));
			if (selected == w) g.fill(x0 + 4, ry + 2, x0 + 6, ry + 12, Glass.argb(1f, row.tabGroup ? Glass.tabColor() : Glass.accentRgb()));
			String name = w.getInformation().displayName().getString();
			while (name.length() > 3 && font.width(name) > PANEL_W - 44) name = name.substring(0, name.length() - 2) + "…";
			g.text(font, Component.literal(name), x0 + 9, ry + 3, dim ? 0xFF8A8F9C : Glass.TEXT, false);
			Glass.toggle(g, x1 - 26, ry + 2, editor.voidIsShown(w), dim ? 0.6f : 1f);
		}
		if (moreBelow) g.centeredText(font, Component.literal("Scroll: more"), (x0 + x1) / 2, resetY - 10 - (tabLayer ? 18 : 0), Glass.TEXT_DIM);
		if (tabLayer && islandList) drawIslands(g, font, editor, mx, my);
	}

	private static final int COLLAPSED_W = 20;
	/** The island list next to the panel (Tab list only). */
	private static boolean islandList;
	private static long copyArmedAt;

	/** A bigger arrow (1.6×) for fold / unfold. */
	private static void bigArrow(GuiGraphicsExtractor g, Font font, String arrow, int cx, int y, boolean hover) {
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(1.6f, 1.6f);
		g.text(font, Component.literal(arrow), -font.width(arrow) / 2, 0, hover ? Glass.accentLight() : Glass.TEXT, false);
		g.pose().popMatrix();
	}

	private static List<Location> islands() {
		List<Location> all = new ArrayList<>(WidgetManager.ALLOWED_LOCATIONS);
		all.sort(java.util.Comparator.comparing(Location::toString));
		return all;
	}

	private static final int ISLAND_COLS = 3;
	private static final int ISLAND_COL_W = 112;
	private static final int ISLAND_ROW_H = 14;
	/** Where the island picker was drawn (clicks use the same place). */
	private static int islX;
	private static int islY;
	private static int islRows;

	/** The island picker: a dark window in the middle of the screen, everything behind it dimmed and not clickable. */
	private static void drawIslands(GuiGraphicsExtractor g, Font font, WidgetsConfigurationScreen editor, int mx, int my) {
		List<Location> all = islands();
		islRows = (all.size() + ISLAND_COLS - 1) / ISLAND_COLS;
		int w = ISLAND_COLS * ISLAND_COL_W + 16;
		int h = islRows * ISLAND_ROW_H + 34;
		islX = (g.guiWidth() - w) / 2;
		islY = Math.max(4, (g.guiHeight() - h) / 2);
		g.nextStratum();
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xB0000000);
		Glass.round(g, islX, islY, islX + w, islY + h, 0xF2101218);
		Glass.rimColor(g, islX, islY, islX + w, islY + h, 0.7f, Glass.tabColor());
		g.text(font, Component.literal("Tab list for which island?").withStyle(ChatFormatting.BOLD), islX + 10, islY + 9, Glass.TEXT, false);
		String hint = "Click outside = cancel";
		g.text(font, Component.literal(hint), islX + w - 10 - font.width(hint), islY + 9, Glass.TEXT_DIM, false);
		for (int i = 0; i < all.size(); i++) {
			Location loc = all.get(i);
			int cx = islX + 8 + (i / islRows) * ISLAND_COL_W;
			int cy = islY + 26 + (i % islRows) * ISLAND_ROW_H;
			boolean cur = loc == editor.getCurrentLocation();
			boolean hov = mx >= cx && mx < cx + ISLAND_COL_W - 4 && my >= cy && my < cy + ISLAND_ROW_H - 1;
			if (cur || hov) Glass.round(g, cx, cy, cx + ISLAND_COL_W - 4, cy + ISLAND_ROW_H - 1, Glass.argb(cur ? 0.34f : 0.14f, cur ? Glass.tabColor() : 0xFFFFFF));
			String name = loc.toString();
			while (name.length() > 3 && font.width(name) > ISLAND_COL_W - 14) name = name.substring(0, name.length() - 2) + "…";
			g.text(font, Component.literal(name), cx + 5, cy + 3, cur || hov ? Glass.TEXT : 0xFFB8BDC8, false);
		}
	}

	/** Any click while the picker is open: pick an island, or close it. Nothing behind it gets the click. */
	private static boolean clickIslands(WidgetsConfigurationScreen editor, double mx, double my) {
		List<Location> all = islands();
		int col = (int) Math.floor((mx - islX - 8) / ISLAND_COL_W);
		int row = (int) Math.floor((my - islY - 26) / ISLAND_ROW_H);
		int i = col * islRows + row;
		if (col >= 0 && col < ISLAND_COLS && row >= 0 && row < islRows && i < all.size()) {
			Location old = editor.getCurrentLocation();
			editor.setCurrentScreenLayer(editor.voidLayer());
			sync(old);
			editor.setCurrentLocation(all.get(i));
		}
		islandList = false;
		return true;
	}

	private static boolean moreBelow;

	private static int listTop(int oy) {
		return oy + 36 + 11 + 18 + 18;
	}

	/** A row of the widget list: a group header (widget == null) or a widget. */
	private record Row(int y, int h, @Nullable HudWidget widget, boolean tabGroup) {}

	/** Widgets that show what Hypixel's tab list says (vs Demon / Skyblocker HUD features). */
	public static boolean fromTabList(HudWidget w) {
		return w instanceof TabHudWidget;
	}

	/** The visible rows from the scroll position on; draw and click use the same layout. */
	private static List<Row> rows(WidgetsConfigurationScreen editor, int top, int bottom) {
		List<HudWidget> all = editor.voidAvailableWidgets();
		List<Object> flat = new ArrayList<>();
		flat.add(Boolean.FALSE);
		for (HudWidget w : all) if (!fromTabList(w)) flat.add(w);
		flat.add(Boolean.TRUE);
		for (HudWidget w : all) if (fromTabList(w)) flat.add(w);
		scroll = Math.max(0, Math.min(scroll, flat.size() - 1));
		List<Row> out = new ArrayList<>();
		int y = top;
		boolean tabGroup = false;
		for (int i = 0; i < flat.size(); i++) {
			Object o = flat.get(i);
			if (o instanceof Boolean b) tabGroup = b;
			if (i < scroll) continue;
			boolean header = o instanceof Boolean;
			int gap = header && !out.isEmpty() ? 6 : 0;
			int h = header ? 24 : 14;
			if (y + gap + h > bottom) {
				moreBelow = true;
				return out;
			}
			out.add(header ? new Row(y + gap, 22, null, tabGroup) : new Row(y, 14, (HudWidget) o, tabGroup));
			y += gap + h;
		}
		moreBelow = false;
		return out;
	}

	/** True when the click was on the panel (then the editor doesn't get it). */
	private static boolean clickPanel(WidgetsConfigurationScreen editor, int height, double mx, double my, int button) {
		if (islandList) {
			// the picker is open: nothing behind it can be clicked
			if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return clickIslands(editor, mx, my);
			islandList = false;
			return true;
		}
		if (!overPanel(editor, height, mx, my) || button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		VoidSettings.Data d = VoidSettings.get();
		int x0 = 4;
		int y0 = top();
		if (collapsed) {
			collapsed = false;
			return true;
		}
		int x1 = x0 + PANEL_W;
		if (my >= height - 24 && my < height - 10) {
			editor.voidReset();
			d.hudCompact = false;
			VoidSettings.save();
			return true;
		}
		if (my < y0 + 20 && mx >= x1 - 24) {
			collapsed = true;
			islandList = false;
			return true;
		}
		int sy = y0 + 22;
		if (my >= sy && my < sy + 14) {
			boolean compact = mx < x0 + 8 + (PANEL_W - 16) / 2;
			d.hudCompact = compact;
			VoidSettings.save();
			if (compact) editor.voidCompact();
			return true;
		}
		int oy = sy + 20;
		boolean tabLayer = editor.voidLayer() == WidgetManager.ScreenLayer.MAIN_TAB;
		if (my >= oy && my < oy + 14) {
			if (tabLayer) islandList = !islandList;
			return true;
		}
		if (tabLayer && my >= height - 4 - 20 - 18 && my < height - 4 - 20 - 4) {
			long now = System.currentTimeMillis();
			if (copyArmedAt > 0 && now - copyArmedAt < 4000) {
				copyArmedAt = 0;
				editor.setCurrentScreenLayer(editor.voidLayer());
				copyTab(editor.getCurrentLocation());
			} else {
				copyArmedAt = now;
			}
			return true;
		}
		HudWidget selected = tabLayer ? null : editor.voidSelectedWidget();
		int by = oy + 18;
		if (my >= by && my < by + 14) {
			int tx0 = x1 - 8 - TRACK_W;
			if (mx >= tx0 - 4) {
				d.hudBackground = (float) Math.max(0, Math.min(1, (mx - tx0) / TRACK_W));
				VoidSettings.save();
			}
			return true;
		}
		int ly = oy + 36 + 11;
		if (my >= ly && my < ly + 18) {
			editor.setCurrentScreenLayer(mx < x0 + 8 + (PANEL_W - 16) / 2 ? WidgetManager.ScreenLayer.HUD : WidgetManager.ScreenLayer.MAIN_TAB);
			return true;
		}
		if (my >= ly + 21 && my < ly + 33) {
			editor.voidOpenOptions();
			return true;
		}
		int listTop = listTop(oy);
		if (selected != null) {
			if (my >= listTop && my < listTop + 14) {
				String id = selected.getInternalID();
				if (!d.hudIslandOnly.remove(id)) d.hudIslandOnly.add(id);
				VoidSettings.save();
				return true;
			}
			listTop += 16;
		}
		listTop += 4;
		for (Row row : rows(editor, listTop, height - 4 - 20 - 4)) {
			if (my < row.y || my >= row.y + row.h) continue;
			if (row.widget == null) {
				// a group header switches to what that group is for
				editor.setCurrentScreenLayer(row.tabGroup ? WidgetManager.ScreenLayer.MAIN_TAB : WidgetManager.ScreenLayer.HUD);
			} else {
				editor.voidToggle(row.widget);
				if (d.hudCompact) editor.voidCompact();
			}
			break;
		}
		return true;
	}

	/**
	 * The HUD (what is always on screen) is the same on every island: what you set on {@code source} is copied to
	 * all others - except widgets marked "only on this island" and widgets an island can't have. Removed HUD
	 * widgets disappear everywhere too. The Tab list is NOT copied: every island has its own.
	 */
	public static void sync(@Nullable Location source) {
		VoidSettings.Data d = VoidSettings.get();
		if (source == null || !WidgetManager.ALLOWED_LOCATIONS.contains(source)) return;
		try {
			LayerConfig src = WidgetManager.getScreenConfig(source).get(WidgetManager.ScreenLayer.HUD);
			for (Location loc : WidgetManager.ALLOWED_LOCATIONS) {
				if (loc == source) continue;
				LayerConfig dst = WidgetManager.getScreenConfig(loc).get(WidgetManager.ScreenLayer.HUD);
				for (Map.Entry<String, WidgetConfig> e : src.widgets().entrySet()) {
					String id = e.getKey();
					if (d.hudIslandOnly.contains(id)) continue;
					HudWidget widget = WidgetManager.WIDGET_INSTANCES.get(id);
					if (widget == null || !widget.getInformation().available().test(loc)) continue;
					WidgetConfig cfg = e.getValue();
					dst.widgets().put(id, new WidgetConfig(cfg.config().map(JsonObject::deepCopy), cfg.position()));
				}
				// taken off the HUD here (and possible here) -> off everywhere
				dst.widgets().keySet().removeIf(id -> {
					if (src.widgets().containsKey(id) || d.hudIslandOnly.contains(id)) return false;
					HudWidget widget = WidgetManager.WIDGET_INSTANCES.get(id);
					return widget != null && widget.getInformation().available().test(source);
				});
			}
			WidgetManager.saveConfig();
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Demon] Could not copy the HUD layout to the other islands", e);
		}
	}

	/** "Copy to all islands" in the Tab list: this island's tab layout (and hidden tab widgets) everywhere. */
	private static void copyTab(Location source) {
		if (!WidgetManager.ALLOWED_LOCATIONS.contains(source)) return;
		try {
			ScreenConfig from = WidgetManager.getScreenConfig(source);
			for (Location loc : WidgetManager.ALLOWED_LOCATIONS) {
				if (loc == source) continue;
				ScreenConfig to = WidgetManager.getScreenConfig(loc);
				for (WidgetManager.ScreenLayer layer : new WidgetManager.ScreenLayer[]{WidgetManager.ScreenLayer.MAIN_TAB, WidgetManager.ScreenLayer.SECONDARY_TAB}) {
					LayerConfig src = from.get(layer);
					LayerConfig dst = to.get(layer);
					dst.widgets().clear();
					for (Map.Entry<String, WidgetConfig> e : src.widgets().entrySet()) {
						HudWidget widget = WidgetManager.WIDGET_INSTANCES.get(e.getKey());
						if (widget == null || !widget.getInformation().available().test(loc)) continue;
						dst.widgets().put(e.getKey(), new WidgetConfig(e.getValue().config().map(JsonObject::deepCopy), e.getValue().position()));
					}
				}
				try {
					to.hiddenTabWidgets().clear();
					to.hiddenTabWidgets().addAll(from.hiddenTabWidgets());
				} catch (UnsupportedOperationException _) {
					// that island keeps its own hidden widgets
				}
			}
			WidgetManager.saveConfig();
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Demon] Could not copy the tab list to the other islands", e);
		}
	}
}
