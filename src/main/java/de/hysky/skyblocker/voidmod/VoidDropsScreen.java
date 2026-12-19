package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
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

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Drop card settings in a big glass window: switches for RNG, dye and trophy cards, how long a card stays,
 * a search to add drops (items and enchanted books, e.g. "Mirror") and your drop list - per drop a
 * design, ▶ for a test card and ✕ to remove it.
 */
public class VoidDropsScreen extends Screen {
	/** Size of the page inside the menu frame (set from the frame every frame). */
	private int cw = 480;
	private int ch = 380;
	/** Where the page sits inside the frame (window coordinates). */
	private int pageX;
	private int pageY;
	private static final int ROW = 24;
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
	/** Every item once, with the name you search for (for books: the enchantment). Built on first use. */
	private static @Nullable List<Entry> index;
	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(DemonFrame.W, DemonFrame.H);

	/** Switching between Demon's pages: the window stays where it is, no pop-in again. */
	public VoidDropsScreen still() {
		canvas.noAnimation();
		return this;
	}

	/** Demon's clean font, sized for this window. */
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;
	private final Map<String, ItemStack> stacks = new HashMap<>();
	private String query = "";
	private boolean searchFocused;
	/** Ctrl+A: the whole search text is selected (typing replaces it, Backspace clears it). */
	private boolean allSelected;
	/** Item under the mouse (its tooltip is drawn after the window). */
	private @Nullable ItemStack tooltip;
	private List<Entry> results = new ArrayList<>();
	private int scroll;
	/** Open tab: "ALL", a {@link DropCategory} name, "TROPHY" or "DYES". */
	private String tab = "ALL";
	/** Dyes, trophy fish and categories sorted out once the item list is loaded. */
	private boolean tidied;
	private @Nullable List<Entry> dyes;

	private record Entry(String id, ItemStack stack, String name, String search, boolean book) {}

