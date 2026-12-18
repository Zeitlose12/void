package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.networth.NetworthCalculator;

/**
 * Demon: the value of a backpack or Ender Chest page as a glass panel next to it - the total and every item
 * (how many, price each, price together), sorted by value. Items without a price are listed as "no price".
 * The panel can be moved at its top bar (the place is saved) and scrolled with the mouse wheel. It only shows
 * text: a click on it never reaches the slots below, so it can't move an item by accident.
 */
public final class DemonValuePanel {
	private static final int W = 176;
	private static final int HEAD = 30;
	private static final int ROW = 10;
	private static final int MAX_H = 230;

	/** One kind of item: name, how many, price for one, price for all (0 = no price). */
	public record Entry(Component name, int count, double each, double total, boolean priced) {}

	/** The worked out value of a container. */
	public record Result(double total, int unpriced, List<Entry> entries) {}

	private final Screen screen;
	private final Supplier<String> title;
	private final Supplier<List<ItemStack>> items;
	private final IntSupplier defaultX;
	private final IntSupplier defaultY;
	/** true: the place inside the storage overlay; false: next to a normal backpack / Ender Chest. */
	private final boolean overlay;
	private Result result = new Result(0, 0, List.of());
	private long fingerprint = Long.MIN_VALUE;
	private int ticks;
	private int scroll;
	private boolean dragging;
	private double dragDx;
	private double dragDy;
	private int x;
	private int y;
	private int h;

	private DemonValuePanel(Screen screen, boolean overlay, Supplier<String> title, Supplier<List<ItemStack>> items, IntSupplier defaultX, IntSupplier defaultY) {
		this.screen = screen;
		this.overlay = overlay;
		this.title = title;
		this.items = items;
		this.defaultX = defaultX;
		this.defaultY = defaultY;
	}

