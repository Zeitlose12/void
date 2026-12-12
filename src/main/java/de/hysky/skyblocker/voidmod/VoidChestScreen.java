package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * Demon's look for every Bazaar and Auction House menu. Hypixel's chest stays the real menu underneath: Demon
 * only reads its items and shows them in a clearer order, and every click goes to exactly the Hypixel slot it
 * came from (the invisible vanilla chest never gets a click). Two layouts:
 * <ul>
 * <li>Browser (menus with a category column: AH browser, Bazaar categories): categories and actions on the
 * left, search and sort/filter chips on top, items left to right with their price, pages at the bottom.</li>
 * <li>Choices (everything else: Bazaar sub pages, an item's page, how many / which price, confirm, the AH start
 * page): Hypixel's items as tiles - big tiles with their key info when there are few, a grid when there are many.</li>
 * </ul>
 * "Sell Instantly", "Sell Inventory Now" and "Sell Sacks Now" need a second click (a local safety net only).
 */
public class VoidChestScreen extends AbstractContainerScreen<ChestMenu> {
	private static final int W = 470;
	private static final int H = 300;
	private static final int SIDE = 124;
	private static final int TILE_H = 24;
	private static final int ARM_MS = 3000;
	private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\)");
	private static final Pattern PAGE_LORE = Pattern.compile("page (\\d+)", Pattern.CASE_INSENSITIVE);
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	/** Demon's clean font, sized for this window. */
	private Font ui = Minecraft.getInstance().font;
	private boolean failed;
	private boolean showingLast;
	private @Nullable ItemStack hovered;
	private int scroll;
	/** Left (0) or right (1) mouse button of the click being handled. */
	private int pendingButton;
	/** A sell button waiting for its second click. */
	private int armedSlot = -1;
	private long armedAt;

	/** The items of the last Demon chest window, shown while Hypixel's next menu is still empty (no flicker). */
	private static ItemStack @Nullable [] lastItems;
	private static int lastRows;
	private final long openedAt = System.currentTimeMillis();
	/** "Bazaar" or "Auction" - which of the two the Demon windows you are clicking through belong to. */
	private static String kind = "";

	public VoidChestScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		String t = title.getString().toLowerCase(Locale.ENGLISH);
		if (t.contains("bazaar")) kind = "Bazaar";
		else if (t.contains("auction")) kind = "Auction";
		// Hypixel swaps menus on every click: no pop-in when one Demon window follows another
		if (Minecraft.getInstance().gui.screen() instanceof VoidChestScreen) canvas.noAnimation();
	}

	/** Bazaar and Auction House menus that get Demon's layout (and any menu opened from one of them). */
	public static boolean wants(String titleLowercase) {
		if (!VoidGlassScreens.ENABLED || !VoidSettings.get().voidLayout) return false;
		// menus where you pick an item from your own inventory stay Hypixel's (Demon hides the inventory)
		if (titleLowercase.contains("create") || titleLowercase.contains("auction duration")) return false;
		if (titleLowercase.contains("bazaar") || titleLowercase.equals("auctions browser") || titleLowercase.startsWith("auctions: ")
				|| titleLowercase.endsWith("auction house") || titleLowercase.equals("manage auctions") || titleLowercase.startsWith("your bids")) {
			return true;
		}
		// a menu opened by a click in a Demon window (Bazaar sub pages, item pages, amount, price, confirm…)
		return Minecraft.getInstance().gui.screen() instanceof VoidChestScreen;
	}

	/** The title the search uses to know where you search: Bazaar sub pages count as Bazaar. */
	public static String searchContext(net.minecraft.client.gui.screens.Screen screen) {
		String t = screen.getTitle().getString();
		return screen instanceof VoidChestScreen ? kind + " " + t : t;
	}

	@Override
	protected void init() {
		super.init();
		canvas.layout(this.width, this.height);
		ui = DemonFont.get(DemonFont.pixels(canvas));
	}

	// ---- reading Hypixel's menu --------------------------------------------------------------------------

	private int rows() {
		return this.menu.getRowCount();
	}

	private ItemStack item(int slot) {
		if (showingLast && lastItems != null && slot < lastItems.length) return lastItems[slot];
		return this.menu.getSlot(slot).getItem();
	}

	/** True while Hypixel hasn't sent this menu's items yet and the previous window's items are shown instead. */
	private boolean waiting() {
		if (lastItems == null || lastRows != rows() || System.currentTimeMillis() - openedAt > 1500) return false;
		for (int i = 0; i < rows() * 9; i++) {
			if (!this.menu.getSlot(i).getItem().isEmpty()) return false;
		}
		return true;
	}

	private void remember() {
		int n = rows() * 9;
		ItemStack[] copy = new ItemStack[n];
		for (int i = 0; i < n; i++) copy[i] = this.menu.getSlot(i).getItem();
		lastItems = copy;
		lastRows = rows();
	}

	/** Glass panes and air are only decoration in Hypixel menus. */
	private static boolean empty(ItemStack stack) {
		return stack.isEmpty() || stack.is(Items.STAINED_GLASS_PANE.black()) || stack.is(Items.STAINED_GLASS_PANE.gray())
				|| stack.is(Items.STAINED_GLASS_PANE.lightGray()) || stack.is(Items.GLASS_PANE) || stack.getHoverName().getString().isBlank();
	}

	private static String name(ItemStack stack) {
		return stack.getHoverName().getString().trim().toLowerCase(Locale.ENGLISH);
	}

	private static boolean isSearch(String n) {
		return n.equals("search") || n.startsWith("search ") || n.endsWith(" search");
	}

	private static boolean isNext(String n) {
		return n.equals("next page") || n.equals("next");
	}

	private static boolean isPrev(String n) {
		return n.equals("previous page") || n.equals("prev page") || n.equals("previous");
	}

	/** Sort and filter buttons that cycle through a list in their lore. */
	private static boolean isChip(String n) {
		return n.equals("sort") || n.contains("filter") || n.equals("item tier") || n.equals("rarity");
	}

	/** Buttons that belong in the side or bottom bar, wherever Hypixel put them. */
	private static boolean isAction(String n) {
		return n.equals("go back") || n.equals("close") || n.equals("price history") || n.startsWith("manage ") || n.startsWith("sell inventory")
				|| n.startsWith("sell sacks") || n.contains("settings") || n.equals("view bids") || n.equals("bazaar history") || n.equals("reset settings");
	}

	/** Sell buttons that need a second click. */
	private static boolean needsConfirm(String n) {
		return n.startsWith("sell instantly") || n.startsWith("sell inventory") || n.startsWith("sell sacks") || n.equals("sell all");
	}

	private static java.lang.reflect.@Nullable Field lightConfig;
	private static boolean lightChecked;

	/** Is Light installed with its "Lock Sell Sacks Now" on? (Light blocks that click itself; this only shows it.) */
	private static boolean lightLocksSacks() {
		try {
			if (!lightChecked) {
				lightChecked = true;
				lightConfig = Class.forName("com.skymaxx.tiki.TikiGambleClient").getField("config");
			}
			if (lightConfig == null) return false;
			Object cfg = lightConfig.get(null);
			return cfg != null && cfg.getClass().getField("lockBazaarSellSacks").getBoolean(cfg);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError _) {
			return false;
		}
	}

	/** One frame's sorting of Hypixel's slots. */
	private final class Layout {
		final List<Integer> categories = new ArrayList<>();
		final List<Integer> content = new ArrayList<>();
		final List<Integer> actions = new ArrayList<>();
		final List<Integer> chips = new ArrayList<>();
		int search = -1;
		int next = -1;
		int prev = -1;

		Layout() {
			int n = rows() * 9;
			int lastRow = (rows() - 1) * 9;
			List<Integer> column = new ArrayList<>();
			for (int s = 0; s < n; s++) {
				if (s % 9 == 0 && rows() >= 4 && !empty(item(s)) && !isAction(name(item(s))) && !isNext(name(item(s))) && !isPrev(name(item(s)))) column.add(s);
			}
			boolean browser = column.size() >= 3;
			if (browser) categories.addAll(column);
			for (int s = 0; s < n; s++) {
				ItemStack st = item(s);
				if (empty(st) || categories.contains(s)) continue;
				String nm = name(st);
				if (isSearch(nm)) search = s;
				else if (isNext(nm)) next = s;
				else if (isPrev(nm)) prev = s;
				else if (isChip(nm)) chips.add(s);
				else if (isAction(nm) || (rows() >= 3 && s >= lastRow)) actions.add(s);
				else content.add(s);
			}
		}

		boolean browser() {
			return !categories.isEmpty();
		}
	}

	// ---- drawing ------------------------------------------------------------------------------------------

	@Override
	public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (failed) return;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY))) {
			// never crash the game: show Hypixel's normal menu instead
			failed = true;
			if (this.minecraft != null) this.minecraft.execute(this::classic);
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		showingLast = waiting();
		if (!showingLast) remember();
		if (armedSlot >= 0 && System.currentTimeMillis() - armedAt > ARM_MS) armedSlot = -1;
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		hovered = null;
		Layout l = new Layout();
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		if (l.browser()) browser(g, mx, my, l);
		else choices(g, mx, my, l);
		canvas.end(g);
		if (hovered != null) g.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
	}

	private float px() {
		return DemonFont.pixels(canvas);
	}

	/** Title and the two buttons on the right of the title bar. */
	private void titleBar(GuiGraphicsExtractor g, int mx, int my, int x, int maxW) {
		int close = W - 24;
		canvas.button(g, ui, mx, my, close, 8, 16, 16, "✕", false, this::onClose);
		int classicW = ui.width("⇄ Klassisch") + 14;
		canvas.button(g, ui, mx, my, close - 4 - classicW, 8, classicW, 16, "⇄ Klassisch", false, this::classic);
		String t = this.title.getString().replace("➜", "›");
		g.text(ui, DemonFont.bold(DemonCanvas.fit(ui, t, Math.min(maxW, close - 12 - classicW - x)), px()), x, 12, Glass.TEXT, false);
	}

	// ---- browser layout -------------------------------------------------------------------------------

	private void browser(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		g.fill(1, 1, SIDE, H - 1, Glass.argb(0.04f, 0xFFFFFF));
		Glass.line(g, SIDE, 1, SIDE + 1, H - 1);
		g.text(ui, DemonFont.bold(DemonCanvas.fit(ui, this.title.getString().replace("➜", "›"), SIDE - 18), px()), 10, 12, Glass.TEXT, false);
		int close = W - 24;
		canvas.button(g, ui, mx, my, close, 8, 16, 16, "✕", false, this::onClose);
		int classicW = ui.width("⇄ Klassisch") + 14;
		canvas.button(g, ui, mx, my, close - 4 - classicW, 8, classicW, 16, "⇄ Klassisch", false, this::classic);

		// categories, then the other buttons, on the left
		int cy = 30;
		for (int s : l.categories) cy = sideRow(g, mx, my, s, cy, item(s).hasFoil());
		if (!l.actions.isEmpty()) {
			cy += 4;
			Glass.line(g, 8, cy, SIDE - 8, cy + 1);
			cy += 6;
			for (int s : l.actions) {
				if (cy + 18 > H - 6) break;
				cy = sideRow(g, mx, my, s, cy, false);
			}
		}

		int x0 = SIDE + 10;
		int x1 = W - 10;
		int top = 30;
		// search: one click opens Hypixel's search (shown as Demon's search window)
		if (l.search >= 0) {
			boolean h = DemonCanvas.over(mx, my, x0, top, x1, top + 18);
			Glass.tile(g, x0, top, x1, top + 18, 1f, h);
			g.text(ui, Component.literal("⌕ Suchen"), x0 + 8, top + 5, Glass.TEXT_DIM, false);
			int slot = l.search;
			canvas.hit(x0, top, x1, top + 18, () -> click(slot, 0));
			top += 24;
		}
		// sort and filters: left click = next choice, right click = previous (like Hypixel)
		if (!l.chips.isEmpty()) {
			int cx = x0;
			for (int s : l.chips) {
				String label = chipLabel(item(s));
				int w = Math.min(x1 - cx, ui.width(label) + 16);
				if (w < 30) break;
				boolean h = DemonCanvas.over(mx, my, cx, top, cx + w, top + 16);
				g.fill(cx, top, cx + w, top + 16, Glass.argb(h ? 0.24f : 0.16f, 0x5DCAA5));
				g.text(ui, Component.literal(DemonCanvas.fit(ui, label, w - 12)), cx + 8, top + 4, 0xFF9FE1CB, false);
				if (h) hovered = item(s);
				int slot = s;
				canvas.hit(cx, top, cx + w, top + 16, () -> click(slot, pendingButton));
				cx += w + 5;
			}
			top += 22;
		}

		// items left to right, three per row
		int bottom = H - 30;
		int cols = 3;
		int colW = (x1 - x0 - (cols - 1) * 5) / cols;
		int rowsVisible = Math.max(1, (bottom - top) / (TILE_H + 4));
		int totalRows = (l.content.size() + cols - 1) / cols;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalRows - rowsVisible)));
		canvas.scissor(g, x0 - 2, top, x1 + 2, bottom);
		for (int i = scroll * cols; i < l.content.size(); i++) {
			int r = i / cols - scroll;
			if (r >= rowsVisible + 1) break;
			int tx = x0 + (i % cols) * (colW + 5);
			int ty = top + r * (TILE_H + 4);
			itemTile(g, mx, my, l.content.get(i), tx, ty, colW, TILE_H, ty + TILE_H <= bottom);
		}
		canvas.unscissor(g);
		if (l.content.isEmpty()) g.centeredText(ui, Component.literal(showingLast ? "lädt …" : "Keine Einträge"), (x0 + x1) / 2, top + 30, Glass.TEXT_DIM);
		pager(g, mx, my, l, (x0 + x1) / 2, H - 24);
	}

	private int sideRow(GuiGraphicsExtractor g, int mx, int my, int slot, int y, boolean active) {
		ItemStack st = item(slot);
		String n = name(st);
		boolean armed = armedSlot == slot;
		boolean locked = n.startsWith("sell sacks") && lightLocksSacks();
		boolean h = DemonCanvas.over(mx, my, 6, y, SIDE - 6, y + 18);
		if (armed) g.fill(6, y, SIDE - 6, y + 18, Glass.argb(0.35f, 0xE24B4A));
		else if (active) {
			g.fill(6, y, SIDE - 6, y + 18, Glass.argb(0.14f, 0x5DCAA5));
			g.fill(6, y, 7, y + 18, Glass.ACCENT);
		} else if (h) g.fill(6, y, SIDE - 6, y + 18, Glass.argb(0.06f, 0xFFFFFF));
		g.pose().pushMatrix();
		g.pose().translate(10, y + 2);
		g.pose().scale(0.875f, 0.875f);
		g.item(st, 0, 0);
		g.pose().popMatrix();
		String label = armed ? "Nochmal klicken" : locked ? "Gesperrt (Light)" : st.getHoverName().getString();
		int color = armed ? 0xFFF7C1C1 : locked ? 0xFFF09595 : active ? 0xFF9FE1CB : h ? Glass.TEXT : Glass.TEXT_DIM;
		g.text(ui, Component.literal(DemonCanvas.fit(ui, label, SIDE - 40)), 28, y + 5, color, false);
		if (h) hovered = st;
		canvas.hit(6, y, SIDE - 6, y + 18, () -> press(slot));
		return y + 20;
	}

	/** "Sort: Lowest Price" from a sort/filter button: its name and the choice marked with ▶ in the lore. */
	private static String chipLabel(ItemStack stack) {
		String n = stack.getHoverName().getString();
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore != null) {
			for (Component line : lore.lines()) {
				String s = line.getString().trim();
				if (s.startsWith("▶") || s.startsWith("➤") || s.startsWith("»")) return n + ": " + s.substring(1).trim();
			}
		}
		return n;
	}

	private void itemTile(GuiGraphicsExtractor g, int mx, int my, int slot, int x, int y, int w, int h, boolean clickable) {
		ItemStack st = item(slot);
		boolean hover = clickable && DemonCanvas.over(mx, my, x, y, x + w, y + h);
		Glass.tile(g, x, y, x + w, y + h, 1f, hover);
		g.fill(x + 3, y + 3, x + 21, y + 21, Glass.argb(0.3f, 0x000000));
		g.item(st, x + 4, y + 4);
		g.itemDecorations(this.font, st, x + 4, y + 4);
		String price = priceLine(st);
		g.text(ui, clip(st.getHoverName(), w - 30), x + 25, price.isEmpty() ? y + 8 : y + 3, -1, false);
		if (!price.isEmpty()) g.text(ui, Component.literal(DemonCanvas.fit(ui, price, w - 30)), x + 25, y + 13, Glass.GOLD, false);
		if (hover) hovered = st;
		if (clickable) canvas.hit(x, y, x + w, y + h, () -> press(slot));
	}

	private void pager(GuiGraphicsExtractor g, int mx, int my, Layout l, int cx, int y) {
		String page = pageText(l);
		if (l.prev < 0 && l.next < 0 && page.isEmpty()) return;
		int tw = ui.width(page);
		g.centeredText(ui, Component.literal(page), cx, y + 5, Glass.TEXT_DIM);
		int pw = ui.width("‹ Zurück") + 14;
		int nw = ui.width("Weiter ›") + 14;
		if (l.prev >= 0) {
			int slot = l.prev;
			canvas.button(g, ui, mx, my, cx - tw / 2 - 10 - pw, y, pw, 16, "‹ Zurück", false, () -> click(slot, 0));
		}
		if (l.next >= 0) {
			int slot = l.next;
			canvas.button(g, ui, mx, my, cx + tw / 2 + 10, y, nw, 16, "Weiter ›", true, () -> click(slot, 0));
		}
	}

	/** "Seite 2 von 5" from the title "(2/5) …", or "Seite 2" from the arrows' "Page 3" / "Page 1". */
	private String pageText(Layout l) {
		Matcher m = PAGE.matcher(this.title.getString());
		if (m.find()) return "Seite " + m.group(1) + " von " + m.group(2);
		int fromNext = pageInLore(l.next);
		if (fromNext > 1) return "Seite " + (fromNext - 1);
		int fromPrev = pageInLore(l.prev);
		if (fromPrev > 0) return "Seite " + (fromPrev + 1);
		return "";
	}

	private int pageInLore(int slot) {
		if (slot < 0) return -1;
		ItemLore lore = item(slot).get(DataComponents.LORE);
		if (lore == null) return -1;
		for (Component line : lore.lines()) {
			Matcher m = PAGE_LORE.matcher(line.getString());
			if (m.find()) return Integer.parseInt(m.group(1));
		}
		return -1;
	}

	// ---- choices layout -------------------------------------------------------------------------------

	private void choices(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		titleBar(g, mx, my, 12, W - 24);
		Glass.line(g, 1, 30, W - 1, 31);
		int x0 = 12;
		int x1 = W - 12;
		int top = 40;
		int bottom = H - 34;
		if (l.content.isEmpty()) {
			g.centeredText(ui, Component.literal(showingLast ? "lädt …" : "Keine Einträge"), W / 2, (top + bottom) / 2, Glass.TEXT_DIM);
		} else if (l.content.size() <= 8) {
			bigTiles(g, mx, my, l.content, x0, x1, top, bottom);
		} else {
			gridTiles(g, mx, my, l.content, x0, x1, top, bottom);
		}
		// bottom bar: back, sell inventory, orders, settings… (and pages)
		Glass.line(g, 1, H - 30, W - 1, H - 29);
		int bx = x0;
		int by = H - 24;
		if (l.prev >= 0 || l.next >= 0) pager(g, mx, my, l, W - 110, by);
		int limit = l.prev >= 0 || l.next >= 0 ? W - 230 : x1;
		for (int s : l.actions) {
			ItemStack st = item(s);
			String n = name(st);
			boolean armed = armedSlot == s;
			boolean locked = n.startsWith("sell sacks") && lightLocksSacks();
			String label = armed ? "Nochmal klicken" : locked ? "Gesperrt (Light)" : st.getHoverName().getString();
			int w = Math.min(130, ui.width(label) + 30);
			if (bx + w > limit) break;
			boolean h = DemonCanvas.over(mx, my, bx, by, bx + w, by + 18);
			if (armed) g.fill(bx, by, bx + w, by + 18, Glass.argb(0.35f, 0xE24B4A));
			else Glass.tile(g, bx, by, bx + w, by + 18, 1f, h);
			g.pose().pushMatrix();
			g.pose().translate(bx + 3, by + 2);
			g.pose().scale(0.875f, 0.875f);
			g.item(st, 0, 0);
			g.pose().popMatrix();
			g.text(ui, Component.literal(DemonCanvas.fit(ui, label, w - 26)), bx + 22, by + 5, armed ? 0xFFF7C1C1 : locked ? 0xFFF09595 : Glass.TEXT, false);
			if (h) hovered = st;
			int slot = s;
			canvas.hit(bx, by, bx + w, by + 18, () -> press(slot));
			bx += w + 4;
		}
	}

	/** Few choices (item page, amounts, prices, confirm): big tiles with their key lines from the lore. */
	private void bigTiles(GuiGraphicsExtractor g, int mx, int my, List<Integer> slots, int x0, int x1, int top, int bottom) {
		int cols = slots.size() == 1 ? 1 : 2;
		int rows = (slots.size() + cols - 1) / cols;
		int tileH = Math.min(62, (bottom - top - (rows - 1) * 6) / rows);
		int w = cols == 1 ? Math.min(300, x1 - x0) : (x1 - x0 - 6) / 2;
		int startX = cols == 1 ? (x0 + x1 - w) / 2 : x0;
		for (int i = 0; i < slots.size(); i++) {
			int slot = slots.get(i);
			ItemStack st = item(slot);
			String n = name(st);
			int x = startX + (i % cols) * (w + 6);
			int y = top + (i / cols) * (tileH + 6);
			boolean hover = DemonCanvas.over(mx, my, x, y, x + w, y + tileH);
			boolean armed = armedSlot == slot;
			int tint = n.contains("buy") ? 0x5DCAA5 : n.contains("sell") ? 0xFAC775 : n.contains("confirm") ? 0x5DCAA5 : n.contains("cancel") ? 0xE24B4A : 0xFFFFFF;
			if (armed) g.fill(x, y, x + w, y + tileH, Glass.argb(0.38f, 0xE24B4A));
			else g.fill(x, y, x + w, y + tileH, Glass.argb(tint == 0xFFFFFF ? (hover ? 0.12f : 0.06f) : (hover ? 0.22f : 0.13f), tint));
			if (hover && !armed) Glass.rim(g, x, y, x + w, y + tileH, 0.2f);
			g.fill(x + 6, y + 6, x + 26, y + 26, Glass.argb(0.3f, 0x000000));
			g.item(st, x + 8, y + 8);
			g.itemDecorations(this.font, st, x + 8, y + 8);
			g.text(ui, armed ? Component.literal("Nochmal klicken zum Verkaufen") : clip(st.getHoverName(), w - 40), x + 32, y + 8, armed ? 0xFFF7C1C1 : -1, false);
			int ly = y + 20;
			for (Component line : infoLines(st, 3)) {
				if (ly + 9 > y + tileH - 2) break;
				g.text(ui, clip(line, w - 40), x + 32, ly, Glass.TEXT_DIM, false);
				ly += 10;
			}
			if (hover) hovered = st;
			canvas.hit(x, y, x + w, y + tileH, () -> press(slot));
		}
	}

	/** Many items (a Bazaar sub page): a grid of tiles, left to right. */
	private void gridTiles(GuiGraphicsExtractor g, int mx, int my, List<Integer> slots, int x0, int x1, int top, int bottom) {
		int cols = 3;
		int w = (x1 - x0 - (cols - 1) * 5) / cols;
		int rowsVisible = Math.max(1, (bottom - top) / (TILE_H + 4));
		int totalRows = (slots.size() + cols - 1) / cols;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalRows - rowsVisible)));
		canvas.scissor(g, x0 - 2, top, x1 + 2, bottom);
		for (int i = scroll * cols; i < slots.size(); i++) {
			int r = i / cols - scroll;
			if (r >= rowsVisible + 1) break;
			int x = x0 + (i % cols) * (w + 5);
			int y = top + r * (TILE_H + 4);
			itemTile(g, mx, my, slots.get(i), x, y, w, TILE_H, y + TILE_H <= bottom);
		}
		canvas.unscissor(g);
	}

	/** The lore lines that carry information (prices, amounts, times), not the "Click to …" hints. */
	private static List<Component> infoLines(ItemStack stack, int max) {
		List<Component> out = new ArrayList<>();
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return out;
		for (Component line : lore.lines()) {
			String s = line.getString().trim();
			String low = s.toLowerCase(Locale.ENGLISH);
			if (s.isEmpty() || low.startsWith("click") || low.startsWith("right-click") || low.startsWith("left-click")) continue;
			if (!s.matches(".*\\d.*") && !s.contains(":")) continue;
			out.add(line);
			if (out.size() == max) break;
		}
		return out;
	}

	/** Bazaar and AH items list their price in the lore; show the first one under the name. */
	private static String priceLine(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return "";
		for (Component line : lore.lines()) {
			String s = line.getString();
			String l = s.toLowerCase(Locale.ENGLISH).trim();
			if (l.startsWith("buy price:") || l.startsWith("starting bid:") || l.startsWith("buy it now:") || l.startsWith("top bid:")
					|| l.startsWith("sell price:") || l.startsWith("price per unit:") || l.startsWith("price:")) {
				return s.substring(s.indexOf(':') + 1).replace("coins", "").trim();
			}
		}
		return "";
	}

	private Component clip(Component name, int width) {
		if (ui.width(name) <= width) return name;
		return Component.literal(DemonCanvas.fit(ui, name.getString(), width)).withStyle(name.getStyle());
	}

	// ---- clicks -----------------------------------------------------------------------------------------

	/** A click on one of Hypixel's items; sell buttons need a second click within 3 seconds. */
	private void press(int slot) {
		if (needsConfirm(name(item(slot))) && armedSlot != slot) {
			armedSlot = slot;
			armedAt = System.currentTimeMillis();
			return;
		}
		armedSlot = -1;
		click(slot, pendingButton);
	}

	private void click(int slot, int button) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return;
		this.minecraft.gameMode.handleContainerInput(this.menu.containerId, slot, button, ContainerInput.PICKUP, this.minecraft.player);
		// Hypixel's menu items can't be taken; never show one on the cursor while waiting for the server
		this.menu.setCarried(ItemStack.EMPTY);
	}

	private void classic() {
		if (this.minecraft != null && this.minecraft.player != null && this.minecraft.gui.screen() == this) {
			this.minecraft.gui.setScreen(new ContainerScreen(this.menu, this.minecraft.player.getInventory(), this.title));
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		pendingButton = event.button() == 1 ? 1 : 0;
		// while the old items are still shown, clicks would hit the wrong slots
		if (showingLast) return true;
		if (event.button() == 0 || event.button() == 1) {
			if (!canvas.click(event.x(), event.y())) armedSlot = -1;
		}
		return true;
	}

	/** Swallowed: the vanilla chest under Demon's window must never get the release click. */
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll += scrollY < 0 ? 1 : -1;
		if (scroll < 0) scroll = 0;
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
