package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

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
 * Demon's layout for the Bazaar and Auction House menus, in the big glass style. Hypixel's chest stays the
 * real menu underneath: Demon only reads its items and shows them in a new order - categories on the left,
 * the search on top, the content as named rows with their price, the other buttons in a bar at the bottom.
 * Your inventory is not shown. Every click goes to exactly the Hypixel slot it came from; the invisible
 * vanilla chest never gets a click.
 */
public class VoidChestScreen extends AbstractContainerScreen<ChestMenu> {
	private static final int W = 470;
	private static final int H = 290;
	private static final int SIDE = 120;
	private static final int ROW = 24;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	/** Demon's clean font, sized for this window. */
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;
	private boolean showingLast;
	private @Nullable ItemStack hovered;
	private int scroll;
	/** Left (0) or right (1) mouse button of the click being handled. */
	private int pendingButton;

	/** The items of the last Demon chest window, shown while Hypixel's next menu is still empty (no flicker). */
	private static ItemStack @Nullable [] lastItems;
	private static int lastRows;
	private final long openedAt = System.currentTimeMillis();

	public VoidChestScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		// Hypixel swaps menus on every category/page click: no pop-in when one Demon window follows another
		if (net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof VoidChestScreen) canvas.noAnimation();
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

	/** Bazaar and Auction House menus that get Demon's layout. */
	public static boolean wants(String titleLowercase) {
		if (!VoidGlassScreens.ENABLED || !VoidSettings.get().voidLayout) return false;
		return titleLowercase.startsWith("bazaar") || titleLowercase.startsWith("co-op bazaar")
				|| titleLowercase.equals("auctions browser") || titleLowercase.startsWith("auctions: ")
				|| titleLowercase.equals("auction house");
	}

	@Override
	protected void init() {
		super.init();
		canvas.layout(this.width, this.height);
	}

	private int rows() {
		return this.menu.getRowCount();
	}

	private ItemStack item(int slot) {
		if (showingLast && lastItems != null && slot < lastItems.length) return lastItems[slot];
		return this.menu.getSlot(slot).getItem();
	}

	/** Glass panes and air are only decoration in Hypixel menus. */
	private static boolean empty(ItemStack stack) {
		return stack.isEmpty() || stack.is(Items.STAINED_GLASS_PANE.black()) || stack.is(Items.STAINED_GLASS_PANE.gray())
				|| stack.is(Items.STAINED_GLASS_PANE.lightGray()) || stack.is(Items.GLASS_PANE) || stack.getHoverName().getString().isBlank();
	}

	private static boolean isSearch(ItemStack stack) {
		String n = stack.getHoverName().getString().toLowerCase(Locale.ENGLISH);
		return n.equals("search") || n.startsWith("search ") || n.endsWith(" search");
	}

	/** Column 0 holds Hypixel's categories in both menus. */
	private boolean isCategory(int slot) {
		return slot % 9 == 0 && slot < (rows() - 1) * 9 && rows() >= 4;
	}

	private boolean isBottom(int slot) {
		return slot >= (rows() - 1) * 9;
	}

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
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		hovered = null;
		int menuSlots = rows() * 9;
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		g.fill(1, 1, SIDE, H - 1, Glass.argb(0.05f, 0xFFFFFF));
		g.fill(SIDE, 6, SIDE + 1, H - 6, Glass.argb(0.14f, 0xFFFFFF));

		// title and switch to Hypixel's own look
		g.text(this.ui, DemonFont.bold(DemonCanvas.fit(this.ui, this.title.getString(), SIDE - 20), DemonFont.pixels(canvas)), 12, 12, Glass.TEXT, false);
		canvas.button(g, this.ui, mx, my, W - 80, 8, 70, 16, "⇄ Klassisch", false, this::classic);