	/** The storage overlay gets the panel for its open backpack / Ender Chest page. */
	@de.hysky.skyblocker.annotations.Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
			if (!(screen instanceof de.hysky.skyblocker.skyblock.storageoverlay.StorageOverlayScreen storage)) return;
			if (!VoidHudStyle.ENABLED || !de.hysky.skyblocker.config.SkyblockerConfigManager.get().uiAndVisuals.chestValue.enableChestValue) return;
			attach(screen, true, storage::demonOpenName, storage::demonOpenItems, storage::demonPanelX, storage::demonPanelY);
		});
	}

	/** Puts the panel on a screen (call once, from the screen's init). */
	public static void attach(Screen screen, boolean overlay, Supplier<String> title, Supplier<List<ItemStack>> items, IntSupplier defaultX, IntSupplier defaultY) {
		DemonValuePanel p = new DemonValuePanel(screen, overlay, title, items, defaultX, defaultY);
		ScreenEvents.afterTick(screen).register(_ -> p.tick());
		ScreenEvents.afterExtract(screen).register((_, g, mx, my, _) -> p.draw(g, mx, my));
		ScreenMouseEvents.allowMouseClick(screen).register((_, e) -> !p.click(e.x(), e.y(), e.button()));
		ScreenMouseEvents.allowMouseDrag(screen).register((_, e, _, _) -> !p.drag(e.x(), e.y()));
		ScreenMouseEvents.allowMouseRelease(screen).register((_, _) -> !p.release());
		ScreenMouseEvents.allowMouseScroll(screen).register((_, mx, my, _, sy) -> !p.scroll(mx, my, sy));
	}

	// ---- value ----

	/** Works out the value of the given stacks; stacks without a SkyBlock id (menu buttons, glass panes) are skipped. */
	public static Result compute(List<ItemStack> stacks) {
		Map<String, double[]> byName = new LinkedHashMap<>();
		Map<String, Component> names = new LinkedHashMap<>();
		Map<String, Boolean> priced = new LinkedHashMap<>();
		double total = 0;
		for (ItemStack stack : stacks) {
			if (stack == null || stack.isEmpty()) continue;
			String id = stack.getSkyblockApiId();
			if (id == null || id.isEmpty()) continue;
			double price = 0;
			try {
				price = NetworthCalculator.getItemNetworth(stack, stack.getCount()).price();
			} catch (Exception _) {
				// no networth data for this item: the Bazaar / BIN price below is used
			}
			if (price <= 0) {
				OptionalDouble single = ItemUtils.getItemPrice(id);
				if (single.isPresent()) price = single.getAsDouble() * stack.getCount();
			}
			String key = stack.getHoverName().getString();
			double[] e = byName.computeIfAbsent(key, _ -> new double[2]);
			e[0] += Math.max(0, price);
			e[1] += stack.getCount();
			names.putIfAbsent(key, stack.getHoverName());
			priced.merge(key, price > 0, Boolean::logicalAnd);
			total += Math.max(0, price);
		}
		List<Entry> entries = new ArrayList<>(byName.size());
		int unpriced = 0;
		for (Map.Entry<String, double[]> e : byName.entrySet()) {
			boolean p = priced.get(e.getKey());
			int count = (int) e.getValue()[1];
			if (!p) unpriced++;
			entries.add(new Entry(names.get(e.getKey()), count, count > 0 ? e.getValue()[0] / count : 0, e.getValue()[0], p));
		}
		// most valuable first, items without a price at the end
		entries.sort((a, b) -> a.priced() != b.priced() ? (a.priced() ? -1 : 1) : Double.compare(b.total(), a.total()));
		return new Result(total, unpriced, entries);
	}

	/** 950, 12.4k, 1.2M, 1.26B. */
	public static String coins(double v) {
		if (v >= 1_000_000_000) return trim(v / 1_000_000_000.0, v < 10_000_000_000.0 ? 2 : 1) + "B";
		if (v >= 1_000_000) return trim(v / 1_000_000.0, 1) + "M";
		if (v >= 1_000) return trim(v / 1_000.0, 1) + "k";
		return v >= 10 ? Long.toString(Math.round(v)) : trim(v, 1);
	}

	private static String trim(double v, int decimals) {
		double f = Math.pow(10, decimals);
		String s = String.format(java.util.Locale.ROOT, "%." + decimals + "f", Math.floor(v * f) / f);
		while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) s = s.substring(0, s.length() - 1);
		return s;
	}

	private void tick() {
		List<ItemStack> list = items.get();
		long key = 17;
		for (ItemStack st : list) key = key * 31 + System.identityHashCode(st) + (st == null ? 0 : st.getCount());
		if (key != fingerprint || ++ticks % 100 == 0) {
			fingerprint = key;
			result = compute(list);
		}
	}

	// ---- place ----

	private void place() {
		VoidSettings.Data d = VoidSettings.get();
		float fx = overlay ? d.storageValueX : d.valueX;
		float fy = overlay ? d.storageValueY : d.valueY;
		int rows = result.entries().size();
		h = Math.min(MAX_H, Math.min(screen.height - 8, HEAD + Math.max(1, rows) * ROW + 16));
		if (fx < 0 || fy < 0) {
			x = defaultX.getAsInt();
			y = defaultY.getAsInt();
		} else {
			x = Math.round(fx * screen.width);
			y = Math.round(fy * screen.height);
		}
		x = Math.max(2, Math.min(screen.width - W - 2, x));
		y = Math.max(2, Math.min(screen.height - h - 2, y));
	}

	private boolean visible() {
		return !result.entries().isEmpty();
	}

	private boolean over(double mx, double my) {
		return visible() && mx >= x && mx < x + W && my >= y && my < y + h;
	}

	private int visibleRows() {
		return Math.max(1, (h - HEAD - 14) / ROW);
	}

	// ---- input ----

	private boolean click(double mx, double my, int button) {
		if (!over(mx, my)) return false;
		if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && my < y + 14) {
			dragging = true;
			dragDx = mx - x;
			dragDy = my - y;
		} else if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && my < y + 14) {
			// right click on the bar: back to the normal place
			VoidSettings.Data d = VoidSettings.get();
			if (overlay) {
				d.storageValueX = -1;
				d.storageValueY = -1;
			} else {
				d.valueX = -1;
				d.valueY = -1;
			}
			VoidSettings.save();
		}
		// every click on the panel ends here: nothing under it gets clicked
		return true;
	}

	private boolean drag(double mx, double my) {
		if (!dragging) return false;
		VoidSettings.Data d = VoidSettings.get();
		float fx = (float) ((mx - dragDx) / Math.max(1, screen.width));
		float fy = (float) ((my - dragDy) / Math.max(1, screen.height));
		if (overlay) {
			d.storageValueX = fx;
			d.storageValueY = fy;
		} else {
			d.valueX = fx;
			d.valueY = fy;
		}
		return true;
	}

	private boolean release() {
		if (!dragging) return false;
		dragging = false;
		VoidSettings.save();
		return true;
	}

	private boolean scroll(double mx, double my, double amount) {
		if (!over(mx, my)) return false;
		int max = Math.max(0, result.entries().size() - visibleRows());
		scroll = Math.max(0, Math.min(max, scroll + (amount < 0 ? 1 : -1)));
		return true;
	}

	// ---- drawing ----

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		if (!visible()) return;
		place();
		Font font = Minecraft.getInstance().font;
		g.nextStratum();
		Glass.floating(g, x, y, x + W, y + h, 1f);
		boolean barHover = !dragging && mx >= x && mx < x + W && my >= y && my < y + 14;
		if (barHover || dragging) Glass.round(g, x + 2, y + 2, x + W - 2, y + 13, Glass.argb(0.08f, 0xFFFFFF));
		g.text(font, Component.literal("◆ " + DemonCanvas.fit(font, title.get(), W - 40)), x + 7, y + 4, Glass.accent(), true);
		g.text(font, Component.literal("⠿"), x + W - 12, y + 4, Glass.TEXT_DIM, false);
		// total
		Component total = Component.literal(coins(result.total())).withStyle(ChatFormatting.BOLD);
		g.text(font, total, x + 7, y + 17, Glass.GOLD, true);
		String count = result.entries().size() + (result.entries().size() == 1 ? " item" : " items")
				+ (result.unpriced() > 0 ? " · " + result.unpriced() + " no price" : "");
		g.text(font, Component.literal(count), x + 11 + font.width(total), y + 17, Glass.TEXT_DIM, false);
		Glass.line(g, x + 6, y + HEAD - 2, x + W - 6, y + HEAD - 1);
		// items
		List<Entry> list = result.entries();
		int rows = visibleRows();
		scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rows)));
		int ry = y + HEAD + 2;
		Entry hovered = null;
		for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
			Entry e = list.get(i);
			String value = e.priced() ? coins(e.total()) : "no price";
			int vw = font.width(value);
			Component name = e.count() > 1
					? Component.literal(e.count() + "× ").withStyle(ChatFormatting.GRAY).append(e.name())
					: e.name();
			boolean hov = mx >= x + 3 && mx < x + W - 3 && my >= ry - 1 && my < ry + ROW - 1;
			if (hov) {
				Glass.round(g, x + 3, ry - 1, x + W - 3, ry + ROW - 1, Glass.argb(0.08f, 0xFFFFFF));
				hovered = e;
			}
			g.text(font, DemonCanvas.fitComponent(font, name, W - 22 - vw), x + 7, ry, Glass.TEXT, false);
			g.text(font, Component.literal(value), x + W - 7 - vw, ry, e.priced() ? 0xFFE6E8EE : 0xFF8A8F9C, false);
			ry += ROW;
		}
		// footer: price for one of the hovered item, or how to scroll
		String foot;
		if (hovered != null && hovered.priced()) {
			foot = coins(hovered.each()) + " each" + (hovered.count() > 1 ? " · " + hovered.count() + "× = " + coins(hovered.total()) : "");
		} else if (list.size() > rows) {
			foot = "Scroll: " + (scroll + 1) + "-" + Math.min(list.size(), scroll + rows) + " of " + list.size();
		} else {
			foot = "Sorted by value";
		}
		g.text(font, Component.literal(DemonCanvas.fit(font, foot, W - 14)), x + 7, y + h - 11, Glass.TEXT_DIM, false);
		// scroll bar
		if (list.size() > rows) {
			int top = y + HEAD + 2;
			int view = rows * ROW;
			int thumb = Math.max(8, view * rows / list.size());
			int ty = top + (view - thumb) * scroll / Math.max(1, list.size() - rows);
			g.fill(x + W - 3, ty, x + W - 2, ty + thumb, Glass.argb(0.45f, 0xFFFFFF));
		}
	}
}