	public VoidDropsScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · RNG Drops"));
		this.parent = parent;
	}

	@Override
	public void removed() {
		de.hysky.skyblocker.voidmod.DemonTextInput.stop(this);
		super.removed();
	}

	@Override
	protected void init() {
		de.hysky.skyblocker.voidmod.DemonTextInput.start(this); // 26.3: letters only arrive while text input is on
		canvas.layout(this.width, this.height);
	}

	private static List<Entry> index() {
		if (index != null) return index;
		boolean ready = ItemRepository.filesImported();
		if (!ready) return List.of();
		List<Entry> out = new ArrayList<>();
		ItemRepository.getItemsStream().forEach(f -> {
			ItemStack s = f.getStackOrEmpty();
			if (s.isEmpty()) return;
			// Hypixel's corpse icons ("Tungsten Corpse") are no drops
			if (f.getNeuName() != null && f.getNeuName().startsWith("SKYBLOCK_CORPSE_")) return;
			// the id the item list knows it by - shards & co. compute another (shared) id from the stack
			String repo = ItemRepository.getRepoId(f);
			String id = repo != null ? repo : f.getNeuName();
			// books get their enchant's name from the id ("Looting VII"), searchable as "looting 7" too
			String enchant = DropCard.enchantName(id, s);
			boolean book = enchant != null;
			String name = book ? enchant : DropCard.displayName(s);
			String search = name.toLowerCase(Locale.ROOT);
			if (book) {
				// "chimera v" and "chimera 5" both find it, "ultimate chimera" too
				String num = id.replaceAll(".*[;_]", "");
				String base = name.toLowerCase(Locale.ROOT).replaceAll(" [ivx]+$", "");
				search += " | " + base + " " + num + " | " + id.toLowerCase(Locale.ROOT).replaceAll("[;_]\\d+$", "").replace('_', ' ');
			}
			out.add(new Entry(id, s, name, search, book));
		});
		// while Skyblocker is still loading its item database, don't keep a half list
		if (ready) index = out;
		return out;
	}

	private void runSearch() {
		String q = query.trim().toLowerCase(Locale.ROOT);
		scroll = 0;
		if (q.length() < 2) {
			results = new ArrayList<>();
			return;
		}
		List<Entry> starts = new ArrayList<>();
		List<Entry> contains = new ArrayList<>();
		for (Entry e : index()) {
			if (e.search.startsWith(q)) starts.add(e);
			else if (e.search.contains(q)) contains.add(e);
			if (starts.size() + contains.size() > 200) break;
		}
		starts.addAll(contains);
		results = starts;
	}

	private ItemStack stack(String id) {
		ItemStack cached = stacks.get(id);
		if (cached != null) return cached;
		// only keep found items: while the item list is still loading, look again later (icons and ▶ come back)
		if (!ItemRepository.filesImported()) return ItemStack.EMPTY;
		FlexibleItemStack f = ItemRepository.getItemStack(id);
		ItemStack s = f == null ? ItemStack.EMPTY : f.getStackOrEmpty();
		if (!s.isEmpty()) stacks.put(id, s);
		return s;
	}

	/** The menu's sidebar, so RNG Drops feels like a page of /demon (built once, not every frame). */
	private @Nullable List<DemonFrame.Item> frameItems;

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
		items.add(new DemonFrame.Item("hud", "Edit HUD", new ItemStack(net.minecraft.world.item.Items.ITEM_FRAME), true, () -> openMenu("hud")));
		items.add(new DemonFrame.Item("meter", "RNG Meter", VoidMenuScreen.METER_ICON, true, () -> openMenu("meter")));
		items.add(new DemonFrame.Item("rng", "RNG Drops", new ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK), true, () -> { }));
		items.add(new DemonFrame.Item("dyes", "Dyes", VoidMenuScreen.DYES_ICON, true, () -> this.minecraft.gui.setScreen(new DemonDyesScreen(this.parent).still())));
		items.add(DemonFrame.header("Settings", true));
		items.add(new DemonFrame.Item("discord", "Discord", new ItemStack(net.minecraft.world.item.Items.NAME_TAG), true, () -> openMenu("discord")));
		items.add(new DemonFrame.Item("settings", "Settings", new ItemStack(net.minecraft.world.item.Items.COMPARATOR), true, () -> openMenu("settings")));
		frameItems = items;
		return items;
	}

	private void openMenu(String key) {
		VoidMenuScreen menu = new VoidMenuScreen(this.parent).still();
		if (key.equals("hud")) {
			de.hysky.skyblocker.utils.Location here = de.hysky.skyblocker.utils.Utils.getLocation();
			de.hysky.skyblocker.utils.Location loc = de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetManager.ALLOWED_LOCATIONS.contains(here)
					? here : de.hysky.skyblocker.utils.Location.HUB;
			this.minecraft.gui.setScreen(new de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen(loc, this));
			return;
		}
		this.minecraft.gui.setScreen(menu.page(key));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		if (failed) return;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY)) && this.minecraft != null) {
			// never crash the game: close the window instead
			failed = true;
			this.minecraft.execute(this::onClose);
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		tooltip = null;
		int fmx = canvas.x(mouseX);
		int fmy = canvas.y(mouseY);
		VoidDrops.Data d = VoidDrops.get();
		canvas.begin(g);
		// the menu's frame around this page (style A or C), with the menu's sidebar
		DemonFrame.draw(g, this.ui, canvas, fmx, fmy, "RNG Drops", "Cards & animations for your rare drops", frameItems(), "rng", this::onClose);
		int[] sb = DemonFrame.searchBox();
		boolean shh = DemonCanvas.over(fmx, fmy, sb[0], sb[1], sb[2], sb[3]);
		Glass.round(g, sb[0], sb[1], sb[2], sb[3], Glass.argb(shh ? 0.10f : 0.07f, 0xFFFFFF));
		g.text(this.ui, Component.literal("⌕ Search features"), sb[0] + 6, sb[1] + 3, Glass.TEXT_DIM, true);
		canvas.hit(sb[0], sb[1], sb[2], sb[3], () -> this.minecraft.gui.setScreen(new VoidMenuScreen(this.parent).still().page("search")));
		// the page itself: its own coordinates, 12 px margin like before
		pageX = DemonFrame.left() - 12;
		pageY = DemonFrame.top() - 32;
		cw = DemonFrame.right() - DemonFrame.left() + 24;
		ch = DemonFrame.bottom() - pageY;
		canvas.pushOffset(g, pageX, pageY);
		int mx = fmx - pageX;
		int my = fmy - pageY;

		// switches, sound volume and how long a card stays - all in one row
		int y = 32;
		int x = 12;
		x = chip(g, mx, my, x, y, "RNG", d.rng, null, () -> d.rng = !d.rng, null) + 6;
		x = chip(g, mx, my, x, y, "Dye", d.dye, null, () -> d.dye = !d.dye, null) + 6;
		x = chip(g, mx, my, x, y, "Trophy", d.trophy, null, () -> d.trophy = !d.trophy, null);
		String time = String.format(Locale.ROOT, "%.1f s", d.seconds);
		int tx = cw - 12;
		tx = canvas.button(g, this.ui, mx, my, tx - 16, y, 16, 16, "+", false, () -> d.seconds = Math.min(10f, d.seconds + 0.5f)) - 16;
		Glass.tile(g, tx - 40, y, tx - 2, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(time), tx - 21, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, tx - 58, y, 16, 16, "−", false, () -> d.seconds = Math.max(2f, d.seconds - 0.5f));
		g.text(this.ui, Component.literal("Time"), tx - 58 - 6 - this.ui.width("Time"), y + 4, Glass.TEXT_DIM, true);

		String vol = Math.round(d.volume * 100) + " %";
		int vx = x + 14 + this.ui.width("Vol");
		g.text(this.ui, Component.literal("Vol"), x + 10, y + 4, Glass.TEXT_DIM, true);
		canvas.button(g, this.ui, mx, my, vx, y, 16, 16, "−", false, () -> {
			// 10 % steps up to 100 %, then 50 % steps up to 500 %
			d.volume = d.volume > 1.01f ? Math.max(1f, Math.round((d.volume - 0.5f) * 10) / 10f) : Math.max(0f, Math.round((d.volume - 0.1f) * 10) / 10f);
			VoidDrops.save();
		});
		Glass.tile(g, vx + 18, y, vx + 58, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(d.volume < 0.01f ? "off" : vol), vx + 38, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, vx + 60, y, 16, 16, "+", false, () -> {
			d.volume = d.volume >= 0.99f ? Math.min(5f, Math.round((d.volume + 0.5f) * 10) / 10f) : Math.min(1f, Math.round((d.volume + 0.1f) * 10) / 10f);
			VoidDrops.save();
		});

		// look per kind of drop: its own animation or the classic card. The whole row folds away for more list room.
		y = 56;
		boolean coll = d.looksCollapsed;
		boolean lh = DemonCanvas.over(mx, my, 12, y, 12 + this.ui.width("Looks ▾") + 2, y + 12);
		g.text(this.ui, Component.literal("Looks " + (coll ? "▸" : "▾")), 12, y + 4, lh ? Glass.TEXT : Glass.TEXT_DIM, true);
		canvas.hit(12, y, 12 + this.ui.width("Looks ▾") + 2, y + 12, () -> {
			d.looksCollapsed = !d.looksCollapsed;
			VoidDrops.save();
		});
		int looksH = coll ? 0 : looks(g, mx, my, d, y);

		// search
		y = 56 + (coll ? 16 : looksH + 4);
		boolean sh = DemonCanvas.over(mx, my, 12, y, cw - 12, y + 18);
		Glass.tile(g, 12, y, cw - 12, y + 18, 1f, sh || searchFocused);
		if (searchFocused) Glass.rim(g, 12, y, cw - 12, y + 18, 0.6f);
		String hint = query.isEmpty() && !searchFocused ? "⌕ Add drop – search item or enchant (e.g. Mirror)"
				: "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = 18 + this.ui.width("⌕ ");
			g.fill(sx - 1, y + 3, sx + this.ui.width(query) + 1, y + 14, Glass.argb(0.45f, Glass.accentRgb()));
		}
		g.text(this.ui, Component.literal(hint), 18, y + 5, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.hit(12, y, cw - 12, y + 18, () -> searchFocused = true);

		boolean wasTidied = tidied;
		tidy(d);
		if (!wasTidied && tidied && !query.isBlank()) runSearch();
		int top = y + 24;
		int bottom = ch - 2;
		if (query.trim().length() >= 2) {
			results(g, mx, my, top, bottom);
		} else {
			int tabsH = tabs(g, mx, my, d, top);
			list(g, mx, my, d, top + tabsH, bottom);
		}
		// on top of everything: the category list, the tab menu and the name box
		if (menuPick != null) categoryMenu(g, mx, my, d);
		if (designFor != null) designMenu(g, mx, my);
		if (tabMenu != null) tabMenu(g, mx, my, d);
		if (nameBox) nameBox(g, mx, my, d);
		canvas.popOffset(g, pageX, pageY);
		canvas.end(g);
		if (tooltip != null) g.setTooltipForNextFrame(this.minecraft.font, tooltip, mouseX, mouseY);
		DropCard.draw(g);
	}

	/** Once the item list is loaded: dyes and trophy fish move to their tabs, every drop gets its category. */
	private void tidy(VoidDrops.Data d) {
		if (tidied || !ItemRepository.filesImported()) return;
		tidied = true;
		boolean changed = false;
		for (VoidDrops.Entry e : new ArrayList<>(d.drops)) {
			if (stack(e.id).isEmpty()) {
				// saved by an older Demon under the computed id: fix it if exactly one item has that id
				List<String> match = new ArrayList<>();
				ItemRepository.getItemsStream().forEach(f -> {
					if (e.id.equals(f.getNeuName()) && ItemRepository.getRepoId(f) != null) match.add(ItemRepository.getRepoId(f));
				});
				if (match.size() == 1 && VoidDrops.find(match.get(0)) == null) {
					e.id = match.get(0);
					changed = true;
				}
			}
			ItemStack s = stack(e.id);
			if (DropCategory.isDye(e.id, s)) {
				d.drops.remove(e);
				d.offDyes.removeIf(x -> x.equalsIgnoreCase(e.id));
				changed = true;
			} else if (DropCategory.isTrophy(e.id)) {
				d.drops.remove(e);
				d.offTrophy.removeIf(x -> x.equalsIgnoreCase(e.id));
				changed = true;
			} else if (e.category == null) {
				DropCategory c = DropCategory.detect(e.id, s);
				e.category = c == null ? "" : c.name();
				changed = true;
			}
		}
		if (changed) VoidDrops.save();
	}

	private List<Entry> dyes() {
		if (dyes != null) return dyes;
		// never build the whole item list every frame while it is still loading (that ate the RAM)
		if (!ItemRepository.filesImported()) return List.of();
		List<Entry> out = new ArrayList<>();
		for (Entry e : index()) if (DropCategory.isDye(e.id, e.stack)) out.add(e);
		out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		dyes = out;
		return out;
	}

	/** Every category as {key, label}: the built-in ones, then yours ("C:" + name). */
	private static List<String[]> cats(VoidDrops.Data d) {
		List<String[]> out = new ArrayList<>();
		for (DropCategory c : DropCategory.values()) out.add(new String[]{c.name(), c.label});
		for (String own : d.customCategories) out.add(new String[]{"C:" + own, own});
		return out;
	}

	/** The name of a category key, or null if the drop still needs one. */
	private static @Nullable String catLabel(VoidDrops.Data d, @Nullable String key) {
		if (key == null || key.isEmpty()) return null;
		DropCategory c = DropCategory.byName(key);
		if (c != null) return c.label;
		if (key.startsWith("C:") && d.customCategories.contains(key.substring(2))) return key.substring(2);
		return null;
	}

	private static int count(VoidDrops.Data d, String key) {
		int n = 0;
		for (VoidDrops.Entry e : d.drops) if (key.equals(e.category)) n++;
		return n;
	}

	/** Right-click targets of your own tabs (rename / delete). */
	private final List<int[]> ownTabRects = new ArrayList<>();
	private final List<String> ownTabKeys = new ArrayList<>();

	/**
	 * All · categories with drops (and all of yours) · Trophy · Dyes · +, in as many rows as they need; returns how
	 * high they are.
	 */
	private int tabs(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int y) {
		int y0 = y;
		ownTabRects.clear();
		ownTabKeys.clear();
		List<String[]> tabs = new ArrayList<>();
		tabs.add(new String[]{"ALL", "All", String.valueOf(d.drops.size())});
		for (String[] c : cats(d)) {
			int n = count(d, c[0]);
			if (n > 0 || c[0].equals(tab) || c[0].startsWith("C:")) tabs.add(new String[]{c[0], c[1], String.valueOf(n)});
		}
		tabs.add(new String[]{"TROPHY", "Trophy", String.valueOf(DropCategory.trophyIds().size())});
		tabs.add(new String[]{"DYES", "Dyes", ItemRepository.filesImported() ? String.valueOf(dyes().size()) : "…"});
		// names and numbers always stay: what doesn't fit in a row goes to the next one
		int pad = 12;
		int x = 12;
		for (String[] t : tabs) {
			boolean on = t[0].equals(tab);
			String label = t[1] + " " + t[2];
			int w = this.ui.width(label) + pad;
			if (x > 12 && x + w > cw - 32) {
				x = 12;
				y += 20;
			}
			boolean hover = DemonCanvas.over(mx, my, x, y, x + w, y + 16);
			g.fill(x, y, x + w, y + 16, Glass.argb(on ? 0.30f : hover ? 0.14f : 0.07f, on ? Glass.accentRgb() : 0xFFFFFF));
			if (on) Glass.rim(g, x, y, x + w, y + 16, 0.6f);
			g.text(this.ui, Component.literal(t[1]), x + pad / 2, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM, true);
			g.text(this.ui, Component.literal(t[2]), x + pad / 2 + this.ui.width(t[1] + " "), y + 4, 0xFF8A8F9C, true);
			String key = t[0];
			canvas.hit(x, y, x + w, y + 16, () -> {
				tab = key;
				scroll = 0;
			});
			if (key.startsWith("C:")) {
				ownTabRects.add(new int[]{x, y, x + w, y + 16});
				ownTabKeys.add(key);
			}
			x += w + 4;
		}
		// + : a new category of your own
		boolean ph = DemonCanvas.over(mx, my, x, y, x + 16, y + 16);
		g.fill(x, y, x + 16, y + 16, Glass.argb(ph ? 0.40f : 0.25f, Glass.accentRgb()));
		Glass.rim(g, x, y, x + 16, y + 16, 0.5f);
		g.centeredText(this.ui, Component.literal("+"), x + 8, y + 4, Glass.TEXT);
		canvas.hit(x, y, x + 16, y + 16, () -> openNameBox(null, null));
		return y - y0 + 22;
	}

	private void list(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int top, int bottom) {
		if (tab.equals("DYES") || tab.equals("TROPHY")) {
			switchList(g, mx, my, d, top, bottom);
			return;
		}
		// rows: a String is a group header, an Entry a drop
		List<Object> rows = new ArrayList<>();
		if (tab.equals("ALL") && !tidied) {
			rows.add("Item list is loading – sorting in a moment…");
			rows.addAll(d.drops);
		} else if (tab.equals("ALL")) {
			List<VoidDrops.Entry> pick = d.drops.stream().filter(e -> catLabel(d, e.category) == null).toList();
			if (!pick.isEmpty()) {
				rows.add("Pick a category (click the chip)");
				rows.addAll(pick);
			}
			for (String[] c : cats(d)) {
				List<VoidDrops.Entry> in = d.drops.stream().filter(e -> c[0].equals(e.category)).toList();
				if (in.isEmpty()) continue;
				rows.add(c[1] + "  " + in.size());
				rows.addAll(in);
			}
		} else {
			rows.addAll(d.drops.stream().filter(e -> tab.equals(e.category)).toList());
		}
		scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - 1)));
		int ry = top;
		for (int i = scroll; i < rows.size(); i++) {
			Object o = rows.get(i);
			if (o instanceof String header) {
				if (ry + 14 > bottom) break;
				g.text(this.ui, Component.literal(header), 14, ry + 3, Glass.TEXT, true);
				g.fill(20 + this.ui.width(header), ry + 7, cw - 12, ry + 8, Glass.argb(0.12f, 0xFFFFFF));
				ry += 15;
				continue;
			}
			if (ry + ROW - 3 > bottom) break;
			dropRow(g, mx, my, (VoidDrops.Entry) o, ry);
			ry += ROW;
		}
		if (d.drops.isEmpty()) {
			g.centeredText(this.ui, Component.literal("No drops yet – search above and add one."), cw / 2, top + 20, Glass.TEXT_DIM);
		}
	}

	private void dropRow(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Entry e, int ry) {
		boolean hover = DemonCanvas.over(mx, my, 12, ry, cw - 12, ry + ROW - 3);
		boolean on = e.enabled;
		Glass.tile(g, 12, ry, cw - 12, ry + ROW - 3, on ? 1f : 0.5f, hover);
		// on / off: an off drop stays in the list but shows no card
		Glass.toggle(g, 17, ry + 6, on, 1f);
		canvas.hit(14, ry + 2, 38, ry + ROW - 5, () -> {
			e.enabled = !e.enabled;
			VoidDrops.save();
		});
		ItemStack s = stack(e.id);
		g.item(s, 42, ry + 2);
		String enchant = DropCard.enchantName(e.id, s);
		String name = enchant != null ? enchant : s.isEmpty() ? DropCard.prettyId(e.id) : DropCard.displayName(s);
		if (hover && !s.isEmpty() && mx > 40) tooltip = s;
		String shownName = DemonCanvas.fit(this.ui, name, cw - 320);
		g.text(this.ui, Component.literal(shownName), 64, ry + 7, on ? Glass.TEXT : 0xFF7D818B, true);
		if (!on) g.text(this.ui, Component.literal("· off"), 68 + this.ui.width(shownName), ry + 7, 0xFF5A5E68, true);
		long now = System.currentTimeMillis();
		// category: click opens a small list to pick from
		String cat = catLabel(VoidDrops.get(), e.category);
		int catX = cw - 226;
		boolean open = menuFor == e;
		boolean cHover = DemonCanvas.over(mx, my, catX, ry + 3, catX + 70, ry + 18);
		float pulse = cat == null ? 0.25f + 0.2f * (float) Math.abs(Math.sin(now / 300.0)) : open || cHover ? 0.22f : 0.10f;
		g.fill(catX, ry + 3, catX + 70, ry + 18, Glass.argb(pulse, cat == null ? Glass.accentRgb() : 0xFFFFFF));
		if (open) Glass.rim(g, catX, ry + 3, catX + 70, ry + 18, 0.7f);
		g.centeredText(this.ui, Component.literal(DemonCanvas.fit(this.ui, cat == null ? "Pick" : cat, 56) + " ▾"), catX + 35, ry + 7, Glass.TEXT);
		canvas.hit(catX, ry + 3, catX + 70, ry + 18, () -> {
			if (open) {
				closeMenu();
				return;
			}
			menuFor = e;
			menuCurrent = e.category;
			menuPick = k -> {
				e.category = k;
				VoidDrops.save();
			};
			menuX = catX;
			menuY = ry + 19;
		});
		DropDesign design = e.design();
		int chipX = cw - 150;
		boolean ch = DemonCanvas.over(mx, my, chipX, ry + 3, chipX + 80, ry + 18);
		g.fill(chipX, ry + 3, chipX + 80, ry + 18, Glass.argb(ch ? 0.5f : 0.32f, design.color(now, 0)));
		g.centeredText(this.ui, Component.literal(design.label + " ›"), chipX + 40, ry + 7, Glass.TEXT);
		// a list of all looks to pick from, like the category list
		canvas.hit(chipX, ry + 3, chipX + 80, ry + 18, () -> {
			boolean wasOpen = designFor == e;
			closeMenu();
			if (wasOpen) return;
			designFor = e;
			designX = chipX;
			designY = ry + 19;
		});
		canvas.button(g, this.ui, mx, my, cw - 64, ry + 3, 22, 15, "▶", false, () -> DropCard.show(s, e.design(), null));
		canvas.button(g, this.ui, mx, my, cw - 38, ry + 3, 22, 15, "✕", false, () -> VoidDrops.remove(e));
	}

	/** The Trophy and Dyes tabs: every trophy fish / frog or dye with its own switch and a test button. */
	private void switchList(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int top, int bottom) {
		boolean dyeTab = tab.equals("DYES");
		List<String> ids = new ArrayList<>();
		if (dyeTab) for (Entry e : dyes()) ids.add(e.id);
		else ids.addAll(DropCategory.trophyIds());
		int visible = (bottom - top) / ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, ids.size() - visible)));
		if (ids.isEmpty()) {
			g.centeredText(this.ui, Component.literal("Item list is still loading…"), cw / 2, top + 20, Glass.TEXT_DIM);
			return;
		}
		for (int i = scroll; i < ids.size() && i < scroll + visible; i++) {
			String id = ids.get(i);
			int ry = top + (i - scroll) * ROW;
			boolean hover = DemonCanvas.over(mx, my, 12, ry, cw - 12, ry + ROW - 3);
			Glass.tile(g, 12, ry, cw - 12, ry + ROW - 3, 1f, hover);
			ItemStack s = stack(id);
			g.item(s, 17, ry + 2);
			if (hover && !s.isEmpty()) tooltip = s;
			String name = s.isEmpty() ? DropCard.prettyId(id) : DropCard.displayName(s);
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, cw - 160)), 40, ry + 7, Glass.TEXT, true);
			boolean on = dyeTab ? VoidDrops.dyeOn(id) : VoidDrops.trophyOn(id);
			Glass.toggle(g, cw - 92, ry + 5, on, 1f);
			canvas.hit(cw - 96, ry + 2, cw - 68, ry + 19, () -> {
				java.util.Set<String> off = dyeTab ? d.offDyes : d.offTrophy;
				if (on) off.add(id);
				else off.removeIf(x -> x.equalsIgnoreCase(id));
				VoidDrops.save();
			});
			canvas.button(g, this.ui, mx, my, cw - 38, ry + 3, 22, 15, "▶", false,
					() -> DropCard.show(s, dyeTab ? DropDesign.DYE : DropDesign.TROPHY, dyeTab ? null : "◆ DIAMOND"));
		}
	}

	// ---- category list, tab menu and name box ----

	/** The drop whose look list is open, and where. */
	private VoidDrops.@Nullable Entry designFor;
	private int designX;
	private int designY;
	private VoidDrops.@Nullable Entry menuFor;
	/** What the open category list sets, and which category is ticked in it. */
	private java.util.function.@Nullable Consumer<String> menuPick;
	private @Nullable String menuCurrent;
	/** Search results: the category each one gets when added (suggested, can be changed first). */
	private final Map<String, String> resultCats = new HashMap<>();
	private int menuX;
	private int menuY;
	private @Nullable String tabMenu;
	private int tabMenuX;
	private int tabMenuY;
	private boolean nameBox;
	private String nameText = "";
	/** Rename this category ("C:" + name), or null for a new one. */
	private @Nullable String nameRename;
	/** Put this drop into the new category once it exists. */
	private java.util.function.@Nullable Consumer<String> namePick;

	private void closeMenu() {
		designFor = null;
		menuFor = null;
		menuCurrentResult = null;
		menuPick = null;
		menuCurrent = null;
	}

	private void openNameBox(@Nullable String rename, java.util.function.@Nullable Consumer<String> forPick) {
		nameBox = true;
		nameRename = rename;
		namePick = forPick;
		nameText = rename == null ? "" : rename.substring(2);
		closeMenu();
		tabMenu = null;
		searchFocused = false;
	}

	/** A click anywhere else closes an open list. */
	private void closer(Runnable close) {
		canvas.hit(-pageX, -pageY, DemonFrame.W, DemonFrame.H, close);
	}

	private void categoryMenu(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d) {
		g.nextStratum();
		java.util.function.Consumer<String> pick = menuPick;
		if (pick == null) return;
		String current = menuCurrent;
		List<String[]> cats = cats(d);
		int w = 112;
		int h = 6 + cats.size() * 13 + 18;
		int x = Math.min(menuX, cw - w - 6);
		int y = menuY + h > ch - 4 ? Math.max(4, menuY - 22 - h) : menuY;
		closer(this::closeMenu);
		Glass.round(g, x + 2, y + 2, x + w + 2, y + h + 2, Glass.argb(0.35f, 0x000000));
		Glass.round(g, x, y, x + w, y + h, Glass.argb(0.97f, 0x232836));
		Glass.rim(g, x, y, x + w, y + h, 0.25f);
		canvas.hit(x, y, x + w, y + h, () -> { });
		for (int i = 0; i < cats.size(); i++) {
			String[] c = cats.get(i);
			int oy = y + 3 + i * 13;
			boolean sel = c[0].equals(current);
			boolean hov = DemonCanvas.over(mx, my, x + 2, oy, x + w - 2, oy + 12);
			if (sel || hov) g.fill(x + 2, oy, x + w - 2, oy + 12, Glass.argb(sel ? 0.25f : 0.10f, sel ? Glass.accentRgb() : 0xFFFFFF));
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, c[1], w - 40)), x + 8, oy + 2, Glass.TEXT, true);
			if (c[0].startsWith("C:")) g.text(this.ui, Component.literal("own"), x + w - 10 - this.ui.width("own") - (sel ? 10 : 0), oy + 2, 0xFF6E7380, true);
			if (sel) g.text(this.ui, Component.literal("✔"), x + w - 12, oy + 2, Glass.accent(), true);
			String key = c[0];
			canvas.hit(x + 2, oy, x + w - 2, oy + 12, () -> {
				pick.accept(key);
				closeMenu();
			});
		}
		int ny = y + 3 + cats.size() * 13 + 2;
		g.fill(x + 4, ny - 1, x + w - 4, ny, Glass.argb(0.15f, 0xFFFFFF));
		boolean nh = DemonCanvas.over(mx, my, x + 2, ny + 1, x + w - 2, ny + 14);
		g.text(this.ui, Component.literal("+ New category…"), x + 8, ny + 4, nh ? Glass.accentLight() : Glass.accent(), true);
		canvas.hit(x + 2, ny + 1, x + w - 2, ny + 14, () -> openNameBox(null, pick));
	}

	/** The looks a drop can have, to pick one (dye and trophy looks are only for dyes and trophy fish / frogs). */
	private void designMenu(GuiGraphicsExtractor g, int mx, int my) {
		g.nextStratum();
		VoidDrops.Entry e = designFor;
		if (e == null) return;
		List<DropDesign> looks = new ArrayList<>();
		for (DropDesign dd : DropDesign.values()) if (dd != DropDesign.DYE && dd != DropDesign.TROPHY) looks.add(dd);
		DropDesign current = e.design();
		int w = 112;
		int h = 6 + looks.size() * 13;
		int x = Math.min(designX, cw - w - 6);
		int y = designY + h > ch - 4 ? Math.max(4, designY - 22 - h) : designY;
		long now = System.currentTimeMillis();
		closer(this::closeMenu);
		Glass.round(g, x + 2, y + 2, x + w + 2, y + h + 2, Glass.argb(0.35f, 0x000000));
		Glass.round(g, x, y, x + w, y + h, Glass.argb(0.97f, 0x232836));
		Glass.rim(g, x, y, x + w, y + h, 0.25f);
		canvas.hit(x, y, x + w, y + h, () -> { });
		for (int i = 0; i < looks.size(); i++) {
			DropDesign dd = looks.get(i);
			int oy = y + 3 + i * 13;
			boolean sel = dd == current;
			boolean hov = DemonCanvas.over(mx, my, x + 2, oy, x + w - 2, oy + 12);
			if (sel || hov) g.fill(x + 2, oy, x + w - 2, oy + 12, Glass.argb(sel ? 0.25f : 0.10f, sel ? Glass.accentRgb() : 0xFFFFFF));
			g.fill(x + 6, oy + 3, x + 12, oy + 9, Glass.argb(1f, dd.color(now, 0)));
			g.text(this.ui, Component.literal(dd.label), x + 16, oy + 2, Glass.TEXT, true);
			if (sel) g.text(this.ui, Component.literal("✔"), x + w - 12, oy + 2, Glass.accent(), true);
			canvas.hit(x + 2, oy, x + w - 2, oy + 12, () -> {
				e.design = dd.name();
				VoidDrops.save();
				closeMenu();
			});
		}
	}

	private void tabMenu(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d) {
		g.nextStratum();
		String key = tabMenu;
		if (key == null || !key.startsWith("C:")) {
			tabMenu = null;
			return;
		}
		int w = 90;
		int x = Math.min(tabMenuX, cw - w - 6);
		int y = tabMenuY;
		closer(() -> tabMenu = null);
		g.fill(x, y, x + w, y + 32, Glass.argb(0.97f, 0x232836));
		Glass.rim(g, x, y, x + w, y + 32, 0.25f);
		canvas.hit(x, y, x + w, y + 32, () -> { });
		boolean rh = DemonCanvas.over(mx, my, x + 2, y + 3, x + w - 2, y + 15);
		if (rh) g.fill(x + 2, y + 3, x + w - 2, y + 15, Glass.argb(0.10f, 0xFFFFFF));
		g.text(this.ui, Component.literal("Rename"), x + 8, y + 5, Glass.TEXT, true);
		canvas.hit(x + 2, y + 3, x + w - 2, y + 15, () -> openNameBox(key, null));
		boolean dh = DemonCanvas.over(mx, my, x + 2, y + 17, x + w - 2, y + 29);
		if (dh) g.fill(x + 2, y + 17, x + w - 2, y + 29, Glass.argb(0.12f, 0xFF5A5A));
		g.text(this.ui, Component.literal("Delete"), x + 8, y + 19, 0xFFFF7A7A, true);
		canvas.hit(x + 2, y + 17, x + w - 2, y + 29, () -> {
			// its drops go back to "Pick", nothing is lost
			d.customCategories.remove(key.substring(2));
			for (VoidDrops.Entry e : d.drops) if (key.equals(e.category)) e.category = "";
			if (tab.equals(key)) tab = "ALL";
			tabMenu = null;
			VoidDrops.save();
		});
	}

	private void nameBox(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d) {
		int w = 220;
		int h = 72;
		int x = (cw - w) / 2;
		int y = 170;
		// a layer of its own, so nothing of the list shows (or takes clicks) through it
		g.nextStratum();
		closer(() -> { });
		Glass.panel(g, x, y, x + w, y + h, 1f);
		g.text(this.ui, Component.literal(nameRename == null ? "New category" : "Rename category").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.TEXT, true);
		Glass.tile(g, x + 8, y + 21, x + w - 8, y + 37, 1f, true);
		Glass.rim(g, x + 8, y + 21, x + w - 8, y + 37, 0.5f);
		String shown = nameText + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(this.ui, Component.literal(shown.isEmpty() ? "_" : shown), x + 13, y + 25, nameText.isEmpty() ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.button(g, this.ui, mx, my, x + 8, y + 45, 98, 20, "Cancel", false, () -> nameBox = false);
		canvas.button(g, this.ui, mx, my, x + w - 106, y + 45, 98, 20, nameRename == null ? "Create" : "Save", true, () -> confirmName(d));
	}

	private void confirmName(VoidDrops.Data d) {
		String name = nameText.trim();
		if (name.isEmpty()) return;
		boolean taken = d.customCategories.stream().anyMatch(n -> n.equalsIgnoreCase(name))
				|| java.util.Arrays.stream(DropCategory.values()).anyMatch(c -> c.label.equalsIgnoreCase(name) || c.name().equalsIgnoreCase(name));
		String renaming = nameRename;
		if (renaming != null) {
			String old = renaming.substring(2);
			if (!old.equalsIgnoreCase(name) && taken) return;
			int idx = d.customCategories.indexOf(old);
			if (idx >= 0) d.customCategories.set(idx, name);
			for (VoidDrops.Entry e : d.drops) if (renaming.equals(e.category)) e.category = "C:" + name;
			if (tab.equals(renaming)) tab = "C:" + name;
		} else {
			if (taken) return;
			d.customCategories.add(name);
			if (namePick != null) namePick.accept("C:" + name);
		}
		nameBox = false;
		namePick = null;
		VoidDrops.save();
	}

	private void results(GuiGraphicsExtractor g, int mx, int my, int top, int bottom) {
		if (results.isEmpty()) {
			g.centeredText(this.ui, Component.literal("Nothing found"), cw / 2, top + 16, Glass.TEXT_DIM);
			return;
		}
		g.text(this.ui, Component.literal(results.size() + (results.size() == 1 ? " result" : " results") + " · Enter adds the first one · Esc = back"),
				12, top, Glass.TEXT_DIM, true);
		top += 12;
		VoidDrops.Data d = VoidDrops.get();
		int rowH = ROW + 3;
		int visible = (bottom - top) / rowH;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, results.size() - visible)));
		for (int i = scroll; i < results.size() && i < scroll + visible; i++) {
			Entry e = results.get(i);
			int ry = top + (i - scroll) * rowH;
			boolean hover = DemonCanvas.over(mx, my, 12, ry, cw - 12, ry + rowH - 3);
			Glass.tile(g, 12, ry, cw - 12, ry + rowH - 3, 1f, hover || i == 0);
			if (i == 0) Glass.rimColor(g, 12, ry, cw - 12, ry + rowH - 3, 0.45f, Glass.accentRgb());
			g.item(e.stack, 17, ry + 3);
			if (hover && mx < cw - 200) tooltip = e.stack;
			boolean dye = DropCategory.isDye(e.id, e.stack);
			boolean trophy = DropCategory.isTrophy(e.id);
			boolean added = d.drops.stream().anyMatch(x -> x.id.equals(e.id));
			// the name in its rarity colour, what it is underneath
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, e.name, cw - 260)), 40, ry + 3, 0xFF000000 | nameColor(e.stack), true);
			String kind = e.book ? "Enchant" : dye ? "Dye" : trophy ? "Trophy fish / frog" : "Item";
			if (added) kind += " · already added";
			g.text(this.ui, Component.literal(kind), 40, ry + 13, Glass.TEXT_DIM, true);
			if (dye || trophy) {
				// dyes and trophy fish have their own tab with a switch for each
				canvas.button(g, this.ui, mx, my, cw - 112, ry + 5, 94, 15, dye ? "Dyes tab ›" : "Trophy tab ›", true, () -> {
					java.util.Set<String> off = dye ? VoidDrops.get().offDyes : VoidDrops.get().offTrophy;
					off.removeIf(x -> x.equalsIgnoreCase(e.id));
					VoidDrops.save();
					tab = dye ? "DYES" : "TROPHY";
					query = "";
					searchFocused = false;
					runSearch();
				});
			} else if (added) {
				g.text(this.ui, Component.literal("✔ added"), cw - 70, ry + 8, Glass.accent(), true);
			} else {
				// suggested category, changeable before adding
				String key = resultCats.computeIfAbsent(e.id, id -> {
					DropCategory c = DropCategory.detect(id, e.stack);
					return c == null ? "" : c.name();
				});
				String label = catLabel(d, key);
				int cx = cw - 184;
				boolean open = menuPick != null && e.id.equals(menuCurrentResult);
				boolean chh = DemonCanvas.over(mx, my, cx, ry + 5, cx + 70, ry + 20);
				Glass.round(g, cx, ry + 5, cx + 70, ry + 20, Glass.argb(label == null ? 0.25f : open || chh ? 0.20f : 0.10f, label == null ? Glass.accentRgb() : 0xFFFFFF));
				g.centeredText(this.ui, Component.literal(DemonCanvas.fit(this.ui, label == null ? "Pick" : label, 56) + " ▾"), cx + 35, ry + 9, Glass.TEXT);
				canvas.hit(cx, ry + 5, cx + 70, ry + 20, () -> {
					menuFor = null;
					menuCurrentResult = e.id;
					menuCurrent = key;
					menuPick = k -> resultCats.put(e.id, k);
					menuX = cx;
					menuY = ry + 21;
				});
				canvas.button(g, this.ui, mx, my, cw - 106, ry + 5, 88, 15, "+ Add", true, () -> addResult(e));
			}
		}
	}

	/** Which search result's category list is open. */
	private @Nullable String menuCurrentResult;

	/** Adds a search result with its (suggested or picked) category. */
	private void addResult(Entry e) {
		if (DropCategory.isDye(e.id, e.stack) || DropCategory.isTrophy(e.id)) return;
		if (VoidDrops.get().drops.stream().anyMatch(x -> x.id.equals(e.id))) return;
		String key = resultCats.get(e.id);
		if (key == null) {
			DropCategory c = DropCategory.detect(e.id, e.stack);
			key = c == null ? "" : c.name();
		}
		VoidDrops.add(e.id, key);
		tab = "ALL";
		query = "";
		searchFocused = false;
		closeMenu();
		runSearch();
	}

	/** The rarity colour of an item's name (the first coloured part of it). */
	private static int nameColor(ItemStack stack) {
		for (Component part : stack.getHoverName().toFlatList()) {
			net.minecraft.network.chat.TextColor c = part.getStyle().getColor();
			if (c != null) return c.getValue();
		}
		return 0xFFFFFF;
	}

	private static String flip(String style) {
		return "CARD".equals(style) ? "ANIMATION" : "CARD";
	}

	/** An item from the item list for the test buttons (a nether star if it isn't loaded yet). */
	private static ItemStack sample(String id) {
		FlexibleItemStack f = ItemRepository.getItemStack(id);
		ItemStack s = f == null ? ItemStack.EMPTY : f.getStackOrEmpty();
		return s.isEmpty() ? new ItemStack(net.minecraft.world.item.Items.NETHER_STAR) : s;
	}

	/** Click a look to switch between its animation and the classic card, ▶ to try it. */
	private int looks(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int y) {
		Object[][] looks = {
				{"Slayer", "Slash", d.slayerStyle, (Runnable) () -> d.slayerStyle = flip(d.slayerStyle),
						(Runnable) () -> DropCard.show(sample("JUDGEMENT_CORE"), DropDesign.SLAYER, null)},
				{"RNG", "Slot reel", d.rngStyle, (Runnable) () -> d.rngStyle = flip(d.rngStyle),
						(Runnable) () -> DropCard.show(sample("SHIMMERING_WOOL"), DropDesign.RNG, null)},
				{"Gold", "Jackpot", d.goldStyle, (Runnable) () -> d.goldStyle = flip(d.goldStyle),
						(Runnable) () -> DropCard.show(sample("ULTIMATE_CHIMERA;1"), DropDesign.GOLD, null)},
				{"Rainbow", "Supernova", d.rainbowStyle, (Runnable) () -> d.rainbowStyle = flip(d.rainbowStyle),
						(Runnable) () -> DropCard.show(sample("MINOS_RELIC"), DropDesign.RAINBOW, null)},
				{"Crimson", "Blood Moon", d.crimsonStyle, (Runnable) () -> d.crimsonStyle = flip(d.crimsonStyle),
						(Runnable) () -> DropCard.show(sample("DARK_CLAYMORE"), DropDesign.CRIMSON, null)},
				{"Dye", "INK".equals(d.dyeStyle) ? "Ink Bloom" : "FLY".equals(d.dyeStyle) ? "Fly-in" : "Splash", d.dyeStyle, (Runnable) () -> d.dyeStyle = nextDye(d.dyeStyle),
						(Runnable) () -> DropCard.show(sampleDye(), DropDesign.DYE, null)},
				{"Trophy", "Jump", d.trophyStyle, (Runnable) () -> d.trophyStyle = flip(d.trophyStyle),
						(Runnable) () -> DropCard.show(sample("GOLDEN_FISH_DIAMOND"), DropDesign.TROPHY, "◆ DIAMOND")},
				// Mining looks (only for drops in the Mining category): Nucleus, Prism and the matching Corpse
				{"Nucleus", "Merge", "ANIMATION", (Runnable) () -> { },
						(Runnable) () -> DropCard.showGroup(DropDesign.NUCLEUS, null, List.of(sample("DIVAN_ALLOY"), sample("JADERALD"), sample("PERFECT_RUBY_GEM")))},
				{"Prism", "Split", "ANIMATION", (Runnable) () -> { },
						(Runnable) () -> DropCard.showGroup(DropDesign.PRISM, null, List.of(sample("DIVAN_ALLOY"), sample("JADERALD"), sample("PERFECT_RUBY_GEM")))},
				{"Corpse", "Matching", "ANIMATION", (Runnable) () -> { },
						(Runnable) () -> DropCard.showGroup(DropDesign.CORPSE, "VANGUARD", List.of(sample("SHATTERED_PENDANT"), sample("SKELETON_KEY")))}};
		int x0 = 18 + this.ui.width("Looks") + 6;
		int cell = (cw - 12 - x0) / 3;
		for (int i = 0; i < looks.length; i++) {
			Object[] l = looks[i];
			int bx = x0 + (i % 3) * cell;
			int by = y + (i / 3) * 19;
			String style = (String) l[2];
			String label = l[0] + ": " + ("CARD".equals(style) ? "Card" : l[1]);
			Runnable flip = (Runnable) l[3];
			canvas.button(g, this.ui, mx, my, bx, by, cell - 22, 16, DemonCanvas.fit(this.ui, label, cell - 28), !"CARD".equals(style), () -> {
				flip.run();
				VoidDrops.save();
			});
			canvas.button(g, this.ui, mx, my, bx + cell - 20, by, 16, 16, "▶", false, (Runnable) l[4]);
		}
		return (looks.length + 2) / 3 * 19;
	}

	/** Dye: Splash → Ink Bloom → Fly-in → Card → Splash. */
	private static String nextDye(String style) {
		return switch (style == null ? "" : style) {
			case "CARD" -> "ANIMATION";
			case "INK" -> "FLY";
			case "FLY" -> "CARD";
			default -> "INK";
		};
	}

	/** A dye for the test button (Celeste if the item list has it). */
	private ItemStack sampleDye() {
		List<Entry> all = dyes();
		for (Entry e : all) if (e.name.toLowerCase(Locale.ROOT).contains("celeste")) return e.stack;
		return all.isEmpty() ? sample("DYE_CELESTE") : all.get(0).stack;
	}

	private int chip(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on, @Nullable DropDesign design, Runnable toggle, @Nullable Runnable nextDesign) {
		int w = 32 + this.ui.width(label) + (design == null ? 0 : this.ui.width(design.label + " ›") + 10);
		Glass.tile(g, x, y, x + w, y + 20, 1f, DemonCanvas.over(mx, my, x, y, x + w, y + 20));
		Glass.toggle(g, x + 6, y + 5, on, 1f);
		g.text(this.ui, Component.literal(label), x + 29, y + 6, Glass.TEXT, true);
		canvas.hit(x, y, x + 29 + this.ui.width(label), y + 20, () -> {
			toggle.run();
			VoidDrops.save();
		});
		if (design != null && nextDesign != null) {
			int dx = x + 33 + this.ui.width(label);
			g.text(this.ui, Component.literal(design.label + " ›"), dx + 2, y + 6, Glass.argb(1f, design.color(System.currentTimeMillis(), 0)), true);
			canvas.hit(dx, y, x + w, y + 20, () -> {
				nextDesign.run();
				VoidDrops.save();
			});
		}
		return x + w;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && !nameBox) {
			// right-click on one of your own tabs: rename / delete
			int x = canvas.x(event.x()) - pageX;
			int y = canvas.y(event.y()) - pageY;
			for (int i = 0; i < ownTabRects.size(); i++) {
				int[] r = ownTabRects.get(i);
				if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
					tabMenu = ownTabKeys.get(i);
					tabMenuX = r[0];
					tabMenuY = r[3] + 2;
					closeMenu();
					return true;
				}
			}
			return false;
		}
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		searchFocused = false;
		boolean hit = canvas.click(event.x(), event.y());
		VoidDrops.save();
		return hit;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		closeMenu();
		tabMenu = null;
		scroll += scrollY < 0 ? 1 : -1;
		if (scroll < 0) scroll = 0;
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!event.isAllowedChatCharacter()) return false;
		if (nameBox) {
			if (nameText.length() < 16) nameText += event.codepointAsString();
			return true;
		}
		if (!searchFocused && Character.isWhitespace(event.codepoint())) return false;
		searchFocused = true;
		if (allSelected) query = "";
		allSelected = false;
		query += event.codepointAsString();
		runSearch();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (nameBox) {
			if (event.key() == GLFW_ESCAPE) nameBox = false;
			else if (event.key() == GLFW_BACKSPACE && !nameText.isEmpty()) nameText = nameText.substring(0, nameText.length() - 1);
			else if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) confirmName(VoidDrops.get());
			return true;
		}
		if (event.key() == GLFW_ESCAPE && (menuPick != null || tabMenu != null || designFor != null)) {
			closeMenu();
			tabMenu = null;
			return true;
		}
		if (event.isConfirmation() && query.trim().length() >= 2 && !results.isEmpty()) {
			// Enter adds the first result
			addResult(results.get(0));
			return true;
		}
		if (event.key() == GLFW_ESCAPE && (searchFocused || !query.isEmpty())) {
			query = "";
			searchFocused = false;
			runSearch();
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
			runSearch();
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
			runSearch();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		VoidDrops.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
