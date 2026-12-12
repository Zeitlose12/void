package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.azureaaron.dandelion.api.ButtonOption;
import net.azureaaron.dandelion.api.ConfigCategory;
import net.azureaaron.dandelion.api.KeyMappingOption;
import net.azureaaron.dandelion.api.LabelOption;
import net.azureaaron.dandelion.api.Option;
import net.azureaaron.dandelion.api.OptionGroup;
import net.azureaaron.dandelion.api.OptionListener;
import net.azureaaron.dandelion.api.controllers.ColourController;
import net.azureaaron.dandelion.api.controllers.Controller;
import net.azureaaron.dandelion.api.controllers.EnumController;
import net.azureaaron.dandelion.api.controllers.FloatController;
import net.azureaaron.dandelion.api.controllers.IntegerController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetManager;
import de.hysky.skyblocker.utils.Location;
import de.hysky.skyblocker.utils.Utils;

/**
 * Demon's menu (/demon). Left: categories, and at the bottom HUD editor, drop cards and settings.
 * Middle: one glass card per feature with its main switch - only the switch toggles. Click a card and all
 * its options show on the right, with a colour picker for colours. It edits the same config as
 * Skyblocker's classic menu (Settings → "Klassisches Menü").
 */
public class VoidMenuScreen extends Screen {
	private static final int W = 440;
	private static final int H = 264;
	private static final int SIDE = 100;
	private static final int MAIN_L = SIDE + 8;
	private static final int MAIN_R = 302;
	private static final int DETAIL_L = MAIN_R + 8;
	private static final int DETAIL_R = W - 8;
	private static final int CARD_H = 30;
	private static final int ROW = 15;
	private static final int SETTINGS = -1;
	private static final int DISCORD = -2;
	private static final int GLFW_ESCAPE = 256;
	private static final int GLFW_BACKSPACE = 259;

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private final List<ConfigCategory> categories = new ArrayList<>();
	private int page;
	private int mainScroll;
	private int mainHeight;
	private int detailScroll;
	private int detailHeight;
	private String query = "";
	private boolean searchFocused;
	/** Ctrl+A: the whole search text is selected (typing replaces it, Backspace clears it). */
	private boolean allSelected;
	private @Nullable Card selected;
	private @Nullable KeyMapping listeningKey;
	private @Nullable DemonColorPicker picker;
	private boolean dirty;
	private boolean failed;
	/** Demon's clean font, sized for this window. */
	private Font ui;

	/**
	 * One feature: a group of options (or a single loose option). {@code master} is the group's real on/off
	 * option if it has one; otherwise the card's switch stands for all its on/off options together.
	 */
	private record Card(String title, String category, @Nullable Option<Boolean> master, List<Option<Boolean>> bools, List<Option<?>> options) {
		boolean hasSwitch() {
			return master != null || !bools.isEmpty();
		}

		/** On if the main option is on - or, without one, if any of its options is on (so it works). */
		boolean on() {
			if (master != null) return Boolean.TRUE.equals(master.binding().get());
			for (Option<Boolean> b : bools) {
				if (Boolean.TRUE.equals(b.binding().get())) return true;
			}
			return false;
		}

		String key() {
			return category + "/" + title;
		}
	}

	/** What a card without a main option had switched on before you turned it off (to switch back on). */
	private static final java.util.Map<String, java.util.Map<Option<Boolean>, Boolean>> SNAPSHOTS = new java.util.HashMap<>();

	public VoidMenuScreen(@Nullable Screen parent) {
		super(Component.literal("Demon"));
		this.parent = parent;
		this.ui = Minecraft.getInstance().font;
		canvas.maxPixels = 3;
		for (ConfigCategory c : SkyblockerConfigManager.voidCategories()) {
			String name = c.name().getString().toLowerCase(Locale.ROOT);
			if (name.equals("misc") || name.equals("miscellaneous")) continue;
			if (!cards(c).isEmpty()) categories.add(c);
		}
	}

	@Override
	protected void init() {
		canvas.layout(this.width, this.height);
		ui = DemonFont.get(DemonFont.pixels(canvas));
	}

	// ---- cards -------------------------------------------------------------------------------------------

	private List<Card> cards(ConfigCategory category) {
		List<Card> out = new ArrayList<>();
		String cat = category.name().getString();
		for (OptionGroup group : category.groups()) {
			if (VoidHidden.hidden(group.name())) continue;
			List<Option<?>> shown = new ArrayList<>();
			for (Option<?> o : group.options()) {
				if (VoidHidden.hidden(o.name()) || o instanceof LabelOption) continue;
				shown.add(o);
			}
			if (shown.isEmpty()) continue;
			String title = group.name().getString();
			if (title.isBlank()) {
				// loose options: every one is its own card
				for (Option<?> o : shown) out.add(new Card(o.name().getString(), cat, bool(o), bool(o) == null ? List.of() : List.of(bool(o)), List.of(o)));
				continue;
			}
			Option<Boolean> master = null;
			List<Option<Boolean>> bools = new ArrayList<>();
			for (Option<?> o : shown) {
				Option<Boolean> b = bool(o);
				if (b == null) continue;
				bools.add(b);
				if (master == null && isMainSwitch(b, title)) master = b;
			}
			out.add(new Card(title, cat, master, bools, shown));
		}
		return out;
	}

