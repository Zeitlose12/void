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
	private static final int W = 460;
	private static final int H = 420;
	private static final int ROW = 24;
	private static final int GLFW_ESCAPE = 256;
	private static final int GLFW_BACKSPACE = 259;
	/** Every item once, with the name you search for (for books: the enchantment). Built on first use. */
	private static @Nullable List<Entry> index;
	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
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
		super(Component.literal("Demon · Drop cards"));
		this.parent = parent;
	}

	@Override
	protected void init() {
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
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		VoidDrops.Data d = VoidDrops.get();
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		g.text(this.ui, DemonFont.bold("✦ Drop cards", DemonFont.pixels(canvas)), 12, 12, Glass.TEXT, true);
		canvas.button(g, this.ui, mx, my, W - 24, 8, 16, 16, "✕", false, this::onClose);

		// switches and time
		int y = 32;
		int x = 12;
		x = chip(g, mx, my, x, y, "RNG", d.rng, null, () -> d.rng = !d.rng, null) + 6;
		x = chip(g, mx, my, x, y, "Dye", d.dye, null, () -> d.dye = !d.dye, null) + 6;
		chip(g, mx, my, x, y, "Trophy", d.trophy, null, () -> d.trophy = !d.trophy, null);
		// sound volume and how long a card stays, in one row under the switches
		y = 58;
		String time = String.format(Locale.ROOT, "%.1f s", d.seconds);
		int tx = W - 12;
		tx = canvas.button(g, this.ui, mx, my, tx - 16, y, 16, 16, "+", false, () -> d.seconds = Math.min(10f, d.seconds + 0.5f)) - 16;
		Glass.tile(g, tx - 40, y, tx - 2, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(time), tx - 21, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, tx - 58, y, 16, 16, "−", false, () -> d.seconds = Math.max(2f, d.seconds - 0.5f));
		g.text(this.ui, Component.literal("Duration"), tx - 58 - 6 - this.ui.width("Duration"), y + 4, Glass.TEXT_DIM, true);

		String vol = Math.round(d.volume * 100) + " %";
		g.text(this.ui, Component.literal("Volume"), 12, y + 4, Glass.TEXT_DIM, true);
		int vx = 18 + this.ui.width("Volume");
		canvas.button(g, this.ui, mx, my, vx, y, 16, 16, "−", false, () -> {
			d.volume = Math.max(0f, Math.round((d.volume - 0.1f) * 10) / 10f);
			VoidDrops.save();
		});
		Glass.tile(g, vx + 18, y, vx + 58, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(d.volume < 0.01f ? "off" : vol), vx + 38, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, vx + 60, y, 16, 16, "+", false, () -> {
			d.volume = Math.min(1f, Math.round((d.volume + 0.1f) * 10) / 10f);
			VoidDrops.save();
		});

		// look per kind of drop: its own animation or the classic card, each with a test button (3 per row)
		y = 82;
		g.text(this.ui, Component.literal("Looks"), 12, y + 4, Glass.TEXT_DIM, true);
		looks(g, mx, my, d, y);

		// search
		y = 142;
		boolean sh = DemonCanvas.over(mx, my, 12, y, W - 12, y + 18);
		Glass.tile(g, 12, y, W - 12, y + 18, 1f, sh || searchFocused);
		if (searchFocused) Glass.rim(g, 12, y, W - 12, y + 18, 0.6f);
		String hint = query.isEmpty() && !searchFocused ? "⌕ Add drop – search item or enchant (e.g. Mirror)"
				: "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = 18 + this.ui.width("⌕ ");
			g.fill(sx - 1, y + 3, sx + this.ui.width(query) + 1, y + 14, Glass.argb(0.45f, 0x5DCAA5));
		}
		g.text(this.ui, Component.literal(hint), 18, y + 5, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.hit(12, y, W - 12, y + 18, () -> searchFocused = true);

		boolean wasTidied = tidied;
		tidy(d);
		if (!wasTidied && tidied && !query.isBlank()) runSearch();
		int top = 166;
		int bottom = H - 10;
		if (query.trim().length() >= 2) {
			results(g, mx, my, top, bottom);
		} else {
			tabs(g, mx, my, d, top);
			list(g, mx, my, d, top + 22, bottom);
		}
		// on top of everything: the category list, the tab menu and the name box
		if (menuFor != null && query.trim().length() < 2) categoryMenu(g, mx, my, d);
		else menuFor = null;
		if (tabMenu != null) tabMenu(g, mx, my, d);
		if (nameBox) nameBox(g, mx, my, d);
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

	/** All · categories with drops (and all of yours) · Trophy · Dyes · +. */
	private void tabs(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int y) {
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
		// shrink the padding (and then drop the numbers) if they don't fit in one row (room for the + too)
		int pad = 14;
		boolean numbers = true;
		while (true) {
			int w = 20;
			for (String[] t : tabs) w += this.ui.width(numbers ? t[1] + " " + t[2] : t[1]) + pad + 4;
			if (w <= W - 20 || (!numbers && pad <= 6)) break;
			if (pad > 8) pad -= 2;
			else if (numbers) {
				numbers = false;
				pad = 14;
			} else pad -= 2;
		}
		int x = 12;
		for (String[] t : tabs) {
			boolean on = t[0].equals(tab);
			String label = numbers ? t[1] + " " + t[2] : t[1];
			int w = this.ui.width(label) + pad;
			if (x + w > W - 32) break;
			boolean hover = DemonCanvas.over(mx, my, x, y, x + w, y + 16);
			g.fill(x, y, x + w, y + 16, Glass.argb(on ? 0.30f : hover ? 0.14f : 0.07f, on ? 0x5DCAA5 : 0xFFFFFF));
			if (on) Glass.rim(g, x, y, x + w, y + 16, 0.6f);
			g.text(this.ui, Component.literal(t[1]), x + pad / 2, y + 4, on ? Glass.TEXT : Glass.TEXT_DIM, true);
			if (numbers) g.text(this.ui, Component.literal(t[2]), x + pad / 2 + this.ui.width(t[1] + " "), y + 4, 0xFF8A8F9C, true);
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
		g.fill(x, y, x + 16, y + 16, Glass.argb(ph ? 0.40f : 0.25f, 0x5DCAA5));
		Glass.rim(g, x, y, x + 16, y + 16, 0.5f);
		g.centeredText(this.ui, Component.literal("+"), x + 8, y + 4, Glass.TEXT);
		canvas.hit(x, y, x + 16, y + 16, () -> openNameBox(null, null));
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
				g.fill(20 + this.ui.width(header), ry + 7, W - 12, ry + 8, Glass.argb(0.12f, 0xFFFFFF));
				ry += 15;
				continue;
			}
			if (ry + ROW - 3 > bottom) break;
			dropRow(g, mx, my, (VoidDrops.Entry) o, ry);
			ry += ROW;
		}
		if (d.drops.isEmpty()) {
			g.centeredText(this.ui, Component.literal("No drops yet – search above and add one."), W / 2, top + 20, Glass.TEXT_DIM);
		}
	}

	private void dropRow(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Entry e, int ry) {
		boolean hover = DemonCanvas.over(mx, my, 12, ry, W - 12, ry + ROW - 3);
		Glass.tile(g, 12, ry, W - 12, ry + ROW - 3, 1f, hover);
		ItemStack s = stack(e.id);
		g.item(s, 17, ry + 2);
		String enchant = DropCard.enchantName(e.id, s);
		String name = enchant != null ? enchant : s.isEmpty() ? DropCard.prettyId(e.id) : DropCard.displayName(s);
		if (hover && !s.isEmpty()) tooltip = s;
		g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, W - 280)), 40, ry + 7, Glass.TEXT, true);
		long now = System.currentTimeMillis();
		// category: click opens a small list to pick from
		String cat = catLabel(VoidDrops.get(), e.category);
		int catX = W - 226;
		boolean open = menuFor == e;
		boolean cHover = DemonCanvas.over(mx, my, catX, ry + 3, catX + 70, ry + 18);
		float pulse = cat == null ? 0.25f + 0.2f * (float) Math.abs(Math.sin(now / 300.0)) : open || cHover ? 0.22f : 0.10f;
		g.fill(catX, ry + 3, catX + 70, ry + 18, Glass.argb(pulse, cat == null ? 0x5DCAA5 : 0xFFFFFF));
		if (open) Glass.rim(g, catX, ry + 3, catX + 70, ry + 18, 0.7f);
		g.centeredText(this.ui, Component.literal(DemonCanvas.fit(this.ui, cat == null ? "Pick" : cat, 56) + " ▾"), catX + 35, ry + 7, Glass.TEXT);
		canvas.hit(catX, ry + 3, catX + 70, ry + 18, () -> {
			menuFor = open ? null : e;
			menuX = catX;
			menuY = ry + 19;
		});
		DropDesign design = e.design();
		int chipX = W - 150;
		boolean ch = DemonCanvas.over(mx, my, chipX, ry + 3, chipX + 80, ry + 18);
		g.fill(chipX, ry + 3, chipX + 80, ry + 18, Glass.argb(ch ? 0.5f : 0.32f, design.color(now, 0)));
		g.centeredText(this.ui, Component.literal(design.label + " ›"), chipX + 40, ry + 7, Glass.TEXT);
		canvas.hit(chipX, ry + 3, chipX + 80, ry + 18, () -> {
			e.design = e.design().nextForDrop().name();
			VoidDrops.save();
		});
		canvas.button(g, this.ui, mx, my, W - 64, ry + 3, 22, 15, "▶", false, () -> DropCard.show(s, e.design(), null));
		canvas.button(g, this.ui, mx, my, W - 38, ry + 3, 22, 15, "✕", false, () -> VoidDrops.remove(e));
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
			g.centeredText(this.ui, Component.literal("Item list is still loading…"), W / 2, top + 20, Glass.TEXT_DIM);
			return;
		}
		for (int i = scroll; i < ids.size() && i < scroll + visible; i++) {
			String id = ids.get(i);
			int ry = top + (i - scroll) * ROW;
			boolean hover = DemonCanvas.over(mx, my, 12, ry, W - 12, ry + ROW - 3);
			Glass.tile(g, 12, ry, W - 12, ry + ROW - 3, 1f, hover);
			ItemStack s = stack(id);
			g.item(s, 17, ry + 2);
			if (hover && !s.isEmpty()) tooltip = s;
			String name = s.isEmpty() ? DropCard.prettyId(id) : DropCard.displayName(s);
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, W - 160)), 40, ry + 7, Glass.TEXT, true);
			boolean on = dyeTab ? VoidDrops.dyeOn(id) : VoidDrops.trophyOn(id);
			Glass.toggle(g, W - 92, ry + 5, on, 1f);
			canvas.hit(W - 96, ry + 2, W - 68, ry + 19, () -> {
				java.util.Set<String> off = dyeTab ? d.offDyes : d.offTrophy;
				if (on) off.add(id);
				else off.removeIf(x -> x.equalsIgnoreCase(id));
				VoidDrops.save();
			});
			canvas.button(g, this.ui, mx, my, W - 38, ry + 3, 22, 15, "▶", false,
					() -> DropCard.show(s, dyeTab ? DropDesign.DYE : DropDesign.TROPHY, dyeTab ? null : "◆ DIAMOND"));
		}
	}

	// ---- category list, tab menu and name box ----

	private VoidDrops.@Nullable Entry menuFor;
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
	private VoidDrops.@Nullable Entry nameFor;

	private void openNameBox(@Nullable String rename, VoidDrops.@Nullable Entry forEntry) {
		nameBox = true;
		nameRename = rename;
		nameFor = forEntry;
		nameText = rename == null ? "" : rename.substring(2);
		menuFor = null;
		tabMenu = null;
		searchFocused = false;
	}

	/** A click anywhere else closes an open list. */
	private void closer(Runnable close) {
		canvas.hit(0, 0, W, H, close);
	}

	private void categoryMenu(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d) {
		VoidDrops.Entry e = menuFor;
		if (e == null) return;
		List<String[]> cats = cats(d);
		int w = 112;
		int h = 6 + cats.size() * 13 + 18;
		int x = Math.min(menuX, W - w - 6);
		int y = menuY + h > H - 4 ? Math.max(4, menuY - 22 - h) : menuY;
		closer(() -> menuFor = null);
		g.fill(x + 2, y + 2, x + w + 2, y + h + 2, Glass.argb(0.35f, 0x000000));
		g.fill(x, y, x + w, y + h, Glass.argb(0.97f, 0x232836));
		Glass.rim(g, x, y, x + w, y + h, 0.25f);
		canvas.hit(x, y, x + w, y + h, () -> { });
		for (int i = 0; i < cats.size(); i++) {
			String[] c = cats.get(i);
			int oy = y + 3 + i * 13;
			boolean sel = c[0].equals(e.category);
			boolean hov = DemonCanvas.over(mx, my, x + 2, oy, x + w - 2, oy + 12);
			if (sel || hov) g.fill(x + 2, oy, x + w - 2, oy + 12, Glass.argb(sel ? 0.25f : 0.10f, sel ? 0x5DCAA5 : 0xFFFFFF));
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, c[1], w - 40)), x + 8, oy + 2, Glass.TEXT, true);
			if (c[0].startsWith("C:")) g.text(this.ui, Component.literal("own"), x + w - 10 - this.ui.width("own") - (sel ? 10 : 0), oy + 2, 0xFF6E7380, true);
			if (sel) g.text(this.ui, Component.literal("✔"), x + w - 12, oy + 2, Glass.ACCENT, true);
			String key = c[0];
			canvas.hit(x + 2, oy, x + w - 2, oy + 12, () -> {
				e.category = key;
				menuFor = null;
				VoidDrops.save();
			});
		}
		int ny = y + 3 + cats.size() * 13 + 2;
		g.fill(x + 4, ny - 1, x + w - 4, ny, Glass.argb(0.15f, 0xFFFFFF));
		boolean nh = DemonCanvas.over(mx, my, x + 2, ny + 1, x + w - 2, ny + 14);
		g.text(this.ui, Component.literal("+ New category…"), x + 8, ny + 4, nh ? 0xFF9FE1CB : Glass.ACCENT, true);
		canvas.hit(x + 2, ny + 1, x + w - 2, ny + 14, () -> openNameBox(null, e));
	}

	private void tabMenu(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d) {
		String key = tabMenu;
		if (key == null || !key.startsWith("C:")) {
			tabMenu = null;
			return;
		}
		int w = 90;
		int x = Math.min(tabMenuX, W - w - 6);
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
		int w = 200;
		int h = 64;
		int x = (W - w) / 2;
		int y = 170;
		closer(() -> { });
		g.fill(0, 0, W, H, Glass.argb(0.35f, 0x000000));
		Glass.panel(g, x, y, x + w, y + h, 1f);
		g.text(this.ui, Component.literal(nameRename == null ? "New category" : "Rename category").withStyle(ChatFormatting.BOLD), x + 8, y + 7, Glass.TEXT, true);
		Glass.tile(g, x + 8, y + 21, x + w - 8, y + 37, 1f, true);
		Glass.rim(g, x + 8, y + 21, x + w - 8, y + 37, 0.5f);
		String shown = nameText + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(this.ui, Component.literal(shown.isEmpty() ? "_" : shown), x + 13, y + 25, nameText.isEmpty() ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.button(g, this.ui, mx, my, x + 8, y + 43, 88, 15, "Cancel", false, () -> nameBox = false);
		canvas.button(g, this.ui, mx, my, x + w - 96, y + 43, 88, 15, nameRename == null ? "Create" : "Save", true, () -> confirmName(d));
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
			if (nameFor != null) nameFor.category = "C:" + name;
		}
		nameBox = false;
		nameFor = null;
		VoidDrops.save();
	}

	private void results(GuiGraphicsExtractor g, int mx, int my, int top, int bottom) {
		if (results.isEmpty()) {
			g.centeredText(this.ui, Component.literal("Nothing found"), W / 2, top + 16, Glass.TEXT_DIM);
			return;
		}
		int visible = (bottom - top) / ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, results.size() - visible)));
		for (int i = scroll; i < results.size() && i < scroll + visible; i++) {
			Entry e = results.get(i);
			int ry = top + (i - scroll) * ROW;
			boolean hover = DemonCanvas.over(mx, my, 12, ry, W - 12, ry + ROW - 3);
			Glass.tile(g, 12, ry, W - 12, ry + ROW - 3, 1f, hover);
			g.item(e.stack, 17, ry + 2);
			if (hover) tooltip = e.stack;
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, e.name, W - 190)), 40, ry + 7, Glass.TEXT, true);
			if (e.book) g.text(this.ui, Component.literal("Enchant"), W - 150, ry + 7, Glass.TEXT_DIM, true);
			boolean dye = DropCategory.isDye(e.id, e.stack);
			boolean trophy = DropCategory.isTrophy(e.id);
			boolean added = VoidDrops.get().drops.stream().anyMatch(x -> x.id.equals(e.id));
			if (dye || trophy) {
				// dyes and trophy fish have their own tab with a switch for each
				canvas.button(g, this.ui, mx, my, W - 110, ry + 3, 94, 15, dye ? "Dyes tab ›" : "Trophy tab ›", true, () -> {
					java.util.Set<String> off = dye ? VoidDrops.get().offDyes : VoidDrops.get().offTrophy;
					off.removeIf(x -> x.equalsIgnoreCase(e.id));
					VoidDrops.save();
					tab = dye ? "DYES" : "TROPHY";
					query = "";
					searchFocused = false;
					runSearch();
				});
			} else if (added) {
				g.text(this.ui, Component.literal("✔ added"), W - 64, ry + 7, Glass.ACCENT, true);
			} else {
				canvas.button(g, this.ui, mx, my, W - 90, ry + 3, 74, 15, "+ Add", true, () -> {
					DropCategory c = DropCategory.detect(e.id, e.stack);
					VoidDrops.add(e.id, c == null ? "" : c.name());
					tab = "ALL";
					query = "";
					searchFocused = false;
					runSearch();
				});
			}
		}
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
	private void looks(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int y) {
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
				{"Dye", "INK".equals(d.dyeStyle) ? "Ink Bloom" : "Splash", d.dyeStyle, (Runnable) () -> d.dyeStyle = nextDye(d.dyeStyle),
						(Runnable) () -> DropCard.show(sampleDye(), DropDesign.DYE, null)},
				{"Trophy", "Jump", d.trophyStyle, (Runnable) () -> d.trophyStyle = flip(d.trophyStyle),
						(Runnable) () -> DropCard.show(sample("GOLDEN_FISH_DIAMOND"), DropDesign.TROPHY, "◆ DIAMOND")}};
		int x0 = 18 + this.ui.width("Looks") + 6;
		int cell = (W - 12 - x0) / 3;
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
	}

	/** Dye: Splash → Ink Bloom → Card → Splash. */
	private static String nextDye(String style) {
		return "CARD".equals(style) ? "ANIMATION" : "INK".equals(style) ? "CARD" : "INK";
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
		if (event.button() == 1 && !nameBox) {
			// right-click on one of your own tabs: rename / delete
			int x = canvas.x(event.x());
			int y = canvas.y(event.y());
			for (int i = 0; i < ownTabRects.size(); i++) {
				int[] r = ownTabRects.get(i);
				if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
					tabMenu = ownTabKeys.get(i);
					tabMenuX = r[0];
					tabMenuY = r[3] + 2;
					menuFor = null;
					return true;
				}
			}
			return false;
		}
		if (event.button() != 0) return false;
		searchFocused = false;
		boolean hit = canvas.click(event.x(), event.y());
		VoidDrops.save();
		return hit;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		menuFor = null;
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
			else if (event.key() == 257 || event.key() == 335) confirmName(VoidDrops.get());
			return true;
		}
		if (event.key() == GLFW_ESCAPE && (menuFor != null || tabMenu != null)) {
			menuFor = null;
			tabMenu = null;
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
