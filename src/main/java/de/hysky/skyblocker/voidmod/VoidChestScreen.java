package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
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
 * Void's layout for the Bazaar and Auction House menus. Hypixel's chest stays the real menu underneath:
 * Void only reads its items and shows them in a new order - categories on the left, the search on top,
 * the content as named rows in the middle, the other buttons in a bar at the bottom. Every click is
 * sent to the exact Hypixel slot it came from, and hovering shows Hypixel's own tooltip.
 */
public class VoidChestScreen extends AbstractContainerScreen<ChestMenu> {
	private static final int SIDE = 118;
	private static final int ROW = 22;
	private final List<Hit> hits = new ArrayList<>();
	private int scroll;
	private int x0;
	private int y0;
	private int x1;
	private int y1;

	private record Hit(int ax, int ay, int bx, int by, int slot, ItemStack stack) {}

	public VoidChestScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
	}

	/** Bazaar and Auction House menus that get Void's layout. */
	public static boolean wants(String titleLowercase) {
		if (!VoidGlassScreens.ENABLED || !VoidSettings.get().voidLayout) return false;
		return titleLowercase.startsWith("bazaar") || titleLowercase.startsWith("co-op bazaar")
				|| titleLowercase.equals("auctions browser") || titleLowercase.startsWith("auctions: ")
				|| titleLowercase.equals("auction house");
	}

	@Override
	protected void init() {
		super.init();
		int w = Math.min(470, this.width - 20);
		int h = Math.min(290, this.height - 20);
		x0 = (this.width - w) / 2;
		y0 = (this.height - h) / 2;
		x1 = x0 + w;
		y1 = y0 + h;
	}

	private int rows() {
		return this.menu.getRowCount();
	}

	private ItemStack item(int slot) {
		return this.menu.getSlot(slot).getItem();
	}

	/** Glass panes and air are only decoration in Hypixel menus. */
	private static boolean empty(ItemStack stack) {
		return stack.isEmpty() || stack.is(Items.STAINED_GLASS_PANE.black()) || stack.is(Items.STAINED_GLASS_PANE.gray()) || stack.is(Items.STAINED_GLASS_PANE.lightGray()) || stack.is(Items.GLASS_PANE) || stack.getHoverName().getString().isBlank();
	}

	private static boolean isSearch(ItemStack stack) {
		String n = stack.getHoverName().getString().toLowerCase(Locale.ENGLISH);
		return n.contains("search");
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
		hits.clear();
		Glass.panel(g, x0, y0, x1, y1, 1f);
		g.fill(x0 + SIDE, y0 + 4, x0 + SIDE + 1, y1 - 4, Glass.argb(0.14f, 0xFFFFFF));
		int menuSlots = rows() * 9;

		// title
		g.text(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), x0 + 10, y0 + 10, Glass.TEXT, false);
		String classic = "⇄ Klassisch";
		int cw = this.font.width(classic);
		boolean ch = hover(mouseX, mouseY, x1 - cw - 12, y0 + 6, x1 - 6, y0 + 20);
		g.text(this.font, Component.literal(classic), x1 - cw - 10, y0 + 10, ch ? Glass.TEXT : Glass.TEXT_DIM, false);
		hits.add(new Hit(x1 - cw - 12, y0 + 6, x1 - 6, y0 + 20, -2, ItemStack.EMPTY));

		// categories on the left
		int cy = y0 + 28;
		for (int s = 0; s < menuSlots; s++) {
			if (!isCategory(s) || empty(item(s))) continue;
			ItemStack st = item(s);
			boolean on = st.hasFoil();
			boolean h = hover(mouseX, mouseY, x0 + 6, cy, x0 + SIDE - 6, cy + 20);
			if (on || h) Glass.tile(g, x0 + 6, cy, x0 + SIDE - 6, cy + 20, 1f, on);
			if (on) g.fill(x0 + 6, cy + 4, x0 + 8, cy + 16, Glass.ACCENT);
			g.item(st, x0 + 10, cy + 2);
			text(g, st.getHoverName().getString(), x0 + 30, cy + 6, SIDE - 40, on ? Glass.TEXT : Glass.TEXT_DIM);
			if (h) g.setTooltipForNextFrame(this.font, st, mouseX, mouseY);
			hits.add(new Hit(x0 + 6, cy, x0 + SIDE - 6, cy + 20, s, st));
			cy += 22;
		}

		// search on top
		int cx0 = x0 + SIDE + 10;
		int cx1 = x1 - 10;
		int top = y0 + 26;
		for (int s = (rows() - 1) * 9; s < menuSlots; s++) {
			ItemStack st = item(s);
			if (empty(st) || !isSearch(st)) continue;
			boolean h = hover(mouseX, mouseY, cx0, top, cx1, top + 18);
			VoidGlassScreens.field(g, cx0, top, cx1, top + 18, h);
			g.item(st, cx0 + 2, top + 1);
			text(g, st.getHoverName().getString(), cx0 + 22, top + 5, cx1 - cx0 - 30, Glass.TEXT_DIM);
			if (h) g.setTooltipForNextFrame(this.font, st, mouseX, mouseY);
			hits.add(new Hit(cx0, top, cx1, top + 18, s, st));
			top += 24;
			break;
		}

		// content rows, two columns
		int bottomBar = y1 - 34;
		List<Integer> content = new ArrayList<>();
		for (int s = 0; s < menuSlots; s++) {
			if (isCategory(s) || isBottom(s) || empty(item(s))) continue;
			content.add(s);
		}
		int colW = (cx1 - cx0 - 6) / 2;
		int visibleRows = Math.max(1, (bottomBar - top - 4) / ROW);
		int maxScroll = Math.max(0, (content.size() + 1) / 2 - visibleRows);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		g.enableScissor(cx0 - 2, top, cx1 + 2, bottomBar - 2);
		for (int i = scroll * 2; i < content.size(); i++) {
			int r = i / 2 - scroll;
			if (r >= visibleRows + 1) break;
			int s = content.get(i);
			ItemStack st = item(s);
			int rx = cx0 + (i % 2) * (colW + 6);
			int ry = top + r * ROW;
			boolean h = hover(mouseX, mouseY, rx, ry, rx + colW, ry + ROW - 2) && mouseY < bottomBar - 2;
			Glass.tile(g, rx, ry, rx + colW, ry + ROW - 2, 1f, h);
			g.item(st, rx + 3, ry + 2);
			String price = priceLine(st);
			int nameW = colW - 28 - (price.isEmpty() ? 0 : Math.min(70, this.font.width(price)) + 6);
			g.text(this.font, clip(st.getHoverName(), nameW), rx + 23, ry + 6, -1, false);
			if (!price.isEmpty()) {
				String p = price;
				while (p.length() > 3 && this.font.width(p) > 70) p = p.substring(0, p.length() - 2) + "…";
				g.text(this.font, Component.literal(p), rx + colW - 5 - this.font.width(p), ry + 6, Glass.GOLD, false);
			}
			if (h) g.setTooltipForNextFrame(this.font, st, mouseX, mouseY);
			if (ry + ROW - 2 <= bottomBar - 2) hits.add(new Hit(rx, ry, rx + colW, ry + ROW - 2, s, st));
		}
		g.disableScissor();
		if (content.isEmpty()) g.centeredText(this.font, Component.literal("Lädt…"), (cx0 + cx1) / 2, top + 20, Glass.TEXT_DIM);

		// bottom bar: everything else from Hypixel's last row
		g.fill(x0 + SIDE + 6, bottomBar, x1 - 6, bottomBar + 1, Glass.argb(0.14f, 0xFFFFFF));
		int bx = cx0;
		for (int s = (rows() - 1) * 9; s < menuSlots; s++) {
			ItemStack st = item(s);
			if (empty(st) || isSearch(st)) continue;
			String name = st.getHoverName().getString();
			int w = Math.min(110, this.font.width(name) + 28);
			if (bx + w > cx1) break;
			boolean h = hover(mouseX, mouseY, bx, bottomBar + 6, bx + w, bottomBar + 26);
			Glass.tile(g, bx, bottomBar + 6, bx + w, bottomBar + 26, 1f, h);
			g.item(st, bx + 2, bottomBar + 8);
			text(g, name, bx + 20, bottomBar + 12, w - 24, Glass.TEXT);
			if (h) g.setTooltipForNextFrame(this.font, st, mouseX, mouseY);
			hits.add(new Hit(bx, bottomBar + 6, bx + w, bottomBar + 26, s, st));
			bx += w + 4;
		}
	}

	/** Bazaar items list their prices in the lore; show the first one next to the name. */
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
		if (this.font.width(name) <= width) return name;
		String s = name.getString();
		while (s.length() > 3 && this.font.width(s + "…") > width) s = s.substring(0, s.length() - 1);
		return Component.literal(s + "…").withStyle(name.getStyle());
	}

	private void text(GuiGraphicsExtractor g, String s, int x, int y, int width, int color) {
		String t = s;
		while (t.length() > 3 && this.font.width(t) > width) t = t.substring(0, t.length() - 2) + "…";
		g.text(this.font, Component.literal(t), x, y, color, false);
	}

	private static boolean hover(double mx, double my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return false;
		for (Hit h : hits) {
			if (!hover(event.x(), event.y(), h.ax, h.ay, h.bx, h.by)) continue;
			if (h.slot == -2) {
				this.minecraft.gui.setScreen(new ContainerScreen(this.menu, this.minecraft.player.getInventory(), this.title));
				return true;
			}
			int button = event.button() == 1 ? 1 : 0;
			this.minecraft.gameMode.handleContainerInput(this.menu.containerId, h.slot, button, ContainerInput.PICKUP, this.minecraft.player);
			return true;
		}
		return false;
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
