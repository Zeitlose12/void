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
 * Skyblocker's classic menu (Settings → "Classic menu").
 */
public class VoidMenuScreen extends Screen {
	private static final int W = 540;
	private static final int H = 310;
	private static final int SIDE = 122;
	private static final int HEADER = 28;
	private static final int MAIN_L = SIDE + 10;
	private static final int MAIN_R = W - 14;
	private static final int DETAIL_R = W - 10;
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
	private String query = "";
	private boolean searchFocused;
	/** Ctrl+A: the whole search text is selected (typing replaces it, Backspace clears it). */
	private boolean allSelected;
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
		hoverTip = null;
		boolean ok = canvas.safe(g, () -> draw(g, mouseX, mouseY));
		if (ok && hoverTip != null) g.setTooltipForNextFrame(this.minecraft.font, hoverTip, mouseX, mouseY);
		if (!ok && this.minecraft != null) {
			// never crash the game: close the menu and say so
			failed = true;
			picker = null;
			this.minecraft.execute(() -> this.minecraft.gui.setScreen(this.parent));
			if (this.minecraft.player != null) {
				this.minecraft.player.sendSystemMessage(Component.literal("◆ Demon: the menu hit an error – closed the window instead of crashing.").withStyle(ChatFormatting.RED));
			}
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		// header like Light: title, where you are, search
		g.fill(1, 1, W - 1, HEADER, Glass.argb(0.05f, 0xFFFFFF));
		Glass.line(g, 1, HEADER, W - 1, HEADER + 1);
		g.fill(1, HEADER + 1, SIDE, H - 1, Glass.argb(0.03f, 0xFFFFFF));
		Glass.line(g, SIDE, HEADER + 1, SIDE + 1, H - 1);
		Component title = DemonFont.bold("Demon", DemonFont.pixels(canvas));
		g.text(this.ui, title, 10, 10, Glass.ACCENT, true);
		g.text(this.ui, Component.literal("· " + pageName()), 14 + this.ui.width(title), 10, Glass.TEXT_DIM, true);
		search(g, mx, my);
		sidebar(g, mx, my);
		if (page == SETTINGS && query.isEmpty()) {
			settings(g, mx, my);
		} else if (page == DISCORD && query.isEmpty()) {
			discord(g, mx, my);
		} else {
			main(g, mx, my);
		}
		if (picker != null) picker.draw(g, this.ui, canvas, mx, my, W - 10 - DemonColorPicker.W, H - DemonColorPicker.H - 8);
		canvas.end(g);
	}