	/** "Enabled", "Enable", "Enable <feature>" - a real main switch, not one of several sub-features. */
	private static boolean isMainSwitch(Option<Boolean> o, String groupTitle) {
		String n = o.name().getString().trim().toLowerCase(Locale.ROOT);
		String t = groupTitle.trim().toLowerCase(Locale.ROOT);
		return n.equals("enabled") || n.equals("enable") || n.equals("aktiviert") || n.equals("aktivieren")
				|| n.equals("enable " + t) || n.equals(t) || n.equals(t + " enabled");
	}

	/** The card's switch: the main option, or all its options at once (remembering which ones were on). */
	private void toggle(Card card) {
		if (card.master != null) {
			set(card.master, !card.on());
			return;
		}
		if (card.on()) {
			java.util.Map<Option<Boolean>, Boolean> before = new java.util.HashMap<>();
			for (Option<Boolean> b : card.bools) {
				before.put(b, Boolean.TRUE.equals(b.binding().get()));
				if (b.modifiable()) set(b, false);
			}
			SNAPSHOTS.put(card.key(), before);
		} else {
			java.util.Map<Option<Boolean>, Boolean> before = SNAPSHOTS.remove(card.key());
			for (Option<Boolean> b : card.bools) {
				if (b.modifiable()) set(b, before == null || Boolean.TRUE.equals(before.get(b)));
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static @Nullable Option<Boolean> bool(Option<?> o) {
		return o.type() == Boolean.class && !(o instanceof ButtonOption) ? (Option<Boolean>) o : null;
	}

	private List<Card> visibleCards() {
		List<Card> out = new ArrayList<>();
		if (!query.isEmpty()) {
			for (ConfigCategory c : categories) {
				for (Card card : cards(c)) {
					if (matches(card)) out.add(card);
				}
			}
			return out;
		}
		if (page >= 0 && page < categories.size()) out.addAll(cards(categories.get(page)));
		return out;
	}

	private boolean matches(Card card) {
		if (card.title.toLowerCase(Locale.ROOT).contains(query)) return true;
		for (Option<?> o : card.options) {
			if (o.name().getString().toLowerCase(Locale.ROOT).contains(query)) return true;
		}
		return false;
	}

	// ---- drawing ------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (failed) return;
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY)) && this.minecraft != null) {
			// never crash the game: close the menu and say so
			failed = true;
			selected = null;
			picker = null;
			this.minecraft.execute(() -> this.minecraft.gui.setScreen(this.parent));
			if (this.minecraft.player != null) {
				this.minecraft.player.sendSystemMessage(Component.literal("◆ Demon: Im Menü ist ein Fehler aufgetreten – Fenster geschlossen statt Absturz.").withStyle(ChatFormatting.RED));
			}
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		g.fill(1, 1, SIDE, H - 1, Glass.argb(0.04f, 0xFFFFFF));
		Glass.line(g, SIDE, 1, SIDE + 1, H - 1);
		sidebar(g, mx, my);
		if (page == SETTINGS && query.isEmpty()) {
			settings(g, mx, my);
		} else if (page == DISCORD && query.isEmpty()) {
			discord(g, mx, my);
		} else {
			Glass.line(g, MAIN_R + 3, 1, MAIN_R + 4, H - 1);
			main(g, mx, my);
			detail(g, mx, my);
		}
		if (picker != null) picker.draw(g, this.ui, canvas, mx, my, DETAIL_R - DemonColorPicker.W, H - DemonColorPicker.H - 8);
		canvas.end(g);
	}

	private void sidebar(GuiGraphicsExtractor g, int mx, int my) {
		g.text(this.ui, DemonFont.bold("◆ Demon", DemonFont.pixels(canvas)), 12, 12, Glass.TEXT, false);
		int y = 32;
		for (int i = 0; i < categories.size(); i++) {
			final int index = i;
			String catName = categories.get(i).name().getString();
			navItem(g, mx, my, y, catName, page == i && query.isEmpty(), DemonIcons.forName(catName), () -> openPage(index));
			y += 16;
		}
		int by = H - 70;
		navItem(g, mx, my, by, "▦ HUD bearbeiten", false, () -> {
			// edit the island you are on (Hub when you are not in SkyBlock)
			Location here = Utils.getLocation();
			Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
			this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
		});
		navItem(g, mx, my, by + 16, "✦ Drop-Karten", false, () -> this.minecraft.gui.setScreen(new VoidDropsScreen(this)));
		navItem(g, mx, my, by + 32, "◎ Discord", page == DISCORD && query.isEmpty(), () -> openPage(DISCORD));
		navItem(g, mx, my, by + 48, "⚙ Einstellungen", page == SETTINGS && query.isEmpty(), () -> openPage(SETTINGS));
	}

