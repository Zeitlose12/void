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
	private static final int W = 150;
	private static final int GAP = 3;
	private static final int MAX_ITEMS = 8;
	private static final int SWITCH_H = 14;
	private static SlayerProfitWidget instance;
	private static long drawnAt;
	private static boolean onTop;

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
		g.pose().pushMatrix();
		g.pose().scale(s, s);
		g.pose().translate(instance.getX(), instance.getY());
		onTop = true;
		instance.extractRenderState(g, 0);
		onTop = false;
		g.pose().scale(ws, ws);
		float lx = (mx / s - instance.getX()) / ws;
		float ly = (my / s - instance.getY()) / ws;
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
	}

	private static boolean clickSwitch(double mx, double my) {
		if (!visible()) return false;
		float s = hudScale();
		float ws = instance.voidScale();
		double lx = (mx / s - instance.getX()) / ws;
		double ly = (my / s - instance.getY()) / ws;
		int sy = switchY();
		if (lx < 0 || lx >= 110 || ly < sy || ly >= sy + SWITCH_H) return false;
		boolean wantTotal = lx >= 55;
		if (wantTotal != DemonSlayerProfit.showingTotal()) DemonSlayerProfit.toggleTotal();
		return true;
	}

	@Override
	public boolean shouldRender() {
		return DemonSlayerProfit.active() && DemonSlayerProfit.shown() != null;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, float delta) {
		DemonSlayerProfit.Session s = DemonSlayerProfit.shown();
		if (s == null) return;
		if (!onTop) drawnAt = System.currentTimeMillis();
		List<String[]> rows = new ArrayList<>();
		s.items.entrySet().stream()
				.sorted((a, b) -> Double.compare(DemonSlayerProfit.price(b.getKey()) * b.getValue(), DemonSlayerProfit.price(a.getKey()) * a.getValue()))
				.limit(MAX_ITEMS)
				.forEach(e -> rows.add(new String[]{DemonSlayerProfit.name(e.getKey()) + " ×" + e.getValue(),
						DemonValuePanel.coins(DemonSlayerProfit.price(e.getKey()) * e.getValue())}));
		double profit = DemonSlayerProfit.total(s) - s.spawnCost;
		draw(g, shortBoss(s.boss) + " " + s.tier, s.bosses, profit, s.activeMs, rows, s.spawnCost);
	}

	@Override
	protected void extractWidgetRenderStateForConfig(GuiGraphicsExtractor g, float delta) {
		List<String[]> rows = List.of(new String[]{"Wolf Tooth ×412", "2.1M"}, new String[]{"Hamster Wheel ×18", "3.4M"},
				new String[]{"Sven Fragment ×2", "17.8M"});
		draw(g, "Sven V", 24, 22_100_000, 79 * 60_000L, rows, 1_200_000);
	}

	private void draw(GuiGraphicsExtractor g, String boss, int bosses, double profit, long ms, List<String[]> rows, double cost) {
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
		String[][] stats = {{"Bosses", String.valueOf(bosses)},
				{"Per hour", hours >= 1 / 60.0 ? DemonValuePanel.coins(profit / hours) : "-"},
				{"Time", time(ms)}};
		int tw = (W - 2 * GAP) / 3;
		for (int i = 0; i < 3; i++) {
			int x = i * (tw + GAP);
			Glass.floating(g, x, y, x + tw, y + 22, 1f);
			g.text(font, Component.literal(stats[i][0]), x + 5, y + 3, Glass.TEXT_DIM, false);
			g.text(font, Component.literal(stats[i][1]), x + 5, y + 12, Glass.TEXT, true);
		}
		y += 22 + GAP;
		// 3. drops (grows with what you got)
		int lines = Math.max(1, rows.size()) + 1;
		Glass.floating(g, 0, y, W, y + lines * 10 + 6, 1f);
		int ly = y + 4;
		if (rows.isEmpty()) {
			g.text(font, Component.literal("No drops yet"), 6, ly, Glass.TEXT_DIM, false);
			ly += 10;
		}
		for (String[] r : rows) {
			String left = DemonCanvas.fit(font, r[0], W - 16 - font.width(r[1]));
			g.text(font, Component.literal(left), 6, ly, Glass.TEXT, false);
			g.text(font, Component.literal(r[1]), W - 6 - font.width(r[1]), ly, Glass.GOLD, false);
			ly += 10;
		}
		String c = "-" + DemonValuePanel.coins(cost);
		g.text(font, Component.literal("Spawn costs"), 6, ly, Glass.TEXT_DIM, false);
		g.text(font, Component.literal(c), W - 6 - font.width(c), ly, 0xFFF09595, false);
		y += lines * 10 + 6 + GAP;
		// 4. profit
		Glass.floating(g, 0, y, W, y + 16, 1f);
		String p = (profit >= 0 ? "+" : "-") + DemonValuePanel.coins(Math.abs(profit));
		String label = DemonSlayerProfit.showingTotal() ? "Total profit" : "Profit";
		g.text(font, Component.literal(label).withStyle(ChatFormatting.BOLD), 6, y + 4, Glass.TEXT, true);
		g.text(font, Component.literal(p).withStyle(ChatFormatting.BOLD), W - 6 - font.width(p) - 1, y + 4, profit >= 0 ? 0xFF97C459 : 0xFFF09595, true);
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

	private static String time(long ms) {
		long m = ms / 60_000;
		return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m";
	}
}