	private void sidebar(GuiGraphicsExtractor g, int mx, int my) {
		int y = HEADER + 8;
		for (int i = 0; i < categories.size(); i++) {
			final int index = i;
			String catName = categories.get(i).name().getString();
			navItem(g, mx, my, y, catName, page == i && query.isEmpty(), DemonIcons.forName(catName), () -> openPage(index));
			y += 16;
		}
		int by = H - 66;
		navItem(g, mx, my, by, "▦ Edit HUD", false, () -> {
			// edit the island you are on (Hub when you are not in SkyBlock)
			Location here = Utils.getLocation();
			Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
			this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
		});
		navItem(g, mx, my, by + 15, "✦ Drop cards", false, () -> this.minecraft.gui.setScreen(new VoidDropsScreen(this)));
		navItem(g, mx, my, by + 30, "◎ Discord", page == DISCORD && query.isEmpty(), () -> openPage(DISCORD));
		navItem(g, mx, my, by + 45, "⚙ Settings", page == SETTINGS && query.isEmpty(), () -> openPage(SETTINGS));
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
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, label, SIDE - 12 - textX)), textX, y + 3, active ? 0xFF9FE1CB : hover ? Glass.TEXT : Glass.TEXT_DIM, true);
		canvas.hit(6, y, SIDE - 6, y + 14, action);
	}

	private void openPage(int index) {
		page = index;
		query = "";
		searchFocused = false;
		resetScroll();
		picker = null;
	}

	/** Demon's Re-heated Gummy card at the top of the Slayers page. */
	private int gummyCard(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		VoidSettings.Data d = VoidSettings.get();
		int h = 118;
		int gold = 0xFAC775;
		g.fill(x, y, r, y + h, Glass.argb(0.06f, 0xFFFFFF));
		g.fill(x, y, r, y + 1, Glass.argb(0.55f, gold));
		g.fill(x, y + h - 1, r, y + h, Glass.argb(0.55f, gold));
		g.fill(x, y, x + 1, y + h, Glass.argb(0.55f, gold));
		g.fill(r - 1, y, r, y + h, Glass.argb(0.55f, gold));
		g.text(this.ui, Component.literal("Re-heated Gummy").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.argb(1f, gold), true);
		g.text(this.ui, Component.literal("Demon"), r - 8 - this.ui.width("Demon"), y + 7, Glass.TEXT_DIM, true);
		Object[][] rows = {
				{"Warn when a slayer quest starts without Gummy", d.gummyStart, (Runnable) () -> d.gummyStart = !d.gummyStart},
				{"Warn 10 s before it runs out + when expired", d.gummyExpiry, (Runnable) () -> d.gummyExpiry = !d.gummyExpiry},
				{"Sound", d.gummySound, (Runnable) () -> d.gummySound = !d.gummySound},
				{"Only for Blaze slayer", d.gummyBlazeOnly, (Runnable) () -> d.gummyBlazeOnly = !d.gummyBlazeOnly}};
		for (int i = 0; i < rows.length; i++) {
			int ry = y + 22 + i * 18;
			if (ry + 14 < top || ry > bottom) continue;
			boolean on = (Boolean) rows[i][1];
			boolean hover = DemonCanvas.over(mx, my, x + 4, Math.max(ry, top), r - 4, Math.min(ry + 16, bottom));
			if (hover) g.fill(x + 4, ry, r - 4, ry + 16, Glass.argb(0.06f, 0xFFFFFF));
			g.text(this.ui, Component.literal((String) rows[i][0]), x + 10, ry + 4, Glass.TEXT, true);
			Glass.toggle(g, r - 30, ry + 3, on, 1f);
			Runnable flip = (Runnable) rows[i][2];
			canvas.hit(x + 4, Math.max(ry, top), r - 4, Math.min(ry + 16, bottom), () -> {
				flip.run();
				VoidSettings.save();
			});
		}
		int ly = y + 22 + rows.length * 18;
		if (ly + 12 > top && ly < bottom) {
			String label = "Gummy Timer widget: ";
			g.text(this.ui, Component.literal(label), x + 10, ly + 4, Glass.TEXT, true);
			int lx = x + 10 + this.ui.width(label);
			boolean lh = DemonCanvas.over(mx, my, lx, ly + 2, lx + this.ui.width("Edit HUD ›"), ly + 14);
			g.text(this.ui, Component.literal("Edit HUD ›"), lx, ly + 4, lh ? 0xFF9FE1CB : Glass.ACCENT, true);
			canvas.hit(lx, Math.max(ly + 2, top), lx + this.ui.width("Edit HUD ›"), Math.min(ly + 14, bottom), () -> {
				Location here = Utils.getLocation();
				Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
				this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
			});
			long left = DemonGummy.remaining();
			String time = left > 0 ? DemonGummy.format(left) : "inactive";
			int tw = this.ui.width("Left: " + time);
			g.text(this.ui, Component.literal("Left: "), r - 8 - tw, ly + 4, Glass.TEXT_DIM, true);
			g.text(this.ui, Component.literal(time), r - 8 - this.ui.width(time), ly + 4, left > 0 ? 0xFF55FF55 : 0xFFFF5555, true);
		}
		return y + h + 8;
	}

	private String pageName() {
		if (!query.isEmpty()) return "Search";
		if (page == SETTINGS) return "Settings";
		if (page == DISCORD) return "Discord";
		return page >= 0 && page < categories.size() ? categories.get(page).name().getString() : "";
	}

	/** The search field in the header. */
	private void search(GuiGraphicsExtractor g, int mx, int my) {
		int x0 = W - 156;
		int x1 = W - 8;
		boolean sh = DemonCanvas.over(mx, my, x0, 6, x1, 22);
		g.fill(x0, 6, x1, 22, Glass.argb(searchFocused ? 0.14f : sh ? 0.10f : 0.07f, 0xFFFFFF));
		if (searchFocused) Glass.rim(g, x0, 6, x1, 22, 0.5f);
		String shown = query.isEmpty() && !searchFocused ? "⌕ Search features" : "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = x0 + 6 + this.ui.width("⌕ ");
			g.fill(sx - 1, 8, sx + this.ui.width(query) + 1, 19, Glass.argb(0.45f, 0x5DCAA5));
		}
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, shown, x1 - x0 - 10)), x0 + 6, 10, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.hit(x0, 6, x1, 22, () -> searchFocused = true);
	}

	/** The open feature (only one at a time, like Light). */
	private @Nullable String openKey;
	/** Smooth scrolling: where the list is heading and where it is drawn right now. */
	private float scrollTarget;
	private float scrollPos;
	private long lastFrame;
	private int rowLeft = MAIN_L;
	private int rowRight = MAIN_R;

	/** Light style: every feature is one line; click it to open its description and options underneath. */
	private void main(GuiGraphicsExtractor g, int mx, int my) {
		int top = HEADER + 6;
		int bottom = H - 6;
		int x = MAIN_L;
		int r = MAIN_R;
		// glide towards the scroll target
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		scrollPos += (scrollTarget - scrollPos) * Math.min(1f, dt * 14f);
		if (Math.abs(scrollTarget - scrollPos) < 0.5f) scrollPos = scrollTarget;
		mainScroll = Math.round(scrollPos);

		List<Card> cards = visibleCards();
		canvas.scissor(g, x - 2, top, W - 4, bottom);
		int y = top - mainScroll;
		if (query.isEmpty() && page >= 0 && page < categories.size() && categories.get(page).name().getString().contains("Slayer")) {
			y = gummyCard(g, mx, my, x, r, y, top, bottom);
		}
		String lastCat = null;
		Card tooltipCard = null;
		for (Card card : cards) {
			if (!query.isEmpty() && !card.category.equals(lastCat)) {
				heading(g, card.category, x, r, y);
				y += 16;
				lastCat = card.category;
			}
			String key = card.key();
			boolean open = key.equals(openKey) || cards.size() == 1;
			boolean visible = y + 20 > top && y < bottom;
			boolean hover = visible && DemonCanvas.over(mx, my, x, Math.max(y, top), r, Math.min(y + 20, bottom));
			if (visible) {
				g.fill(x, y, r, y + 20, Glass.argb(open ? 0.10f : hover ? 0.09f : 0.05f, 0xFFFFFF));
				String arrow = open ? "▼ " : "▶ ";
				int nameColor = card.hasSwitch() && !card.on() ? 0xFFB0B4BE : Glass.TEXT;
				g.text(this.ui, Component.literal(arrow).withStyle(s -> s.withColor(0xFFAA00)), x + 6, y + 6, -1, true);
				int stateW = card.hasSwitch() ? 30 : 12;
				g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, card.title, r - x - 30 - stateW)), x + 6 + this.ui.width(arrow), y + 6, nameColor, true);
				int clipTop = Math.max(y, top);
				int clipBottom = Math.min(y + 20, bottom);
				if (card.hasSwitch()) {
					boolean on = card.on();
					boolean modifiable = card.master != null ? card.master.modifiable() : card.bools.stream().anyMatch(Option::modifiable);
					String state = on ? "ON" : "OFF";
					int sx = r - 8 - this.ui.width(state);
					boolean sHover = DemonCanvas.over(mx, my, sx - 6, clipTop, r, clipBottom);
					g.text(this.ui, Component.literal(state), sx, y + 6, on ? (sHover ? 0xFF8CFF8C : 0xFF55FF55) : (sHover ? 0xFFDDDDDD : 0xFFAAAAAA), true);
					if (modifiable) canvas.hit(sx - 6, clipTop, r, clipBottom, () -> toggle(card));
				}
				canvas.hit(x, clipTop, r - (card.hasSwitch() ? 36 : 0), clipBottom, () -> {
					openKey = key.equals(openKey) ? null : key;
					picker = null;
				});
				if (hover && !open && mx < r - 36) tooltipCard = card;
			}
			y += 22;
			if (open) y = openPanel(g, mx, my, card, x, r, y, top, bottom);
		}
		if (cards.isEmpty()) g.centeredText(this.ui, Component.literal("Nothing found"), (x + r) / 2, top + 24, Glass.TEXT_DIM);
		canvas.unscissor(g);
		mainHeight = y + mainScroll - top;
		scrollbar(g, top, bottom);
		// the full description of a closed feature when the mouse is over it
		if (tooltipCard != null && picker == null) {
			String desc = description(tooltipCard);
			if (!desc.isEmpty()) {
				List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
				for (String part : desc.split("\n")) lines.addAll(this.minecraft.font.split(Component.literal(part), 220));
				hoverTip = lines;
			}
		}
	}

	/** Tooltip for the hovered feature, drawn after the window (in screen coordinates). */
	private java.util.@Nullable List<net.minecraft.util.FormattedCharSequence> hoverTip;

	/** The open feature: its description and all its options, in a panel with a line on the left (like Light). */
	private int openPanel(GuiGraphicsExtractor g, int mx, int my, Card card, int x, int r, int y, int top, int bottom) {
		int start = y;
		int innerL = x + 12;
		int innerR = r - 8;
		String desc = description(card);
		int textY = y + 5;
		java.util.List<String> lines = new java.util.ArrayList<>();
		for (String part : desc.split("\n")) {
			if (!part.isBlank()) lines.addAll(DemonCanvas.wrap(this.ui, part, innerR - innerL));
		}
		int height = 6 + lines.size() * 10 + (lines.isEmpty() ? 0 : 4) + card.options.size() * ROW + 4;
		if (y + height > top && y < bottom) {
			g.fill(x + 4, y, r, y + height, Glass.argb(0.05f, 0xFFFFFF));
			g.fill(x + 4, y, x + 5, y + height, Glass.argb(0.6f, 0x5DCAA5));
		}
		for (String line : lines) {
			if (textY + 9 > top && textY < bottom) g.text(this.ui, Component.literal(line), innerL, textY, 0xFF8A8F9C, true);
			textY += 10;
		}
		int oy = textY + (lines.isEmpty() ? 0 : 4);
		rowLeft = innerL;
		rowRight = innerR;
		for (Option<?> o : card.options) {
			if (oy + ROW > top && oy < bottom) row(g, mx, my, o, oy);
			oy += ROW;
		}
		return start + height + 2;
	}

	private void resetScroll() {
		mainScroll = 0;
		scrollTarget = 0;
		scrollPos = 0;
		openKey = null;
	}

	/** A heading with Light's fading lines on both sides. */
	private void heading(GuiGraphicsExtractor g, String text, int x, int r, int y) {
		int tw = this.ui.width(text);
		int mid = (x + r) / 2;
		g.text(this.ui, Component.literal(text), mid - tw / 2, y + 3, Glass.ACCENT, true);
		fadeLine(g, x, mid - tw / 2 - 8, y + 7, false);
		fadeLine(g, mid + tw / 2 + 8, r, y + 7, true);
	}

	private static void fadeLine(GuiGraphicsExtractor g, int x0, int x1, int y, boolean toRight) {
		if (x1 - x0 < 4) return;
		int steps = 12;
		for (int i = 0; i < steps; i++) {
			int a0 = x0 + (x1 - x0) * i / steps;
			int a1 = x0 + (x1 - x0) * (i + 1) / steps;
			float f = (i + 0.5f) / steps;
			g.fill(a0, y, a1, y + 1, Glass.argb(0.8f * (toRight ? 1 - f : f), 0x5DCAA5));
		}
	}

	private void scrollbar(GuiGraphicsExtractor g, int top, int bottom) {
		int view = bottom - top;
		if (mainHeight <= view) return;
		int x = W - 9;
		g.fill(x, top, x + 2, bottom, Glass.argb(0.25f, 0x000000));
		int thumb = Math.max(16, view * view / mainHeight);
		int ty = top + (int) ((view - thumb) * (scrollPos / Math.max(1, mainHeight - view)));
		g.fill(x, ty, x + 2, ty + thumb, Glass.argb(0.4f, 0xFFFFFF));
	}

	/** The card's description: from its main switch or its first option; skipped if it is only a placeholder. */
	private static String description(Card card) {
		Option<?> source = card.master != null ? card.master : card.options.getFirst();
		StringBuilder out = new StringBuilder();
		for (Component c : source.description()) {
			String s = c.getString().trim();
			if (s.isEmpty() || s.contains(".@Tooltip") || s.equalsIgnoreCase("Description") || s.equalsIgnoreCase("Description")) continue;
			if (!out.isEmpty()) out.append('\n');
			out.append(s);
		}
		return out.toString();
	}

	@SuppressWarnings("unchecked")
	private void row(GuiGraphicsExtractor g, int mx, int my, Option<?> o, int y) {
		int top = Math.max(y, 6);
		int bottom = Math.min(y + ROW, H - 6);
		int right = rowRight;
		Controller<?> controller = controllerOf(o);
		int controlW;
		if (o instanceof ButtonOption button) {
			String prompt = button.prompt().getString();
			controlW = Math.min(70, this.ui.width(prompt) + 12);
			canvas.button(g, this.ui, mx, my, right - controlW, y + 1, controlW, ROW - 3, prompt, false, () -> button.action().accept(this));
		} else if (o instanceof KeyMappingOption km) {
			KeyMapping key = km.keyMapping();
			boolean listening = key == listeningKey;
			String text = listening ? "> Key <" : key.getTranslatedKeyMessage().getString();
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
			controlW = number(g, mx, my, String.format(Locale.ROOT, "%.2f", fo.binding().get()), right, y,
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
			String label = "Classic ›";
			controlW = this.ui.width(label) + 2;
			boolean h = DemonCanvas.over(mx, my, right - controlW, y, right, y + ROW);
			g.text(this.ui, Component.literal(label), right - controlW, y + 3, h ? Glass.ACCENT : Glass.TEXT_DIM, true);
			canvas.hit(right - controlW, top, right, bottom, () -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this, o.name().getString())));
		}
		String name = DemonCanvas.fit(this.ui, o.name().getString(), rowRight - rowLeft - controlW - 6);
		g.text(this.ui, Component.literal(name), rowLeft, y + 3, o.modifiable() ? Glass.TEXT : Glass.TEXT_DIM, true);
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
		int y = HEADER + 8;
		y = switchRow(g, mx, my, l, r, y, "Show Discord status (\"Playing Demon\")", d.discordEnabled, () -> d.discordEnabled = !d.discordEnabled);
		y = fieldRow(g, mx, my, l, r, y, "Application ID", "id", d.discordAppId, "Number from the Discord Developer Portal");
		y = switchRow(g, mx, my, l, r, y, "Show island (with image)", d.discordIsland, () -> d.discordIsland = !d.discordIsland);
		y = switchRow(g, mx, my, l, r, y, "Show SkyBlock level", d.discordLevel, () -> d.discordLevel = !d.discordLevel);
		y = fieldRow(g, mx, my, l, r, y, "Custom text", "text", d.discordText, "e.g. Diana · #300 all-time");
		y = switchRow(g, mx, my, l, r, y, "Show purse", d.discordPurse, () -> d.discordPurse = !d.discordPurse);
		y = switchRow(g, mx, my, l, r, y, "Bottom line rotates (every 10 s)", d.discordCycle, () -> d.discordCycle = !d.discordCycle);

		// how it looks in Discord
		y += 4;
		Glass.tile(g, l, y, r, y + 46, 1f, false);
		g.text(this.ui, DemonFont.bold("Playing Demon", DemonFont.pixels(canvas)), l + 8, y + 5, Glass.TEXT, true);
		String top = (d.discordIsland ? "Crimson Isle" : "") + (d.discordIsland && d.discordLevel ? " · " : "")
				+ (d.discordLevel ? "SkyBlock Level " + Math.max(0, d.lastLevel) : "");
		String bottom = d.discordText.isBlank() ? (d.discordPurse ? "Purse: …" : "") : d.discordText;
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, top.isEmpty() ? "Hypixel SkyBlock" : top, r - l - 16)), l + 8, y + 17, Glass.TEXT_DIM, true);
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, bottom, r - l - 16)), l + 8, y + 28, Glass.TEXT_DIM, true);
		y += 52;
		for (net.minecraft.util.FormattedCharSequence line : this.ui.split(Component.literal("Tip: turn off NoRisk's and SkyHanni's Discord status, otherwise Discord shows theirs instead of Demon."), r - l)) {
			g.text(this.ui, line, l, y, Glass.TEXT_DIM, true);
			y += 10;
		}
	}

	private int fieldRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, String key, String value, String hint) {
		g.text(this.ui, Component.literal(label), l + 6, y + 3, Glass.TEXT, true);
		int fx = l + 110;
		boolean focused = key.equals(editing);
		boolean h = DemonCanvas.over(mx, my, fx, y, r - 4, y + ROW - 2);
		g.fill(fx, y, r - 4, y + ROW - 2, Glass.argb(focused ? 0.14f : h ? 0.1f : 0.06f, 0xFFFFFF));
		if (focused) Glass.rim(g, fx, y, r - 4, y + ROW - 2, 0.5f);
		String shown = value.isEmpty() && !focused ? hint : value + (focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, shown, r - fx - 14)), fx + 5, y + 3, value.isEmpty() && !focused ? Glass.TEXT_DIM : Glass.TEXT, true);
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

		// title screen
		int y = HEADER + 6;
		g.text(this.ui, Component.literal("Title screen"), l, y, Glass.TEXT_DIM, true);
		y += 12;
		Glass.tile(g, l, y, r, y + 44, 1f, false);
		String name = this.minecraft == null ? "Name" : this.minecraft.getUser().getName();
		VoidTitle.drawHeader(g, this.font, name, (l + r) / 2f, y + 10, 2.2f, System.currentTimeMillis());
		y += 50;
		y = switchRow(g, mx, my, l, r, y, "Custom title screen", d.titleScreen, () -> d.titleScreen = !d.titleScreen);

		g.text(this.ui, Component.literal("Name colors"), l + 6, y + 4, Glass.TEXT, true);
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
		y = switchRow(g, mx, my, l, r, y, "Bold", d.nameBold, () -> {
			d.nameBold = !d.nameBold;
			VoidNameStyle.invalidate();
		});
		y = switchRow(g, mx, my, l, r, y, "Wave (colors run through)", d.nameWave, () -> {
			d.nameWave = !d.nameWave;
			VoidNameStyle.invalidate();
		});

		// font of Demon's windows
		y += 4;
		g.text(this.ui, Component.literal("Font of Demon windows"), l + 6, y + 3, Glass.TEXT, true);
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
		g.text(this.ui, Component.literal("Layout"), l, y, Glass.TEXT_DIM, true);
		y += 12;
		y = switchRow(g, mx, my, l, r, y, "Auction House and Bazaar in Demon look", d.voidLayout, () -> d.voidLayout = !d.voidLayout);
		y += 8;
		canvas.button(g, this.ui, mx, my, l, y, 170, 16, "Open classic Skyblocker menu", false,
				() -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this)));
	}

	private int switchRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, boolean on, Runnable toggle) {
		g.text(this.ui, Component.literal(label), l + 6, y + 3, Glass.TEXT, true);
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
		if (mx >= MAIN_L) {
			int max = Math.max(0, mainHeight - (H - HEADER - 12));
			scrollTarget = Math.max(0, Math.min(max, scrollTarget - (float) scrollY * 24f));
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
		resetScroll();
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
			resetScroll();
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
