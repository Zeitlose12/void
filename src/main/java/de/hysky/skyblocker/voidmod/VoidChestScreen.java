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
	private static final int HEADER = 28;
	private static final int SIDE = 118;
	private static final int TILE_H = 28;
	private static final int ARM_MS = 3000;
	private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\)");
	private static final Pattern PAGE_LORE = Pattern.compile("page (\\d+)", Pattern.CASE_INSENSITIVE);
	private final DemonCanvas canvas = new DemonCanvas(440, 280);
	/** Window size for the current layout (big for lists, small for a few buttons). */
	private int winW = 440;
	private int winH = 280;
	/** Categories of the last Demon window, kept on screen while Hypixel fills the next menu (no jumping). */
	private static final List<int[]> LAST_CAT_SLOTS = new ArrayList<>();
	private static final List<ItemStack> LAST_CATS = new ArrayList<>();
	/** The category you just clicked: lit up right away, until Hypixel's menu shows it. */
	private static String pendingCategory = "";
	/** The category in use now, kept lit when Hypixel marks none with a glint (the Auction House doesn't). */
	private static String lastSelectedCat = "";
	private static long pendingAt;
	/** Demon's clean font, sized for this window. */
	private Font ui = Minecraft.getInstance().font;
	private boolean failed;
	private boolean showingLast;
	private @Nullable ItemStack hovered;
	/** Tooltip scrolling: how far the tooltip of {@link #tipStack} is moved up, and the most it can move. */
	private @Nullable ItemStack tipStack;
	private int tipScroll;
	private int tipMax;
	private @Nullable ItemStack tipLinesFor;
	private List<net.minecraft.util.FormattedCharSequence> tipLines = List.of();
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
	private static final java.util.regex.Pattern OWN_AUCTION = java.util.regex.Pattern.compile("This is your own auction");

	public VoidChestScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		String t = title.getString().toLowerCase(Locale.ENGLISH);
		if (t.contains("bazaar")) kind = "Bazaar";
		else if (t.contains("auction")) kind = "Auction";
		else if (DemonSupercraft.isChooser(t)) kind = "Recipe";
		// a Bazaar item page opened straight away ("Catacombs Misc. ➜ Kismet Feather"): lay it out like the Bazaar
		else if (t.contains("\u279c") && System.currentTimeMillis() - bazaarAt < 60_000) kind = "Bazaar";
		// Hypixel swaps menus on every click: no pop-in when one Demon window follows another
		net.minecraft.client.gui.screens.Screen before = Minecraft.getInstance().gui.screen();
		if (before instanceof VoidChestScreen || before instanceof DemonWaitScreen) canvas.noAnimation();
	}

	/** When you last were in the Bazaar (a Bazaar menu, or /bz typed): Bazaar item pages ("Catacombs Misc. ➜ Kismet Feather") don't say "Bazaar". */
	private static long bazaarAt;

	@de.hysky.skyblocker.annotations.Init
	public static void initBazaarMemory() {
		net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(command -> {
			String c = command.toLowerCase(java.util.Locale.ROOT);
			if (c.equals("bz") || c.startsWith("bz ") || c.equals("bazaar") || c.startsWith("bazaar ")) bazaarAt = System.currentTimeMillis();
		});
	}

	/** Bazaar and Auction House menus that get Demon's layout (and any menu opened from one of them). */
	public static boolean wants(String titleLowercase) {
		if (!VoidGlassScreens.ENABLED || !VoidSettings.get().voidLayout) return false;
		// The Hex places real items in slots: keep Hypixel's own menu so items can be taken back out. It still gets the Demon glass look via VoidGlassScreens.
		if (titleLowercase.contains("the hex")) return false;
		if (titleLowercase.contains("bazaar")) bazaarAt = System.currentTimeMillis();
		// a Bazaar item or category page opened straight away (/bz <item>, search): "<Category> ➜ <Item>" right after the Bazaar
		if (titleLowercase.contains("\u279c") && System.currentTimeMillis() - bazaarAt < 60_000) {
			bazaarAt = System.currentTimeMillis();
			return true;
		}
		// menus where you pick an item from your own inventory stay Hypixel's (Demon hides the inventory)
		if (titleLowercase.contains("bazaar") || titleLowercase.equals("auctions browser") || titleLowercase.startsWith("auctions: ")
				|| titleLowercase.endsWith("auction house") || titleLowercase.equals("manage auctions") || titleLowercase.startsWith("your bids")) {
			return true;
		}
		// a menu opened by a click in a Demon window (Bazaar sub pages, item pages, amount, price, confirm…)
		net.minecraft.client.gui.screens.Screen now = Minecraft.getInstance().gui.screen();
		return now instanceof VoidChestScreen || now instanceof DemonWaitScreen;
	}

	/** The title the search uses to know where you search: Bazaar sub pages count as Bazaar. */
	public static String searchContext(net.minecraft.client.gui.screens.Screen screen) {
		String t = screen.getTitle().getString();
		return screen instanceof VoidChestScreen ? kind + " " + t : t;
	}

	@Override
	protected void init() {
		super.init();
		canvas.userScale = VoidSettings.get().shopSize / 100f;
		canvas.layout(this.width, this.height);
		ui = DemonFont.get(DemonFont.pixels(canvas));
	}

	// ---- reading Hypixel's menu --------------------------------------------------------------------------

	private int rows() {
		return this.menu.getRowCount();
	}

	private ItemStack item(int slot) {
		if (showingLast && lastItems != null && slot < lastItems.length) return lastItems[slot];
		ItemStack real = this.menu.getSlot(slot).getItem();
		// the button you just clicked: the game empties it until Hypixel answers - keep showing it (display only, never in the menu)
		if (real.isEmpty() && slot == clickedSlot && System.currentTimeMillis() - clickedAt < 1500) return clickedItem;
		return real;
	}

	/** The menu button clicked last, shown until Hypixel's answer arrives (no "Air" flash). Display only. */
	private int clickedSlot = -1;
	private long clickedAt;
	private ItemStack clickedItem = ItemStack.EMPTY;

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

	/** Lower-case names, worked out once per item object instead of several times every frame. */
	private static final java.util.Map<ItemStack, String> NAME_CACHE = new java.util.IdentityHashMap<>();

	private static String name(ItemStack stack) {
		String n = NAME_CACHE.get(stack);
		if (n == null) {
			if (NAME_CACHE.size() > 512) NAME_CACHE.clear();
			n = stack.getHoverName().getString().trim().toLowerCase(Locale.ENGLISH);
			NAME_CACHE.put(stack, n);
		}
		return n;
	}

	private @Nullable Layout cachedLayout;
	private long layoutKey = Long.MIN_VALUE;

	/**
	 * Hypixel's slots sorted into categories, items and buttons - only again when an item in the menu changed
	 * (a new item object), not every frame.
	 */
	private Layout layout() {
		long key = showingLast ? 31 : 17;
		int n = rows() * 9;
		for (int i = 0; i < n; i++) key = key * 31 + System.identityHashCode(item(i));
		key = key * 31 + this.title.hashCode();
		if (cachedLayout == null || key != layoutKey) {
			cachedLayout = new Layout();
			layoutKey = key;
		}
		return cachedLayout;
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
		return n.equals("go back") || n.equals("close") || n.contains("price history") || n.equals("view graphs") || n.contains("auction stats") || n.equals("manage bids") || n.startsWith("manage ") || n.startsWith("sell inventory")
				|| n.startsWith("sell sacks") || n.contains("settings") || n.equals("view bids") || n.equals("bazaar history") || n.equals("reset settings");
	}

	/** The Auction House start page (normal or co-op), not the browser. */
	private boolean ahHub() {
		String t = this.title.getString().toLowerCase(Locale.ENGLISH);
		return t.endsWith("auction house");
	}

	/** Start-page buttons that are big tiles in the preview: browse, create, my bids, my auctions. */
	private static boolean hubTile(String n) {
		return n.startsWith("auctions browser") || n.startsWith("browse") || n.startsWith("create") || n.equals("view bids")
				|| n.equals("manage bids") || n.equals("manage auctions") || n.equals("your bids") || n.equals("your auctions");
	}

	/** German title, colour and short line for the start-page tiles; null keeps Hypixel's own text. */
	private static String @Nullable [] hubText(String n) {
		if (n.startsWith("auctions browser") || n.startsWith("browse")) return new String[] {"Browse", "All auctions", "FFAA00"};
		if (n.startsWith("create")) return new String[] {"Create", "BIN or bid", "55FF55"};
		if (n.contains("bids")) return new String[] {"My bids", "View bids", "FFFF55"};
		if (n.contains("auctions")) return new String[] {"My auctions", "Manage yours", "55FFFF"};
		return null;
	}

	/** Sell buttons that need a second click. */
	private static boolean needsConfirm(String n) {
		return n.startsWith("sell instantly") || n.startsWith("sell inventory") || n.startsWith("sell sacks") || n.equals("sell all");
	}

	private static java.lang.reflect.@Nullable Field lightConfig;
	private static boolean lightChecked;
	private static java.lang.reflect.@Nullable Field lightLockField;

	/** Is Light installed with its "Lock Sell Sacks Now" on? (Light blocks that click itself; this only shows it.) */
	private static boolean lightLocksSacks() {
		try {
			if (!lightChecked) {
				lightChecked = true;
				lightConfig = Class.forName("com.skymaxx.tiki.TikiGambleClient").getField("config");
			}
			if (lightConfig == null) return false;
			Object cfg = lightConfig.get(null);
			if (cfg == null) return false;
			if (lightLockField == null || lightLockField.getDeclaringClass() != cfg.getClass()) lightLockField = cfg.getClass().getField("lockBazaarSellSacks");
			return lightLockField.getBoolean(cfg);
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
				else if (ahHub() && hubTile(nm)) content.add(s);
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

	private boolean anyItem() {
		for (int i = 0; i < rows() * 9; i++) {
			if (!this.menu.getSlot(i).getItem().isEmpty()) return true;
		}
		return false;
	}

	/** Bazaar item page: Buy/Sell Instantly, Buy Order, Sell Offer. */
	private boolean itemPage(Layout l) {
		boolean buy = false;
		boolean sell = false;
		for (int s : l.content) {
			String n = name(item(s));
			if (n.startsWith("buy instantly")) buy = true;
			if (n.startsWith("sell instantly")) sell = true;
		}
		return buy && sell;
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		showingLast = waiting();
		if (!showingLast) remember();
		if (armedSlot >= 0 && System.currentTimeMillis() - armedAt > ARM_MS) armedSlot = -1;
		hovered = null;
		floating = Glass.floatingShops();
		Layout l = layout();
		boolean item = !l.browser() && itemPage(l);
		// small Auction House pages (BIN view, confirm …): every button where Hypixel puts it, like the classic menu
		boolean grid = !l.browser() && (gridMenu() || kind.equals("Auction") && !ahHub() && l.content.size() + l.actions.size() <= 10);
		boolean invInBrowser = l.browser() && kind.equals("Bazaar");
		// window size like the previews: lists big, an item page medium, a few buttons small
		int nw;
		int nh;
		if (grid) {
			// Hypixel's own slot layout in glass, your inventory under it
			nw = 9 * CELL + 84; // a bit wider than the slots so the title fits next to the buttons
			nh = HEADER + 10 + rows() * CELL + 10 + INV_H + 8;
		} else if (l.browser()) {
			nw = 480;
			// always room for a full page (8 rows of 3) plus search and filters: same size on every page, no jumping
			int need = HEADER + 6 + 40 + 8 * (TILE_H + 3) + 24 + 34 + 2 * pad();
			if (invInBrowser) {
				// Bazaar: room for 7 rows of categories, the buttons, then your inventory (same size on every page)
				need = BAZAAR_CONTENT + 6 + BAR_H + 8 + INV_H + 8;
			}
			nh = invInBrowser ? Math.min(need, this.height - 16) : Math.max(300, Math.min(need, this.height - 16));
		} else if (item) {
			nw = 360;
			nh = 224;
		} else if (l.content.size() <= 3 || ahHub() && l.content.size() <= 4) {
			nw = l.content.size() <= 3 ? 290 : 370;
			nh = 154;
		} else if (l.content.size() <= 8) {
			// sub-categories and amounts: compact two-column rows, window just as tall as needed
			int rowsN = (l.content.size() + 1) / 2;
			nw = 360;
			nh = HEADER + 8 + rowsN * (compactTileH(l) + 6) + 36 + 2 * pad() + (l.prev >= 0 || l.next >= 0 ? 20 : 0);
		} else {
			nw = 420;
			nh = 264;
		}
		if (nw != winW || nh != winH) {
			winW = nw;
			winH = nh;
			canvas.resize(nw, nh);
			canvas.userScale = VoidSettings.get().shopSize / 100f;
		canvas.layout(this.width, this.height);
		}
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		chrome(g, l, grid, invInBrowser);
		header(g, mx, my, l);
		if (!showingLast && !anyItem()) {
			// Hypixel hasn't sent the items yet: just the empty window, no "nothing found" flash
			canvas.end(g);
			return;
		}
		if (grid) {
			gridPage(g, mx, my);
		} else {
			if (l.browser()) browser(g, mx, my, l);
			else if (item) itemPage(g, mx, my, l);
			else choices(g, mx, my, l);
			if (l.browser() && kind.equals("Bazaar")) {
				// buttons between the categories and your inventory, centred
				if (!floating) Glass.line(g, 1, BAZAAR_CONTENT + 2, winW - 1, BAZAAR_CONTENT + 3);
				bottomBar(g, mx, my, l, BAZAAR_CONTENT + 6, true);
			} else {
				if (!floating) Glass.line(g, 1, winH - barSpace(), winW - 1, winH - barSpace() + 1);
				bottomBar(g, mx, my, l, floating ? winH - barSpace() + 3 + (barSpace() - 3 - BAR_H) / 2 : winH - BAR_H - 4, false);
			}
		}
		canvas.end(g);
		if (hovered != null) tooltip(g, hovered, mouseX, mouseY);
	}

	/**
	 * The item tooltip, like Minecraft's, but one taller than the screen starts at the top and scrolls with the
	 * mouse wheel (Demon's window has no real slots, so tooltip-scroll mods can't do it here).
	 */
	private void tooltip(GuiGraphicsExtractor g, ItemStack stack, int mouseX, int mouseY) {
		if (stack != tipStack) {
			tipStack = stack;
			tipScroll = 0;
		}
		if (stack != tipLinesFor) {
			tipLinesFor = stack;
			List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
			for (Component c : net.minecraft.client.gui.screens.Screen.getTooltipFromItem(Minecraft.getInstance(), stack)) lines.add(c.getVisualOrderText());
			tipLines = lines;
		}
		// Iconographic (tooltip mod) only styles a tooltip when it knows the item behind it
		DemonIconographic.withItem(stack, () -> g.setTooltipForNextFrame(this.font, tipLines, (screenW, screenH, x, y, w, h) -> {
			int tx = x + 12;
			if (tx + w > screenW - 4) tx = Math.max(4, x - 16 - w);
			int ty;
			if (h + 8 > screenH) {
				tipMax = h + 8 - screenH;
				tipScroll = Math.min(tipScroll, tipMax);
				ty = 4 - tipScroll;
			} else {
				tipMax = 0;
				ty = Math.max(4, Math.min(y - 12, screenH - h - 4));
			}
			return new org.joml.Vector2i(tx, ty);
		}, mouseX, mouseY, false));
	}

	private static final int CELL = 22;
	private static final int BAR_H = 22;
	/** Room the bottom button bar takes (line, gap, buttons, margin); style C has its own panel, so a bit more air. */
	private int barSpace() {
		return floating ? BAR_H + 12 : BAR_H + 8;
	}

	/** Space between a panel's top edge and the first row (style C: the panels start right under the header). */
	private int pad() {
		return floating ? 4 : 0;
	}
	/** Style C: every part of the window is its own floating panel. */
	private boolean floating;
	/** Bottom of the Bazaar's category area: 7 rows of tiles plus the page buttons. */
	private static final int BAZAAR_CONTENT = HEADER + 8 + 7 * (TILE_H + 3) + 24;
	private static final int INV_H = 14 + 3 * CELL + 4 + CELL;

	/**
	 * The window's glass. Style A: one window. Style C: header, categories, items, buttons and inventory each in
	 * their own floating panel (same places, so every click stays exactly where it was).
	 */
	private void chrome(GuiGraphicsExtractor g, Layout l, boolean grid, boolean bazaarBrowser) {
		if (!floating) {
			Glass.panel(g, 0, 0, winW, winH, 1f);
			return;
		}
		Glass.floating(g, 0, 0, winW, HEADER, 1f);
		if (grid) {
			int y0 = HEADER + 10;
			int split = y0 + rows() * CELL + 4;
			Glass.floating(g, 0, HEADER + 4, winW, split, 1f);
			Glass.floating(g, 0, split + 3, winW, winH, 1f);
		} else if (l.browser() && bazaarBrowser) {
			Glass.floating(g, 0, HEADER + 4, SIDE - 2, BAZAAR_CONTENT, 1f);
			Glass.floating(g, SIDE + 2, HEADER + 4, winW, BAZAAR_CONTENT, 1f);
			Glass.floating(g, 0, BAZAAR_CONTENT + 3, winW, BAZAAR_CONTENT + 6 + BAR_H + 3, 1f);
			int ix = (winW - 9 * CELL) / 2 + 1;
			Glass.floating(g, ix - 8, BAZAAR_CONTENT + 6 + BAR_H + 6, ix + 9 * CELL + 6, winH, 1f);
		} else if (l.browser()) {
			Glass.floating(g, 0, HEADER + 4, SIDE - 2, winH - barSpace(), 1f);
			Glass.floating(g, SIDE + 2, HEADER + 4, winW, winH - barSpace(), 1f);
			Glass.floating(g, 0, winH - barSpace() + 3, winW, winH, 1f);
		} else {
			Glass.floating(g, 0, HEADER + 4, winW, winH - barSpace(), 1f);
			Glass.floating(g, 0, winH - barSpace() + 3, winW, winH, 1f);
		}
	}

	/** Bazaar item, amount and price menus and creating an auction: Hypixel's layout, in glass, with your inventory. */
	private boolean gridMenu() {
		String t = this.title.getString().toLowerCase(Locale.ENGLISH);
		if (t.contains("create") && t.contains("auction") || t.contains("auction duration")) return true;
		return kind.equals("Bazaar") || kind.equals("Recipe");
	}

	/** Every button where Hypixel put it (glass panes left out), then "Inventory" with your items. */
	private void gridPage(GuiGraphicsExtractor g, int mx, int my) {
		int x0 = (winW - 9 * CELL) / 2 + 1;
		int y0 = HEADER + 10;
		for (int s = 0; s < rows() * 9; s++) {
			ItemStack st = item(s);
			if (empty(st)) continue;
			// "Buy Item Right Now" on your own auction can't be used: left out
			if (de.hysky.skyblocker.utils.ItemUtils.getLoreLineIfMatch(st, OWN_AUCTION) != null) continue;
			slot(g, mx, my, s, st, x0 + (s % 9) * CELL, y0 + (s / 9) * CELL, true);
		}
		inventory(g, mx, my, x0, y0 + rows() * CELL + 8);
	}

	/** Your 27 inventory slots and the hotbar, clickable like in Hypixel's menu (item protection still applies). */
	private void inventory(GuiGraphicsExtractor g, int mx, int my, int x, int y) {
		g.text(ui, Component.literal("Inventory"), x, y + 2, Glass.TEXT_DIM, true);
		int base = rows() * 9;
		for (int i = 0; i < 36 && base + i < this.menu.slots.size(); i++) {
			int col = i % 9;
			int sy = i < 27 ? y + 14 + (i / 9) * CELL : y + 14 + 3 * CELL + 4;
			slot(g, mx, my, base + i, this.menu.getSlot(base + i).getItem(), x + col * CELL, sy, false);
		}
	}

	private void slot(GuiGraphicsExtractor g, int mx, int my, int slot, ItemStack st, int x, int y, boolean menuItem) {
		boolean hover = DemonCanvas.over(mx, my, x, y, x + CELL - 2, y + CELL - 2);
		boolean armed = armedSlot == slot;
		int order = menuItem ? orderState(st) : 0;
		if (armed) {
			Glass.round(g, x, y, x + CELL - 2, y + CELL - 2, Glass.argb(0.45f, 0xE24B4A));
		} else if (order > 0) {
			// your Bazaar orders: green = completely filled, orange = partly filled
			int c = order == 2 ? 0x55FF55 : 0xFFAA00;
			Glass.round(g, x, y, x + CELL - 2, y + CELL - 2, Glass.argb(hover ? 0.55f : 0.40f, c));
			Glass.rimColor(g, x, y, x + CELL - 2, y + CELL - 2, 0.9f, c);
		} else {
			Glass.round(g, x, y, x + CELL - 2, y + CELL - 2, Glass.argb(hover ? 0.16f : (menuItem ? 0.09f : 0.05f), 0xFFFFFF));
		}
		if (!st.isEmpty()) {
			g.item(st, x + 2, y + 2);
			g.itemDecorations(this.font, st, x + 2, y + 2);
			if (hover) hovered = st;
		}
		if (menuItem) canvas.hit(x, y, x + CELL - 2, y + CELL - 2, () -> press(slot));
		else canvas.hit(x, y, x + CELL - 2, y + CELL - 2, () -> click(slot, pendingButton));
	}

	private static final java.util.regex.Pattern FILLED = java.util.regex.Pattern.compile("Filled: \\S+ \\(?([\\d.]+)%\\)?!?");
	private static final java.util.Map<ItemStack, Integer> ORDER_CACHE = new java.util.IdentityHashMap<>();

	/** Your Bazaar orders: 2 = completely filled, 1 = partly filled, 0 = nothing yet / not an order. */
	private int orderState(ItemStack st) {
		if (st.isEmpty()) return 0;
		String t = this.title.getString();
		if (!t.endsWith("Bazaar Orders")) return 0;
		Integer cached = ORDER_CACHE.get(st);
		if (cached != null) return cached;
		if (ORDER_CACHE.size() > 256) ORDER_CACHE.clear();
		int state = 0;
		java.util.regex.Matcher m = de.hysky.skyblocker.utils.ItemUtils.getLoreLineIfMatch(st, FILLED);
		if (m != null) {
			double pct = 0;
			try {
				pct = Double.parseDouble(m.group(1));
			} catch (NumberFormatException _) {
				// unknown: no colour
			}
			state = pct >= 100 ? 2 : pct > 0 ? 1 : 0;
		}
		ORDER_CACHE.put(st, state);
		return state;
	}

	private float px() {
		return DemonFont.pixels(canvas);
	}

	/** "Bazaar" / "Auction House" in the accent colour, then where you are; ✕ and Klassisch on the right. */
	private void header(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		if (!floating) {
			Glass.round(g, 1, 1, winW - 1, HEADER, Glass.argb(0.05f, 0xFFFFFF));
			g.fill(1, HEADER, winW - 1, HEADER + 1, Glass.argb(0.45f, Glass.accentRgb()));
		}
		String raw = this.title.getString();
		String low = raw.toLowerCase(Locale.ENGLISH);
		String head;
		String sub;
		if (kind.equals("Recipe")) {
			// Hypixel's '"STARRED_TERMINATOR" Recipes': the item's real name instead of its id
			head = "Recipes";
			sub = DemonSupercraft.lastName().isEmpty() ? raw : DemonSupercraft.lastName() + " · pick one";
		} else if (low.contains("co-op auction house")) {
			head = "Co-op Auction House";
			sub = "";
		} else if (low.contains("auction") || kind.equals("Auction") && !low.contains("bazaar")) {
			head = "Auction House";
			sub = low.startsWith("auctions: ") ? raw.substring(raw.indexOf(':') + 1).trim() : low.equals("auctions browser") || low.endsWith("auction house") ? "" : raw;
		} else {
			head = "Bazaar";
			sub = raw.replaceFirst("(?i)^bazaar\\s*➜\\s*", "");
			if (sub.equalsIgnoreCase("bazaar")) sub = "";
		}
		sub = sub.replace("➜", "›");
		Component h = DemonFont.bold(head, px());
		g.text(ui, h, 10, 10, Glass.accent(), true);
		int close = winW - 24;
		canvas.button(g, ui, mx, my, close, 6, 16, 16, "✕", false, this::onClose);
		int classicW = ui.width("⇄ Classic") + 12;
		int classicX = close - 4 - classicW;
		canvas.button(g, ui, mx, my, classicX, 6, classicW, 16, "⇄ Classic", false, this::classic);
		int right = classicX - 6;
		// Bazaar: search in the header (the Auction House has it above the items)
		if (l.search >= 0 && head.equals("Bazaar")) {
			int sw = Math.min(110, right - (14 + ui.width(h) + 60));
			if (sw > 50) {
				int sx = right - sw;
				boolean sh = DemonCanvas.over(mx, my, sx, 6, right, 22);
				Glass.round(g, sx, 6, right, 22, Glass.argb(sh ? 0.12f : 0.07f, 0xFFFFFF));
				g.text(ui, Component.literal("⌕ Search"), sx + 6, 10, Glass.TEXT_DIM, true);
				int slot = l.search;
				canvas.hit(sx, 6, right, 22, () -> click(slot, 0));
				right = sx - 6;
			}
		}
		if (!sub.isEmpty()) g.text(ui, Component.literal(DemonCanvas.fit(ui, "› " + sub, right - (16 + ui.width(h)))), 14 + ui.width(h), 10, Glass.TEXT_DIM, true);
	}

	// ---- browser layout -------------------------------------------------------------------------------

	private void browser(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		int bottomEdge = winH - barSpace();
		int gridEdge = bottomEdge;
		if (kind.equals("Bazaar")) {
			// categories on top, then the buttons, then your inventory centred under everything
			bottomEdge = BAZAAR_CONTENT;
			gridEdge = bottomEdge;
			inventory(g, mx, my, (winW - 9 * CELL) / 2 + 1, BAZAAR_CONTENT + 6 + BAR_H + 6);
		}
		if (!floating) {
			g.fill(1, HEADER + 1, SIDE, bottomEdge, Glass.argb(0.03f, 0xFFFFFF));
			Glass.line(g, SIDE, HEADER + 1, SIDE + 1, bottomEdge);
		}

		// categories stay put: while Hypixel fills the new menu, the last list is shown
		long now = System.currentTimeMillis();
		if (now - pendingAt > 2000) pendingCategory = "";
		List<Integer> cats = l.categories;
		boolean useLast = cats.size() < LAST_CATS.size() && now - openedAt < 1500;
		if (!useLast && !cats.isEmpty() && !showingLast) {
			LAST_CATS.clear();
			LAST_CAT_SLOTS.clear();
			for (int s : cats) {
				LAST_CATS.add(item(s));
				LAST_CAT_SLOTS.add(new int[] {s});
			}
		}
		int cy = HEADER + 8 + pad();
		int count = useLast ? LAST_CATS.size() : cats.size();
		// does Hypixel glint the selected category (Bazaar does, the Auction House doesn't)?
		boolean anyFoil = false;
		for (int i = 0; i < count; i++) anyFoil |= (useLast ? LAST_CATS.get(i) : item(cats.get(i))).hasFoil();
		for (int i = 0; i < count; i++) {
			ItemStack st = useLast ? LAST_CATS.get(i) : item(cats.get(i));
			int slot = useLast ? LAST_CAT_SLOTS.get(i)[0] : cats.get(i);
			String n = st.getHoverName().getString();
			boolean active;
			if (!pendingCategory.isEmpty()) active = pendingCategory.equals(n);
			else if (anyFoil) active = st.hasFoil();
			else active = n.equals(lastSelectedCat); // no glint: keep the one you picked lit
			// once the real menu is here, settle on this category
			if (!pendingCategory.isEmpty() && pendingCategory.equals(n) && (st.hasFoil() || !anyFoil) && !useLast) {
				pendingCategory = "";
				lastSelectedCat = n;
			}
			cy = categoryRow(g, mx, my, slot, st, cy, active);
		}

		int x0 = SIDE + 8;
		int x1 = winW - 8;
		int top = HEADER + 6 + pad();
		// Auction House: search above the items
		if (l.search >= 0 && !kind.equals("Bazaar")) {
			boolean h = DemonCanvas.over(mx, my, x0, top, x1, top + 16);
			Glass.round(g, x0, top, x1, top + 16, Glass.argb(h ? 0.12f : 0.07f, 0xFFFFFF));
			String q = searchQuery();
			g.text(ui, Component.literal(DemonCanvas.fit(ui, q.isEmpty() ? "⌕ Search" : "⌕ " + q, x1 - x0 - 12)), x0 + 6, top + 4, q.isEmpty() ? Glass.TEXT_DIM : 0xFFC8CCD4, true);
			int slot = l.search;
			canvas.hit(x0, top, x1, top + 16, () -> click(slot, 0));
			top += 20;
		}
		// sort and filters: left click = next choice, right click = previous (like Hypixel)
		if (!l.chips.isEmpty()) {
			int cx = x0;
			for (int s : l.chips) {
				String label = chipLabel(item(s));
				int w = Math.min(x1 - cx, ui.width(label) + 12);
				if (w < 30) break;
				boolean h = DemonCanvas.over(mx, my, cx, top, cx + w, top + 14);
				Glass.round(g, cx, top, cx + w, top + 14, Glass.argb(h ? 0.16f : 0.10f, 0xFFFFFF));
				g.text(ui, Component.literal(DemonCanvas.fit(ui, label, w - 10)), cx + 6, top + 3, 0xFFE0E3EA, true);
				if (h) hovered = item(s);
				int slot = s;
				canvas.hit(cx, top, cx + w, top + 14, () -> click(slot, pendingButton));
				cx += w + 4;
			}
			top += 20;
		}
		boolean pages = l.prev >= 0 || l.next >= 0 || !pageText(l).isEmpty();
		int bottom = gridEdge - (pages ? 24 : 4);
		grid(g, mx, my, l.content, x0, x1, top, bottom);
		if (pages) pager(g, mx, my, l, (x0 + x1) / 2, gridEdge - 20);
	}

	/** What you searched for: Hypixel puts it in the title, 'Auctions: "scatha"'. */
	private String searchQuery() {
		String raw = this.title.getString();
		if (!raw.toLowerCase(Locale.ENGLISH).startsWith("auctions: ")) return "";
		return raw.substring(raw.indexOf(':') + 1).trim().replace("\"", "");
	}

	/** A category on the left: full-size icon, roomy row (Bazaar and Auction House). */
	private int categoryRow(GuiGraphicsExtractor g, int mx, int my, int slot, ItemStack st, int y, boolean active) {
		int rowH = 22;
		boolean h = DemonCanvas.over(mx, my, 5, y, SIDE - 5, y + rowH);
		if (active) {
			Glass.round(g, 5, y, SIDE - 5, y + rowH, Glass.argb(0.16f, Glass.accentRgb()));
			g.fill(5, y + 4, 7, y + rowH - 4, Glass.accent());
		} else if (h) Glass.round(g, 5, y, SIDE - 5, y + rowH, Glass.argb(0.07f, 0xFFFFFF));
		g.item(st, 9, y + 3);
		String label = st.getHoverName().getString();
		g.text(ui, Component.literal(DemonCanvas.fit(ui, label, SIDE - 36)), 29, y + 7, active ? Glass.TEXT : 0xFFC8CCD4, true);
		if (h) hovered = st;
		canvas.hit(5, y, SIDE - 5, y + rowH, () -> {
			pendingCategory = label;
			lastSelectedCat = label;
			pendingAt = System.currentTimeMillis();
			press(slot);
		});
		return y + rowH + 3;
	}

	/** "Sort: Lowest Price" from a sort/filter button: its name and the choice marked with ▶ in the lore. */
	private static String chipLabel(ItemStack stack) {
		String n = stack.getHoverName().getString();
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore != null) {
			for (Component line : lore.lines()) {
				String s = line.getString().trim();
				if (s.startsWith("▶") || s.startsWith("➤") || s.startsWith("»")) return shortChip(n, s.substring(1).trim());
			}
		}
		return n;
	}

	/** "Item Tier: No filter" -> "Tier: all", "BIN Filter: BIN Only" -> "BIN Only", like the preview. */
	private static String shortChip(String name, String choice) {
		String n = name.toLowerCase(Locale.ENGLISH);
		String c = choice.toLowerCase(Locale.ENGLISH);
		boolean all = c.startsWith("no filter") || c.equals("show all") || c.equals("all");
		if (n.contains("tier") || n.contains("rarity")) return "Tier: " + (all ? "all" : choice);
		if (n.contains("bin")) return all ? "BIN + Auction" : choice;
		if (n.startsWith("sort")) return "Sort: " + choice;
		return all ? name + ": all" : name + ": " + choice;
	}

	/** Items left to right, three per row (wheel scrolls if there are more). */
	private void grid(GuiGraphicsExtractor g, int mx, int my, List<Integer> slots, int x0, int x1, int top, int bottom) {
		int cols = 3;
		int w = (x1 - x0 - (cols - 1) * 4) / cols;
		int rowsVisible = Math.max(1, (bottom - top + 3) / (TILE_H + 3));
		int totalRows = (slots.size() + cols - 1) / cols;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalRows - rowsVisible)));
		canvas.scissor(g, x0 - 2, top, x1 + 2, bottom);
		for (int i = scroll * cols; i < slots.size(); i++) {
			int r = i / cols - scroll;
			if (r >= rowsVisible + 1) break;
			int x = x0 + (i % cols) * (w + 4);
			int y = top + r * (TILE_H + 3);
			itemTile(g, mx, my, slots.get(i), x, y, w, TILE_H, y + TILE_H <= bottom);
		}
		canvas.unscissor(g);
		if (slots.isEmpty()) g.centeredText(ui, Component.literal(showingLast ? "loading …" : "Nothing here"), (x0 + x1) / 2, top + 30, Glass.TEXT_DIM);
	}

	private void itemTile(GuiGraphicsExtractor g, int mx, int my, int slot, int x, int y, int w, int h, boolean clickable) {
		ItemStack st = item(slot);
		boolean hover = clickable && DemonCanvas.over(mx, my, x, y, x + w, y + h);
		Glass.round(g, x, y, x + w, y + h, Glass.argb(hover ? 0.11f : 0.06f, 0xFFFFFF));
		g.item(st, x + 3, y + (h - 16) / 2);
		g.itemDecorations(this.font, st, x + 3, y + (h - 16) / 2);
		String price = priceLine(st);
		g.text(ui, clip(st.getHoverName(), w - 28), x + 23, price.isEmpty() ? y + (h - 8) / 2 : y + 4, -1, true);
		if (!price.isEmpty()) g.text(ui, Component.literal(DemonCanvas.fit(ui, price, w - 28)), x + 23, y + 16, 0xFFFFAA00, true);
		if (hover) hovered = st;
		if (clickable) canvas.hit(x, y, x + w, y + h, () -> press(slot));
	}

	private void pager(GuiGraphicsExtractor g, int mx, int my, Layout l, int cx, int y) {
		String page = pageText(l);
		int tw = ui.width(page);
		g.centeredText(ui, Component.literal(page), cx, y + 4, 0xFF8A8F9C);
		int pw = ui.width("‹ Back") + 12;
		int nw = ui.width("Next ›") + 12;
		if (l.prev >= 0) {
			int slot = l.prev;
			canvas.button(g, ui, mx, my, cx - tw / 2 - 8 - pw, y, pw, 15, "‹ Back", false, () -> click(slot, 0));
		} else if (l.next >= 0) {
			// first page: the back button stays visible but greyed, so nothing jumps around
			int bx = cx - tw / 2 - 8 - pw;
			Glass.round(g, bx, y, bx + pw, y + 15, Glass.argb(0.04f, 0xFFFFFF));
			g.text(ui, Component.literal("‹"), bx + 6, y + 4, 0xFF5A5E68, true);
		}
		if (l.next >= 0) {
			int slot = l.next;
			canvas.button(g, ui, mx, my, cx + tw / 2 + 8, y, nw, 15, "Next ›", false, () -> click(slot, 0));
		}
	}

	/** "Page 2 of 5" from the title "(2/5) …", or "Page 2" from the arrows' "Page 3" / "Page 1". */
	private String pageText(Layout l) {
		Matcher m = PAGE.matcher(this.title.getString());
		if (m.find()) return "Page " + m.group(1) + " of " + m.group(2);
		int fromNext = pageInLore(l.next);
		if (fromNext > 1) return "Page " + (fromNext - 1);
		int fromPrev = pageInLore(l.prev);
		if (fromPrev > 0) return "Page " + (fromPrev + 1);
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

	// ---- bottom bar ---------------------------------------------------------------------------------

	/** Back, sell inventory, orders, settings, close …: always at the bottom, like the previews. */
	private void bottomBar(GuiGraphicsExtractor g, int mx, int my, Layout l, int y, boolean centred) {
		int bx = 8;
		if (centred) {
			int total = -4;
			for (int s : l.actions) total += ui.width(barLabel(item(s), s)) + 30 + 4;
			bx = Math.max(8, (winW - total) / 2);
		}
		for (int s : l.actions) {
			ItemStack st = item(s);
			String n = name(st);
			boolean armed = armedSlot == s;
			boolean locked = n.startsWith("sell sacks") && lightLocksSacks();
			String label = barLabel(st, s);
			int w = ui.width(label) + 30;
			if (bx + w > winW - 8) break;
			boolean h = DemonCanvas.over(mx, my, bx, y, bx + w, y + BAR_H);
			Glass.round(g, bx, y, bx + w, y + BAR_H, armed ? Glass.argb(0.38f, 0xE24B4A) : Glass.argb(h ? 0.14f : 0.07f, 0xFFFFFF));
			if (h && !armed) Glass.rim(g, bx, y, bx + w, y + BAR_H, 0.18f);
			g.item(st, bx + 4, y + (BAR_H - 16) / 2);
			g.text(ui, Component.literal(label), bx + 23, y + (BAR_H - 8) / 2 + 1, armed ? 0xFFF7C1C1 : locked ? 0xFFFF8080 : Glass.TEXT, true);
			if (h) hovered = st;
			int slot = s;
			canvas.hit(bx, y, bx + w, y + BAR_H, () -> press(slot));
			bx += w + 4;
		}
	}

	private String barLabel(ItemStack st, int slot) {
		String n = name(st);
		if (armedSlot == slot) return "Click again";
		if (n.startsWith("sell sacks") && lightLocksSacks()) return "Locked (Light)";
		return shortLabel(st);
	}

	/** Short German labels for Hypixel's usual buttons (the tooltip still shows Hypixel's text). */
	private static String shortLabel(ItemStack st) {
		String n = name(st);
		if (n.equals("go back")) return "Back";
		if (n.equals("close")) return "Close";
		if (n.startsWith("sell inventory")) return "Sell inventory";
		if (n.startsWith("manage orders")) return "Orders";
		if (n.equals("bazaar history")) return "History";
		if (n.contains("settings") && !n.startsWith("reset")) return "Settings";
		if (n.equals("reset settings")) return "Reset filters";
		if (n.contains("price history")) return "Price history";
		if (n.equals("view graphs")) return "Graphs";
		if (n.equals("manage bids")) return "My bids";
		if (n.contains("auction stats")) return "Stats";
		return st.getHoverName().getString();
	}

	// ---- item page ----------------------------------------------------------------------------------

	/** A Bazaar item: the item on top, then the four big buttons (like the preview). */
	private void itemPage(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		int product = -1;
		int[] order = {-1, -1, -1, -1};
		for (int s : l.content) {
			String n = name(item(s));
			if (n.startsWith("buy instantly")) order[0] = s;
			else if (n.startsWith("sell instantly")) order[1] = s;
			else if (n.startsWith("create buy order")) order[2] = s;
			else if (n.startsWith("create sell offer")) order[3] = s;
			else if (product < 0) product = s;
		}
		int top = HEADER + 6 + pad();
		if (product >= 0) {
			ItemStack p = item(product);
			g.pose().pushMatrix();
			g.pose().translate(10, top);
			g.pose().scale(1.25f, 1.25f);
			g.item(p, 0, 0);
			g.pose().popMatrix();
			g.text(ui, p.getHoverName(), 34, top + 2, -1, true);
			if (DemonCanvas.over(mx, my, 8, top, 30, top + 20)) hovered = p;
			top += 26;
		}
		String[] titles = {"Buy instantly", "Sell instantly", "Create buy order", "Create sell offer"};
		int[] tints = {Glass.accentRgb(), 0xFAC775, Glass.accentRgb(), 0xFAC775};
		int tw = (winW - 24) / 2;
		int th = Math.min(46, (winH - barSpace() - 4 - top - 6) / 2);
		for (int i = 0; i < 4; i++) {
			int slot = order[i];
			if (slot < 0) continue;
			ItemStack st = item(slot);
			int x = 8 + (i % 2) * (tw + 8);
			int y = top + (i / 2) * (th + 6);
			boolean hover = DemonCanvas.over(mx, my, x, y, x + tw, y + th);
			boolean armed = armedSlot == slot;
			Glass.round(g, x, y, x + tw, y + th, armed ? Glass.argb(0.38f, 0xE24B4A) : Glass.argb(hover ? 0.20f : 0.12f, tints[i]));
			g.item(st, x + 5, y + 5);
			int titleColor = (tints[i] == Glass.accentRgb()) ? 0xFF55FF55 : 0xFFFFFF55;
			g.text(ui, Component.literal(armed ? "Click again to sell" : titles[i]), x + 25, y + 6, armed ? 0xFFF7C1C1 : titleColor, true);
			int ly = y + 18;
			for (Component line : infoLines(st, 3)) {
				if (ly + 9 > y + th - 1) break;
				g.text(ui, clip(german(line), tw - 30), x + 25, ly, 0xFFAAAAAA, true);
				ly += 10;
			}
			if (hover) hovered = st;
			canvas.hit(x, y, x + tw, y + th, () -> press(slot));
		}
	}

	/** Hypixel's own (English) lore lines, unchanged. */
	private static Component german(Component line) {
		return line;
	}

	// ---- choices layout -------------------------------------------------------------------------------

	private void choices(GuiGraphicsExtractor g, int mx, int my, Layout l) {
		int x0 = 8;
		int x1 = winW - 8;
		int top = HEADER + 8 + pad();
		int bottom = winH - barSpace() - 4;
		boolean pages = l.prev >= 0 || l.next >= 0;
		if (pages) bottom -= 20;
		if (l.content.isEmpty()) {
			g.centeredText(ui, Component.literal(showingLast ? "loading …" : "Nothing here"), winW / 2, (top + bottom) / 2, Glass.TEXT_DIM);
		} else if (l.content.size() <= 3 || ahHub() && l.content.size() <= 4) {
			bigTiles(g, mx, my, l.content, x0, x1, top, bottom, true);
		} else if (l.content.size() <= 8) {
			bigTiles(g, mx, my, l.content, x0, x1, top, bottom, false);
		} else {
			grid(g, mx, my, l.content, x0, x1, top, bottom);
		}
		if (pages) pager(g, mx, my, l, winW / 2, bottom + 4);
	}

	/** Few choices (amounts, prices, confirm, the AH start page): big tiles with their key lines. */
	private void bigTiles(GuiGraphicsExtractor g, int mx, int my, List<Integer> slots, int x0, int x1, int top, int bottom, boolean column) {
		int cols = column ? slots.size() : (slots.size() == 1 ? 1 : 2);
		int rows = (slots.size() + cols - 1) / cols;
		int tileH = Math.min(column ? 70 : compactTileH(slots), (bottom - top - (rows - 1) * 6) / rows);
		int w = (x1 - x0 - (cols - 1) * 6) / cols;
		for (int i = 0; i < slots.size(); i++) {
			int slot = slots.get(i);
			ItemStack st = item(slot);
			String n = name(st);
			int x = x0 + (i % cols) * (w + 6);
			int y = top + (i / cols) * (tileH + 6);
			boolean hover = DemonCanvas.over(mx, my, x, y, x + w, y + tileH);
			boolean armed = armedSlot == slot;
			int tint = n.contains("buy") || n.contains("confirm") ? Glass.accentRgb() : n.contains("sell") ? 0xFAC775 : n.contains("cancel") ? 0xE24B4A : 0xFFFFFF;
			if (armed) Glass.round(g, x, y, x + w, y + tileH, Glass.argb(0.38f, 0xE24B4A));
			else Glass.round(g, x, y, x + w, y + tileH, Glass.argb(tint == 0xFFFFFF ? (hover ? 0.11f : 0.06f) : (hover ? 0.20f : 0.12f), tint));
			if (column) {
				// start page: icon in the middle, name and first info line under it
				g.pose().pushMatrix();
				g.pose().translate(x + w / 2f - 10, y + 6);
				g.pose().scale(1.25f, 1.25f);
				g.item(st, 0, 0);
				g.pose().popMatrix();
				String[] hub = ahHub() ? hubText(n) : null;
				if (hub != null && !armed) {
					g.centeredText(ui, Component.literal(hub[0]), x + w / 2, y + 32, 0xFF000000 | Integer.parseInt(hub[2], 16));
					g.centeredText(ui, Component.literal(hub[1]), x + w / 2, y + 44, 0xFFAAAAAA);
				} else {
					Component name = armed ? Component.literal("Click again") : clip(st.getHoverName(), w - 8);
					g.centeredText(ui, name, x + w / 2, y + 32, armed ? 0xFFF7C1C1 : -1);
					List<Component> info = infoLines(st, 1);
					if (!info.isEmpty()) g.centeredText(ui, clip(german(info.getFirst()), w - 8), x + w / 2, y + 44, 0xFFAAAAAA);
				}
			} else {
				int iy = tileH <= 30 ? y + (tileH - 16) / 2 : y + 5;
				g.item(st, x + 5, iy);
				g.itemDecorations(this.font, st, x + 5, iy);
				g.text(ui, armed ? Component.literal("Click again to sell") : clip(st.getHoverName(), w - 30), x + 25, tileH <= 30 ? y + 4 : y + 6, armed ? 0xFFF7C1C1 : -1, true);
				int ly = tileH <= 30 ? y + 15 : y + 18;
				for (Component line : infoLines(st, 3)) {
					if (ly + 9 > y + tileH - 1) break;
					g.text(ui, clip(german(line), w - 30), x + 25, ly, 0xFFAAAAAA, true);
					ly += 10;
				}
			}
			if (hover) hovered = st;
			canvas.hit(x, y, x + w, y + tileH, () -> press(slot));
		}
	}

	/** Rows for 4-8 choices: slim (name + one line) unless a tile has more to say (prices, amounts). */
	private int compactTileH(Layout l) {
		return compactTileH(l.content);
	}

	private int compactTileH(List<Integer> slots) {
		int most = 0;
		for (int s : slots) most = Math.max(most, infoLines(item(s), 3).size());
		return most >= 2 ? 26 + 10 * Math.min(3, most) - 8 : 28;
	}

	/** The lore lines that carry information (prices, amounts, times), not the "Click to …" hints. */
	private static final java.util.Map<ItemStack, List<Component>> INFO_CACHE = new java.util.IdentityHashMap<>();
	private static final java.util.Map<ItemStack, String> PRICE_CACHE = new java.util.IdentityHashMap<>();

	/** The info lines of an item, read once per item object instead of every frame. */
	private static List<Component> infoLines(ItemStack stack, int max) {
		if (INFO_CACHE.size() > 512) INFO_CACHE.clear();
		List<Component> all = INFO_CACHE.computeIfAbsent(stack, st -> readInfoLines(st, 3));
		return all.size() <= max ? all : all.subList(0, max);
	}

	private static List<Component> readInfoLines(ItemStack stack, int max) {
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
		if (PRICE_CACHE.size() > 512) PRICE_CACHE.clear();
		return PRICE_CACHE.computeIfAbsent(stack, VoidChestScreen::readPriceLine);
	}

	private static String readPriceLine(ItemStack stack) {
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

	/** The whole name in its rarity colour (pets: "[Lvl 100]" too), cut to fit. */
	private final java.util.Map<Component, Component> clipCache = new java.util.IdentityHashMap<>();
	private final java.util.Map<Component, Integer> clipWidth = new java.util.IdentityHashMap<>();
	private @Nullable Font clipFont;

	/** {@link #clipNow}, remembered per text object and width (names and lore lines don't change while shown). */
	private Component clip(Component name, int width) {
		if (clipFont != ui || clipCache.size() > 768) {
			clipCache.clear();
			clipWidth.clear();
			clipFont = ui;
		}
		Integer w = clipWidth.get(name);
		Component c = clipCache.get(name);
		if (c == null || w == null || w != width) {
			c = clipNow(name, width);
			clipCache.put(name, c);
			clipWidth.put(name, width);
		}
		return c;
	}

	private Component clipNow(Component name, int width) {
		String text = name.getString();
		net.minecraft.network.chat.TextColor color = rarityColor(name);
		String shown = ui.width(text) <= width ? text : DemonCanvas.fit(ui, text, width);
		return color == null ? Component.literal(shown).withStyle(name.getStyle()) : Component.literal(shown).withStyle(st -> st.withColor(color));
	}

	/**
	 * The colour of the last part of the name that has letters: that's the item's own name in its rarity colour
	 * (skipping a grey "[Lvl 100]" in front and stars behind it).
	 */
	private static net.minecraft.network.chat.@Nullable TextColor rarityColor(Component name) {
		net.minecraft.network.chat.TextColor[] found = new net.minecraft.network.chat.TextColor[1];
		name.visit((style, text) -> {
			if (style.getColor() != null && text.chars().anyMatch(Character::isLetter)) found[0] = style.getColor();
			return java.util.Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return found[0];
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
		// through the normal slot click, so Skyblocker's item protection and Light's Bazaar lock still apply
		// a recipe picked in Hypixel's recipe list opens in Demon's recipe window
		if (kind.equals("Recipe") && slot < rows() * 9) DemonSupercraft.continueNext();
		if (slot < rows() * 9) {
			clickedSlot = slot;
			clickedAt = System.currentTimeMillis();
			clickedItem = this.menu.getSlot(slot).getItem().copy();
		}
		this.slotClicked(this.menu.getSlot(slot), slot, button, ContainerInput.PICKUP);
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
		pendingButton = event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT ? 1 : 0;
		// while the old items are still shown, clicks would hit the wrong slots
		if (showingLast) return true;
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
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
		// over an item the wheel scrolls its tooltip (when it is taller than the screen), never the page
		if (hovered != null) {
			tipScroll = Math.max(0, Math.min(tipMax, tipScroll + (scrollY < 0 ? 24 : -24)));
			return true;
		}
		scroll += scrollY < 0 ? 1 : -1;
		if (scroll < 0) scroll = 0;
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