	private void navItem(GuiGraphicsExtractor g, int mx, int my, int y, String label, boolean active, Runnable action) {
		navItem(g, mx, my, y, label, active, null, action);
	}

	private void navItem(GuiGraphicsExtractor g, int mx, int my, int y, String label, boolean active, net.minecraft.world.item.@Nullable ItemStack icon, Runnable action) {
		boolean hover = DemonCanvas.over(mx, my, 6, y, SIDE - 6, y + 14);
		if (active) {
			g.fill(6, y, SIDE - 6, y + 14, Glass.argb(0.14f, 0x5DCAA5));
			g.fill(6, y, 7, y + 14, Glass.ACCENT);
		} else if (hover) {
			g.fill(6, y, SIDE - 6, y + 14, Glass.argb(0.06f, 0xFFFFFF));
		}
		int textX = 12;
		if (icon != null) {
			g.pose().pushMatrix();
			g.pose().translate(11, y + 2);
			g.pose().scale(0.625f, 0.625f);
			g.item(icon, 0, 0);
			g.pose().popMatrix();
			textX = 25;
		}
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, label, SIDE - 12 - textX)), textX, y + 3, active ? 0xFF9FE1CB : hover ? Glass.TEXT : Glass.TEXT_DIM, false);
		canvas.hit(6, y, SIDE - 6, y + 14, action);
	}

	private void openPage(int index) {
		page = index;
		query = "";
		searchFocused = false;
		mainScroll = 0;
		selected = null;
		picker = null;
		detailScroll = 0;
	}

	private void main(GuiGraphicsExtractor g, int mx, int my) {
		// search field
		boolean sh = DemonCanvas.over(mx, my, MAIN_L, 8, MAIN_R, 24);
		Glass.tile(g, MAIN_L, 8, MAIN_R, 24, 1f, sh || searchFocused);
		if (searchFocused) Glass.rim(g, MAIN_L, 8, MAIN_R, 24, 0.6f);
		String shown = query.isEmpty() && !searchFocused ? "⌕ Feature suchen" : "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = MAIN_L + 6 + this.ui.width("⌕ ");
			g.fill(sx - 1, 10, sx + this.ui.width(query) + 1, 21, Glass.argb(0.45f, 0x5DCAA5));
		}
		g.text(this.ui, Component.literal(shown), MAIN_L + 6, 12, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, false);
		canvas.hit(MAIN_L, 8, MAIN_R, 24, () -> searchFocused = true);

		int top = 30;
		int bottom = H - 6;
		int colW = (MAIN_R - MAIN_L - 6) / 2;
		List<Card> cards = visibleCards();
		canvas.scissor(g, MAIN_L - 2, top, MAIN_R + 2, bottom);
		int y = top - mainScroll;
		String lastCat = null;
		int col = 0;
		for (Card card : cards) {
			if (!query.isEmpty() && !card.category.equals(lastCat)) {
				if (col == 1) y += CARD_H + 6;
				col = 0;
				g.text(this.ui, Component.literal(card.category), MAIN_L + 2, y + 2, Glass.TEXT_DIM, false);
				y += 14;
				lastCat = card.category;
			}
			int x = MAIN_L + col * (colW + 6);
			card(g, mx, my, card, x, y, colW, top, bottom);
			col++;
			if (col == 2) {
				col = 0;
				y += CARD_H + 6;
			}
		}
		if (col == 1) y += CARD_H + 6;
		if (cards.isEmpty()) g.centeredText(this.ui, Component.literal("Nichts gefunden"), (MAIN_L + MAIN_R) / 2, top + 24, Glass.TEXT_DIM);
		canvas.unscissor(g);
		mainHeight = y + mainScroll - top;
	}

	private void card(GuiGraphicsExtractor g, int mx, int my, Card card, int x, int y, int w, int top, int bottom) {
		if (y + CARD_H < top || y > bottom) return;
		boolean isSelected = selected != null && selected.title.equals(card.title) && selected.category.equals(card.category);
		boolean hover = DemonCanvas.over(mx, my, x, Math.max(y, top), x + w, Math.min(y + CARD_H, bottom));
		Glass.tile(g, x, y, x + w, y + CARD_H, 1f, hover || isSelected);
		if (isSelected) Glass.rim(g, x, y, x + w, y + CARD_H, 0.7f);
		int textW = w - (card.hasSwitch() ? 34 : 18) - 16;
		// icon, name, and one line about what it does
		g.pose().pushMatrix();
		g.pose().translate(x + 6, y + 6);
		g.pose().scale(0.75f, 0.75f);
		g.item(DemonIcons.forName(card.title + " " + card.category), 0, 0);
		g.pose().popMatrix();
		boolean on = card.hasSwitch() && card.on();
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, card.title, textW)), x + 22, y + 6, card.hasSwitch() && !on ? Glass.TEXT_DIM : Glass.TEXT, false);
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, subLine(card), w - (card.hasSwitch() ? 34 : 18) - 8)), x + 7, y + 18, Glass.TEXT_DIM, false);
		int clipTop = Math.max(y, top);
		int clipBottom = Math.min(y + CARD_H, bottom);
		canvas.hit(x, clipTop, x + w, clipBottom, () -> {
			selected = card;
			detailScroll = 0;
			picker = null;
		});
		if (card.hasSwitch()) {
			int tx = x + w - 25;
			boolean modifiable = card.master != null ? card.master.modifiable() : card.bools.stream().anyMatch(Option::modifiable);
			Glass.toggle(g, tx, y + 10, on, modifiable ? 1f : 0.4f);
			if (modifiable) canvas.hit(tx - 3, Math.max(y + 6, top), tx + 21, Math.min(y + 24, bottom), () -> toggle(card));
		} else {
			g.text(this.ui, Component.literal("›"), x + w - 12, y + 11, Glass.TEXT_DIM, false);
		}
	}

	/** One line under a card's name: what it does (first line of its description) and how many options are on. */
	private String subLine(Card card) {
		String what = description(card);
		int nl = what.indexOf('\n');
		if (nl >= 0) what = what.substring(0, nl);
		String count;
		if (card.master == null && card.bools.size() > 1) {
			long on = card.bools.stream().filter(b -> Boolean.TRUE.equals(b.binding().get())).count();
			count = on + " von " + card.bools.size() + " an";
		} else {
			int extra = card.options.size() - (card.master != null ? 1 : 0);
			count = extra <= 0 ? "" : extra + (extra == 1 ? " Option" : " Optionen");
		}
		if (what.isBlank()) return count.isEmpty() ? (card.hasSwitch() ? "An / Aus" : "Öffnen") : count;
		return count.isEmpty() ? what : what + " · " + count;
	}

	private void detail(GuiGraphicsExtractor g, int mx, int my) {
		Card card = selected;
		if (card == null) {
			List<String> hint = DemonCanvas.wrap(this.ui, "Klick auf eine Karte, dann stehen hier alle ihre Optionen.", DETAIL_R - DETAIL_L);
			int y = 40;
			for (String line : hint) {
				g.text(this.ui, Component.literal(line), DETAIL_L, y, Glass.TEXT_DIM, false);
				y += 11;
			}
			return;
		}
		int width = DETAIL_R - DETAIL_L;
		canvas.scissor(g, DETAIL_L - 2, 6, DETAIL_R + 4, H - 6);
		int y = 12 - detailScroll;
		for (String line : DemonCanvas.wrap(this.ui, card.title, width)) {
			g.text(this.ui, DemonFont.bold(line, DemonFont.pixels(canvas)), DETAIL_L, y, Glass.TEXT, false);
			y += 11;
		}
		String desc = description(card);
		if (!desc.isEmpty()) {
			y += 2;
			for (String line : DemonCanvas.wrap(this.ui, desc, width)) {
				g.text(this.ui, Component.literal(line), DETAIL_L, y, Glass.TEXT_DIM, false);
				y += 10;
			}
		}
		y += 6;
		for (Option<?> o : card.options) {
			if (y + ROW > 6 && y < H - 6) row(g, mx, my, o, y);
			y += ROW;
		}
		canvas.unscissor(g);
		detailHeight = y + detailScroll - 12;
	}

	/** The card's description: from its main switch or its first option; skipped if it is only a placeholder. */
	private static String description(Card card) {
		Option<?> source = card.master != null ? card.master : card.options.getFirst();
		StringBuilder out = new StringBuilder();
		for (Component c : source.description()) {
			String s = c.getString().trim();
			if (s.isEmpty() || s.contains(".@Tooltip") || s.equalsIgnoreCase("Beschreibung") || s.equalsIgnoreCase("Description")) continue;
			if (!out.isEmpty()) out.append('\n');
			out.append(s);
		}
		return out.toString();
	}

	@SuppressWarnings("unchecked")
	private void row(GuiGraphicsExtractor g, int mx, int my, Option<?> o, int y) {
		int top = Math.max(y, 6);
		int bottom = Math.min(y + ROW, H - 6);
		int right = DETAIL_R;
		Controller<?> controller = controllerOf(o);
		int controlW;
		if (o instanceof ButtonOption button) {
			String prompt = button.prompt().getString();
			controlW = Math.min(70, this.ui.width(prompt) + 12);
			canvas.button(g, this.ui, mx, my, right - controlW, y + 1, controlW, ROW - 3, prompt, false, () -> button.action().accept(this));
		} else if (o instanceof KeyMappingOption km) {
			KeyMapping key = km.keyMapping();
			boolean listening = key == listeningKey;
			String text = listening ? "> Taste <" : key.getTranslatedKeyMessage().getString();
			controlW = Math.min(64, Math.max(40, this.ui.width(text) + 10));
			canvas.button(g, this.ui, mx, my, right - controlW, y + 1, controlW, ROW - 3, text, listening, () -> listeningKey = listening ? null : key);
		} else if (bool(o) != null) {
			Option<Boolean> b = bool(o);
			boolean on = Boolean.TRUE.equals(b.binding().get());
			controlW = 22;
			Glass.toggle(g, right - 19, y + 2, on, o.modifiable() ? 1f : 0.4f);
			if (o.modifiable()) canvas.hit(right - 22, top, right + 2, bottom, () -> set(b, !on));
		} else if (controller instanceof EnumController<?>) {
			controlW = enumControl(g, mx, my, (Option<Enum<?>>) o, right, y);
		} else if (controller instanceof IntegerController ic) {
			Option<Integer> io = (Option<Integer>) o;
			int step = Math.max(1, ic.step() == null ? 1 : ic.step());
			controlW = number(g, mx, my, String.valueOf(io.binding().get()), right, y,
					() -> set(io, Math.max(ic.min() == null ? Integer.MIN_VALUE : ic.min(), io.binding().get() - step)),
					() -> set(io, Math.min(ic.max() == null ? Integer.MAX_VALUE : ic.max(), io.binding().get() + step)));
		} else if (controller instanceof FloatController fc) {
			Option<Float> fo = (Option<Float>) o;
			float min = fc.min() == null ? -Float.MAX_VALUE : fc.min();
			float max = fc.max() == null ? Float.MAX_VALUE : fc.max();
			float step = fc.step() != null && fc.step() > 0 ? fc.step() : fc.min() != null && fc.max() != null ? Math.max(0.05f, (max - min) / 20f) : 0.1f;
			controlW = number(g, mx, my, String.format(Locale.GERMAN, "%.2f", fo.binding().get()), right, y,
					() -> set(fo, Math.max(min, fo.binding().get() - step)),
					() -> set(fo, Math.min(max, fo.binding().get() + step)));
		} else if (controller instanceof ColourController) {
			Object value = o.binding().get();
			int rgb = value instanceof java.awt.Color c ? c.getRGB() & 0xFFFFFF : 0xFFFFFF;
			controlW = 22;
			g.fill(right - 20, y + 2, right, y + 12, 0xFF000000 | rgb);
			Glass.rim(g, right - 21, y + 1, right + 1, y + 13, 0.5f);
			Option<Object> co = (Option<Object>) o;
			canvas.hit(right - 22, top, right + 2, bottom, () -> picker = new DemonColorPicker(rgb,
					c -> set(co, new java.awt.Color(c)), () -> picker = null));
		} else {
			String label = "Klassisch ›";
			controlW = this.ui.width(label) + 2;
			boolean h = DemonCanvas.over(mx, my, right - controlW, y, right, y + ROW);
			g.text(this.ui, Component.literal(label), right - controlW, y + 3, h ? Glass.ACCENT : Glass.TEXT_DIM, false);
			canvas.hit(right - controlW, top, right, bottom, () -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this, o.name().getString())));
		}
		String name = DemonCanvas.fit(this.ui, o.name().getString(), DETAIL_R - DETAIL_L - controlW - 6);
		g.text(this.ui, Component.literal(name), DETAIL_L, y + 3, o.modifiable() ? Glass.TEXT : Glass.TEXT_DIM, false);
	}

	/** The option's controller; buttons, key bindings and labels have none (asking them throws). */
	private static @Nullable Controller<?> controllerOf(Option<?> o) {
		if (o instanceof ButtonOption || o instanceof KeyMappingOption || o instanceof LabelOption) return null;
		try {
			return o.controller();
		} catch (RuntimeException _) {
			return null;
		}
	}

	private <E extends Enum<?>> int enumControl(GuiGraphicsExtractor g, int mx, int my, Option<E> o, int right, int y) {
		E value = o.binding().get();
		String text = value == null ? "-" : value.toString();
		if (controllerOf(o) instanceof EnumController<?> ec && value != null) {
			try {
				@SuppressWarnings({"unchecked", "rawtypes"})
				Object formatted = ((java.util.function.Function) ec.formatter()).apply(value);
				if (formatted instanceof Component c) text = c.getString();
			} catch (Exception _) {
				// keep the plain name
			}
		}
		int w = Math.min(70, this.ui.width(text + " ›") + 10);
		canvas.button(g, this.ui, mx, my, right - w, y + 1, w, ROW - 3, text + " ›", false, () -> {
			if (value == null) return;
			Object[] all = value.getClass().getEnumConstants();
			if (all == null || all.length == 0) return;
			@SuppressWarnings("unchecked")
			E next = (E) all[(value.ordinal() + 1) % all.length];
			set(o, next);
		});
		return w;
	}

	private int number(GuiGraphicsExtractor g, int mx, int my, String value, int right, int y, Runnable minus, Runnable plus) {
		int w = Math.max(28, this.ui.width(value) + 8);
		int total = w + 26;
		int x = right - total;
		canvas.button(g, this.ui, mx, my, x, y + 1, 12, ROW - 3, "−", false, minus);
		Glass.tile(g, x + 13, y + 1, x + 13 + w, y + ROW - 2, 1f, false);
		g.centeredText(this.ui, Component.literal(value), x + 13 + w / 2, y + 3, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, right - 12, y + 1, 12, ROW - 3, "+", false, plus);
		return total;
	}

	// ---- settings page ------------------------------------------------------------------------------------

	// ---- Discord page -------------------------------------------------------------------------------------

	/** Which text field on the Discord page you are typing in ("id" or "text"), or null. */
	private @Nullable String editing;

	private void discord(GuiGraphicsExtractor g, int mx, int my) {
		VoidSettings.Data d = VoidSettings.get();
		int l = MAIN_L;
		int r = DETAIL_R;
		g.text(this.ui, DemonFont.bold("Discord-Status", DemonFont.pixels(canvas)), l, 12, Glass.TEXT, false);
		int y = 30;
		y = switchRow(g, mx, my, l, r, y, "Discord-Status anzeigen („Spielt Demon“)", d.discordEnabled, () -> d.discordEnabled = !d.discordEnabled);
		y = fieldRow(g, mx, my, l, r, y, "Application ID", "id", d.discordAppId, "Zahl aus dem Discord Developer Portal");
		y = switchRow(g, mx, my, l, r, y, "Insel anzeigen (mit Bild)", d.discordIsland, () -> d.discordIsland = !d.discordIsland);
		y = switchRow(g, mx, my, l, r, y, "SkyBlock-Level anzeigen", d.discordLevel, () -> d.discordLevel = !d.discordLevel);
		y = fieldRow(g, mx, my, l, r, y, "Eigener Text", "text", d.discordText, "z. B. Diana · Platz 300 all-time");
		y = switchRow(g, mx, my, l, r, y, "Purse anzeigen", d.discordPurse, () -> d.discordPurse = !d.discordPurse);
		y = switchRow(g, mx, my, l, r, y, "Untere Zeile wechselt (alle 10 s)", d.discordCycle, () -> d.discordCycle = !d.discordCycle);

		// how it looks in Discord
		y += 4;
		Glass.tile(g, l, y, r, y + 46, 1f, false);
		g.text(this.ui, DemonFont.bold("Spielt Demon", DemonFont.pixels(canvas)), l + 8, y + 5, Glass.TEXT, false);
		String top = (d.discordIsland ? "Crimson Isle" : "") + (d.discordIsland && d.discordLevel ? " · " : "")
				+ (d.discordLevel ? "SkyBlock Level " + Math.max(0, d.lastLevel) : "");
		String bottom = d.discordText.isBlank() ? (d.discordPurse ? "Purse: …" : "") : d.discordText;
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, top.isEmpty() ? "Hypixel SkyBlock" : top, r - l - 16)), l + 8, y + 17, Glass.TEXT_DIM, false);
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, bottom, r - l - 16)), l + 8, y + 28, Glass.TEXT_DIM, false);
		y += 52;
		g.text(this.ui, Component.literal("Tipp: In NoRisk die Discord-Anzeige ausschalten, sonst zeigt Discord nur eine."), l, y, Glass.TEXT_DIM, false);
	}

	private int fieldRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, String key, String value, String hint) {
		g.text(this.ui, Component.literal(label), l + 6, y + 3, Glass.TEXT, false);
		int fx = l + 110;
		boolean focused = key.equals(editing);
		boolean h = DemonCanvas.over(mx, my, fx, y, r - 4, y + ROW - 2);
		g.fill(fx, y, r - 4, y + ROW - 2, Glass.argb(focused ? 0.14f : h ? 0.1f : 0.06f, 0xFFFFFF));
		if (focused) Glass.rim(g, fx, y, r - 4, y + ROW - 2, 0.5f);
		String shown = value.isEmpty() && !focused ? hint : value + (focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, shown, r - fx - 14)), fx + 5, y + 3, value.isEmpty() && !focused ? Glass.TEXT_DIM : Glass.TEXT, false);
		canvas.hit(fx, y, r - 4, y + ROW - 2, () -> editing = key);
		return y + ROW + 2;
	}

	/** Types into the Discord page's field; true if a field took it. */
	private boolean editField(@Nullable String typed, boolean backspace, boolean clear) {
		if (editing == null) return false;
		VoidSettings.Data d = VoidSettings.get();
		boolean id = editing.equals("id");
		String v = id ? d.discordAppId : d.discordText;
		if (clear) v = "";
		if (backspace && !v.isEmpty()) v = v.substring(0, v.length() - 1);
		if (typed != null) {
			String add = id ? typed.replaceAll("[^0-9]", "") : typed;
			v = (v + add);
			if (v.length() > (id ? 20 : 60)) v = v.substring(0, id ? 20 : 60);
		}
		if (id) d.discordAppId = v;
		else d.discordText = v;
		VoidSettings.save();
		return true;
	}

	private void settings(GuiGraphicsExtractor g, int mx, int my) {
		VoidSettings.Data d = VoidSettings.get();
		int l = MAIN_L;
		int r = DETAIL_R;
		g.text(this.ui, DemonFont.bold("Einstellungen", DemonFont.pixels(canvas)), l, 12, Glass.TEXT, false);

		// title screen
		int y = 30;
		g.text(this.ui, Component.literal("Startbildschirm"), l, y, Glass.TEXT_DIM, false);
		y += 12;
		Glass.tile(g, l, y, r, y + 44, 1f, false);
		String name = this.minecraft == null ? "Name" : this.minecraft.getUser().getName();
		VoidTitle.drawHeader(g, this.font, name, (l + r) / 2f, y + 10, 2.2f, System.currentTimeMillis());
		y += 50;
		y = switchRow(g, mx, my, l, r, y, "Eigener Startbildschirm", d.titleScreen, () -> d.titleScreen = !d.titleScreen);

		g.text(this.ui, Component.literal("Farben des Namens"), l + 6, y + 4, Glass.TEXT, false);
		int sx = r - 6;
		if (d.nameColors.size() > 2) sx = canvas.button(g, this.ui, mx, my, sx - 14, y + 1, 14, 14, "−", false, () -> {
			d.nameColors.remove(d.nameColors.size() - 1);
			saveTitle();
		}) - 14 - 4;
		if (d.nameColors.size() < 5) sx = canvas.button(g, this.ui, mx, my, sx - 14, y + 1, 14, 14, "+", false, () -> {
			d.nameColors.add(d.nameColors.get(d.nameColors.size() - 1));
			saveTitle();
		}) - 14 - 4;
		for (int i = d.nameColors.size() - 1; i >= 0; i--) {
			final int index = i;
			Integer c = VoidNameStyle.color(d.nameColors.get(i));
			int rgb = c == null ? 0xFFFFFF : c;
			int x = sx - 18;
			g.fill(x, y + 2, x + 16, y + 14, 0xFF000000 | rgb);
			Glass.rim(g, x - 1, y + 1, x + 17, y + 15, 0.6f);
			canvas.hit(x, y, x + 16, y + 16, () -> picker = new DemonColorPicker(rgb, nc -> {
				d.nameColors.set(index, String.format(Locale.ROOT, "#%06X", nc));
				saveTitle();
			}, () -> picker = null));
			sx = x - 4;
		}
		y += ROW + 2;
		y = switchRow(g, mx, my, l, r, y, "Fett", d.nameBold, () -> {
			d.nameBold = !d.nameBold;
			VoidNameStyle.invalidate();
		});
		y = switchRow(g, mx, my, l, r, y, "Welle (Farben laufen durch)", d.nameWave, () -> {
			d.nameWave = !d.nameWave;
			VoidNameStyle.invalidate();
		});

		// font of Demon's windows
		y += 4;
		g.text(this.ui, Component.literal("Schrift der Demon-Fenster"), l + 6, y + 3, Glass.TEXT, false);
		String fontLabel = DemonFont.label(DemonFont.choice()) + " ›";
		int fw = this.ui.width(fontLabel) + 16;
		canvas.button(g, this.ui, mx, my, r - 6 - fw, y, fw, ROW - 2, fontLabel, false, () -> {
			String[] all = DemonFont.CHOICES;
			int at = java.util.Arrays.asList(all).indexOf(DemonFont.choice());
			d.font = all[(at + 1) % all.length];
			VoidSettings.save();
		});
		y += ROW + 2;

		// layout
		y += 6;
		g.text(this.ui, Component.literal("Layout"), l, y, Glass.TEXT_DIM, false);
		y += 12;
		y = switchRow(g, mx, my, l, r, y, "Auktionshaus und Bazaar im Demon-Look", d.voidLayout, () -> d.voidLayout = !d.voidLayout);
		y += 8;
		canvas.button(g, this.ui, mx, my, l, y, 170, 16, "Klassisches Skyblocker-Menü öffnen", false,
				() -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this)));
	}

	private int switchRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, boolean on, Runnable toggle) {
		g.text(this.ui, Component.literal(label), l + 6, y + 3, Glass.TEXT, false);
		Glass.toggle(g, r - 24, y + 2, on, 1f);
		canvas.hit(r - 27, y, r - 3, y + ROW - 1, () -> {
			toggle.run();
			VoidSettings.save();
		});
		return y + ROW + 2;
	}

	private static void saveTitle() {
		VoidSettings.save();
		VoidNameStyle.invalidate();
	}

	// ---- input --------------------------------------------------------------------------------------------

	private <T> void set(Option<T> o, T value) {
		o.binding().set(value);
		for (OptionListener<T> l : o.listeners()) {
			try {
				l.onUpdate(o, OptionListener.UpdateType.VALUE_CHANGE);
			} catch (Exception _) {
				// a listener failing must not break the menu
			}
		}
		dirty = true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() != 0) return false;
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		if (picker != null && picker.contains(mx, my) && picker.mouse(mx, my, true)) return true;
		boolean wasFocused = searchFocused;
		searchFocused = false;
		editing = null;
		if (canvas.click(event.x(), event.y())) return true;
		if (picker != null && !picker.contains(mx, my)) picker = null;
		return wasFocused;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (picker != null && picker.mouse(canvas.x(event.x()), canvas.y(event.y()), false)) return true;
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (picker != null) picker.release();
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int mx = canvas.x(mouseX);
		if (mx >= MAIN_L && mx < MAIN_R) {
			int max = Math.max(0, mainHeight - (H - 36));
			mainScroll = Math.max(0, Math.min(max, mainScroll - (int) (scrollY * 20)));
			return true;
		}
		if (mx >= DETAIL_L) {
			int max = Math.max(0, detailHeight - (H - 24));
			detailScroll = Math.max(0, Math.min(max, detailScroll - (int) (scrollY * 20)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (listeningKey != null) return true;
		if (editing != null && event.isAllowedChatCharacter()) return editField(event.codepointAsString(), false, false);
		if (!event.isAllowedChatCharacter()) return false;
		if (!searchFocused && Character.isWhitespace(event.codepoint())) return false;
		searchFocused = true;
		if (allSelected) query = "";
		allSelected = false;
		query = (query + event.codepointAsString()).toLowerCase(Locale.ROOT);
		mainScroll = 0;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (listeningKey != null) {
			listeningKey.setKey(event.key() == GLFW_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
			KeyMapping.resetMapping();
			if (this.minecraft != null) this.minecraft.options.save();
			listeningKey = null;
			return true;
		}
		if (editing != null) {
			if (event.key() == GLFW_ESCAPE || event.isConfirmation()) editing = null;
			else if (event.key() == GLFW_BACKSPACE) editField(null, true, event.hasControlDown());
			else if (event.isSelectAll()) editField(null, false, true);
			else if (event.isPaste() && this.minecraft != null) editField(this.minecraft.keyboardHandler.getClipboard().trim(), false, false);
			return true;
		}
		if (event.key() == GLFW_ESCAPE && picker != null) {
			picker = null;
			return true;
		}
		if (event.key() == GLFW_ESCAPE && (searchFocused || !query.isEmpty())) {
			searchFocused = false;
			query = "";
			return true;
		}
		if (searchFocused && event.isSelectAll()) {
			allSelected = !query.isEmpty();
			return true;
		}
		if (searchFocused && event.isPaste() && this.minecraft != null) {
			if (allSelected) query = "";
			allSelected = false;
			query = (query + this.minecraft.keyboardHandler.getClipboard().replace("\n", " ")).toLowerCase(Locale.ROOT);
			mainScroll = 0;
			return true;
		}
		if (event.key() == GLFW_BACKSPACE && searchFocused) {
			if (allSelected) {
				query = "";
			} else if (event.hasControlDown()) {
				// Ctrl+Backspace: the last word
				String t = query.stripTrailing();
				int cut = t.lastIndexOf(' ');
				query = cut < 0 ? "" : t.substring(0, cut + 1);
			} else if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
			allSelected = false;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		if (dirty) SkyblockerConfigManager.voidSave();
		dirty = false;
		VoidSettings.save();
		super.removed();
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
