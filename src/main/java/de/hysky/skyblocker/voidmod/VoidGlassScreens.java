package de.hysky.skyblocker.voidmod;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.utils.Utils;

/**
 * Glass look for Hypixel menus: the fancy Auction House, the auction view, and the Bazaar and
 * Auction House chests. Only the background is drawn differently; items, slots and every click stay
 * Hypixel's own, so nothing about how the menus work changes.
 */
public final class VoidGlassScreens {
	public static final boolean ENABLED = true;

	private VoidGlassScreens() {}

	/** Bazaar and Auction House chests get the glass background. */
	public static boolean wants(String title) {
		if (!ENABLED || !Utils.isOnSkyblock()) return false;
		return title.contains("Bazaar") || title.startsWith("Auction") || title.startsWith("Manage Auctions") || title.startsWith("Your Bids") || title.contains("The Hex");
	}

	/** Window, slot cells and a line between the menu and your inventory. */
	public static void window(GuiGraphicsExtractor g, int left, int top, int w, int h, List<Slot> slots) {
		Glass.panel(g, left - 2, top - 2, left + w + 2, top + h + 2, 1f);
		SlotTiles tiles = new SlotTiles();
		for (Slot slot : slots) {
			if (!slot.isActive()) continue;
			int x = left + slot.x;
			int y = top + slot.y;
			if (slot.x < 0 || slot.y < 0 || slot.x > w || slot.y > h) continue;
			tiles.fill(x - 1, y - 1, x + 17, y + 17, Glass.argb(0.32f, 0x000000));
			tiles.fill(x - 1, y - 1, x + 17, y, Glass.argb(0.10f, 0xFFFFFF));
		}
		tiles.draw(g);
	}

	/** The Hex: title, menu and your inventory each float on their own - only drawn behind Hypixel's slots. */
	private static void floatingChest(GuiGraphicsExtractor g, int left, int top, int w, int h, List<Slot> slots, int menuSlots) {
		int inventory = slots.get(menuSlots).y;
		Glass.floating(g, left - 3, top - 11, left + w + 3, top + 11, 1f);
		Glass.floating(g, left - 3, top + 13, left + w + 3, top + inventory - 13, 1f);
		Glass.floating(g, left - 3, top + inventory - 11, left + w + 3, top + h + 3, 1f);
		for (Slot slot : slots) {
			if (!slot.isActive()) continue;
			int x = left + slot.x;
			int y = top + slot.y;
			Glass.round(g, x - 1, y - 1, x + 17, y + 17, Glass.argb(0.30f, 0x000000));
		}
	}

	/** Title and "Inventory" in readable colours (Hypixel's dark grey can't be read on glass). */
	public static void labels(GuiGraphicsExtractor g, Font font, Component title, Component inventory, List<Slot> slots, int menuSlots) {
		boolean floating = title.getString().contains("The Hex") && Glass.floatingShops();
		int inv = menuSlots < slots.size() ? slots.get(menuSlots).y : 0;
		g.text(font, Component.literal(title.getString()).withStyle(ChatFormatting.BOLD), 8, floating ? -4 : 6, Glass.TEXT, true);
		if (inv > 0) g.text(font, inventory, 8, floating ? inv - 9 : inv - 11, Glass.TEXT_DIM, true);
	}

	/** A chest menu (Bazaar, Auction House): dim the world, then the glass window. */
	public static void chest(GuiGraphicsExtractor g, String title, int screenW, int screenH, int left, int top, int w, int h, List<Slot> slots, int menuSlots) {
		g.fill(0, 0, screenW, screenH, 0x88000000);
		if (title.contains("The Hex") && Glass.floatingShops() && menuSlots < slots.size()) {
			floatingChest(g, left, top, w, h, slots, menuSlots);
			return;
		}
		window(g, left, top, w, h, slots);
		// thin line above your own inventory
		if (menuSlots > 0 && menuSlots < slots.size()) {
			int y = top + slots.get(menuSlots).y - 6;
			g.fill(left + 6, y, left + w - 6, y + 1, Glass.argb(0.16f, 0xFFFFFF));
		}
	}

	public static void field(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, boolean hover) {
		g.fill(x0 + 1, y0, x1 - 1, y1, Glass.argb(hover ? 0.5f : 0.4f, 0x000000));
		Glass.rim(g, x0, y0, x1, y1, hover ? 0.35f : 0.2f);
	}

	public static void track(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(x0 + 1, y0, x1 - 1, y1, Glass.argb(0.25f, 0x000000));
		Glass.rim(g, x0, y0, x1, y1, 0.12f);
	}

	/** The category tabs on the left of the Auction House. */
	public static void sideTab(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean selected, boolean hover, ItemStack icon) {
		int x0 = selected ? x - 2 : x;
		Glass.panel(g, x0, y + 1, x0 + w - 4, y + h - 1, 1f);
		if (selected || hover) Glass.tile(g, x0 + 2, y + 3, x0 + w - 6, y + h - 3, 1f, selected);
		if (selected) g.fill(x0 + 1, y + 5, x0 + 3, y + h - 5, Glass.accent());
		g.item(icon, x0 + 8, y + 5);
	}
}