		// categories on the left
		int cy = 32;
		for (int s = 0; s < menuSlots; s++) {
			if (!isCategory(s) || empty(item(s))) continue;
			ItemStack st = item(s);
			boolean on = st.hasFoil();
			boolean h = DemonCanvas.over(mx, my, 6, cy, SIDE - 6, cy + 22);
			if (on) {
				g.fill(6, cy, SIDE - 6, cy + 22, Glass.argb(0.16f, 0x5DCAA5));
				g.fill(6, cy, 8, cy + 22, Glass.ACCENT);
			} else if (h) {
				g.fill(6, cy, SIDE - 6, cy + 22, Glass.argb(0.07f, 0xFFFFFF));
			}
			g.item(st, 11, cy + 3);
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, st.getHoverName().getString(), SIDE - 44)), 31, cy + 7, on ? 0xFF9FE1CB : h ? Glass.TEXT : Glass.TEXT_DIM, false);
			final int slot = s;
			canvas.hit(6, cy, SIDE - 6, cy + 22, () -> click(slot, pendingButton));
			cy += 24;
		}

		// search on top (no tooltip - clicking opens Hypixel's search)
		int cx0 = SIDE + 10;
		int cx1 = W - 10;
		int top = 32;
		for (int s = (rows() - 1) * 9; s < menuSlots; s++) {
			ItemStack st = item(s);
			if (empty(st) || !isSearch(st)) continue;
			boolean h = DemonCanvas.over(mx, my, cx0, top, cx1, top + 20);
			Glass.tile(g, cx0, top, cx1, top + 20, 1f, h);
			g.text(this.ui, Component.literal("⌕ Suchen"), cx0 + 8, top + 6, Glass.TEXT_DIM, false);
			final int slot = s;
			canvas.hit(cx0, top, cx1, top + 20, () -> click(slot, pendingButton));
			top += 26;
			break;
		}

		// content rows, two columns
		int bottomBar = H - 36;
		List<Integer> content = new ArrayList<>();
		for (int s = 0; s < menuSlots; s++) {
			if (isCategory(s) || isBottom(s) || empty(item(s))) continue;
			content.add(s);
		}
		int colW = (cx1 - cx0 - 6) / 2;
		int visibleRows = Math.max(1, (bottomBar - top - 4) / ROW);
		int maxScroll = Math.max(0, (content.size() + 1) / 2 - visibleRows);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		canvas.scissor(g, cx0 - 2, top, cx1 + 2, bottomBar - 2);
		for (int i = scroll * 2; i < content.size(); i++) {
			int r = i / 2 - scroll;
			if (r >= visibleRows + 1) break;
			int s = content.get(i);
			ItemStack st = item(s);
			int rx = cx0 + (i % 2) * (colW + 6);
			int ry = top + r * ROW;
			boolean visible = ry + ROW - 3 <= bottomBar - 2;
			boolean h = visible && DemonCanvas.over(mx, my, rx, ry, rx + colW, ry + ROW - 3);
			Glass.tile(g, rx, ry, rx + colW, ry + ROW - 3, 1f, h);
			g.item(st, rx + 3, ry + 2);
			g.itemDecorations(this.font, st, rx + 3, ry + 2);
			String price = priceLine(st);
			int priceW = price.isEmpty() ? 0 : Math.min(76, this.ui.width(price));
			int nameW = colW - 30 - (priceW == 0 ? 0 : priceW + 6);
			g.text(this.ui, clip(st.getHoverName(), nameW), rx + 24, ry + 7, -1, false);
			if (!price.isEmpty()) {
				String p = DemonCanvas.fit(this.ui, price, 76);
				g.text(this.ui, Component.literal(p), rx + colW - 5 - this.ui.width(p), ry + 7, Glass.GOLD, false);
			}
			if (h) hovered = st;
			if (visible) {
				final int slot = s;
				canvas.hit(rx, ry, rx + colW, ry + ROW - 3, () -> click(slot, pendingButton));
			}
		}
		canvas.unscissor(g);
		if (content.isEmpty()) g.centeredText(this.ui, Component.literal("Lädt…"), (cx0 + cx1) / 2, top + 20, Glass.TEXT_DIM);

		// bottom bar: everything else from Hypixel's last row (sell, orders, history, settings, pages, close…)
		g.fill(SIDE + 6, bottomBar, W - 6, bottomBar + 1, Glass.argb(0.14f, 0xFFFFFF));
		int bx = cx0;
		for (int s = (rows() - 1) * 9; s < menuSlots; s++) {
			ItemStack st = item(s);
			if (empty(st) || isSearch(st)) continue;
			String name = st.getHoverName().getString();
			int w = Math.min(104, this.ui.width(name) + 26);
			if (bx + w > cx1) break;
			boolean h = DemonCanvas.over(mx, my, bx, bottomBar + 8, bx + w, bottomBar + 28);
			Glass.tile(g, bx, bottomBar + 8, bx + w, bottomBar + 28, 1f, h);
			g.item(st, bx + 2, bottomBar + 10);
			g.text(this.ui, Component.literal(DemonCanvas.fit(this.ui, name, w - 24)), bx + 20, bottomBar + 14, Glass.TEXT, false);
			if (h) hovered = st;
			final int slot = s;
			canvas.hit(bx, bottomBar + 8, bx + w, bottomBar + 28, () -> click(slot, pendingButton));
			bx += w + 4;
		}
		canvas.end(g);
		if (hovered != null) g.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
	}

	/** Bazaar and AH items list their price in the lore; show the first one next to the name. */
	private static String priceLine(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return "";
		for (Component line : lore.lines()) {
			String s = line.getString();
			String l = s.toLowerCase(Locale.ENGLISH);
			if (l.startsWith("buy price:") || l.startsWith("starting bid:") || l.startsWith("buy it now:") || l.startsWith("top bid:")) {
				return s.substring(s.indexOf(':') + 1).replace("coins", "").trim();
			}
		}
		return "";
	}

	private Component clip(Component name, int width) {
		if (this.ui.width(name) <= width) return name;
		return Component.literal(DemonCanvas.fit(this.ui, name.getString(), width)).withStyle(name.getStyle());
	}

	private void click(int slot, int button) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return;
		this.minecraft.gameMode.handleContainerInput(this.menu.containerId, slot, button, ContainerInput.PICKUP, this.minecraft.player);
		// Hypixel's menu items can't be taken; never show one on the cursor while waiting for the server
		this.menu.setCarried(ItemStack.EMPTY);
	}

	private void classic() {
		if (this.minecraft != null && this.minecraft.player != null) {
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
		if (event.button() == 0 || event.button() == 1) canvas.click(event.x(), event.y());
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
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
