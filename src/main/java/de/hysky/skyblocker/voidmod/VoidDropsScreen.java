package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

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
	private static final int H = 350;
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

	private record Entry(String id, ItemStack stack, String name, String search, boolean book) {}

	public VoidDropsScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Drop-Karten"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		canvas.layout(this.width, this.height);
	}

	private static List<Entry> index() {
		if (index != null) return index;
		boolean ready = ItemRepository.filesImported();
		List<Entry> out = new ArrayList<>();
		ItemRepository.getItemsStream().forEach(f -> {
			ItemStack s = f.getStackOrEmpty();
			if (s.isEmpty()) return;
			String id = f.getNeuName();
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
		return stacks.computeIfAbsent(id, k -> {
			FlexibleItemStack s = ItemRepository.getItemStack(k);
			return s == null ? ItemStack.EMPTY : s.getStackOrEmpty();
		});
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
		g.text(this.ui, DemonFont.bold("✦ Drop-Karten", DemonFont.pixels(canvas)), 12, 12, Glass.TEXT, true);
		canvas.button(g, this.ui, mx, my, W - 24, 8, 16, 16, "✕", false, this::onClose);

		// switches and time
		int y = 32;
		int x = 12;
		x = chip(g, mx, my, x, y, "RNG", d.rng, null, () -> d.rng = !d.rng, null) + 6;
		x = chip(g, mx, my, x, y, "Dye", d.dye, DropDesign.byName(d.dyeDesign, DropDesign.DYE), () -> d.dye = !d.dye,
				() -> d.dyeDesign = DropDesign.byName(d.dyeDesign, DropDesign.DYE).next().name()) + 6;
		chip(g, mx, my, x, y, "Trophy", d.trophy, DropDesign.byName(d.trophyDesign, DropDesign.TROPHY), () -> d.trophy = !d.trophy,
				() -> d.trophyDesign = DropDesign.byName(d.trophyDesign, DropDesign.TROPHY).next().name());
		// sound volume and how long a card stays, in one row under the switches
		y = 58;
		String time = String.format(Locale.GERMAN, "%.1f s", d.seconds);
		int tx = W - 12;
		tx = canvas.button(g, this.ui, mx, my, tx - 16, y, 16, 16, "+", false, () -> d.seconds = Math.min(10f, d.seconds + 0.5f)) - 16;
		Glass.tile(g, tx - 40, y, tx - 2, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(time), tx - 21, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, tx - 58, y, 16, 16, "−", false, () -> d.seconds = Math.max(2f, d.seconds - 0.5f));
		g.text(this.ui, Component.literal("Anzeigedauer"), tx - 58 - 6 - this.ui.width("Anzeigedauer"), y + 4, Glass.TEXT_DIM, true);

		String vol = Math.round(d.volume * 100) + " %";
		g.text(this.ui, Component.literal("Lautstärke"), 12, y + 4, Glass.TEXT_DIM, true);
		int vx = 18 + this.ui.width("Lautstärke");
		canvas.button(g, this.ui, mx, my, vx, y, 16, 16, "−", false, () -> {
			d.volume = Math.max(0f, Math.round((d.volume - 0.1f) * 10) / 10f);
			VoidDrops.save();
		});
		Glass.tile(g, vx + 18, y, vx + 58, y + 16, 1f, false);
		g.centeredText(this.ui, Component.literal(d.volume < 0.01f ? "aus" : vol), vx + 38, y + 4, Glass.TEXT);
		canvas.button(g, this.ui, mx, my, vx + 60, y, 16, 16, "+", false, () -> {
			d.volume = Math.min(1f, Math.round((d.volume + 0.1f) * 10) / 10f);
			VoidDrops.save();
		});

		// look per kind of drop: its own animation or the classic card, each with a test button
		y = 82;
		g.text(this.ui, Component.literal("Animation"), 12, y + 4, Glass.TEXT_DIM, true);
		int ax = 18 + this.ui.width("Animation");
		ax = styleButton(g, mx, my, ax, y, "Slayer", "Hieb", d.slayerStyle, () -> d.slayerStyle = flip(d.slayerStyle),
				() -> DropCard.show(sample("JUDGEMENT_CORE"), DropDesign.SLAYER, null));
		ax = styleButton(g, mx, my, ax, y, "RNG", "Glücksrad", d.rngStyle, () -> d.rngStyle = flip(d.rngStyle),
				() -> DropCard.show(sample("ULTIMATE_CHIMERA;5"), DropDesign.RNG, null));
		styleButton(g, mx, my, ax, y, "Trophy", "Sprung", d.trophyStyle, () -> d.trophyStyle = flip(d.trophyStyle),
				() -> DropCard.show(sample("GOLDEN_FISH_DIAMOND"), DropDesign.TROPHY, "◆ DIAMOND"));

		// search
		y = 106;
		boolean sh = DemonCanvas.over(mx, my, 12, y, W - 12, y + 18);
		Glass.tile(g, 12, y, W - 12, y + 18, 1f, sh || searchFocused);
		if (searchFocused) Glass.rim(g, 12, y, W - 12, y + 18, 0.6f);
		String hint = query.isEmpty() && !searchFocused ? "⌕ Drop hinzufügen – Item oder Enchant suchen (z. B. Mirror)"
				: "⌕ " + query + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		if (allSelected) {
			int sx = 18 + this.ui.width("⌕ ");
			g.fill(sx - 1, y + 3, sx + this.ui.width(query) + 1, y + 14, Glass.argb(0.45f, 0x5DCAA5));
		}
		g.text(this.ui, Component.literal(hint), 18, y + 5, query.isEmpty() && !searchFocused ? Glass.TEXT_DIM : Glass.TEXT, true);
		canvas.hit(12, y, W - 12, y + 18, () -> searchFocused = true);

		int top = 134;
		int bottom = H - 10;
		if (query.trim().length() >= 2) results(g, mx, my, top, bottom);
		else list(g, mx, my, d, top, bottom);
		canvas.end(g);
		if (tooltip != null) g.setTooltipForNextFrame(this.minecraft.font, tooltip, mouseX, mouseY);
		DropCard.draw(g);
	}

	private void list(GuiGraphicsExtractor g, int mx, int my, VoidDrops.Data d, int top, int bottom) {
		g.text(this.ui, Component.literal("Deine Drops (" + d.drops.size() + ")"), 12, top, Glass.TEXT_DIM, true);
		top += 12;
		int visible = (bottom - top) / ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, d.drops.size() - visible)));
		for (int i = scroll; i < d.drops.size() && i < scroll + visible; i++) {
			VoidDrops.Entry e = d.drops.get(i);
			int ry = top + (i - scroll) * ROW;
			boolean hover = DemonCanvas.over(mx, my, 12, ry, W - 12, ry + ROW - 3);
			Glass.tile(g, 12, ry, W - 12, ry + ROW - 3, 1f, hover);
			ItemStack s = stack(e.id);
			g.item(s, 17, ry + 2);
			String enchant = DropCard.enchantName(e.id, s);
			String name = enchant != null ? enchant : s.isEmpty() ? DropCard.prettyId(e.id) : DropCard.displayName(s);
			if (hover && !s.isEmpty()) tooltip = s;
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, W - 200)), 40, ry + 7, Glass.TEXT, true);
			DropDesign design = e.design();
			int chipX = W - 150;
			boolean ch = DemonCanvas.over(mx, my, chipX, ry + 3, chipX + 80, ry + 18);
			g.fill(chipX, ry + 3, chipX + 80, ry + 18, Glass.argb(ch ? 0.5f : 0.32f, design.color(System.currentTimeMillis(), 0)));
			g.centeredText(this.ui, Component.literal(design.label + " ›"), chipX + 40, ry + 7, Glass.TEXT);
			canvas.hit(chipX, ry + 3, chipX + 80, ry + 18, () -> {
				e.design = e.design().next().name();
				VoidDrops.save();
			});
			canvas.button(g, this.ui, mx, my, W - 64, ry + 3, 22, 15, "▶", false, () -> DropCard.show(s, e.design(), null));
			canvas.button(g, this.ui, mx, my, W - 38, ry + 3, 22, 15, "✕", false, () -> VoidDrops.remove(e));
		}
		if (d.drops.isEmpty()) {
			g.centeredText(this.ui, Component.literal("Noch keine Drops – oben suchen und hinzufügen."), W / 2, top + 20, Glass.TEXT_DIM);
		}
	}

	private void results(GuiGraphicsExtractor g, int mx, int my, int top, int bottom) {
		if (results.isEmpty()) {
			g.centeredText(this.ui, Component.literal("Nichts gefunden"), W / 2, top + 16, Glass.TEXT_DIM);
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
			boolean added = VoidDrops.get().drops.stream().anyMatch(x -> x.id.equals(e.id));
			if (added) {
				g.text(this.ui, Component.literal("✔ drin"), W - 64, ry + 7, Glass.ACCENT, true);
			} else {
				canvas.button(g, this.ui, mx, my, W - 90, ry + 3, 74, 15, "+ hinzufügen", true, () -> {
					VoidDrops.add(e.id);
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

	/** "Slayer: Hieb ▶" – click the name to switch between the animation and the card, ▶ to try it. */
	private int styleButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, String kind, String anim, String style, Runnable flip, Runnable test) {
		String label = kind + ": " + ("CARD".equals(style) ? "Karte" : anim);
		int w = this.ui.width(label) + 12;
		canvas.button(g, this.ui, mx, my, x, y, w, 16, label, !"CARD".equals(style), () -> {
			flip.run();
			VoidDrops.save();
		});
		canvas.button(g, this.ui, mx, my, x + w + 2, y, 16, 16, "▶", false, test);
		return x + w + 24;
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
		if (event.button() != 0) return false;
		searchFocused = false;
		boolean hit = canvas.click(event.x(), event.y());
		VoidDrops.save();
		return hit;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll += scrollY < 0 ? 1 : -1;
		if (scroll < 0) scroll = 0;
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!event.isAllowedChatCharacter()) return false;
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
