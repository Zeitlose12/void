package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.tabhud.widget.HudWidget;

/**
 * The slayer profit tracker as floating glass panels (title with the boss, three small stat panels, the drops, the
 * profit). Moved and sized in Edit HUD like every widget. Data: {@link DemonSlayerProfit}. With your inventory open
 * the tracker is drawn on top of it with a Session / Total switch above it (like SkyHanni).
 */
@RegisterWidget
public class SlayerProfitWidget extends HudWidget {
	private static final int W = 174;
	private static final int GAP = 3;
	private static final int MAX_ITEMS = 8;
	/** Extra room between the last drop and the spawn costs. */
	private static final int SPACE = 5;
	private static final int SWITCH_H = 14;
	/** Drop rate panel next to the tracker (switch to turn it off again). */
	private static final boolean SHOW_DROP_RATE = true;
	private static SlayerProfitWidget instance;
	private static long drawnAt;
	private static boolean onTop;
	private DemonSlayerProfit.@org.jspecify.annotations.Nullable Session cachedFor;
	private long cachedAt;
	private List<String[]> cachedRows = List.of();
	private List<String> cachedIds = List.of();
	/** First drop row shown while the inventory is open (mouse wheel over the tracker). */
	private static int scroll;
	/** {first shown, all} while the list can be scrolled, else null - for the small scroll bar. */
	private static int @org.jspecify.annotations.Nullable [] scrollInfo;
	/** Where the drop rows were drawn last (widget coordinates), for the − / + buttons in the inventory. */
	private int rowsTop = -1000;
	/** Drop row under the mouse while the inventory is open (-1 = none): it gets − and +. */
	private int hoverRow = -1;
	private List<String> rowIds = List.of();
	private double cachedProfit;

	public SlayerProfitWidget() {
		super(new Information("demon_slayer_profit", Component.literal("Slayer Profit")));
		instance = this;
	}

