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
 * Void's HUD editor panel on the left of Skyblocker's editor (all its features stay: drag, resize, hide,
 * remove, options): every widget of this island with an on/off switch, Kompakt (tidy columns) or Frei,
 * "One layout for all islands" and, for the selected widget, "Only on this island".
 * With one layout on, closing the editor copies what you set here to every island - except widgets
 * marked "only on this island" and widgets an island doesn't have (they keep their own place).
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
			ScreenEvents.afterExtract(screen).register((_, g, mouseX, mouseY, _) -> drawPanel(g, editor, height, mouseX, mouseY));
			ScreenMouseEvents.allowMouseClick(screen).register((_, event) -> !clickPanel(editor, height, event.x(), event.y(), event.button()));
			ScreenMouseEvents.allowMouseScroll(screen).register((_, mouseX, mouseY, _, scrollY) -> {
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
		int w = collapsed ? 16 : PANEL_W;
		return mx >= 4 && mx < 4 + w && my >= top() && my < height - 4;
	}

	private static void drawPanel(GuiGraphicsExtractor g, WidgetsConfigurationScreen editor, int height, int mx, int my) {
		if (editor.voidSidePanelLeft()) return;
		Font font = Minecraft.getInstance().font;
		VoidSettings.Data d = VoidSettings.get();
		int x0 = 4;
		int y0 = top();
		if (collapsed) {
			Glass.panel(g, x0, y0, x0 + 16, y0 + 20, 1f);
			g.text(font, Component.literal("▸"), x0 + 5, y0 + 6, Glass.TEXT, false);
			return;
		}
		editor.voidSnapshot();
		int x1 = x0 + PANEL_W;
		int y1 = height - 4;
		Glass.panel(g, x0, y0, x1, y1, 1f);
		g.text(font, Component.literal("Edit HUD").withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 8, Glass.TEXT, false);
		g.text(font, Component.literal("◂"), x1 - 12, y0 + 8, Glass.TEXT_DIM, false);

		// Kompakt | Frei
		int sy = y0 + 22;
		int half = (PANEL_W - 16) / 2;
		g.fill(x0 + 8, sy, x1 - 8, sy + 14, Glass.argb(0.08f, 0xFFFFFF));
		g.fill(d.hudCompact ? x0 + 9 : x0 + 8 + half, sy + 1, d.hudCompact ? x0 + 8 + half : x1 - 9, sy + 13, Glass.argb(0.22f, 0xFFFFFF));
		g.centeredText(font, Component.literal("Compact"), x0 + 8 + half / 2, sy + 3, d.hudCompact ? Glass.TEXT : Glass.TEXT_DIM);
		g.centeredText(font, Component.literal("Free"), x0 + 8 + half + half / 2, sy + 3, d.hudCompact ? Glass.TEXT_DIM : Glass.TEXT);

		// one layout
		int oy = sy + 20;
		g.text(font, Component.literal("One layout for all islands"), x0 + 8, oy + 2, Glass.TEXT, false);
		Glass.toggle(g, x1 - 26, oy + 1, d.hudOneLayout, 1f);

		// background darkness slider
		int by = oy + 18;
		g.text(font, Component.literal("Background"), x0 + 8, by + 2, Glass.TEXT, false);
		int tx0 = x1 - 8 - TRACK_W;
		g.fill(tx0, by + 5, tx0 + TRACK_W, by + 7, Glass.argb(0.18f, 0xFFFFFF));
		g.fill(tx0, by + 5, tx0 + Math.round(TRACK_W * d.hudBackground), by + 7, Glass.ACCENT);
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
		int col = tab ? TAB_COLOR : HUD_COLOR;
		g.fill(ax0, ly + 1, ax1, ly + 17, Glass.argb(0.35f, col));
		Glass.rim(g, ax0, ly + 1, ax1, ly + 17, 0.5f);
		g.centeredText(font, Component.literal("HUD").withStyle(tab ? ChatFormatting.RESET : ChatFormatting.BOLD), x0 + 8 + lhalf / 2, ly + 5, tab ? 0xFF9FE1CB : Glass.TEXT);
		g.centeredText(font, Component.literal("Tab list").withStyle(tab ? ChatFormatting.BOLD : ChatFormatting.RESET), x0 + 8 + lhalf + lhalf / 2, ly + 5, tab ? Glass.TEXT : 0xFFC9B0FF);
		boolean oh = mx >= x0 + 8 && mx < x1 - 8 && my >= ly + 21 && my < ly + 33;
		g.text(font, Component.literal("More options ›"), x0 + 8, ly + 23, oh ? Glass.ACCENT : Glass.TEXT_DIM, false);

		int listTop = listTop(oy);
		if (selected != null) {
			boolean only = d.hudIslandOnly.contains(selected.getInternalID());
			g.text(font, Component.literal("Only on this island"), x0 + 8, listTop + 2, d.hudOneLayout ? Glass.TEXT : Glass.TEXT_DIM, false);
			Glass.toggle(g, x1 - 26, listTop + 1, only, d.hudOneLayout ? 1f : 0.4f);
			listTop += 16;
		}
		g.fill(x0 + 6, listTop, x1 - 6, listTop + 1, Glass.argb(0.14f, 0xFFFFFF));
		listTop += 4;

		// widget list in two groups: HUD features and info from Hypixel's tab list
		int resetY = y1 - 20;
		boolean resetHover = mx >= x0 + 8 && mx < x1 - 8 && my >= resetY && my < resetY + 14;
		g.fill(x0 + 8, resetY, x1 - 8, resetY + 14, Glass.argb(resetHover ? 0.22f : 0.10f, 0xFFFFFF));
		g.centeredText(font, Component.literal("↺ Reset"), (x0 + x1) / 2, resetY + 3, Glass.TEXT);
		List<Row> rows = rows(editor, listTop, resetY - 4);
		for (Row row : rows) {
			int ry = row.y;
			if (row.widget == null) {
				int c = row.tabGroup ? TAB_COLOR : HUD_COLOR;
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
			if (selected == w) g.fill(x0 + 4, ry + 2, x0 + 6, ry + 12, Glass.argb(1f, row.tabGroup ? TAB_COLOR : HUD_COLOR));
			String name = w.getInformation().displayName().getString();
			while (name.length() > 3 && font.width(name) > PANEL_W - 44) name = name.substring(0, name.length() - 2) + "…";
			g.text(font, Component.literal(name), x0 + 9, ry + 3, dim ? 0xFF8A8F9C : Glass.TEXT, false);
			Glass.toggle(g, x1 - 26, ry + 2, editor.voidIsShown(w), dim ? 0.6f : 1f);
		}
		if (moreBelow) g.centeredText(font, Component.literal("Scroll: more"), (x0 + x1) / 2, resetY - 10, Glass.TEXT_DIM);
	}

	private static final int HUD_COLOR = 0x5DCAA5;
	private static final int TAB_COLOR = 0xB78CFF;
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
		if (!overPanel(editor, height, mx, my) || button != 0) return false;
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
		if (my < y0 + 20 && mx > x1 - 18) {
			collapsed = true;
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
		if (my >= oy && my < oy + 14) {
			d.hudOneLayout = !d.hudOneLayout;
			VoidSettings.save();
			return true;
		}
		HudWidget selected = editor.voidSelectedWidget();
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

	/** Copies the layout of {@code source} to every other island (see the class description). */
	public static void sync(@Nullable Location source) {
		VoidSettings.Data d = VoidSettings.get();
		if (!d.hudOneLayout || source == null || !WidgetManager.ALLOWED_LOCATIONS.contains(source)) return;
		try {
			ScreenConfig from = WidgetManager.getScreenConfig(source);
			for (Location loc : WidgetManager.ALLOWED_LOCATIONS) {
				if (loc == source) continue;
				ScreenConfig to = WidgetManager.getScreenConfig(loc);
				for (WidgetManager.ScreenLayer layer : WidgetManager.ScreenLayer.values()) {
					LayerConfig src = from.get(layer);
					LayerConfig dst = to.get(layer);
					for (Map.Entry<String, WidgetConfig> e : src.widgets().entrySet()) {
						String id = e.getKey();
						if (d.hudIslandOnly.contains(id)) continue;
						HudWidget widget = WidgetManager.WIDGET_INSTANCES.get(id);
						if (widget == null || !widget.getInformation().available().test(loc)) continue;
						WidgetConfig cfg = e.getValue();
						dst.widgets().put(id, new WidgetConfig(cfg.config().map(JsonObject::deepCopy), cfg.position()));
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
			LogUtils.getLogger().warn("[Demon] Could not copy the HUD layout to the other islands", e);
		}
	}
}
