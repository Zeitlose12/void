package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 * Demon: all dyes with your progress, and per dye its stats (typed in or loaded from the API) and a guide.
 * Based on DyeAddons by Anlg (Apache-2.0) - see {@link DemonDyes}.
 */
public class DemonDyesScreen extends Screen {
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
	private static final int GLFW_TAB = com.mojang.blaze3d.platform.InputConstants.KEY_TAB;
	private static final int COLS = 5;
	private static final int ROW = 18;

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(DemonFrame.W, DemonFrame.H);
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;
	private int cw = 480;
	private int ch = 380;
	private int pageX;
	private int pageY;
	private int scroll;
	private @Nullable List<DemonFrame.Item> frameItems;

	/** The dye that is open (null = the list of all dyes). */
	private DemonDyes.@Nullable Dye open;
	/** 0 = Stats, 1 = Calculator, 2 = Guide. */
	private int tabMode;
	/** Card rectangles of the list (for right click = pin to the HUD widget). */
	private final List<int[]> cardRects = new ArrayList<>();
	private final List<DemonDyes.Dye> cardDyes = new ArrayList<>();
	private boolean showMultiplied;
	private boolean showLegacy;
	private boolean sortByProgress = true;
	/** What is typed in the fields of the open dye (name -> text). */
	private final Map<String, String> typed = new LinkedHashMap<>();
	/** The same fields as they were loaded: only what you changed is saved, so kills counted meanwhile stay. */
	private final Map<String, String> loadedText = new HashMap<>();
	private @Nullable String focus;
	private String status = "";
	private int statusColor = Glass.TEXT_DIM;

