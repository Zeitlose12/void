package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 * Demon's menu (/demon), in style A (one glass window with a sidebar) or C (floating panels), see {@link DemonFrame}.
 * Left: categories, and at the bottom HUD editor, RNG Drops, Discord and settings.
 * Middle: one glass card per feature with its main switch - only the switch toggles. Click a card and all
 * its options show on the right, with a colour picker for colours. It edits the same config as
 * Skyblocker's classic menu (Settings → "Classic menu").
 */
public class VoidMenuScreen extends Screen {
	private static final int W = DemonFrame.W;
	private static final int H = DemonFrame.H;
	private static final int ROW = 15;
	/** Content area of the current style (A: window with sidebar, C: floating panels), set every frame. */
	private int mainL = DemonFrame.left();
	private int mainR = DemonFrame.right() - 4;
	private int detailR = DemonFrame.right();
	private int contentTop = DemonFrame.top();
	private int contentBottom = DemonFrame.bottom();
	private static final int SETTINGS = -1;
	private static final int DISCORD = -2;
	private static final int METER = -3;
	private static final int START = -4;
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);

	/** Switching between Demon's pages: the window stays where it is, no pop-in again. */
	public VoidMenuScreen still() {
		canvas.noAnimation();
		return this;
	}

	private final List<ConfigCategory> categories = new ArrayList<>();
	private int page = START;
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
	private record Card(String title, String category, @Nullable Option<Boolean> master, List<Option<Boolean>> bools, List<Option<?>> options, boolean loose) {
		Card(String title, String category, @Nullable Option<Boolean> master, List<Option<Boolean>> bools, List<Option<?>> options) {
			this(title, category, master, bools, options, false);
		}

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
		List<String> names = new ArrayList<>();
		for (ConfigCategory c : categories) names.add(c.name().getString());
		categoryNames = List.copyOf(names);
	}

	/** The menu's category names in sidebar order (for other Demon pages that show the same sidebar). */
	private static List<String> categoryNames = List.of();

	static List<String> categoryNames(@Nullable Screen parent) {
		// building the categories is not free: done once, not every frame
		if (categoryNames.isEmpty()) new VoidMenuScreen(parent);
		return categoryNames;
	}

	/** "What's new" lines still to show (null = not looked up yet). */
	private @org.jspecify.annotations.Nullable List<String> whatsNew;

	@Override
	protected void init() {
		if (whatsNew == null) whatsNew = DemonUpdate.whatsNew();
		DemonTextInput.start(this); // 26.3: letters only arrive while text input is on
		canvas.layout(this.width, this.height);
		ui = DemonFont.get(DemonFont.pixels(canvas));
	}

	// ---- cards -------------------------------------------------------------------------------------------

	private List<Card> cards(ConfigCategory category) {
		List<Card> out = new ArrayList<>();
		String cat = category.name().getString();
		// Skyblocker's options without a group: one "More options" block under the features (as single cards
		// when searching)
		List<Option<?>> loose = new ArrayList<>();
		OptionGroup root = category.rootGroup();
		if (root != null) {
			for (Option<?> o : root.options()) {
				if (!VoidHidden.hidden(o.name()) && !(o instanceof LabelOption)) loose.add(o);
			}
		}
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
		if (!loose.isEmpty()) {
			if (query.isEmpty()) {
				out.add(new Card("More options", cat, null, List.of(), loose, true));
			} else {
				for (Option<?> o : loose) out.add(new Card(o.name().getString(), cat, bool(o), bool(o) == null ? List.of() : List.of(bool(o)), List.of(o)));
			}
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
				this.minecraft.player.sendSystemMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get().append(Component.literal("The menu hit an error – closed the window instead of crashing.").withStyle(ChatFormatting.RED)));
			}
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		mainL = DemonFrame.left();
		mainR = DemonFrame.right() - 4;
		detailR = DemonFrame.right();
		contentTop = DemonFrame.top();
		contentBottom = DemonFrame.bottom();
		DemonFrame.draw(g, this.ui, canvas, mx, my, pageName(), subtitle(), sidebarItems(), activeKey(), this::onClose);
		search(g, mx, my);
		if (page == SETTINGS && query.isEmpty()) {
			settings(g, mx, my);
		} else if (page == DISCORD && query.isEmpty()) {
			discord(g, mx, my);
		} else if ((page == METER || page == START) && query.isEmpty()) {
			settings(g, mx, my);
		} else {
			main(g, mx, my);
		}
		if (picker != null) picker.draw(g, this.ui, canvas, mx, my, W - 10 - DemonColorPicker.W, H - DemonColorPicker.H - 8);
		if (whatsNew != null && !whatsNew.isEmpty()) whatsNewWindow(g, mx, my);
		canvas.end(g);
	}

	/** "What's new in Demon N": once after an update, over the menu; Got it / × / Esc closes it for good. */
	private void whatsNewWindow(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(0, 0, W, H, Glass.argb(0.45f, 0x000000));
		canvas.hit(0, 0, W, H, () -> { });
		int w = 340;
		List<String> wrapped = new java.util.ArrayList<>();
		for (String line : whatsNew) {
			List<net.minecraft.util.FormattedCharSequence> parts = this.ui.split(Component.literal(line), w - 34);
			for (int i = 0; i < parts.size(); i++) {
				StringBuilder sb = new StringBuilder(i == 0 ? "• " : "  ");
				parts.get(i).accept((_, _, cp) -> {
					sb.appendCodePoint(cp);
					return true;
				});
				wrapped.add(sb.toString());
			}
		}
		int lh = this.ui.lineHeight + 3;
		int h = 32 + wrapped.size() * lh + 32;
		int x0 = (W - w) / 2;
		int y0 = (H - h) / 2;
		// solid, so the menu behind doesn't shine through the text
		Glass.round(g, x0 + 1, y0 + 2, x0 + w + 1, y0 + h + 2, Glass.argb(0.35f, 0x000000));
		Glass.round(g, x0, y0, x0 + w, y0 + h, 0xF5181A20);
		Glass.rimColor(g, x0, y0, x0 + w, y0 + h, 0.55f, Glass.accentRgb());
		g.text(this.ui, Component.literal("◆ What's new in Demon " + DemonUpdate.currentName()).withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 10, Glass.accent(), true);
		boolean xh = DemonCanvas.over(mx, my, x0 + w - 20, y0 + 6, x0 + w - 6, y0 + 20);
		g.text(this.ui, Component.literal("×"), x0 + w - 16, y0 + 9, xh ? Glass.TEXT : Glass.TEXT_DIM, false);
		canvas.hit(x0 + w - 20, y0 + 4, x0 + w - 4, y0 + 20, this::closeWhatsNew);
		g.fill(x0 + 10, y0 + 24, x0 + w - 10, y0 + 25, Glass.argb(0.10f, 0xFFFFFF));
		int ly = y0 + 32;
		for (String line : wrapped) {
			g.text(this.ui, Component.literal(line), x0 + 14, ly, Glass.TEXT, false);
			ly += lh;
		}
		int bw = this.ui.width("Got it") + 20;
		canvas.button(g, this.ui, mx, my, x0 + w - 12 - bw, y0 + h - 22, bw, 16, "Got it", true, this::closeWhatsNew);
	}

	private void closeWhatsNew() {
		whatsNew = List.of();
		DemonUpdate.markSeen();
	}

	private static final net.minecraft.world.item.ItemStack HUD_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ITEM_FRAME);
	static final net.minecraft.world.item.ItemStack START_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHER_STAR);
	static final net.minecraft.world.item.ItemStack METER_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EXPERIENCE_BOTTLE);
	static final net.minecraft.world.item.ItemStack DYES_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DYE.magenta());
	private static final net.minecraft.world.item.ItemStack DROPS_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK);
	private static final net.minecraft.world.item.ItemStack DISCORD_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NAME_TAG);
	private static final net.minecraft.world.item.ItemStack SETTINGS_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COMPARATOR);

	private @Nullable List<DemonFrame.Item> sidebar;

	/** The sidebar: categories, then Edit HUD, RNG Drops, Discord and Settings at the bottom (built once). */
	private List<DemonFrame.Item> sidebarItems() {
		if (sidebar != null) return sidebar;
		List<DemonFrame.Item> items = new ArrayList<>();
		items.add(new DemonFrame.Item("start", "Start", START_ICON, false, () -> openPage(START)));
		items.add(DemonFrame.header("Skyblocker features", false));
		for (int i = 0; i < categories.size(); i++) {
			final int index = i;
			String catName = categories.get(i).name().getString();
			items.add(new DemonFrame.Item("c" + i, catName, DemonIcons.forName(catName), false, () -> openPage(index)));
		}
		items.add(DemonFrame.header("Demon tools", true));
		items.add(new DemonFrame.Item("hud", "Edit HUD", HUD_ICON, true, () -> {
			// edit the island you are on (Hub when you are not in SkyBlock)
			Location here = Utils.getLocation();
			Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
			this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
		}));
		items.add(new DemonFrame.Item("meter", "RNG Meter", METER_ICON, true, () -> openPage(METER)));
		items.add(new DemonFrame.Item("rng", "RNG Drops", DROPS_ICON, true, () -> this.minecraft.gui.setScreen(new VoidDropsScreen(this.parent).still())));
		items.add(new DemonFrame.Item("dyes", "Dyes", DYES_ICON, true, () -> this.minecraft.gui.setScreen(new DemonDyesScreen(this.parent).still())));
		items.add(DemonFrame.header("Settings", true));
		items.add(new DemonFrame.Item("discord", "Discord", DISCORD_ICON, true, () -> openPage(DISCORD)));
		items.add(new DemonFrame.Item("settings", "Settings", SETTINGS_ICON, true, () -> openPage(SETTINGS)));
		sidebar = items;
		return items;
	}

	private String activeKey() {
		if (!query.isEmpty()) return "";
		if (page == SETTINGS) return "settings";
		if (page == DISCORD) return "discord";
		if (page == METER) return "meter";
		if (page == START) return "start";
		return "c" + page;
	}

	/** Shown under the page name in style C. */
	private String subtitle() {
		if (!query.isEmpty()) return "Search in all features";
		if (page == SETTINGS) return "Demon itself: look, title screen, layout";
		if (page == DISCORD) return "Your \"Playing Demon\" status";
		if (page == METER) return "Slayer, Catacombs and mining RNG Meters on your HUD";
		if (page == START) return "What Demon is and where to find things";
		return "Skyblocker features · click a line for its options";
	}

	/** Opens a page from another Demon window (RNG Drops' sidebar). */
	public VoidMenuScreen page(String key) {
		if (key.equals("settings")) openPage(SETTINGS);
		else if (key.equals("discord")) openPage(DISCORD);
		else if (key.equals("meter")) openPage(METER);
		else if (key.equals("start")) openPage(START);
		else if (key.startsWith("c")) {
			try {
				openPage(Integer.parseInt(key.substring(1)));
			} catch (NumberFormatException _) {
				// stay on the first page
			}
		} else if (key.equals("search")) searchFocused = true;
		return this;
	}

	private void openPage(int index) {
		page = index;
		settingsScroll = 0;
		query = "";
		searchFocused = false;
		resetScroll();
		picker = null;
	}

	/** Demon's Re-heated Gummy card at the top of the Slayers page. */
	private int gummyCard(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		VoidSettings.Data d = VoidSettings.get();
		int h = 22 + 8 * 18 + 22;
		int gold = 0xFAC775;
		Glass.round(g, x, y, r, y + h, Glass.argb(0.06f, 0xFFFFFF));
		Glass.rimColor(g, x, y, r, y + h, 0.55f, gold);
		g.text(this.ui, Component.literal("Re-heated Gummy").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.argb(1f, gold), true);
		g.text(this.ui, Component.literal("Demon"), r - 8 - this.ui.width("Demon"), y + 7, Glass.TEXT_DIM, true);
		Object[][] rows = {
				{"Warn when a slayer quest starts without Gummy", d.gummyStart, (Runnable) () -> d.gummyStart = !d.gummyStart},
				{"Warn 10 s before it runs out + when expired", d.gummyExpiry, (Runnable) () -> d.gummyExpiry = !d.gummyExpiry},
				{"Sound", d.gummySound, (Runnable) () -> d.gummySound = !d.gummySound},
				{"Red screen edge flash", d.gummyEdge, (Runnable) () -> d.gummyEdge = !d.gummyEdge},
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
		// how long and how big the warning is, where it sits, and a test
		int ny = y + 22 + rows.length * 18;
		if (ny + 14 > top && ny < bottom) {
			g.text(this.ui, Component.literal("Warning shows for"), x + 10, ny + 4, Glass.TEXT, true);
			number(g, mx, my, String.format(Locale.ROOT, "%.0f s", d.gummySeconds), r - 8, ny,
					() -> gummySet(() -> d.gummySeconds = Math.max(2f, d.gummySeconds - 1f)),
					() -> gummySet(() -> d.gummySeconds = Math.min(15f, d.gummySeconds + 1f)));
		}
		ny += 18;
		if (ny + 14 > top && ny < bottom) {
			g.text(this.ui, Component.literal("Warning size"), x + 10, ny + 4, Glass.TEXT, true);
			number(g, mx, my, Math.round(d.gummyScale * 100) + " %", r - 8, ny,
					() -> gummySet(() -> d.gummyScale = Math.max(0.6f, Math.round((d.gummyScale - 0.1f) * 10) / 10f)),
					() -> gummySet(() -> d.gummyScale = Math.min(2.5f, Math.round((d.gummyScale + 0.1f) * 10) / 10f)));
		}
		ny += 18;
		if (ny + 14 > top && ny < bottom) {
			g.text(this.ui, Component.literal("Position"), x + 10, ny + 4, Glass.TEXT, true);
			int testW = this.ui.width("Test ▶") + 14;
			canvas.button(g, this.ui, mx, my, r - 8 - testW, ny + 1, testW, ROW - 2, "Test ▶", false, DemonGummy::test);
			int moveW = this.ui.width("Move ›") + 14;
			canvas.button(g, this.ui, mx, my, r - 8 - testW - 4 - moveW, ny + 1, moveW, ROW - 2, "Move ›", true,
					() -> this.minecraft.gui.setScreen(new DemonGummyMoveScreen(this)));
		}
		int ly = ny + 20;
		if (ly + 12 > top && ly < bottom) {
			String label = "Gummy Timer widget: ";
			g.text(this.ui, Component.literal(label), x + 10, ly + 4, Glass.TEXT, true);
			int lx = x + 10 + this.ui.width(label);
			boolean lh = DemonCanvas.over(mx, my, lx, ly + 2, lx + this.ui.width("Edit HUD ›"), ly + 14);
			g.text(this.ui, Component.literal("Edit HUD ›"), lx, ly + 4, lh ? Glass.accentLight() : Glass.accent(), true);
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

	/** On the Slayers page: where the RNG Meter settings are now. */
	private int rngLink(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		int h = 22;
		if (y + h > top && y < bottom) {
			boolean hover = DemonCanvas.over(mx, my, x, Math.max(y, top), r, Math.min(y + h, bottom));
			Glass.round(g, x, y, r, y + h, Glass.argb(hover ? 0.10f : 0.06f, 0xFFFFFF));
			Glass.rimColor(g, x, y, r, y + h, 0.55f, 0xFF55FF);
			g.text(this.ui, Component.literal("RNG Meter").withStyle(ChatFormatting.BOLD), x + 8, y + 7, 0xFFFF55FF, true);
			String more = "Settings ›";
			g.text(this.ui, Component.literal(more), r - 8 - this.ui.width(more), y + 7, hover ? Glass.accentLight() : Glass.accent(), true);
			canvas.hit(x, Math.max(y, top), r, Math.min(y + h, bottom), () -> openPage(METER));
		}
		y += h + 6;
		// the slayer boss bar can be moved and resized
		if (y + h > top && y < bottom) {
			boolean hover = DemonCanvas.over(mx, my, x, Math.max(y, top), r, Math.min(y + h, bottom));
			Glass.round(g, x, y, r, y + h, Glass.argb(hover ? 0.10f : 0.06f, 0xFFFFFF));
			Glass.rimColor(g, x, y, r, y + h, 0.55f, 0xFF5A5A);
			g.text(this.ui, Component.literal("Boss bar").withStyle(ChatFormatting.BOLD), x + 8, y + 7, 0xFFFF5A5A, true);
			String more = "Move ›";
			g.text(this.ui, Component.literal(more), r - 8 - this.ui.width(more), y + 7, hover ? Glass.accentLight() : Glass.accent(), true);
			canvas.hit(x, Math.max(y, top), r, Math.min(y + h, bottom), () -> this.minecraft.gui.setScreen(new DemonBossBarMoveScreen(this)));
		}
		return y + h + 8;
	}

	/** Demon's slayer profit tracker on the Slayers page: on/off, mob kill coins, where it is placed, reset. */
	private int slayerProfitCard(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		VoidSettings.Data d = VoidSettings.get();
		int green = 0x97C459;
		Object[][] rows = {
				{"Show slayer profit tracker", d.slayerProfit, (Runnable) () -> d.slayerProfit = !d.slayerProfit},
				{"Count mob kill coins (like SkyHanni)", d.slayerProfitMobCoins, (Runnable) () -> d.slayerProfitMobCoins = !d.slayerProfitMobCoins},
				{"Summary in chat when you leave the area or stop", d.slayerSummary, (Runnable) () -> d.slayerSummary = !d.slayerSummary}};
		int h = 22 + rows.length * 18 + 42;
		Glass.round(g, x, y, r, y + h, Glass.argb(0.06f, 0xFFFFFF));
		Glass.rimColor(g, x, y, r, y + h, 0.55f, green);
		g.text(this.ui, Component.literal("Slayer profit").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.argb(1f, green), true);
		g.text(this.ui, Component.literal("Demon"), r - 8 - this.ui.width("Demon"), y + 7, Glass.TEXT_DIM, true);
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
			String label = "Slayer Profit widget: ";
			g.text(this.ui, Component.literal(label), x + 10, ly + 4, Glass.TEXT, true);
			int lx = x + 10 + this.ui.width(label);
			boolean lh = DemonCanvas.over(mx, my, lx, ly + 2, lx + this.ui.width("Edit HUD ›"), ly + 14);
			g.text(this.ui, Component.literal("Edit HUD ›"), lx, ly + 4, lh ? Glass.accentLight() : Glass.accent(), true);
			canvas.hit(lx, Math.max(ly + 2, top), lx + this.ui.width("Edit HUD ›"), Math.min(ly + 14, bottom), () -> {
				Location here = Utils.getLocation();
				Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
				this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
			});
			int rw = this.ui.width("Reset session") + 14;
			canvas.button(g, this.ui, mx, my, r - 8 - rw, ly + 1, rw, ROW - 2, "Reset session", false, DemonSlayerProfit::resetSession);
		}
		int iy = ly + 20;
		if (iy + 12 > top && iy < bottom) {
			g.text(this.ui, Component.literal("Copy your SkyHanni totals (replaces Demon's total)"), x + 10, iy + 4, Glass.TEXT_DIM, true);
			int iw = this.ui.width("Import from SkyHanni") + 14;
			canvas.button(g, this.ui, mx, my, r - 8 - iw, iy + 1, iw, ROW - 2, "Import from SkyHanni", false, DemonSlayerProfit::importSkyHanni);
		}
		return y + h + 8;
	}

	/** Sack value (idea from Light) on the Helpers page: on/off, price, number format, bait sack, where it is placed. */
	private int sackCard(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		VoidSettings.Data d = VoidSettings.get();
		int gold = 0xFFD24A;
		int h = 22 + 4 * 18 + 22 + 14;
		Glass.round(g, x, y, r, y + h, Glass.argb(0.06f, 0xFFFFFF));
		Glass.rimColor(g, x, y, r, y + h, 0.55f, gold);
		int hy = y + 22 + 4 * 18 + 22;
		if (hy + 12 > top && hy < bottom) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "⚠ Open each of your sacks once (/sacks) so Demon knows what is in them.", r - x - 20)),
					x + 10, hy + 2, 0xFFFAC775, true);
		}
		g.text(this.ui, Component.literal("Sack value").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.argb(1f, gold), true);
		String total = DemonSacks.total() >= 0 ? DemonSacks.format(DemonSacks.total()) + " coins" : "open a sack once";
		g.text(this.ui, Component.literal(total), r - 8 - this.ui.width(total), y + 7, Glass.TEXT_DIM, true);
		String[][][] choices = {null, {{"Sell Offer", "Insta-Sell"}}, {{"Short  1,04B", "Full  1.040.322.118"}}, null};
		String[] labels = {"Show sack value", "Price", "Numbers", "Count the Bait Sack"};
		for (int i = 0; i < 4; i++) {
			int ry = y + 22 + i * 18;
			if (ry + 14 < top || ry > bottom) continue;
			g.text(this.ui, Component.literal(labels[i]), x + 10, ry + 4, Glass.TEXT, true);
			final int index = i;
			if (choices[i] == null) {
				boolean on = i == 0 ? d.sackValue : d.sackBait;
				boolean hover = DemonCanvas.over(mx, my, x + 4, Math.max(ry, top), r - 4, Math.min(ry + 16, bottom));
				if (hover) g.fill(x + 4, ry, r - 4, ry + 16, Glass.argb(0.06f, 0xFFFFFF));
				Glass.toggle(g, r - 30, ry + 3, on, 1f);
				canvas.hit(x + 4, Math.max(ry, top), r - 4, Math.min(ry + 16, bottom), () -> {
					if (index == 0) d.sackValue = !d.sackValue;
					else d.sackBait = !d.sackBait;
					VoidSettings.save();
				});
				continue;
			}
			String[] opts = choices[i][0];
			boolean first = i == 1 ? d.sackOffer : d.sackShort;
			int cx = r - 8;
			for (int k = opts.length - 1; k >= 0; k--) {
				int w = this.ui.width(opts[k]) + 12;
				int ox = cx - w;
				boolean sel = (k == 0) == first;
				boolean hover = DemonCanvas.over(mx, my, ox, ry + 1, cx, ry + 15);
				Glass.round(g, ox, ry + 1, cx - 2, ry + 15, sel ? Glass.argb(0.30f, Glass.accentRgb()) : Glass.argb(hover ? 0.12f : 0.05f, 0xFFFFFF));
				g.text(this.ui, Component.literal(opts[k]), ox + 5, ry + 4, sel ? Glass.TEXT : Glass.TEXT_DIM, false);
				final boolean pickFirst = k == 0;
				canvas.hit(ox, Math.max(ry + 1, top), cx - 2, Math.min(ry + 15, bottom), () -> {
					if (index == 1) d.sackOffer = pickFirst;
					else d.sackShort = pickFirst;
					VoidSettings.save();
				});
				cx = ox - 2;
			}
		}
		int ly = y + 22 + 4 * 18;
		if (ly + 12 > top && ly < bottom) {
			String label = "Sack Value widget: ";
			g.text(this.ui, Component.literal(label), x + 10, ly + 4, Glass.TEXT, true);
			int lx = x + 10 + this.ui.width(label);
			boolean lh = DemonCanvas.over(mx, my, lx, ly + 2, lx + this.ui.width("Edit HUD ›"), ly + 14);
			g.text(this.ui, Component.literal("Edit HUD ›"), lx, ly + 4, lh ? Glass.accentLight() : Glass.accent(), true);
			canvas.hit(lx, Math.max(ly + 2, top), lx + this.ui.width("Edit HUD ›"), Math.min(ly + 14, bottom), () -> {
				Location here = Utils.getLocation();
				Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
				this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
			});
			String last = DemonSacks.lastRead();
			if (last != null) {
				String t = "sacks read " + last;
				g.text(this.ui, Component.literal(t), r - 8 - this.ui.width(t), ly + 4, Glass.TEXT_DIM, true);
			}
		}
		return y + h + 8;
	}

	/** Inferno minion calculator on the Helpers page: a short line and the button that opens it. */
	private int infernoCard(GuiGraphicsExtractor g, int mx, int my, int x, int r, int y, int top, int bottom) {
		int h = 40;
		int orange = 0xFF7A3C;
		Glass.round(g, x, y, r, y + h, Glass.argb(0.06f, 0xFFFFFF));
		Glass.rimColor(g, x, y, r, y + h, 0.55f, orange);
		if (y + h > top && y < bottom) {
			g.text(this.ui, Component.literal("Inferno minion calculator").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.argb(1f, orange), true);
			DemonInferno.Result res = DemonInferno.compute(VoidSettings.get());
			String line = "Profit per day, fuel costs, drops and your Chili Pepper goal · now ~ " + DemonSacks.format(res.avgProfit()) + " / day";
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, line, r - x - 110)), x + 10, y + 24, Glass.TEXT_DIM, true);
			canvas.button(g, this.ui, mx, my, r - 8 - 80, y + 12, 80, 16, "Open ›", true,
					() -> this.minecraft.gui.setScreen(new DemonInfernoScreen(this.parent)));
		}
		return y + h + 8;
	}

	/** The RNG Meter page: Slayer, Catacombs (which floors), Crystal Nucleus and Frozen Corpse. */
	private int meterBody(GuiGraphicsExtractor g, int mx, int my, int startY) {
		VoidSettings.Data d = VoidSettings.get();
		int l = mainL;
		int r = detailR - 6;
		int y = startY;

		g.text(this.ui, Component.literal("The RNG Meter widget: place it once per island in"), l, y + 3, Glass.TEXT_DIM, true);
		int lx = l + this.ui.width("The RNG Meter widget: place it once per island in") + 4;
		boolean lh = DemonCanvas.over(mx, my, lx, y, lx + this.ui.width("Edit HUD ›"), y + 12);
		g.text(this.ui, Component.literal("Edit HUD ›"), lx, y + 3, lh ? Glass.accentLight() : Glass.accent(), true);
		canvas.hit(lx, y, lx + this.ui.width("Edit HUD ›"), y + 12, () -> {
			Location here = Utils.getLocation();
			Location loc = WidgetManager.ALLOWED_LOCATIONS.contains(here) ? here : Location.HUB;
			this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(loc, this));
		});
		y += 18;

		// slayer
		g.text(this.ui, Component.literal("Slayer"), l, y, Glass.TEXT_DIM, true);
		y += 12;
		y = switchRow(g, mx, my, l, r, y, "Revenant, Tarantula, Sven, Voidgloom, Riftstalker, Inferno (tier III+)", d.rngMeter, () -> d.rngMeter = !d.rngMeter);
		y = choiceRow(g, mx, my, l, r, y, "When", new String[][] {{"SLAYER", "While slaying"}, {"ALWAYS", "Always"}},
				d.rngAlways ? "ALWAYS" : "SLAYER", v -> d.rngAlways = v.equals("ALWAYS"));
		g.text(this.ui, Component.literal("Stays after a boss"), l + 6, y + 4, d.rngAlways ? Glass.TEXT_DIM : Glass.TEXT, true);
		number(g, mx, my, d.rngLinger >= 60 ? d.rngLinger / 60 + " min" : d.rngLinger + " s", r - 6, y,
				() -> gummySet(() -> d.rngLinger = d.rngLinger <= 60 ? Math.max(30, d.rngLinger - 30) : d.rngLinger - 60),
				() -> gummySet(() -> d.rngLinger = d.rngLinger < 60 ? d.rngLinger + 30 : Math.min(600, d.rngLinger + 60)));
		y += ROW + 8;

		// catacombs
		g.text(this.ui, Component.literal("Catacombs"), l, y, Glass.TEXT_DIM, true);
		y += 12;
		y = switchRow(g, mx, my, l, r, y, "Catacombs RNG Meter (the floor you are in)", d.rngDungeon, () -> d.rngDungeon = !d.rngDungeon);
		y = choiceRow(g, mx, my, l, r, y, "When", new String[][] {{"DUNGEON", "In the dungeon"}, {"ALWAYS", "Always"}},
				d.rngDungeonAlways ? "ALWAYS" : "DUNGEON", v -> d.rngDungeonAlways = v.equals("ALWAYS"));
		if (d.rngFloors == null) d.rngFloors = new ArrayList<>();
		for (int row = 0; row < 2; row++) {
			g.text(this.ui, Component.literal(row == 0 ? "Floors" : "Master"), l + 6, y + 4, Glass.TEXT, true);
			int cx = l + 60;
			for (int i = 0; i < 7; i++) {
				String f = DemonRngMeter.FLOORS[row * 7 + i];
				boolean on = d.rngFloors.contains(f);
				boolean h = DemonCanvas.over(mx, my, cx, y + 1, cx + 26, y + 15);
				Glass.round(g, cx, y + 1, cx + 26, y + 15, on ? Glass.argb(0.28f, 0xFF55FF) : Glass.argb(h ? 0.12f : 0.06f, 0xFFFFFF));
				if (on) Glass.rimColor(g, cx, y + 1, cx + 26, y + 15, 0.7f, 0xFF55FF);
				g.centeredText(this.ui, Component.literal(f), cx + 13, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM);
				canvas.hit(cx, y + 1, cx + 26, y + 15, () -> {
					if (!d.rngFloors.remove(f)) d.rngFloors.add(f);
					VoidSettings.save();
				});
				cx += 30;
			}
			y += ROW + 2;
		}
		int allW = this.ui.width("All") + 14;
		int noneW = this.ui.width("None") + 14;
		canvas.button(g, this.ui, mx, my, l + 60, y, allW, ROW - 2, "All", false, () -> gummySet(() -> {
			d.rngFloors.clear();
			d.rngFloors.addAll(List.of(DemonRngMeter.FLOORS));
		}));
		canvas.button(g, this.ui, mx, my, l + 64 + allW, y, noneW, ROW - 2, "None", false, () -> gummySet(() -> d.rngFloors.clear()));
		String count = d.rngFloors.size() + " selected";
		g.text(this.ui, Component.literal(count), r - 6 - this.ui.width(count), y + 4, Glass.TEXT_DIM, true);
		y += ROW + 8;

		// mining
		g.text(this.ui, Component.literal("Mining"), l, y, Glass.TEXT_DIM, true);
		y += 12;
		y = switchRow(g, mx, my, l, r, y, "Crystal Nucleus (only in the Crystal Hollows)", d.rngNucleus, () -> d.rngNucleus = !d.rngNucleus);
		y = switchRow(g, mx, my, l, r, y, "Frozen Corpse (only in a Glacite Mineshaft)", d.rngCorpse, () -> d.rngCorpse = !d.rngCorpse);
		return y + 4;
	}

	private static void gummySet(Runnable change) {
		change.run();
		VoidSettings.save();
	}

	private String pageName() {
		if (!query.isEmpty()) return "Search";
		if (page == SETTINGS) return "Settings";
		if (page == DISCORD) return "Discord";
		if (page == METER) return "RNG Meter";
		if (page == START) return "Start";
		return page >= 0 && page < categories.size() ? categories.get(page).name().getString() : "";
	}

	/** The search field in the header. */
	private void search(GuiGraphicsExtractor g, int mx, int my) {
		int[] box = DemonFrame.searchBox();
		int x0 = box[0];
		int x1 = box[2];
		int y0 = box[1];
		int y1 = box[3];
		boolean sh = DemonCanvas.over(mx, my, x0, y0, x1, y1);
		Glass.round(g, x0, y0, x1, y1, Glass.argb(searchFocused ? 0.14f : sh ? 0.10f : 0.07f, 0xFFFFFF));
		if (searchFocused) Glass.rimColor(g, x0, y0, x1, y1, 0.7f, Glass.accentRgb());
		String shown = query.isEmpty() && !searchFocused ? "⌕ Search features" : "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = x0 + 6 + this.ui.width("⌕ ");
			g.fill(sx - 1, y0 + 2, sx + this.ui.width(query) + 1, y1 - 2, Glass.argb(0.45f, Glass.accentRgb()));
		}
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, shown, x1 - x0 - 10)), x0 + 6, y0 + 3, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.hit(x0, y0, x1, y1, () -> searchFocused = true);
	}

	/** The open feature (only one at a time, like Light). */
	private @Nullable String openKey;
	/** Smooth scrolling: where the list is heading and where it is drawn right now. */
	private float scrollTarget;
	private float scrollPos;
	private long lastFrame;
	private int rowLeft = DemonFrame.left();
	private int rowRight = DemonFrame.right();

	/** Light style: every feature is one line; click it to open its description and options underneath. */
	private void main(GuiGraphicsExtractor g, int mx, int my) {
		int top = contentTop - 2;
		int bottom = contentBottom + 2;
		int x = mainL;
		int r = mainR;
		// glide towards the scroll target
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		scrollPos += (scrollTarget - scrollPos) * Math.min(1f, dt * 14f);
		if (Math.abs(scrollTarget - scrollPos) < 0.5f) scrollPos = scrollTarget;
		mainScroll = Math.round(scrollPos);

		List<Card> cards = visibleCards();
		canvas.scissor(g, x - 2, top, detailR + 2, bottom);
		int y = top - mainScroll;
		if (query.isEmpty() && page >= 0 && page < categories.size() && categories.get(page).name().getString().contains("Slayer")) {
			y = gummyCard(g, mx, my, x, r, y, top, bottom);
			y = rngLink(g, mx, my, x, r, y, top, bottom);
			y = slayerProfitCard(g, mx, my, x, r, y, top, bottom);
		}
		if (query.isEmpty() && page >= 0 && page < categories.size() && categories.get(page).name().getString().contains("Helpers")) {
			y = sackCard(g, mx, my, x, r, y, top, bottom);
			y = infernoCard(g, mx, my, x, r, y, top, bottom);
		}
		String lastCat = null;
		Card tooltipCard = null;
		for (Card card : cards) {
			if (card.loose) {
				// a line between the features above and the loose options, which are shown directly
				y += 6;
				if (y + 12 > top && y < bottom) heading(g, card.title, x, r, y);
				y += 16;
				rowLeft = x + 6;
				rowRight = r - 6;
				for (Option<?> o : card.options) {
					if (y + ROW > top && y < bottom) row(g, mx, my, o, y);
					y += ROW;
				}
				continue;
			}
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
			g.fill(x + 4, y, x + 5, y + height, Glass.argb(0.6f, Glass.accentRgb()));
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
		g.text(this.ui, Component.literal(text), mid - tw / 2, y + 3, Glass.accent(), true);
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
			g.fill(a0, y, a1, y + 1, Glass.argb(0.8f * (toRight ? 1 - f : f), Glass.accentRgb()));
		}
	}

	private void scrollbar(GuiGraphicsExtractor g, int top, int bottom) {
		int view = bottom - top;
		if (mainHeight <= view) return;
		int x = mainR + 3;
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
		int top = Math.max(y, contentTop - 2);
		int bottom = Math.min(y + ROW, contentBottom + 2);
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
		} else if (controller instanceof net.azureaaron.dandelion.api.controllers.StringController) {
			// text options (Quick Navigation's command, title, tooltip ...): typed right here, Enter keeps it
			Option<String> so = (Option<String>) o;
			boolean focused = stringEdit == so;
			String value = focused ? stringText : String.valueOf(so.binding().get());
			controlW = Math.min(150, Math.max(70, (rowRight - rowLeft) / 2));
			int fx = right - controlW;
			Glass.round(g, fx, y + 1, right, y + ROW - 2, Glass.argb(focused ? 0.40f : 0.22f, 0x000000));
			if (focused) Glass.rimColor(g, fx, y + 1, right, y + ROW - 2, 0.8f, Glass.accentRgb());
			String shown = value.isEmpty() && !focused ? "-" : value;
			// while typing the end of the text stays visible
			while (focused && shown.length() > 1 && this.ui.width(shown) > controlW - 12) shown = shown.substring(1);
			if (!focused) shown = DemonCanvas.fit(this.ui, shown, controlW - 8);
			g.text(this.ui, Component.literal(shown + (focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "")), fx + 4, y + 3,
					focused ? Glass.TEXT : Glass.TEXT_DIM, false);
			if (o.modifiable()) canvas.hit(fx, top, right, bottom, () -> {
				stringEdit = so;
				stringText = String.valueOf(so.binding().get());
				editing = null;
				searchFocused = false;
			});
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
			g.text(this.ui, Component.literal(label), right - controlW, y + 3, h ? Glass.accent() : Glass.TEXT_DIM, true);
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
	/** A text option being typed in the feature list (Enter keeps it, Esc goes back, a click elsewhere keeps it). */
	private @Nullable Option<String> stringEdit;
	private String stringText = "";

	private void discord(GuiGraphicsExtractor g, int mx, int my) {
		VoidSettings.Data d = VoidSettings.get();
		int l = mainL;
		int r = detailR;
		int y = contentTop;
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

	/** Scroll position of the Settings page and how tall it was last frame. */
	private int settingsScroll;
	private int settingsHeight;

	private void settings(GuiGraphicsExtractor g, int mx, int my) {
		int view = contentBottom - contentTop + 4;
		settingsScroll = Math.max(0, Math.min(settingsScroll, Math.max(0, settingsHeight - view)));
		canvas.scissor(g, mainL - 2, contentTop - 2, detailR + 2, contentBottom + 2);
		int end = page == METER ? meterBody(g, mx, my, contentTop - settingsScroll)
				: page == START ? startBody(g, mx, my, contentTop - settingsScroll) : settingsBody(g, mx, my, contentTop - settingsScroll);
		canvas.unscissor(g);
		settingsHeight = end + settingsScroll - contentTop + 6;
		if (settingsHeight > view) {
			int x = detailR + 3;
			g.fill(x, contentTop, x + 2, contentBottom, Glass.argb(0.25f, 0x000000));
			int thumb = Math.max(16, view * view / settingsHeight);
			int ty = contentTop + (int) ((view - thumb) * (settingsScroll / (float) Math.max(1, settingsHeight - view)));
			g.fill(x, ty, x + 2, ty + thumb, Glass.argb(0.4f, 0xFFFFFF));
		}
	}

	private static final String[][] STYLES = {{"GLASS", "Glass Sidebar"}, {"FLOATING", "Floating Panels"}};
	private static final String[][] BAR_STYLES = {{"DEMON", "Demon"}, {"SKYBLOCKER", "Skyblocker"}};
	private static final String[][] SHOP_STYLES = {{"MENU", "Like menu"}, {"GLASS", "Glass Sidebar"}, {"FLOATING", "Floating Panels"}};

	/** A row of choices like [Glass Sidebar | Floating Panels]; returns the new y. */
	private int choiceRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, String[][] options, String current,
			java.util.function.Consumer<String> pick) {
		g.text(this.ui, Component.literal(label), l + 6, y + 4, Glass.TEXT, true);
		int w = 0;
		for (String[] o : options) w += this.ui.width(o[1]) + 14;
		int x = r - 6 - w;
		Glass.round(g, x - 1, y, r - 5, y + 15, Glass.argb(0.07f, 0xFFFFFF));
		for (String[] o : options) {
			int ow = this.ui.width(o[1]) + 14;
			boolean on = o[0].equals(current);
			boolean h = DemonCanvas.over(mx, my, x, y, x + ow, y + 15);
			if (on) {
				Glass.round(g, x, y + 1, x + ow, y + 14, Glass.argb(0.30f, Glass.accentRgb()));
				Glass.rimColor(g, x, y + 1, x + ow, y + 14, 0.8f, Glass.accentRgb());
			} else if (h) {
				Glass.round(g, x, y + 1, x + ow, y + 14, Glass.argb(0.08f, 0xFFFFFF));
			}
			g.text(this.ui, Component.literal(o[1]), x + 7, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM, true);
			String key = o[0];
			canvas.hit(x, y, x + ow, y + 15, () -> {
				pick.accept(key);
				VoidSettings.save();
			});
			x += ow;
		}
		return y + ROW + 3;
	}

	private int settingsBody(GuiGraphicsExtractor g, int mx, int my, int startY) {
		VoidSettings.Data d = VoidSettings.get();
		int l = mainL;
		int r = detailR - 6;
		int y = startY;

		// tabs, so the page stays short: Look · Title screen · Keybinds · About · Custom name · Cosmetics
		y = tabsRow(g, mx, my, l, r, y);
		if (settingsTab.equals("TITLE")) return titleSettings(g, mx, my, l, r, y, d);
		if (settingsTab.equals("NAME")) return nameSettings(g, mx, my, l, r, y, d);
		if (settingsTab.equals("COSMETICS")) return cosmeticsSettings(g, mx, my, l, r, y, d);
		if (settingsTab.equals("KEYS")) return keybindSettings(g, mx, my, l, r, y);
		if (settingsTab.equals("ABOUT")) return aboutSettings(g, mx, my, l, r, y);

		// 1. Demon's own look: menu, colours, glass, font
		y = section(g, l, r, y, "Demon look", "Menu, colours, glass");
		y = choiceRow(g, mx, my, l, r, y, "Menu style", STYLES, d.menuStyle, v -> d.menuStyle = v);
		g.text(this.ui, Component.literal("Accent colour"), l + 6, y + 4, Glass.TEXT, true);
		int ax = r - 6 - Glass.ACCENTS.length * 18;
		for (String a : Glass.ACCENTS) {
			int c = Glass.accentRgb(a);
			boolean on = a.equals(d.accent);
			Glass.round(g, ax + 2, y + 2, ax + 14, y + 14, 0xFF000000 | c);
			if (on) Glass.rim(g, ax, y, ax + 16, y + 16, 0.9f);
			canvas.hit(ax, y, ax + 16, y + 16, () -> {
				d.accent = a;
				VoidSettings.save();
			});
			ax += 18;
		}
		y += ROW + 3;
		g.text(this.ui, Component.literal("Glass strength"), l + 6, y + 4, Glass.TEXT, true);
		String pct = Math.round(d.glassStrength * 100) + " %";
		int nw = Math.max(34, this.ui.width(pct) + 10);
		int nx = r - 6 - nw - 26;
		canvas.button(g, this.ui, mx, my, nx, y + 1, 12, ROW - 2, "−", false, () -> {
			d.glassStrength = Math.max(0f, Math.round((d.glassStrength - 0.05f) * 100) / 100f);
			VoidSettings.save();
		});
		Glass.tile(g, nx + 13, y + 1, nx + 13 + nw, y + ROW - 1, 1f, false);
		g.centeredText(this.ui, Component.literal(pct), nx + 13 + nw / 2, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, nx + 14 + nw, y + 1, 12, ROW - 2, "+", false, () -> {
			d.glassStrength = Math.min(1f, Math.round((d.glassStrength + 0.05f) * 100) / 100f);
			VoidSettings.save();
		});
		y += ROW + 3;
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

		// 2. Skyblocker's displays: each in Demon's glass or Skyblocker's own look
		y = section(g, l, r, y + 10, "Skyblocker displays", "Demon or Skyblocker look");
		y = choiceRow(g, mx, my, l, r, y, "Bazaar, AH & Supercraft style", SHOP_STYLES, d.shopStyle, v -> d.shopStyle = v);
		y = switchRow(g, mx, my, l, r, y, "Auction House and Bazaar in Demon look", d.voidLayout, () -> d.voidLayout = !d.voidLayout);
		if (d.voidLayout) {
			g.text(this.ui, Component.literal("Bazaar & AH window size"), l + 6, y + 4, Glass.TEXT, true);
			String size = d.shopSize + " %";
			int sw = Math.max(34, this.ui.width(size) + 10);
			int sx = r - 6 - sw - 26;
			canvas.button(g, this.ui, mx, my, sx, y + 1, 12, ROW - 2, "−", false, () -> {
				d.shopSize = Math.max(50, d.shopSize - 5);
				VoidSettings.save();
			});
			Glass.tile(g, sx + 13, y + 1, sx + 13 + sw, y + ROW - 1, 1f, false);
			g.centeredText(this.ui, Component.literal(size), sx + 13 + sw / 2, y + 4, Glass.TEXT);
			canvas.button(g, this.ui, mx, my, sx + 14 + sw, y + 1, 12, ROW - 2, "+", false, () -> {
				d.shopSize = Math.min(100, d.shopSize + 5);
				VoidSettings.save();
			});
			y += ROW + 3;
		}
		y += 3;
		y = choiceRow(g, mx, my, l, r, y, "Status bars (health, mana …)", BAR_STYLES, d.barStyle, v -> d.barStyle = v);
		y = choiceRow(g, mx, my, l, r, y, "Dungeon map", BAR_STYLES, d.mapStyle, v -> d.mapStyle = v);
		y = choiceRow(g, mx, my, l, r, y, "Party finder", BAR_STYLES, d.partyFinderStyle, v -> d.partyFinderStyle = v);
		y = choiceRow(g, mx, my, l, r, y, "Storage overlay", BAR_STYLES, d.storageStyle, v -> d.storageStyle = v);

		return y + 6;
	}

	/** Settings → Title screen: your name and the stats card. */
	private int titleSettings(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, VoidSettings.Data d) {
		y = section(g, l, r, y, "Title screen", "Your name on the main menu");
		Glass.tile(g, l, y, r, y + 44, 1f, false);
		String name = this.minecraft == null ? "Name" : this.minecraft.getUser().getName();
		VoidTitle.drawHeader(g, this.font, name, (l + r) / 2f, y + 10, 2.2f, System.currentTimeMillis());
		y += 50;
		y = switchRow(g, mx, my, l, r, y, "Custom title screen", d.titleScreen, () -> d.titleScreen = !d.titleScreen);

		// stats card on the title screen (values from your demon-stats worker)
		y += 6;
		y = switchRow(g, mx, my, l, r, y, "Stats card (left of the menu)", d.statsCard, () -> d.statsCard = !d.statsCard);
		// stats, networth and the dye API need Hypixel's production key, which is still being reviewed
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "Until Hypixel's API key is ready: open /pv <your name> (SkyBlock Profile Viewer) to load stats", r - l - 12)),
				l + 6, y + 1, 0xFFFAC775, false);
		y += 13;
		if (d.statsCard) {
			while (d.statsRows.size() < 6) d.statsRows.add("none");
			String[][] styles = DemonStats.STYLES;
			int si = Math.max(0, indexOf(styles, d.statsStyle));
			y = arrowRow(g, mx, my, l, r, y, "Card style", styles[si][0] + " · " + styles[si][1], dir -> {
				d.statsStyle = styles[Math.floorMod(si + dir, styles.length)][0];
			});
			y = arrowRow(g, mx, my, l, r, y, "Card size", Math.round(d.statsScale * 100) + " %", dir -> {
				d.statsScale = Math.max(1f, Math.min(2f, Math.round((d.statsScale + dir * 0.25f) * 100) / 100f));
			});
			for (int i = 0; i < 6; i++) {
				final int line = i;
				String[][] opts = DemonStats.OPTIONS;
				int oi = Math.max(0, indexOf(opts, d.statsRows.get(i)));
				String label = i == 0 && "D".equals(d.statsStyle) ? "Big value" : "Line " + (i + 1);
				y = arrowRow(g, mx, my, l, r, y, label, opts[oi][1], dir -> d.statsRows.set(line, opts[Math.floorMod(oi + dir, opts.length)][0]));
			}
			// live preview, like the name above
			DemonStats.refresh(false);
			java.util.List<DemonStats.Stat> lines = DemonStats.lines();
			int ch = DemonStats.height(d.statsStyle, lines.size());
			y += 4;
			Glass.tile(g, l, y, r, y + ch + 12, 1f, false);
			String who = this.minecraft == null ? "Name" : this.minecraft.getUser().getName();
			DemonStats.draw(g, this.ui, (l + r) / 2 - DemonStats.W / 2, y + 6, d.statsStyle, who, lines);
			y += ch + 18;
			canvas.button(g, this.ui, mx, my, l + 6, y, 110, 14, "Refresh now", false, () -> DemonStats.refresh(true));
			y += 20;
			// what the networth is made of (to compare with SkyCrypt and co.)
			List<Map.Entry<String, Double>> parts = DemonStats.networthParts();
			if (!parts.isEmpty()) {
				g.text(this.ui, Component.literal("Networth parts (worked out in game, see Dyes → Grab from API)"), l + 6, y + 2, Glass.TEXT_DIM, true);
				y += 14;
				for (Map.Entry<String, Double> e : parts) {
					String v = DemonValuePanel.coins(e.getValue());
					g.text(this.ui, Component.literal(e.getKey()), l + 12, y, 0xFFB8BDC8, false);
					g.text(this.ui, Component.literal(v), r - 12 - this.ui.width(v), y, 0xFFFAC775, false);
					y += 11;
				}
				y += 6;
			}
		}

		return y + 6;
	}

	/** Settings → About: the classic menu and the credits. */
	private int aboutSettings(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y) {
		// 4. other
		y = section(g, l, r, y, "Online", "Players using Demon right now");
		VoidSettings.Data od = VoidSettings.get();
		y = switchRow(g, mx, my, l, r, y, "Count me as online (no name, only a hash, kept 1 hour)", od.countOnline, () -> {
			od.countOnline = !od.countOnline;
			VoidSettings.save();
		});
		y += 6;
		y = section(g, l, r, y, "Updates", "Asks GitHub once per start, nothing about you is sent");
		y = switchRow(g, mx, my, l, r, y, "Tell me when a new Demon is out", od.updateCheck, () -> {
			od.updateCheck = !od.updateCheck;
			VoidSettings.save();
		});
		y += 6;
		canvas.button(g, this.ui, mx, my, l + 6, y, 170, 16, "Show What's new again", false, () -> whatsNew = DemonUpdate.lines());
		y += 22;
		y = section(g, l, r, y, "Other", "");
		canvas.button(g, this.ui, mx, my, l + 6, y, 170, 16, "Open classic Skyblocker menu", false,
				() -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this)));
		y += 22;

		// 5. credits: Demon is a fork of Skyblocker
		y = section(g, l, r, y + 10, "Credits", "");
		String[] lines = {
				"Demon " + DemonFrame.version() + " by Grundsteuer - a personal fork of Skyblocker.",
				"Skyblocker is made by the Skyblocker team and its contributors.",
				"All Skyblocker features and the base of this mod are their work.",
				"License: LGPL-3.0. Please report Demon bugs to Grundsteuer, not to Skyblocker.",
				"Thanks to SkyHanni - the RNG Meter idea was inspired by their mod.",
				"Thanks to Obisasam - the idea for the Buddy comes from the companion in the streams.",
				"Dyes: based on DyeAddons by Anlg (Apache-2.0), rebuilt and changed for Demon.",
				"Reading Tracking from /stats: idea from SBO by SkyblockOverhaul (Apache-2.0).",
				"Custom names: inspired by SBO's Customizer - SBO's looks always go first.",
				"Source code and what Demon reads: github.com/Zeitlose12/void"};
		int h = lines.length * 11 + 12;
		Glass.round(g, l, y, r, y + h, Glass.argb(0.05f, 0xFFFFFF));
		for (int i = 0; i < lines.length; i++) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, lines[i], r - l - 16)), l + 8, y + 6 + i * 11, i == 0 ? Glass.TEXT : 0xFFB8BDC8, true);
		}
		return y + h + 6;
	}

	/** The Start page: what Demon is, where things are, the keys that matter. Also for people new to mods. */
	private int startBody(GuiGraphicsExtractor g, int mx, int my, int startY) {
		int l = mainL;
		int r = detailR - 6;
		int y = startY;
		y = section(g, l, r, y, "Welcome to Demon", "Skyblocker in a new look");
		String[] intro = {
				"Everything Skyblocker has, in a glass look, plus own tools.",
				"Demon never clicks, types or chats for you - it only shows info."};
		for (String t : intro) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, t, r - l - 12)), l + 6, y, 0xFFB8BDC8, true);
			y += 12;
		}
		y += 6;
		// where things are: four tiles, a click opens the place
		String[][] tiles = {
				{"Skyblocker features", "All options, left side", "c0"},
				{"Move your HUD", "Demon tools → Edit HUD", "hud"},
				{"Dyes and RNG", "Demon tools", "dyes"},
				{"Colours and style", "Settings → Look", "settings"}};
		int gap = 6;
		int tw = (r - l - gap) / 2;
		for (int i = 0; i < tiles.length; i++) {
			int tx = l + (i % 2) * (tw + gap);
			int ty = y + (i / 2) * 34;
			boolean h = DemonCanvas.over(mx, my, tx, ty, tx + tw, ty + 30);
			Glass.tile(g, tx, ty, tx + tw, ty + 30, 1f, h);
			g.text(this.ui, Component.literal(tiles[i][0]), tx + 8, ty + 6, Glass.TEXT, true);
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, tiles[i][1], tw - 16)), tx + 8, ty + 18, Glass.TEXT_DIM, false);
			String key = tiles[i][2];
			canvas.hit(tx, ty, tx + tw, ty + 30, () -> {
				if (key.equals("hud") || key.equals("dyes")) {
					for (DemonFrame.Item it : sidebarItems()) if (it.key().equals(key)) it.action().run();
				} else {
					page(key);
				}
			});
		}
		y += 2 * 34 + 8;
		y = section(g, l, r, y, "Good to know", "");
		String[] tips = {
				"Search: type anywhere in this menu to find an option.",
				"Item search: hold Ctrl and press K (Settings → Keybinds).",
				"Bazaar and AH have a \"Classic\" switch to Hypixel's menu.",
				"Stats and networth: Settings → Title screen (limited for now).",
				"What Demon reads: github.com/Zeitlose12/void"};
		for (String t : tips) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "• " + t, r - l - 12)), l + 6, y, 0xFFB8BDC8, true);
			y += 12;
		}
		y += 6;
		y = section(g, l, r, y, "Left out from Skyblocker", "switched off on purpose");
		String[] left = {
				"Grey zone: solvers, auto messages, glow through walls, mouse lock.",
				"Areas: Foraging, Crimson Isle and Kuudra, Farming, chat filters.",
				"Extras: tips on load, auto reparty, radial menu, fairy souls …",
				"Skyblocker's Discord status - Demon has its own.",
				"Full list: VOID_FEATURES.md on GitHub."};
		for (String t : left) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "• " + t, r - l - 12)), l + 6, y, 0xFFB8BDC8, true);
			y += 12;
		}
		return y + 6;
	}

	/** Settings → Custom name: the button into the Customize name menu and who sees which names. */
	private int nameSettings(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, VoidSettings.Data d) {
		y = section(g, l, r, y, "Custom name", "Free - other Demon players see it in chat, tab and over your head");
		int bw = this.ui.width("Customize name ›") + 18;
		canvas.button(g, this.ui, mx, my, r - 6 - bw, y, bw, 16, "Customize name ›", true,
				() -> this.minecraft.gui.setScreen(new DemonNameScreen(this)));
		g.text(this.ui, Component.literal("Colours, effects, boxes and a symbol for your name"), l + 6, y + 4, Glass.TEXT_DIM, false);
		y += 22;
		// your look as others see it (still version, like chat)
		DemonNameLook.Look mine = DemonNames.mine();
		if (mine != null && this.minecraft != null) {
			String me = this.minecraft.getUser().getName();
			Component tag = DemonNameLook.paint(me, mine.name, System.currentTimeMillis(), net.minecraft.network.chat.Style.EMPTY);
			Glass.tile(g, l, y, r, y + 24, 1f, false);
			g.centeredText(this.font, tag, (l + r) / 2, y + 8, 0xFFFFFFFF);
			y += 30;
		}
		y = switchRow(g, mx, my, l, r, y, "Use my custom name", d.nameCustom, () -> {
			d.nameCustom = !d.nameCustom;
			VoidSettings.save();
			VoidNameStyle.invalidate();
			DemonNames.upload(_ -> { });
		});
		y = switchRow(g, mx, my, l, r, y, "Show other players' names in chat", d.namesOthersChat, () -> {
			d.namesOthersChat = !d.namesOthersChat;
			VoidSettings.save();
		});
		y = switchRow(g, mx, my, l, r, y, "Show other players' names in the tab list", d.namesOthersTab, () -> {
			d.namesOthersTab = !d.namesOthersTab;
			VoidSettings.save();
		});
		y = switchRow(g, mx, my, l, r, y, "Show other players' names over their heads", d.namesOthersHead, () -> {
			d.namesOthersHead = !d.namesOthersHead;
			VoidSettings.save();
		});

		// your Hypixel rank: SkyBlock's name tag doesn't show it, Demon learns it from your own chat line
		Component rank = DemonNames.myRank();
		if (rank == null) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "⚠ Write one message in chat so Demon knows your rank ([MVP+] ...) for your name.", r - l - 12)),
					l + 6, y + 1, 0xFFFAC775, false);
		} else {
			g.text(this.ui, Component.literal("✔ Your rank: ").withColor(0x97C459).append(rank), l + 6, y + 1, 0xFF97C459, false);
		}
		y += 15;
		y = switchRow(g, mx, my, l, r, y, "Show my Demon name instead of my SBO name", d.nameOverSbo, () -> {
			d.nameOverSbo = !d.nameOverSbo;
			VoidSettings.save();
			DemonNames.refresh();
			DemonNames.upload(_ -> { });
		});
		for (String hint : new String[]{
				"On: other Demon players see your Demon colours, even if you also have an SBO name.",
				"Off: players with SBO see your SBO name. Your badge shows either way."}) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, hint, r - l - 12)), l + 6, y + 1, Glass.TEXT_DIM, false);
			y += 11;
		}
		y += 7;
		// your UUID (badges are given out by UUID on the Demon server)
		if (this.minecraft != null && this.minecraft.player != null) {
			String uuid = this.minecraft.player.getUUID().toString().replace("-", "");
			g.text(this.ui, Component.literal("Your UUID: " + uuid), l + 6, y + 4, Glass.TEXT_DIM, false);
			int cw = this.ui.width("Copy") + 14;
			canvas.button(g, this.ui, mx, my, r - 6 - cw, y, cw, 16, "Copy", false, () -> this.minecraft.keyboardHandler.setClipboard(uuid));
			y += 22;
		}
		return y;
	}

	/** Settings → Cosmetics: the button into the Cosmetics menu and who sees which auras. */
	private int cosmeticsSettings(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, VoidSettings.Data d) {
		y = section(g, l, r, y, "Cosmetics", "Free - other Demon players see your aura");
		int bw = this.ui.width("Open cosmetics ›") + 18;
		canvas.button(g, this.ui, mx, my, r - 6 - bw, y, bw, 16, "Open cosmetics ›", true, () -> this.minecraft.gui.setScreen(new DemonAuraScreen(this)));
		DemonAuraMotion.Aura worn = DemonAuraMotion.byId(String.valueOf(d.aura));
		g.text(this.ui, Component.literal("Wearing: " + (worn == null ? "no aura" : worn.name())), l + 6, y + 4, Glass.TEXT_DIM, false);
		y += 22;
		y = switchRow(g, mx, my, l, r, y, "Use my aura", d.auraOn, () -> {
			d.auraOn = !d.auraOn;
			VoidSettings.save();
			DemonAuras.upload(_ -> { });
		});
		y = switchRow(g, mx, my, l, r, y, "Show other players' auras", d.aurasOthers, () -> {
			d.aurasOthers = !d.aurasOthers;
			VoidSettings.save();
		});
		y = switchRow(g, mx, my, l, r, y, "Hide auras in dungeons", d.aurasHideDungeons, () -> {
			d.aurasHideDungeons = !d.aurasHideDungeons;
			VoidSettings.save();
		});
		for (String hint : new String[]{
				"You see your own aura in third person (F5) only, never in first person.",
				"The 8 nearest auras of others are shown, with fewer pieces further away."}) {
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, hint, r - l - 12)), l + 6, y + 1, Glass.TEXT_DIM, false);
			y += 11;
		}
		y = section(g, l, r, y + 8, "Buddy", "/demon buddy");
		canvas.button(g, this.ui, mx, my, r - 6 - bw, y, bw, 16, "Open buddy ›", true, () -> this.minecraft.gui.setScreen(new DemonBuddyScreen(this)));
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, "A small dye that follows you, with your own buttons", r - l - bw - 20)), l + 6, y + 4, Glass.TEXT_DIM, false);
		y = switchRow(g, mx, my, l, r, y + 22, "Use my buddy", d.buddy.on, () -> {
			d.buddy.on = !d.buddy.on;
			DemonBuddies.changed();
		});
		return y + 6;
	}

	private static final String[][] SETTINGS_TABS = {{"LOOK", "Look"}, {"TITLE", "Title screen"}, {"KEYS", "Keybinds"}, {"ABOUT", "About"}, {"NAME", "Custom name"}, {"COSMETICS", "Cosmetics"}};
	private static String settingsTab = "LOOK";

	/** The tab chips at the top of Settings (same pills as the choice rows). */
	private int tabsRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y) {
		int x = l + 2;
		for (String[] o : SETTINGS_TABS) {
			int ow = this.ui.width(o[1]) + 16;
			// a narrow window: the rest goes into a second line
			if (x + ow > r && x > l + 2) {
				x = l + 2;
				y += 20;
			}
			boolean on = o[0].equals(settingsTab);
			boolean h = DemonCanvas.over(mx, my, x, y, x + ow, y + 16);
			if (on) {
				Glass.round(g, x, y, x + ow, y + 16, Glass.argb(0.30f, Glass.accentRgb()));
				Glass.rimColor(g, x, y, x + ow, y + 16, 0.8f, Glass.accentRgb());
			} else {
				Glass.round(g, x, y, x + ow, y + 16, Glass.argb(h ? 0.10f : 0.05f, 0xFFFFFF));
			}
			g.text(this.ui, Component.literal(o[1]), x + 8, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM, true);
			String key = o[0];
			canvas.hit(x, y, x + ow, y + 16, () -> {
				settingsTab = key;
				settingsScroll = 0;
				picker = null;
			});
			x += ow + 4;
		}
		return y + 24;
	}

	/** Settings → Keybinds: every Demon key and where to change it. */
	private int keybindSettings(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y) {
		y = section(g, l, r, y, "Keybinds", "Options → Controls → Key Binds → Demon");
		if (this.minecraft == null) return y;
		for (net.minecraft.client.KeyMapping k : this.minecraft.options.keyMappings) {
			if (k.getCategory() != de.hysky.skyblocker.SkyblockerMod.KEYBINDING_CATEGORY || k.getName().contains("debug")) continue;
			String key = k.isUnbound() ? "not set" : k.getTranslatedKeyMessage().getString();
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, Component.translatable(k.getName()).getString(), r - l - 120)), l + 6, y + 3, Glass.TEXT, true);
			g.text(this.ui, Component.literal(key), r - 6 - this.ui.width(key), y + 3, k.isUnbound() ? Glass.TEXT_DIM : 0xFFFAC775, true);
			y += ROW - 2;
		}
		y += 6;
		canvas.button(g, this.ui, mx, my, l + 6, y, 130, 16, "Change keys ›", false,
				() -> this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, this.minecraft.options)));
		return y + 24;
	}

	/** A section header: a tinted bar with the title in bold and a short hint on the right; returns the y below it. */
	private int section(GuiGraphicsExtractor g, int l, int r, int y, String title, String hint) {
		Glass.round(g, l, y, r, y + 18, Glass.argb(0.12f, Glass.accentRgb()));
		g.fill(l + 1, y + 4, l + 3, y + 14, Glass.accent());
		g.text(this.ui, Component.literal(title).withStyle(net.minecraft.ChatFormatting.BOLD), l + 8, y + 5, Glass.TEXT, true);
		if (!hint.isEmpty()) {
			g.text(this.ui, Component.literal(hint), r - 6 - this.ui.width(hint), y + 5, Glass.TEXT_DIM, false);
		}
		return y + 24;
	}

	/** A row "label  ‹ value ›"; dir is -1 or +1. Returns the new y. */
	private int arrowRow(GuiGraphicsExtractor g, int mx, int my, int l, int r, int y, String label, String value,
			java.util.function.IntConsumer step) {
		g.text(this.ui, Component.literal(label), l + 6, y + 4, Glass.TEXT, true);
		int vw = Math.max(110, this.ui.width(value) + 12);
		int nx = r - 6 - vw - 26;
		canvas.button(g, this.ui, mx, my, nx, y + 1, 12, ROW - 2, "‹", false, () -> {
			step.accept(-1);
			VoidSettings.save();
		});
		Glass.tile(g, nx + 13, y + 1, nx + 13 + vw, y + ROW - 1, 1f, false);
		g.centeredText(this.ui, Component.literal(value), nx + 13 + vw / 2, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, nx + 14 + vw, y + 1, 12, ROW - 2, "›", false, () -> {
			step.accept(1);
			VoidSettings.save();
		});
		return y + ROW + 2;
	}

	private static int indexOf(String[][] options, String key) {
		for (int i = 0; i < options.length; i++) if (options[i][0].equals(key)) return i;
		return -1;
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
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		if (picker != null && picker.contains(mx, my) && picker.mouse(mx, my, true)) return true;
		boolean wasFocused = searchFocused;
		searchFocused = false;
		editing = null;
		if (stringEdit != null) {
			set(stringEdit, stringText.strip());
			stringEdit = null;
		}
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
		if (mx >= mainL && (page == SETTINGS || page == METER || page == START) && query.isEmpty()) {
			settingsScroll = Math.max(0, settingsScroll - (int) (scrollY * 20));
			return true;
		}
		if (mx >= mainL) {
			int max = Math.max(0, mainHeight - (contentBottom - contentTop + 4));
			scrollTarget = Math.max(0, Math.min(max, scrollTarget - (float) scrollY * 24f));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (listeningKey != null) return true;
		if (stringEdit != null) {
			if (event.isAllowedChatCharacter() && stringText.length() < 256) stringText += event.codepointAsString();
			return true;
		}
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
		if (whatsNew != null && !whatsNew.isEmpty() && event.key() == GLFW_ESCAPE) {
			closeWhatsNew();
			return true;
		}
		if (listeningKey != null) {
			listeningKey.setKey(event.key() == GLFW_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
			KeyMapping.resetMapping();
			if (this.minecraft != null) this.minecraft.options.save();
			listeningKey = null;
			return true;
		}
		if (stringEdit != null) {
			if (event.key() == GLFW_ESCAPE) {
				stringEdit = null;
			} else if (event.isConfirmation()) {
				set(stringEdit, stringText.strip());
				stringEdit = null;
			} else if (event.key() == GLFW_BACKSPACE && !stringText.isEmpty()) {
				stringText = event.hasControlDown() ? "" : stringText.substring(0, stringText.length() - 1);
			} else if (event.isSelectAll()) {
				stringText = "";
			} else if (event.isPaste() && this.minecraft != null) {
				String all = stringText + this.minecraft.keyboardHandler.getClipboard().strip();
				stringText = all.length() > 256 ? all.substring(0, 256) : all;
			}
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
		DemonTextInput.stop(this);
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
