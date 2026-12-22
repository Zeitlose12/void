package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Demon: Inferno minion calculator (Helpers) - your setup on the left, coins and drops per day on the right, the Chili
 * Pepper goal below. Maths only, see {@link DemonInferno}.
 */
public class DemonInfernoScreen extends Screen {
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
	private static final int ROW = 17;
	private static final int GREEN = 0xFF6FE3A5;
	private static final int RED = 0xFFFF7A7A;
	private static final int ORANGE = 0xFFFFB35C;
	private static final int DIM = 0xFF6E7380;

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(DemonFrame.W, DemonFrame.H);
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;
	private int cw = 480;
	private int ch = 380;
	private int pageX;
	private int pageY;
	private @Nullable List<DemonFrame.Item> frameItems;
	private String helpersKey = "start";
	/** The number field being typed in: "minions", "speed" or "chili" (null = none). */
	private @Nullable String focus;
	private String typed = "";

	public DemonInfernoScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Inferno Minions"));
		this.parent = parent;
	}

	@Override
	public void removed() {
		DemonTextInput.stop(this);
		VoidSettings.save();
		super.removed();
	}

	@Override
	protected void init() {
		DemonTextInput.start(this); // 26.3: letters only arrive while text input is on
		canvas.layout(this.width, this.height);
	}

	private List<DemonFrame.Item> frameItems() {
		if (frameItems != null) return frameItems;
		List<DemonFrame.Item> items = new ArrayList<>();
		List<String> names = VoidMenuScreen.categoryNames(this.parent);
		items.add(new DemonFrame.Item("start", "Start", VoidMenuScreen.START_ICON, false, () -> openMenu("start")));
		items.add(DemonFrame.header("Skyblocker features", false));
		for (int i = 0; i < names.size(); i++) {
			String key = "c" + i;
			if (names.get(i).contains("Helpers")) helpersKey = key;
			items.add(new DemonFrame.Item(key, names.get(i), DemonIcons.forName(names.get(i)), false, () -> openMenu(key)));
		}
		items.add(DemonFrame.header("Demon tools", true));
		items.add(new DemonFrame.Item("hud", "Edit HUD", new ItemStack(Items.ITEM_FRAME), true, () -> {
			de.hysky.skyblocker.utils.Location here = de.hysky.skyblocker.utils.Utils.getLocation();
			de.hysky.skyblocker.utils.Location loc = de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetManager.ALLOWED_LOCATIONS.contains(here)
					? here : de.hysky.skyblocker.utils.Location.HUB;
			this.minecraft.gui.setScreen(new de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen(loc, this));
		}));
		items.add(new DemonFrame.Item("meter", "RNG Meter", VoidMenuScreen.METER_ICON, true, () -> openMenu("meter")));
		items.add(new DemonFrame.Item("rng", "RNG Drops", new ItemStack(Items.ENCHANTED_BOOK), true,
				() -> this.minecraft.gui.setScreen(new VoidDropsScreen(this.parent).still())));
		items.add(new DemonFrame.Item("dyes", "Dyes", VoidMenuScreen.DYES_ICON, true,
				() -> this.minecraft.gui.setScreen(new DemonDyesScreen(this.parent).still())));
		items.add(DemonFrame.header("Settings", true));
		items.add(new DemonFrame.Item("discord", "Discord", new ItemStack(Items.NAME_TAG), true, () -> openMenu("discord")));
		items.add(new DemonFrame.Item("settings", "Settings", new ItemStack(Items.COMPARATOR), true, () -> openMenu("settings")));
		frameItems = items;
		return items;
	}

	private void openMenu(String key) {
		this.minecraft.gui.setScreen(new VoidMenuScreen(this.parent).still().page(key));
	}

	// ---- drawing -----------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		if (failed) return;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY)) && this.minecraft != null) {
			failed = true;
			this.minecraft.execute(this::onClose);
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int fmx = canvas.x(mouseX);
		int fmy = canvas.y(mouseY);
		canvas.begin(g);
		List<DemonFrame.Item> items = frameItems();
		DemonFrame.draw(g, this.ui, canvas, fmx, fmy, "Inferno Minions", "Cost, profit and time to your Chili Pepper goal", items, helpersKey, this::onClose);
		pageX = DemonFrame.left() - 12;
		pageY = DemonFrame.top() - 32;
		cw = DemonFrame.right() - DemonFrame.left() + 24;
		ch = DemonFrame.bottom() - pageY;
		canvas.pushOffset(g, pageX, pageY);
		page(g, fmx - pageX, fmy - pageY);
		canvas.popOffset(g, pageX, pageY);
		canvas.end(g);
	}

	private void page(GuiGraphicsExtractor g, int mx, int my) {
		VoidSettings.Data d = VoidSettings.get();
		DemonInferno.Result r = DemonInferno.compute(d);
		int y0 = 30;
		int goalH = 58;
		int mid = 12 + (cw - 24) * 46 / 100;
		int bottom = ch - goalH - 14;

		// ---- left: your setup ----
		Glass.round(g, 12, y0, mid - 4, bottom, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.ui, Component.literal("Your setup").withStyle(ChatFormatting.BOLD), 20, y0 + 6, Glass.TEXT, true);
		int y = y0 + 22;
		int fr = mid - 12;
		y = numberRow(g, mx, my, y, fr, "Inferno minions", "minions", String.valueOf(d.infernoMinions));
		y = cycleRow(g, mx, my, y, fr, "Tier", DemonInferno.romanOf(d.infernoTier), dir -> d.infernoTier = wrap(d.infernoTier + dir, 1, 11));
		y = cycleRow(g, mx, my, y, fr, "Fuel", DemonInferno.FUELS[d.infernoFuel], dir -> d.infernoFuel = wrap(d.infernoFuel + dir, 0, 3));
		if (d.infernoFuel > 0) {
			y = cycleRow(g, mx, my, y, fr, "Distillate", DemonInferno.DISTILLATES[d.infernoDistillate],
					dir -> d.infernoDistillate = wrap(d.infernoDistillate + dir, 0, 4));
		}
		y = cycleRow(g, mx, my, y, fr, "Flycatchers", d.infernoFlycatchers + " × +20%", dir -> d.infernoFlycatchers = wrap(d.infernoFlycatchers + dir, 0, 2));
		y = cycleRow(g, mx, my, y, fr, "Beacon", d.infernoBeacon == 0 ? "None" : DemonInferno.romanOf(d.infernoBeacon) + " · +" + 2 * d.infernoBeacon + "%",
				dir -> d.infernoBeacon = wrap(d.infernoBeacon + dir, 0, 5));
		y = cycleRow(g, mx, my, y, fr, "Minion Expanders", d.infernoExpanders + " × +5%", dir -> d.infernoExpanders = wrap(d.infernoExpanders + dir, 0, 2));
		y = boostRow(g, mx, my, y, fr, d);
		y = numberRow(g, mx, my, y, fr, "Other speed %", "speed", DemonInferno.trim(d.infernoExtraSpeed));
		y = choiceRow(g, mx, my, y, fr, "Prices", "Sell Offer", "Insta-Sell", d.infernoOffer, v -> d.infernoOffer = v);
		if (d.infernoFuel == 3) y = toggleRow(g, mx, my, y, fr, "Capsaicin Eyedrops (+30%)", d.infernoEyedrops, () -> d.infernoEyedrops = !d.infernoEyedrops);
		y = toggleRow(g, mx, my, y, fr, "Mayor Derpy (2× output)", d.infernoDerpy, () -> d.infernoDerpy = !d.infernoDerpy);
		if (d.infernoDerpy && d.infernoFuel > 0) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "Derpy doesn't double minions on Inferno fuel", fr - 20)), 20, y + 1, ORANGE, false);
			y += 12;
		}
		String read = d.infernoReadMs == 0 ? "Open an Inferno minion: tier, fuel and Flycatchers are read" : "Read from your last opened Inferno minion";
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, read, fr - 20)), 20, Math.max(y + 2, bottom - 12), DIM, false);

		// ---- right top: coins per day ----
		int rx = mid + 4;
		int rr = cw - 12;
		int coinsBottom = y0 + 96;
		Glass.round(g, rx, y0, rr, coinsBottom, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.ui, Component.literal("Per day").withStyle(ChatFormatting.BOLD), rx + 8, y0 + 6, Glass.TEXT, true);
		String speed = String.format(Locale.ROOT, "%.1fs per action", r.secondsPerAction());
		g.text(this.ui, Component.literal(speed), rr - 8 - this.ui.width(speed), y0 + 6, DIM, false);
		int cy = y0 + 22;
		cy = moneyRow(g, rx, rr, cy, "Items sold", "+ " + DemonSacks.format(r.income()), GREEN);
		if (d.infernoFuel > 0) cy = moneyRow(g, rx, rr, cy, "Fuel", "− " + DemonSacks.format(r.fuelCost()), RED);
		if (r.eyedropCost() > 0) cy = moneyRow(g, rx, rr, cy, "Eyedrops", "− " + DemonSacks.format(r.eyedropCost()), RED);
		g.fill(rx + 8, cy + 1, rr - 8, cy + 2, Glass.argb(0.14f, 0xFFFFFF));
		cy += 5;
		double safe = r.safeProfit();
		String safeText = (safe < 0 ? "− " : "") + DemonSacks.format(Math.abs(safe));
		g.text(this.ui, Component.literal("Safe profit"), rx + 8, cy + 3, Glass.TEXT, true);
		g.text(this.ui, Component.literal(safeText).withStyle(ChatFormatting.BOLD), rr - 8 - this.ui.width(safeText), cy + 3, safe < 0 ? RED : GREEN, true);
		cy += 14;
		double avg = r.avgProfit();
		String avgText = (avg < 0 ? "− " : "") + DemonSacks.format(Math.abs(avg)) + " · week " + (avg < 0 ? "− " : "") + DemonSacks.format(Math.abs(avg * 7));
		g.text(this.ui, Component.literal("With rare drops (avg)"), rx + 8, cy + 3, DIM, false);
		g.text(this.ui, Component.literal(avgText), rr - 8 - this.ui.width(avgText), cy + 3, Glass.TEXT_DIM, false);
		if (r.missingPrice()) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "Some prices are missing - counted as 0", rr - rx - 16)), rx + 8, coinsBottom - 11, ORANGE, false);
		}

		// ---- right bottom: drops per day ----
		int dy0 = coinsBottom + 6;
		Glass.round(g, rx, dy0, rr, bottom, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.ui, Component.literal("Drops per day").withStyle(ChatFormatting.BOLD), rx + 8, dy0 + 6, Glass.TEXT, true);
		int ly = dy0 + 20;
		for (DemonInferno.Line l : r.lines()) {
			if (ly + 10 > bottom) break;
			String amount = amount(l.perDay());
			String tag = l.safe() ? "safe" : "luck";
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, l.name(), rr - rx - 110)), rx + 8, ly, Glass.TEXT, false);
			int tw = this.ui.width(tag);
			g.text(this.ui, Component.literal(tag), rr - 8 - tw, ly, l.safe() ? GREEN : ORANGE, false);
			g.text(this.ui, Component.literal(amount), rr - 14 - tw - this.ui.width(amount), ly, Glass.TEXT, false);
			ly += 12;
		}
		if (d.infernoFuel != 3 && ly + 10 <= bottom) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "Rare drops only with Hypergolic fuel", rr - rx - 16)), rx + 8, ly + 2, DIM, false);
		}

		// ---- bottom: Chili Pepper goal ----
		goal(g, mx, my, d, r, ch - goalH - 6, ch - 6);
	}

	private void goal(GuiGraphicsExtractor g, int mx, int my, VoidSettings.Data d, DemonInferno.Result r, int y0, int y1) {
		int l = 12;
		int rr = cw - 12;
		Glass.round(g, l, y0, rr, y1, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.ui, Component.literal("Chili Pepper goal").withStyle(ChatFormatting.BOLD), l + 8, y0 + 6, Glass.TEXT, true);
		// "You have" field
		String have = "You have";
		int boxW = 70;
		int bx = rr - 8 - boxW;
		g.text(this.ui, Component.literal(have), bx - 6 - this.ui.width(have), y0 + 6, DIM, false);
		field(g, mx, my, bx, y0 + 3, rr - 8, "chili", String.valueOf(d.infernoChili));
		// tiers
		int x = l + 8;
		int ty = y0 + 20;
		for (int i = 0; i < DemonInferno.GOALS.length; i++) {
			long goal = DemonInferno.GOALS[i];
			String label = String.format(Locale.ROOT, "%,d", goal) + (i == DemonInferno.GOALS.length - 1 ? " max" : "");
			int w = this.ui.width(label) + 10;
			boolean done = d.infernoChili >= goal;
			boolean sel = d.infernoGoal == i;
			boolean hover = DemonCanvas.over(mx, my, x, ty, x + w, ty + 13);
			int bg = sel ? Glass.argb(0.30f, Glass.accentRgb()) : done ? Glass.argb(0.18f, 0x6FE3A5) : Glass.argb(hover ? 0.12f : 0.05f, 0xFFFFFF);
			Glass.round(g, x, ty, x + w, ty + 13, bg);
			g.text(this.ui, Component.literal(label), x + 5, ty + 3, sel ? Glass.TEXT : done ? GREEN : Glass.TEXT_DIM, false);
			final int index = i;
			canvas.hit(x, ty, x + w, ty + 13, () -> {
				d.infernoGoal = index;
				VoidSettings.save();
			});
			x += w + 3;
		}
		// progress
		long target = DemonInferno.GOALS[Math.max(0, Math.min(DemonInferno.GOALS.length - 1, d.infernoGoal))];
		double part = target == 0 ? 1 : Math.min(1, (double) d.infernoChili / target);
		int py = y1 - 14;
		String info;
		if (d.infernoChili >= target) {
			info = "Done ✓";
		} else if (r.chiliPerDay() <= 0) {
			info = (target - d.infernoChili) + " to go · needs Hypergolic fuel";
		} else {
			info = String.format(Locale.ROOT, "%,d to go · ~ %s", target - d.infernoChili, days((target - d.infernoChili) / r.chiliPerDay()));
		}
		int iw = this.ui.width(info);
		int barR = rr - 16 - iw;
		g.fill(l + 8, py + 3, barR, py + 6, Glass.argb(0.12f, 0xFFFFFF));
		g.fill(l + 8, py + 3, l + 8 + (int) Math.round((barR - l - 8) * part), py + 6, Glass.accent());
		g.text(this.ui, Component.literal(info), rr - 8 - iw, py, d.infernoChili >= target ? GREEN : Glass.TEXT, false);
	}

	private static String days(double d) {
		if (d < 1) return String.format(Locale.ROOT, "%.0f hours", Math.max(1, d * 24));
		return String.format(Locale.ROOT, d < 10 ? "%.1f days" : "%.0f days", d);
	}

	private static String amount(double perDay) {
		if (perDay >= 1000) return DemonSacks.format(perDay);
		if (perDay >= 10) return String.format(Locale.ROOT, "%.0f", perDay);
		if (perDay >= 1) return String.format(Locale.ROOT, "%.1f", perDay);
		if (perDay >= 0.01) return String.format(Locale.ROOT, "%.2f", perDay);
		return perDay <= 0 ? "0" : "1 in " + Math.round(1 / perDay) + " days";
	}

	private int moneyRow(GuiGraphicsExtractor g, int x, int r, int y, String label, String value, int color) {
		g.text(this.ui, Component.literal(label), x + 8, y + 2, Glass.TEXT_DIM, false);
		g.text(this.ui, Component.literal(value), r - 8 - this.ui.width(value), y + 2, color, false);
		return y + 13;
	}

	private int numberRow(GuiGraphicsExtractor g, int mx, int my, int y, int r, String label, String key, String value) {
		g.text(this.ui, Component.literal(label), 20, y + 4, Glass.TEXT_DIM, false);
		field(g, mx, my, r - 86, y, r, key, value);
		return y + ROW;
	}

	private void field(GuiGraphicsExtractor g, int mx, int my, int x0, int y, int x1, String key, String value) {
		boolean focused = key.equals(focus);
		boolean hover = DemonCanvas.over(mx, my, x0, y, x1, y + ROW - 3);
		Glass.tile(g, x0, y, x1, y + ROW - 3, 1f, hover || focused);
		if (focused) Glass.rimColor(g, x0, y, x1, y + ROW - 3, 0.8f, Glass.accentRgb());
		String text = focused ? typed + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "") : value;
		g.text(this.ui, Component.literal(text), x1 - 6 - this.ui.width(text), y + 3, Glass.TEXT, false);
		canvas.hit(x0, y, x1, y + ROW - 3, () -> {
			commit();
			focus = key;
			typed = "";
		});
	}

	private int cycleRow(GuiGraphicsExtractor g, int mx, int my, int y, int r, String label, String value, java.util.function.IntConsumer step) {
		g.text(this.ui, Component.literal(label), 20, y + 4, Glass.TEXT_DIM, false);
		int x0 = r - 110;
		boolean hover = DemonCanvas.over(mx, my, x0, y, r, y + ROW - 3);
		Glass.tile(g, x0, y, r, y + ROW - 3, 1f, hover);
		g.text(this.ui, Component.literal("‹"), x0 + 5, y + 3, Glass.TEXT_DIM, false);
		g.text(this.ui, Component.literal("›"), r - 9, y + 3, Glass.TEXT_DIM, false);
		g.centeredText(this.ui, Component.literal(DemonCanvas.fit(this.ui, value, 90)), (x0 + r) / 2, y + 3, Glass.TEXT);
		int half = (x0 + r) / 2;
		canvas.hit(x0, y, half, y + ROW - 3, () -> {
			step.accept(-1);
			VoidSettings.save();
		});
		canvas.hit(half, y, r, y + ROW - 3, () -> {
			step.accept(1);
			VoidSettings.save();
		});
		return y + ROW;
	}

	private int choiceRow(GuiGraphicsExtractor g, int mx, int my, int y, int r, String label, String a, String b, boolean first,
			java.util.function.Consumer<Boolean> pick) {
		g.text(this.ui, Component.literal(label), 20, y + 4, Glass.TEXT_DIM, false);
		int cx = r;
		String[] opts = {a, b};
		for (int k = 1; k >= 0; k--) {
			int w = this.ui.width(opts[k]) + 12;
			int ox = cx - w;
			boolean sel = (k == 0) == first;
			boolean hover = DemonCanvas.over(mx, my, ox, y + 1, cx, y + ROW - 3);
			Glass.round(g, ox, y + 1, cx, y + ROW - 3, sel ? Glass.argb(0.30f, Glass.accentRgb()) : Glass.argb(hover ? 0.12f : 0.05f, 0xFFFFFF));
			g.text(this.ui, Component.literal(opts[k]), ox + 6, y + 4, sel ? Glass.TEXT : Glass.TEXT_DIM, false);
			final boolean value = k == 0;
			canvas.hit(ox, y + 1, cx, y + ROW - 3, () -> {
				pick.accept(value);
				VoidSettings.save();
			});
			cx = ox - 2;
		}
		return y + ROW;
	}

	private int toggleRow(GuiGraphicsExtractor g, int mx, int my, int y, int r, String label, boolean on, Runnable flip) {
		boolean hover = DemonCanvas.over(mx, my, 16, y, r, y + ROW - 3);
		if (hover) g.fill(16, y, r, y + ROW - 3, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, label, r - 60)), 20, y + 4, Glass.TEXT_DIM, false);
		Glass.toggle(g, r - 26, y + 2, on, 1f);
		canvas.hit(16, y, r, y + ROW - 3, () -> {
			flip.run();
			VoidSettings.save();
		});
		return y + ROW;
	}

	/** Small on/off chips for the island-wide speed boosts: Postcard +5 %, Scorched Power Crystal +1 %, Mithril Infusion +10 %. */
	private int boostRow(GuiGraphicsExtractor g, int mx, int my, int y, int r, VoidSettings.Data d) {
		String[] labels = {"Postcard +5%", "Scorched +1%", "Infusion +10%"};
		boolean[] on = {d.infernoPostcard, d.infernoScorched, d.infernoInfusion};
		int x = 20;
		int gap = 4;
		int w = (r - x - 2 * gap) / 3;
		for (int i = 0; i < 3; i++) {
			int x0 = x + i * (w + gap);
			boolean hover = DemonCanvas.over(mx, my, x0, y + 1, x0 + w, y + ROW - 3);
			Glass.round(g, x0, y + 1, x0 + w, y + ROW - 3, on[i] ? Glass.argb(0.30f, Glass.accentRgb()) : Glass.argb(hover ? 0.12f : 0.05f, 0xFFFFFF));
			g.centeredText(this.ui, Component.literal(DemonCanvas.fit(this.ui, labels[i], w - 4)), x0 + w / 2, y + 4, on[i] ? Glass.TEXT : Glass.TEXT_DIM);
			final int index = i;
			canvas.hit(x0, y + 1, x0 + w, y + ROW - 3, () -> {
				if (index == 0) d.infernoPostcard = !d.infernoPostcard;
				else if (index == 1) d.infernoScorched = !d.infernoScorched;
				else d.infernoInfusion = !d.infernoInfusion;
				VoidSettings.save();
			});
		}
		return y + ROW;
	}

	private static int wrap(int v, int min, int max) {
		if (v < min) return max;
		if (v > max) return min;
		return v;
	}

	// ---- input -------------------------------------------------------------------------------------------

	/** Puts what was typed into the setting (nothing typed = keep the old value). */
	private void commit() {
		if (focus == null || typed.isEmpty()) {
			focus = null;
			return;
		}
		VoidSettings.Data d = VoidSettings.get();
		double v = DemonDyes.parse(typed);
		switch (focus) {
			case "minions" -> d.infernoMinions = (int) Math.max(0, Math.min(100, Math.round(v)));
			case "speed" -> d.infernoExtraSpeed = Math.max(0, Math.min(1000, v));
			case "chili" -> d.infernoChili = Math.max(0, Math.round(v));
			default -> { }
		}
		VoidSettings.save();
		focus = null;
		typed = "";
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		String before = focus;
		boolean hit = canvas.click(event.x(), event.y());
		// clicked somewhere else than a field: keep what was typed
		if (before != null && before.equals(focus) && typed.length() > 0) commit();
		else if (!hit) commit();
		return hit;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (focus == null) return false;
		String c = event.codepointAsString();
		if (!c.matches("[0-9.,kK]")) return true;
		if (typed.length() < 10) typed += c.toLowerCase(Locale.ROOT);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (focus != null) {
			if (event.key() == GLFW_BACKSPACE) {
				typed = event.hasControlDown() || typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
				return true;
			}
			if (event.isConfirmation()) {
				commit();
				return true;
			}
			if (event.key() == GLFW_ESCAPE) {
				focus = null;
				typed = "";
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		commit();
		VoidSettings.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(new VoidMenuScreen(this.parent).still().page(helpersKey));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