	public DemonDyesScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Dyes"));
		this.parent = parent;
	}

	public DemonDyesScreen still() {
		canvas.noAnimation();
		return this;
	}

	@Override
	public void removed() {
		DemonTextInput.stop(this);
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
		items.add(new DemonFrame.Item("dyes", "Dyes", VoidMenuScreen.DYES_ICON, true, this::backToList));
		items.add(DemonFrame.header("Settings", true));
		items.add(new DemonFrame.Item("discord", "Discord", new ItemStack(Items.NAME_TAG), true, () -> openMenu("discord")));
		items.add(new DemonFrame.Item("settings", "Settings", new ItemStack(Items.COMPARATOR), true, () -> openMenu("settings")));
		frameItems = items;
		return items;
	}

	private void openMenu(String key) {
		this.minecraft.gui.setScreen(new VoidMenuScreen(this.parent).still().page(key));
	}

	private void backToList() {
		open = null;
		focus = null;
		scroll = 0;
	}

	private void openDye(DemonDyes.Dye dye) {
		open = dye;
		tabMode = dye.tracked() ? 0 : 2;
		focus = null;
		scroll = 0;
		status = "";
		DemonDyes.Saved s = DemonDyes.saved(dye);
		loadFields(dye);
		showLegacy = dye.fields().stream().anyMatch(f -> f.legacy() && s.values.getOrDefault(f.name(), 0d) != 0);
		showMultiplied = s.values.keySet().stream().anyMatch(k -> k.contains("(2x)") || k.contains("(3x)"));
	}

	private void loadFields(DemonDyes.Dye dye) {
		typed.clear();
		DemonDyes.Saved s = DemonDyes.saved(dye);
		for (DemonDyes.Field f : allFields(dye)) typed.put(f.name(), DemonDyes.show(s.values.getOrDefault(f.name(), 0d), f.integer()));
		loadedText.clear();
		loadedText.putAll(typed);
	}

	/** The dye's fields plus their 2x / 3x versions. */
	private static List<DemonDyes.Field> allFields(DemonDyes.Dye dye) {
		List<DemonDyes.Field> out = new ArrayList<>();
		for (DemonDyes.Field f : dye.fields()) {
			out.add(f);
			if (f.multiplied()) {
				out.add(new DemonDyes.Field(f.key() + " (2x)", f.integer(), false, f.legacy()));
				out.add(new DemonDyes.Field(f.key() + " (3x)", f.integer(), false, f.legacy()));
			}
		}
		return out;
	}

	/** The saved stats with what you typed on top. */
	private Map<String, Double> values(DemonDyes.Saved s) {
		Map<String, Double> v = new LinkedHashMap<>(s.values);
		for (Map.Entry<String, String> e : typed.entrySet()) {
			if (!e.getValue().equals(loadedText.get(e.getKey()))) v.put(e.getKey(), DemonDyes.parse(e.getValue()));
		}
		return v;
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
		String sub = open == null ? "Your progress for every dye · based on DyeAddons by Anlg" : open.source();
		DemonFrame.draw(g, this.ui, canvas, fmx, fmy, open == null ? "Dyes" : open.name() + " Dye", sub, frameItems(), "dyes", this::onClose);
		pageX = DemonFrame.left() - 12;
		pageY = DemonFrame.top() - 32;
		cw = DemonFrame.right() - DemonFrame.left() + 24;
		ch = DemonFrame.bottom() - pageY;
		canvas.pushOffset(g, pageX, pageY);
		int mx = fmx - pageX;
		int my = fmy - pageY;
		if (open == null) list(g, mx, my);
		else detail(g, mx, my, open);
		canvas.popOffset(g, pageX, pageY);
		canvas.end(g);
	}

	/** All dyes as cards: colour, name, progress (or how many you have dropped). */
	private void list(GuiGraphicsExtractor g, int mx, int my) {
		List<DemonDyes.Dye> dyes = new ArrayList<>(DemonDyes.all());
		if (sortByProgress) {
			dyes.sort((a, b) -> {
				int t = Boolean.compare(b.tracked(), a.tracked());
				return t != 0 ? t : Double.compare(DemonDyes.saved(b).progress, DemonDyes.saved(a).progress);
			});
		}
		int y = 32;
		int dropped = 0;
		for (DemonDyes.Dye d : dyes) dropped += DemonDyes.saved(d).dropped;
		double luck = DemonDyes.luck();
		String head = dyes.size() + " dyes · " + dropped + " dropped" + (Double.isNaN(luck) || dropped == 0 ? "" : String.format(Locale.ROOT, " · luck %.2fx", luck));
		g.text(this.ui, Component.literal(head), 12, y + 4, Glass.TEXT_DIM, true);
		VoidSettings.Data vs = VoidSettings.get();
		int cx = 12;
		cx = chip(g, mx, my, cx, y + 20, "Sound for others' dyes", vs.dyesSound, () -> vs.dyesSound = !vs.dyesSound) + 6;
		cx = chip(g, mx, my, cx, y + 20, "Odds in chat", vs.dyesOdds, () -> vs.dyesOdds = !vs.dyesOdds) + 6;
		// one session for everything on your HUD
		List<DemonDyes.Dye> pinned = dyes.stream().filter(d -> d.tracked() && DemonDyes.saved(d).pinned).toList();
		if (!pinned.isEmpty()) {
			boolean on = pinned.stream().anyMatch(DemonDyesScreen::running);
			chip(g, mx, my, cx, y + 20, on ? "Session running" : "Start session", on, () -> {
				for (DemonDyes.Dye d : pinned) if (running(d) == on) DemonDyeSession.toggle(d);
			});
		}
		String sortLabel = sortByProgress ? "Sort: progress" : "Sort: A-Z";
		int sw = this.ui.width(sortLabel) + 16;
		canvas.button(g, this.ui, mx, my, cw - 12 - sw, y, sw, 16, sortLabel, false, () -> sortByProgress = !sortByProgress);

		int top = 76;
		int gap = 6;
		cardRects.clear();
		cardDyes.clear();
		int cardW = (cw - 24 - gap * (COLS - 1)) / COLS;
		int cardH = 46;
		int rows = (dyes.size() + COLS - 1) / COLS;
		int visibleRows = Math.max(1, (ch - top - 16) / (cardH + gap));
		scroll = Math.max(0, Math.min(scroll, Math.max(0, rows - visibleRows)));
		for (int i = scroll * COLS; i < Math.min(dyes.size(), (scroll + visibleRows) * COLS); i++) {
			DemonDyes.Dye d = dyes.get(i);
			DemonDyes.Saved s = DemonDyes.saved(d);
			int col = i % COLS;
			int row = i / COLS - scroll;
			int x = 12 + col * (cardW + gap);
			int cy = top + row * (cardH + gap);
			boolean hover = DemonCanvas.over(mx, my, x, cy, x + cardW, cy + cardH);
			Glass.tile(g, x, cy, x + cardW, cy + cardH, 1f, hover);
			g.item(DemonDyes.icon(d).getStackOrThrow(), x + 4, cy + 4);
			g.fill(x + 24, cy + 6, x + cardW - 5, cy + 8, 0xFF000000 | d.color());
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, d.name(), cardW - 10)), x + 5, cy + 22, Glass.TEXT, true);
			String state;
			int stateColor;
			if (s.dropped > 0) {
				state = "✓ " + s.dropped + " dropped";
				stateColor = 0xFF5DCAA5;
			} else if (d.tracked()) {
				state = DemonDyes.percent(s.progress);
				stateColor = Glass.TEXT_DIM;
			} else {
				state = "soon";
				stateColor = 0xFF6E7380;
			}
			g.text(this.ui, Component.literal(state), x + 5, cy + 31, stateColor, false);
			if (d.tracked()) {
				int bw = cardW - 10;
				g.fill(x + 5, cy + 41, x + 5 + bw, cy + 43, Glass.argb(0.12f, 0xFFFFFF));
				g.fill(x + 5, cy + 41, x + 5 + (int) Math.round(bw * Math.min(1, s.progress)), cy + 43, 0xFF000000 | d.color());
			}
			if (s.pinned) g.text(this.ui, Component.literal("HUD"), x + cardW - 5 - this.ui.width("HUD"), cy + 12, Glass.accent(), false);
			int rot = DemonDyes.activeRotation(s);
			if (rot > 1) g.text(this.ui, Component.literal(rot + "x"), x + cardW - 5 - this.ui.width(rot + "x"), cy + 31, 0xFFFAC775, false);
			canvas.hit(x, cy, x + cardW, cy + cardH, () -> openDye(d));
			cardRects.add(new int[] {x, cy, x + cardW, cy + cardH});
			cardDyes.add(d);
		}
		String hint = "Right click = HUD widget (turn on \"Dyes\" in Edit HUD once)" + (rows > visibleRows ? " · scroll " + (scroll + 1) + "/" + (rows - visibleRows + 1) : "");
		// at the bottom, so it never runs into the switches
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, hint, cw - 24)), 12, ch - 12, 0xFF6E7380, false);
	}

	private static boolean running(DemonDyes.Dye d) {
		DemonDyeSession session = DemonDyeSession.of(d);
		return session != null && session.running();
	}

	/** One dye: tabs Stats / Guide, the fields, progress and the buttons. */
	private void detail(GuiGraphicsExtractor g, int mx, int my, DemonDyes.Dye d) {
		DemonDyes.Saved s = DemonDyes.saved(d);
		int y = 30;
		canvas.button(g, this.ui, mx, my, 12, y, 54, 16, "‹ All", false, this::backToList);
		g.item(DemonDyes.icon(d).getStackOrThrow(), 70, y);
		g.text(this.ui, Component.literal(d.name() + " Dye").withStyle(ChatFormatting.BOLD), 90, y + 4, Glass.TEXT, true);
		int tx = cw - 12;
		tx = tab(g, mx, my, tx, y, "Guide", tabMode == 2, () -> tabMode = 2);
		if (d.tracked()) {
			tx = tab(g, mx, my, tx - 4, y, "Calculator", tabMode == 1, () -> tabMode = 1);
			tab(g, mx, my, tx - 4, y, "Stats", tabMode == 0, () -> tabMode = 0);
		}

		if (tabMode == 2 || !d.tracked()) {
			guidePage(g, d, 56);
			return;
		}
		if (tabMode == 1) {
			calcPage(g, mx, my, d);
			return;
		}

		// switches for the extra fields
		y = 52;
		int x = 12;
		boolean anyMult = d.fields().stream().anyMatch(DemonDyes.Field::multiplied);
		boolean anyLegacy = d.fields().stream().anyMatch(DemonDyes.Field::legacy);
		if (anyMult) x = chip(g, mx, my, x, y, "2x / 3x events", showMultiplied, () -> showMultiplied = !showMultiplied) + 6;
		if (anyLegacy) x = chip(g, mx, my, x, y, "Legacy (old rates)", showLegacy, () -> showLegacy = !showLegacy) + 6;
		x = chip(g, mx, my, x, y, "HUD widget", s.pinned, () -> {
			s.pinned = !s.pinned;
			DemonDyes.save();
		}) + 6;
		x = chip(g, mx, my, x, y, "Session", running(d), () -> DemonDyeSession.toggle(d)) + 6;
		DemonDyeSession session = DemonDyeSession.of(d);
		if (session != null && !session.running()) canvas.button(g, this.ui, mx, my, x, y, 44, 16, "Reset", false, () -> DemonDyeSession.reset(d));

		// fields
		List<DemonDyes.Field> shown = new ArrayList<>();
		for (DemonDyes.Field f : allFields(d)) {
			boolean multVariant = f.key().endsWith(" (2x)") || f.key().endsWith(" (3x)");
			if (multVariant && !showMultiplied) continue;
			if (f.legacy() && !showLegacy) continue;
			shown.add(f);
		}
		g.text(this.ui, Component.literal("API = filled by Grab from API or /pv <your name> · the rest only if you know it"), 14, y + 20, 0xFF6E7380, false);
		String rule = DemonDyes.magicFindRule(d);
		if (!rule.isEmpty()) g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, rule, cw - 28)), 14, y + 31, 0xFFFAC775, false);
		int top = rule.isEmpty() ? 86 : 97;
		int bottom = ch - 62;
		java.util.Set<String> api = DemonDyes.apiFields(d);
		int visible = Math.max(1, (bottom - top) / ROW);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, shown.size() - visible)));
		int boxW = 120;
		for (int i = scroll; i < Math.min(shown.size(), scroll + visible); i++) {
			DemonDyes.Field f = shown.get(i);
			int ry = top + (i - scroll) * ROW;
			String name = f.name();
			boolean focused = name.equals(focus);
			boolean fromApi = api.contains(name);
			if (fromApi) {
				Glass.round(g, 14, ry + 2, 34, ry + 13, Glass.argb(0.22f, 0x5DCAA5));
				g.text(this.ui, Component.literal("API"), 16, ry + 4, 0xFF5DCAA5, false);
			}
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, cw - 64 - boxW)), fromApi ? 40 : 16, ry + 4, Glass.TEXT_DIM, true);
			int bx = cw - 12 - boxW;
			boolean hover = DemonCanvas.over(mx, my, bx, ry, cw - 12, ry + ROW - 3);
			Glass.tile(g, bx, ry, cw - 12, ry + ROW - 3, 1f, hover || focused);
			if (focused) Glass.rimColor(g, bx, ry, cw - 12, ry + ROW - 3, 0.8f, Glass.accentRgb());
			String text = typed.getOrDefault(name, "");
			// not touched: show the live count
			if (!focused && text.equals(loadedText.get(name))) text = DemonDyes.show(s.values.getOrDefault(name, 0d), f.integer());
			String shownText = text + (focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
			g.text(this.ui, Component.literal(shownText.isEmpty() ? "0" : shownText), bx + 6, ry + 4, text.isEmpty() && !focused ? 0xFF6E7380 : Glass.TEXT, false);
			canvas.hit(bx, ry, cw - 12, ry + ROW - 3, () -> focus = name);
		}
		if (shown.size() > visible) {
			String more = "Scroll for more · " + (scroll + 1) + "-" + Math.min(shown.size(), scroll + visible) + " of " + shown.size();
			g.text(this.ui, Component.literal(more), 16, bottom + 1, 0xFF6E7380, false);
		}

		// progress
		double progress = DemonDyes.total(d, values(s), s);
		int py = ch - 50;
		Glass.line(g, 12, py - 4, cw - 12, py - 3);
		Component p = Component.literal("Progress ").append(Component.literal(DemonDyes.percent(progress)).withStyle(ChatFormatting.BOLD));
		g.text(this.ui, p, 12, py + 2, Glass.TEXT, true);
		if (s.progress > 0 && Math.abs(s.progress - progress) > 1e-9) {
			g.text(this.ui, Component.literal("saved: " + DemonDyes.percent(s.progress)), 18 + this.ui.width(p), py + 2, 0xFF8A8F9C, false);
		}
		int bw = cw - 24;
		g.fill(12, py + 14, 12 + bw, py + 17, Glass.argb(0.12f, 0xFFFFFF));
		g.fill(12, py + 14, 12 + (int) Math.round(bw * Math.min(1, progress)), py + 17, 0xFF000000 | d.color());

		// buttons
		int by = ch - 26;
		int bx = 12;
		bx = canvas.button(g, this.ui, mx, my, bx, by, 104, 16, DemonDyes.loading() ? "Loading…" : "Grab from API", true, () -> grab(d)) + 6;
		bx = canvas.button(g, this.ui, mx, my, bx, by, 60, 16, "Save", false, () -> {
			s.values = values(s);
			s.progress = DemonDyes.total(d, s.values, s);
			DemonDyes.save();
			loadFields(d);
			say("Saved", 0xFF5DCAA5);
		}) + 12;
		g.text(this.ui, Component.literal("Dropped"), bx, by + 4, Glass.TEXT_DIM, true);
		bx += this.ui.width("Dropped") + 6;
		bx = canvas.button(g, this.ui, mx, my, bx, by, 16, 16, "−", false, () -> {
			s.dropped = Math.max(0, s.dropped - 1);
			DemonDyes.save();
		});
		Glass.tile(g, bx + 2, by, bx + 30, by + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(String.valueOf(s.dropped)), bx + 16, by + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, bx + 32, by, 16, 16, "+", false, () -> {
			s.dropped++;
			DemonDyes.save();
		});
		if (!status.isEmpty()) g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, status, 200)), cw - 12 - Math.min(200, this.ui.width(status)), by + 4, statusColor, false);
	}

	/** Calculator: the result big on top, then one tile per input in two columns (DyeAddons' formulas). */
	private void calcPage(GuiGraphicsExtractor g, int mx, int my, DemonDyes.Dye d) {
		DemonDyes.Saved s = DemonDyes.saved(d);
		int y = 54;
		// result
		double hours = DemonDyes.hours(d, s.calc);
		Glass.round(g, 12, y, cw - 12, y + 40, Glass.argb(0.10f, Glass.accentRgb()));
		Glass.rimColor(g, 12, y, cw - 12, y + 40, 0.35f, Glass.accentRgb());
		if (Double.isNaN(hours)) {
			g.text(this.ui, Component.literal("Type in your speed below"), 22, y + 16, Glass.TEXT_DIM, true);
		} else {
			g.text(this.ui, Component.literal("One " + d.name() + " Dye on average every"), 22, y + 7, Glass.TEXT_DIM, false);
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(22, y + 19);
			pose.scale(1.6f, 1.6f);
			g.text(this.ui, Component.literal("≈ " + DemonDyes.duration(hours)), 0, 0, Glass.TEXT, true);
			pose.popMatrix();
			String perHour = String.format(Locale.ROOT, "%.3f %% / h", Math.min(100, 100 / hours));
			g.text(this.ui, Component.literal(perHour), cw - 22 - this.ui.width(perHour), y + 10, 0xFFFAC775, true);
			int rotMult = DemonDyes.activeRotation(s);
			String rot = rotMult > 1 ? rotMult + "x rotation this year" : "";
			if (!rot.isEmpty()) g.text(this.ui, Component.literal(rot), cw - 22 - this.ui.width(rot), y + 24, Glass.TEXT_DIM, false);
		}
		// inputs
		y += 48;
		int gap = 6;
		int colW = (cw - 24 - gap) / 2;
		int tileH = 26;
		List<DemonDyes.CalcInput> inputs = DemonDyes.calcInputs(d);
		for (int i = 0; i < inputs.size(); i++) {
			DemonDyes.CalcInput in = inputs.get(i);
			int x = 12 + (i % 2) * (colW + gap);
			int ty = y + (i / 2) * (tileH + 4);
			if (ty + tileH > ch - 26) break;
			String key = "calc:" + in.name();
			boolean focused = key.equals(focus);
			boolean hover = DemonCanvas.over(mx, my, x, ty, x + colW, ty + tileH);
			Glass.tile(g, x, ty, x + colW, ty + tileH, 1f, hover || focused);
			if (focused) Glass.rimColor(g, x, ty, x + colW, ty + tileH, 0.8f, Glass.accentRgb());
			String label = in.name().equals("Per hour") ? DemonDyes.calcValue(d, s.calc, new DemonDyes.CalcInput("Source", DemonDyes.calcSources(d), "")) + " per hour" : in.name();
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, label, colW - 12)), x + 6, ty + 4, Glass.TEXT_DIM, false);
			String value = DemonDyes.calcValue(d, s.calc, in);
			boolean typed = s.calc.containsKey(in.name()) && !s.calc.get(in.name()).isEmpty();
			if (in.choice()) {
				g.text(this.ui, Component.literal(value + " ›"), x + 6, ty + 15, Glass.TEXT, false);
				List<String> choices = in.choices();
				canvas.hit(x, ty, x + colW, ty + tileH, () -> {
					s.calc.put(in.name(), choices.get((choices.indexOf(value) + 1) % choices.size()));
					DemonDyes.save();
				});
			} else {
				String shown = (focused ? s.calc.getOrDefault(in.name(), "") : value) + (focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
				int color = shown.isEmpty() ? 0xFF6E7380 : typed || focused ? Glass.TEXT : 0xFFB8BDC8;
				g.text(this.ui, Component.literal(shown.isEmpty() ? "0" : shown), x + 6, ty + 15, color, false);
				String hint = !typed && !value.isEmpty() ? in.hint() : "";
				if (!hint.isEmpty()) g.text(this.ui, Component.literal(hint), x + colW - 6 - this.ui.width(hint), ty + 15, 0xFF6E7380, false);
				canvas.hit(x, ty, x + colW, ty + tileH, () -> focus = key);
			}
		}
		String foot = d.id().equals("MYTHOLOGICAL")
				? "Tracking comes from /stats (open it once). Golden Fleece etc. only count on burrows."
				: "";
		String rule = DemonDyes.magicFindRule(d);
		if (!rule.isEmpty()) g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, rule, cw - 28)), 14, ch - (foot.isEmpty() ? 13 : 25), 0xFFFAC775, false);
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, foot, cw - 24)), 14, ch - 13, 0xFF6E7380, false);
	}

	private void guidePage(GuiGraphicsExtractor g, DemonDyes.Dye d, int y) {
		g.text(this.ui, Component.literal(d.source()), 16, y + 4, Glass.TEXT, true);
		y += 18;
		if (!d.apiNote().isEmpty()) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "API: " + d.apiNote(), cw - 32)), 16, y, Glass.TEXT_DIM, false);
			y += 14;
		}
		if (!d.tracked()) {
			g.text(this.ui, Component.literal("Stats and progress for this dye come in one of the next Demon versions."), 16, y, 0xFFFAC775, false);
			y += 14;
		}
		String rule = DemonDyes.magicFindRule(d);
		if (!rule.isEmpty()) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, rule, cw - 32)), 16, y, 0xFFFAC775, false);
			y += 14;
		}
		y += 6;
		g.text(this.ui, Component.literal("Drop chances").withStyle(ChatFormatting.BOLD), 16, y, Glass.TEXT, true);
		y += 14;
		if (d.rates().isEmpty()) {
			g.text(this.ui, Component.literal("No random drop - bought or won."), 16, y, Glass.TEXT_DIM, false);
		}
		for (Map.Entry<String, Integer> e : d.rates().entrySet()) {
			Glass.round(g, 12, y - 2, cw - 12, y + 11, Glass.argb(0.05f, 0xFFFFFF));
			g.text(this.ui, Component.literal(e.getKey()), 18, y, Glass.TEXT_DIM, false);
			String r = "1 in " + String.format(Locale.ROOT, "%,d", e.getValue());
			g.text(this.ui, Component.literal(r), cw - 18 - this.ui.width(r), y, Glass.TEXT, false);
			y += 14;
			if (y > ch - 20) break;
		}
		g.text(this.ui, Component.literal("Rates and formulas: DyeAddons by Anlg (Apache-2.0)"), 16, ch - 14, 0xFF6E7380, false);
	}

	private int tab(GuiGraphicsExtractor g, int mx, int my, int right, int y, String label, boolean on, Runnable click) {
		int w = this.ui.width(label) + 16;
		int x = right - w;
		boolean hover = DemonCanvas.over(mx, my, x, y, right, y + 16);
		Glass.round(g, x, y, right, y + 16, on ? Glass.argb(0.25f, Glass.accentRgb()) : Glass.argb(hover ? 0.10f : 0.05f, 0xFFFFFF));
		g.centeredText(this.ui, Component.literal(label), x + w / 2, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM);
		canvas.hit(x, y, right, y + 16, () -> {
			click.run();
			scroll = 0;
		});
		return x;
	}

	private int chip(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on, Runnable toggle) {
		int w = this.ui.width(label) + 30;
		boolean hover = DemonCanvas.over(mx, my, x, y, x + w, y + 16);
		Glass.tile(g, x, y, x + w, y + 16, 1f, hover);
		Glass.toggle(g, x + 4, y + 3, on, 1f);
		g.text(this.ui, Component.literal(label), x + 26, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM, false);
		canvas.hit(x, y, x + w, y + 16, () -> {
			toggle.run();
			scroll = 0;
		});
		return x + w;
	}

	private void say(String text, int color) {
		status = text;
		statusColor = color;
	}

	private void grab(DemonDyes.Dye d) {
		say("Loading your profile…", Glass.TEXT_DIM);
		DemonDyes.grab(api -> {
			if (open != d) return;
			Map<String, Double> loaded = new HashMap<>();
			d.loader().load(api, loaded);
			// every dye (and your networth) gets the new data
			DemonDyeLive.fromProfile(api);
			DemonDyes.Saved s = DemonDyes.saved(d);
			for (DemonDyes.Field f : d.fields()) {
				if (!loaded.containsKey(f.name())) continue;
				String text = DemonDyes.show(s.values.getOrDefault(f.name(), 0d), f.integer());
				typed.put(f.name(), text);
				loadedText.put(f.name(), text);
			}
			say("Loaded " + loaded.size() + " stats from the API", 0xFF5DCAA5);
		}, err -> say("API: " + err, 0xFFE24B4A));
	}

	// ---- input -------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && open == null) {
			int x = canvas.x(event.x()) - pageX;
			int y = canvas.y(event.y()) - pageY;
			for (int i = 0; i < cardRects.size(); i++) {
				int[] r = cardRects.get(i);
				if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
					DemonDyes.Saved s = DemonDyes.saved(cardDyes.get(i));
					s.pinned = !s.pinned;
					DemonDyes.save();
					return true;
				}
			}
			return false;
		}
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		if (open != null) DemonDyes.save();
		focus = null;
		return canvas.click(event.x(), event.y());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll = Math.max(0, scroll + (scrollY < 0 ? 1 : -1));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (focus == null) return false;
		String c = event.codepointAsString();
		if (!c.matches("[0-9.,kKmMbB]")) return true;
		if (focus.startsWith("calc:") && open != null) {
			Map<String, String> calc = DemonDyes.saved(open).calc;
			String name = focus.substring(5);
			String t = calc.getOrDefault(name, "");
			if (t.length() < 14) calc.put(name, t + c.toLowerCase(Locale.ROOT));
			return true;
		}
		String t = typed.getOrDefault(focus, "");
		if (t.length() < 14) typed.put(focus, t + c.toLowerCase(Locale.ROOT));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (focus != null) {
			if (event.key() == GLFW_BACKSPACE && focus.startsWith("calc:") && open != null) {
				Map<String, String> calc = DemonDyes.saved(open).calc;
				String name = focus.substring(5);
				String t = calc.getOrDefault(name, "");
				calc.put(name, event.hasControlDown() || t.isEmpty() ? "" : t.substring(0, t.length() - 1));
				return true;
			}
			if (event.key() == GLFW_BACKSPACE) {
				String t = typed.getOrDefault(focus, "");
				typed.put(focus, event.hasControlDown() || t.isEmpty() ? "" : t.substring(0, t.length() - 1));
				return true;
			}
			if (event.key() == GLFW_ESCAPE || event.isConfirmation()) {
				focus = null;
				return true;
			}
			if (event.key() == GLFW_TAB && open != null && !focus.startsWith("calc:")) {
				// next field
				List<String> names = new ArrayList<>(typed.keySet());
				int i = names.indexOf(focus);
				focus = names.get((i + 1) % names.size());
				return true;
			}
		}
		if (event.key() == GLFW_ESCAPE && open != null) {
			backToList();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		DemonDyes.save();
		VoidSettings.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