	@Init
	public static void initInventory() {
		ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
			if (!(screen instanceof InventoryScreen)) return;
			ScreenEvents.afterExtract(screen).register((_, g, mx, my, _) -> drawOnInventory(g, mx, my));
			ScreenMouseEvents.allowMouseClick(screen).register((_, e) -> !(e.button() == InputConstants.MOUSE_BUTTON_LEFT && clickSwitch(e.x(), e.y())));
			// mouse wheel over the drop list: scroll down to the cheaper drops
			ScreenMouseEvents.allowMouseScroll(screen).register((_, mx, my, _, v) -> {
				if (!visible() || scrollInfo == null || !overDrops(mx, my)) return true;
				scroll = Math.max(0, Math.min(scrollInfo[1] - scrollInfo[2], scroll - (int) Math.signum(v)));
				instance.hoverRow = -1;
				return false;
			});
		});
	}

	/** True while the HUD drew the tracker a moment ago (it is placed and in the right area). */
	private static boolean visible() {
		return instance != null && System.currentTimeMillis() - drawnAt < 250 && DemonSlayerProfit.shown() != null;
	}

	private static float hudScale() {
		return SkyblockerConfigManager.get().uiAndVisuals.tabHud.tabHudScale / 100f;
	}

	/** Top of the Session / Total switch in the widget's own coordinates: above it, or below when there is no room. */
	private static int switchY() {
		return instance.getY() * hudScale() >= (SWITCH_H + GAP) * hudScale() * instance.voidScale() ? -(SWITCH_H + GAP) : instance.h + GAP;
	}

	private static void drawOnInventory(GuiGraphicsExtractor g, int mx, int my) {
		if (!visible()) return;
		float s = hudScale();
		float ws = instance.voidScale();
		float hx = (mx / s - instance.getX()) / ws;
		float hy = (my / s - instance.getY()) / ws;
		instance.hoverRow = rowAt(hx, hy);
		g.pose().pushMatrix();
		g.pose().scale(s, s);
		g.pose().translate(instance.getX(), instance.getY());
		onTop = true;
		instance.extractRenderState(g, 0);
		onTop = false;
		g.pose().scale(ws, ws);
		float lx = hx;
		float ly = hy;
		int sy = switchY();
		Font font = Minecraft.getInstance().font;
		int sw = 110;
		Glass.floating(g, 0, sy, sw, sy + SWITCH_H, 1f);
		boolean total = DemonSlayerProfit.showingTotal();
		for (int i = 0; i < 2; i++) {
			int x0 = 2 + i * (sw - 4) / 2;
			int x1 = 2 + (i + 1) * (sw - 4) / 2;
			boolean on = (i == 1) == total;
			boolean hover = lx >= x0 && lx < x1 && ly >= sy && ly < sy + SWITCH_H;
			if (on) Glass.round(g, x0, sy + 2, x1, sy + SWITCH_H - 2, Glass.argb(0.30f, Glass.accentRgb()));
			else if (hover) Glass.round(g, x0, sy + 2, x1, sy + SWITCH_H - 2, Glass.argb(0.10f, 0xFFFFFF));
			String label = i == 0 ? "Session" : "Total";
			g.text(font, Component.literal(label), (x0 + x1 - font.width(label)) / 2, sy + 3, on ? Glass.TEXT : Glass.TEXT_DIM, false);
		}
		g.pose().popMatrix();
		// drop rate of the row under the mouse: a fixed panel right next to the tracker, at the height of that row
		DemonSlayerProfit.Session session = DemonSlayerProfit.shown();
		if (SHOW_DROP_RATE && instance.hoverRow >= 0 && session != null && instance.hoverRow < instance.rowIds.size()) {
			String id = instance.rowIds.get(instance.hoverRow);
			int[] dc = DemonSlayerProfit.dropCount(session, id);
			List<Component> tip = new ArrayList<>();
			tip.add(Component.literal(DemonSlayerProfit.name(id)).withStyle(ChatFormatting.BOLD));
			if (dc[1] <= 0) {
				tip.add(Component.literal("No drop rate yet - do a boss first").withStyle(ChatFormatting.GRAY));
			} else {
				tip.add(Component.literal("Dropped " + dc[0] + "× in " + dc[1] + (dc[1] == 1 ? " boss" : " bosses")).withStyle(ChatFormatting.GRAY));
				double rate = Math.min(1.0, dc[0] / (double) dc[1]) * 100;
				String r = rate >= 10 || rate == 0 ? String.format(java.util.Locale.ROOT, "%.0f %%", rate) : String.format(java.util.Locale.ROOT, "%.2f %%", rate);
				tip.add(Component.literal("Drop rate: " + r).withColor(0xCECBF6));
				if (session.dropsFrom > 0) tip.add(Component.literal("counted since boss " + session.dropsFrom).withStyle(ChatFormatting.DARK_GRAY));
			}
			int tw = 0;
			for (Component c : tip) tw = Math.max(tw, font.width(c));
			int pw = tw + 10;
			int th = tip.size() * 10 + 6;
			float s2 = hudScale();
			float ws2 = instance.voidScale();
			// widget coordinates: right of the tracker, or left of it when there is no room on the right
			int px = W + 4;
			if ((instance.getX() + (W + 4 + pw) * ws2) * s2 > Minecraft.getInstance().getWindow().getGuiScaledWidth()) px = -4 - pw;
			int py = instance.rowsTop + instance.hoverRow * 10 - 4;
			g.pose().pushMatrix();
			g.pose().scale(s2, s2);
			g.pose().translate(instance.getX(), instance.getY());
			g.pose().scale(ws2, ws2);
			Glass.round(g, px, py, px + pw, py + th, 0xF5181A20);
			Glass.rim(g, px, py, px + pw, py + th, 0.18f);
			for (int k = 0; k < tip.size(); k++) g.text(font, tip.get(k), px + 5, py + 4 + k * 10, k == 0 ? Glass.TEXT : 0xFFFFFFFF, false);
			g.pose().popMatrix();
		}
	}

	private static boolean overDrops(double mx, double my) {
		float s = hudScale();
		float ws = instance.voidScale();
		double lx = (mx / s - instance.getX()) / ws;
		double ly = (my / s - instance.getY()) / ws;
		return lx >= 0 && lx < W && ly >= instance.rowsTop - 4 && ly < instance.rowsTop + MAX_ITEMS * 10 + 4;
	}

	/** The drop row (not mob kill coins) at these widget coordinates, or -1. */
	private static int rowAt(float lx, float ly) {
		if (lx < 0 || lx >= W || ly < instance.rowsTop - 1) return -1;
		int row = (int) Math.floor((ly - instance.rowsTop + 1) / 10f);
		if (row < 0 || row >= instance.rowIds.size() || DemonSlayerProfit.MOB_COINS.equals(instance.rowIds.get(row))) return -1;
		return row;
	}

	private static boolean clickSwitch(double mx, double my) {
		if (!visible()) return false;
		float s = hudScale();
		float ws = instance.voidScale();
		double lx = (mx / s - instance.getX()) / ws;
		double ly = (my / s - instance.getY()) / ws;
		// − / + in the drop row under the mouse
		int row = rowAt((float) lx, (float) ly);
		if (row >= 0 && lx >= W - 30 && lx < W - 6) {
			DemonSlayerProfit.adjust(instance.rowIds.get(row), lx < W - 18 ? -1 : 1);
			instance.cachedAt = 0;
			return true;
		}
		int sy = switchY();
		if (lx < 0 || lx >= 110 || ly < sy || ly >= sy + SWITCH_H) return false;
		boolean wantTotal = lx >= 55;
		if (wantTotal != DemonSlayerProfit.showingTotal()) DemonSlayerProfit.toggleTotal();
		return true;
	}

	@Override
	public boolean shouldRender() {
		return VoidSettings.get().slayerProfit && DemonSlayerProfit.active() && DemonSlayerProfit.shown() != null;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, float delta) {
		DemonSlayerProfit.Session s = DemonSlayerProfit.shown();
		if (s == null) return;
		long now = System.currentTimeMillis();
		if (!onTop) {
			drawnAt = now;
			// with the inventory open the tracker is drawn on top of it; the HUD copy below would shine through
			if (Minecraft.getInstance().gui.screen() instanceof InventoryScreen) return;
		}
		// the rows (names, prices, sorting) are worked out 4 times a second, not every frame
		if (s != cachedFor || now - cachedAt > 250) {
			cachedFor = s;
			cachedAt = now;
			List<String[]> rows = new ArrayList<>();
			List<String> ids = new ArrayList<>();
			s.items.entrySet().stream()
					.filter(e -> e.getValue() > 0)
					// most valuable first - mob kill coins always last, however much they are
					.sorted((a, b) -> {
						boolean ma = DemonSlayerProfit.MOB_COINS.equals(a.getKey());
						boolean mb = DemonSlayerProfit.MOB_COINS.equals(b.getKey());
						if (ma != mb) return ma ? 1 : -1;
						return Double.compare(DemonSlayerProfit.price(b.getKey()) * b.getValue(), DemonSlayerProfit.price(a.getKey()) * a.getValue());
					})
					.peek(e -> ids.add(e.getKey()))
					// {count, name, value}: the count in its own column (left aligned like SkyHanni), the names in one line
					.forEach(e -> rows.add(new String[]{DemonSlayerProfit.MOB_COINS.equals(e.getKey()) ? "" : (e.getValue() >= 1000 ? DemonValuePanel.coins(e.getValue()) : String.valueOf(e.getValue())),
							DemonSlayerProfit.name(e.getKey()), DemonValuePanel.coins(DemonSlayerProfit.price(e.getKey()) * e.getValue())}));
			// shorten the names here (4 times a second) instead of in every frame
			Font f = Minecraft.getInstance().font;
			int nameX = nameX(f, rows);
			for (String[] r : rows) r[1] = DemonCanvas.fit(f, r[1], W - 14 - f.width(r[2]) - nameX);
			cachedRows = rows;
			cachedIds = ids;
			cachedProfit = DemonSlayerProfit.total(s) - s.spawnCost;
		}
		// the HUD shows the most valuable drops; with the inventory open the list can be scrolled down to the cheapest.
		// Mob kill coins stay in the last line all the time (also while scrolling).
		boolean mob = !cachedIds.isEmpty() && DemonSlayerProfit.MOB_COINS.equals(cachedIds.get(cachedIds.size() - 1));
		int items = cachedRows.size() - (mob ? 1 : 0);
		int room = MAX_ITEMS - (mob ? 1 : 0);
		int from = onTop ? Math.max(0, Math.min(scroll, items - room)) : 0;
		if (onTop) scroll = from;
		int to = Math.min(items, from + room);
		List<String[]> shownRows = new ArrayList<>(cachedRows.subList(from, to));
		List<String> shownIds = new ArrayList<>(cachedIds.subList(from, to));
		if (mob) {
			shownRows.add(cachedRows.get(cachedRows.size() - 1));
			shownIds.add(cachedIds.get(cachedIds.size() - 1));
		}
		rowIds = shownIds;
		scrollInfo = onTop && items > room ? new int[]{from, items, room} : null;
		draw(g, shortBoss(s.boss) + " " + s.tier, s.bosses, cachedProfit, s.activeMs, shownRows, s.spawnCost, true);
	}

	@Override
	protected void extractWidgetRenderStateForConfig(GuiGraphicsExtractor g, float delta) {
		List<String[]> rows = List.of(new String[]{"412", "Wolf Tooth", "2.1M"}, new String[]{"18", "Hamster Wheel", "3.4M"},
				new String[]{"2", "Sven Fragment", "17.8M"});
		rowIds = List.of();
		draw(g, "Sven V", 24, 22_100_000, 54 * 60_000L + 12_000L, rows, 1_200_000, false);
	}

	/** Where the names start: behind the widest count and its "×". */
	private static int nameX(Font font, List<String[]> rows) {
		int cw = 0;
		for (String[] r : rows) cw = Math.max(cw, font.width(r[0]));
		return cw == 0 ? 6 : 6 + cw + 4 + font.width("×") + 5;
	}

	private void draw(GuiGraphicsExtractor g, String boss, int bosses, double profit, long ms, List<String[]> rows, double cost, boolean live) {
		Font font = Minecraft.getInstance().font;
		int y = 0;
		// 1. title with the boss as a chip
		Glass.floating(g, 0, y, W, y + 16, 1f);
		g.text(font, Component.literal("◆ Slayer profit").withStyle(ChatFormatting.BOLD), 6, y + 4, Glass.accent(), true);
		int bw = font.width(boss) + 8;
		Glass.round(g, W - 5 - bw, y + 3, W - 5, y + 13, Glass.argb(0.22f, Glass.accentRgb()));
		g.text(font, Component.literal(boss), W - 1 - bw, y + 4, Glass.TEXT, false);
		y += 16 + GAP;
		// 2. three small panels
		double hours = ms / 3_600_000.0;
		boolean paused = live && DemonSlayerProfit.paused();
		String[][] stats = {{"Bosses", String.valueOf(bosses)},
				// per hour only makes sense for this session, not for the lifetime total
				{"Per hour", hours >= 1 / 60.0 && !(live && DemonSlayerProfit.showingTotal()) ? DemonValuePanel.coins(profit / hours) : "-"},
				{paused ? "Paused" : "Time", time(ms)}};
		int tw = (W - 2 * GAP) / 3;
		for (int i = 0; i < 3; i++) {
			int x = i * (tw + GAP);
			Glass.floating(g, x, y, x + tw, y + 22, 1f);
			g.text(font, Component.literal(stats[i][0]), x + 5, y + 3, paused && i == 2 ? 0xFFF09595 : Glass.TEXT_DIM, false);
			g.text(font, Component.literal(DemonCanvas.fit(font, stats[i][1], tw - 8)), x + 5, y + 12, Glass.TEXT, true);
		}
		y += 22 + GAP;
		// 3. drops (grows with what you got)
		int lines = Math.max(1, rows.size()) + 1;
		// a little more room above the spawn costs, with a fine line, so they stand apart from the drops
		Glass.floating(g, 0, y, W, y + lines * 10 + 6 + SPACE, 1f);
		int ly = y + 4;
		if (rows.isEmpty()) {
			g.text(font, Component.literal("No drops yet"), 6, ly, Glass.TEXT_DIM, false);
			ly += 10;
		}
		rowsTop = ly;
		int nameX = nameX(font, rows);
		for (int i = 0; i < rows.size(); i++) {
			String[] r = rows.get(i);
			// in the inventory: the row under the mouse gets − and + to correct a drop by one (not mob kill coins)
			int vr = W - 6;
			if (onTop && i == hoverRow) {
				g.fill(3, ly - 1, W - 3, ly + 9, Glass.argb(0.08f, 0xFFFFFF));
				Glass.round(g, W - 30, ly - 1, W - 19, ly + 9, Glass.argb(0.18f, 0xFFFFFF));
				g.text(font, Component.literal("-"), W - 26, ly, 0xFFF09595, false);
				Glass.round(g, W - 17, ly - 1, W - 6, ly + 9, Glass.argb(0.18f, 0xFFFFFF));
				g.text(font, Component.literal("+"), W - 14, ly, 0xFF97C459, false);
				vr = W - 33;
			}
			// count left aligned in the accent colour, "×", then the name - every name starts on the same line
			if (!r[0].isEmpty()) {
				g.text(font, Component.literal(r[0]), 6, ly, Glass.accent(), false);
				g.text(font, Component.literal("×"), nameX - 5 - font.width("×"), ly, Glass.accent(), false);
			}
			String name = DemonCanvas.fit(font, r[1], vr - 8 - font.width(r[2]) - nameX);
			g.text(font, Component.literal(name), nameX, ly, Glass.TEXT, false);
			g.text(font, Component.literal(r[2]), vr - font.width(r[2]), ly, Glass.GOLD, false);
			ly += 10;
		}
		// small scroll bar while the inventory is open and there are more drops than fit
		if (onTop && scrollInfo != null) {
			int trackH = scrollInfo[2] * 10;
			int barH = Math.max(6, trackH * scrollInfo[2] / scrollInfo[1]);
			int barY = rowsTop + (trackH - barH) * scrollInfo[0] / Math.max(1, scrollInfo[1] - scrollInfo[2]);
			g.fill(W - 3, rowsTop, W - 2, rowsTop + trackH, Glass.argb(0.10f, 0xFFFFFF));
			g.fill(W - 3, barY, W - 2, barY + barH, Glass.accent());
		}
		String c = "-" + DemonValuePanel.coins(cost);
		g.fill(6, ly + SPACE / 2 - 2, W - 6, ly + SPACE / 2 - 1, Glass.argb(0.10f, 0xFFFFFF));
		ly += SPACE;
		g.text(font, Component.literal("Spawn costs"), 6, ly, Glass.TEXT_DIM, false);
		g.text(font, Component.literal(c), W - 6 - font.width(c), ly, 0xFFF09595, false);
		y += lines * 10 + 6 + SPACE + GAP;
		// 4. profit
		Glass.floating(g, 0, y, W, y + 16, 1f);
		String p = (profit >= 0 ? "+" : "-") + DemonValuePanel.coins(Math.abs(profit));
		String label = DemonSlayerProfit.showingTotal() ? "Total profit" : "Profit";
		g.text(font, Component.literal(label).withStyle(ChatFormatting.BOLD), 6, y + 4, Glass.TEXT, true);
		Component pc = Component.literal(p).withStyle(ChatFormatting.BOLD);
		g.text(font, pc, W - 7 - font.width(pc), y + 4, profit >= 0 ? 0xFF97C459 : 0xFFF09595, true);
		y += 16;
		this.w = W;
		this.h = y;
	}

	private static String shortBoss(String boss) {
		return switch (boss) {
			case "Revenant Horror" -> "Revenant";
			case "Tarantula Broodfather" -> "Tarantula";
			case "Sven Packmaster" -> "Sven";
			case "Voidgloom Seraph" -> "Voidgloom";
			case "Inferno Demonlord" -> "Inferno";
			case "Riftstalker Bloodfiend" -> "Riftstalker";
			default -> boss;
		};
	}

	static String time(long ms) {
		long sec = ms / 1000;
		// stays short so it always fits the small panel: "59m 59s", "23:59:59", then "41d 7h" (imported totals)
		if (sec >= 86_400) return (sec / 86_400) + "d " + (sec / 3600 % 24) + "h";
		if (sec >= 3600) return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60);
		return (sec / 60) + "m " + (sec % 60) + "s";
	}
}
