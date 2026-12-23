package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.mixins.accessors.AbstractContainerScreenAccessor;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.Utils;
import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

/**
 * Your buddy next to the inventory, in a ring of your own buttons. One click on a button sends exactly the one command you
 * typed in for it (or opens a Demon page) - nothing is ever sent by itself, repeated or chained.
 */
public final class DemonBuddyRing {
	/** Middle of the buttons from the middle of the ring, and half a button. */
	static final int RADIUS = 60;
	static final int BUTTON = 11;
	private static final int HALF = RADIUS + BUTTON + 2;
	static final String[] PAGES = {"Dyes", "Item search", "Drop cards", "Inferno", "Custom name", "Auras", "Demon menu"};

	private static final Map<String, ItemStack> ICONS = new HashMap<>();
	private static DemonBuddySettings.@Nullable Button open;
	private static boolean moving;
	private static double grabX;
	private static double grabY;
	/** Where the ring was drawn last: middle, scale. */
	private static float cx;
	private static float cy;
	private static float scale = 1;

	private DemonBuddyRing() {}

	@Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, _, _) -> {
			if (!(screen instanceof InventoryScreen inventory)) return;
			open = null;
			moving = false;
			ScreenEvents.afterExtract(screen).register((_, g, mx, my, _) -> draw(mc, inventory, g, mx, my));
			ScreenMouseEvents.allowMouseClick(screen).register((_, e) -> !click(mc, inventory, e.x(), e.y(), e.button()));
		});
	}

	private static boolean visible() {
		DemonBuddySettings s = DemonBuddies.settings();
		return s.on && s.showInventory && Utils.isOnSkyblock() && !(s.hideDungeons && Utils.isInDungeons());
	}

	private static void place(Screen screen) {
		AbstractContainerScreenAccessor at = (AbstractContainerScreenAccessor) screen;
		DemonBuddySettings s = DemonBuddies.settings();
		int right = at.getX() + at.getImageWidth();
		// smaller when there is not enough room beside the inventory
		scale = Math.max(0.55f, Math.min(1f, (screen.width - right - 8) / (HALF * 2f)));
		float half = HALF * scale;
		cx = clamp(right + 6 + half + s.moveX, half, screen.width - half);
		cy = clamp(at.getY() + at.getImageHeight() / 2f - 8 + s.moveY, half, screen.height - half);
	}

	private static boolean overInventory(Screen screen, double mx, double my) {
		AbstractContainerScreenAccessor at = (AbstractContainerScreenAccessor) screen;
		return mx >= at.getX() && mx < at.getX() + at.getImageWidth() && my >= at.getY() && my < at.getY() + at.getImageHeight();
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(Math.max(min, max), v));
	}

	private static void draw(Minecraft mc, InventoryScreen screen, GuiGraphicsExtractor g, int mx, int my) {
		if (!visible()) return;
		DemonBuddySettings s = DemonBuddies.settings();
		if (moving) {
			if (mc.mouseHandler.isLeftPressed()) {
				s.moveX = (int) Math.round(mx - grabX);
				s.moveY = (int) Math.round(my - grabY);
			} else {
				moving = false;
				VoidSettings.save();
			}
		}
		place(screen);
		float lx = (mx - cx) / scale;
		float ly = (my - cy) / scale;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(scale, scale);
		boolean free = open == null && !overInventory(screen, mx, my);
		int over = free ? at(s, lx, ly) : -1;
		buttons(g, s.buttons, s.ring, over, -1);
		// the gear
		boolean gear = free && overGear(lx, ly);
		disc(g, HALF - 18, RADIUS - 4, 9, gear ? 0xFF000000 | DemonNameLook.mix(Glass.accentRgb(), 0x1A1824, 0.45f) : 0xFF1A1824, 0xFF8D83B5);
		g.centeredText(mc.font, Component.literal("⚙"), HALF - 18 + 1, RADIUS - 8, 0xFFFFFFFF);
		text(g, mc.font, s, HALF + 2);
		g.pose().popMatrix();

		// it looks after the mouse
		float yaw = clamp(lx / 110f, -0.7f, 0.7f) * 0.8f;
		buddy(g, s, cx, cy, scale, yaw, DemonBuddies.mine(true));

		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(scale, scale);
		if (over >= 0) name(g, mc.font, s.buttons, over);
		else if (gear) label(g, mc.font, "Buddy settings", HALF - 18, RADIUS - 28);
		if (open != null) panel(g, mc.font, open, lx, ly);
		g.pose().popMatrix();
	}

	/** Your buddy in the middle of the ring at this place; steps as often as chosen in the settings. */
	static void buddy(GuiGraphicsExtractor g, DemonBuddySettings s, float x, float y, float size, float yaw, DemonBuddies.Now now) {
		DemonBuddyLook look = s.look();
		int fps = s.fps;
		double t = fps <= 0 ? 1.3 : Math.floor(now.t() * fps) / fps;
		int half = Math.round(44 * size);
		int x0 = Math.round(x) - half;
		int y0 = Math.round(y) - half;
		float unit = 2.5f * size;
		// the head turns in steps too, else moving the mouse would draw a new picture every frame
		float turn = Math.round(yaw * 20) / 20f;
		var figure = new DemonBuddyPip.Figure(look, now.anim(), t, 0, 27 * size, unit, turn, 0.14f);
		DemonBuddyPip.show(g, false, List.of(figure), x0, y0, x0 + half * 2, y0 + half * 2);
	}

	/** The ring and its buttons around 0,0. */
	static void buttons(GuiGraphicsExtractor g, List<DemonBuddySettings.Button> all, boolean ring, int over, int chosen) {
		if (ring) {
			SlotTiles band = new SlotTiles();
			ring(band, RADIUS - 5, RADIUS + 5, 0x1CFFFFFF);
			disc(band, 0, 0, RADIUS - 5, 0x400A0812);
			band.draw(g);
		}
		for (int i = 0; i < all.size(); i++) {
			DemonBuddySettings.Button b = all.get(i);
			int x = bx(i, all.size());
			int y = by(i, all.size());
			boolean on = i == over || i == chosen;
			disc(g, x, y, BUTTON, on ? 0xFF000000 | DemonNameLook.mix(Glass.accentRgb(), 0x1A1824, 0.45f) : 0xDC1A1824, 0xFF000000 | DemonBuddySettings.rgb(b.color, 0x8D83B5));
			g.item(icon(b.icon), x - 8, y - 8);
		}
	}

	static int bx(int i, int n) {
		return (int) Math.round(Math.sin(i * Math.PI * 2 / n) * RADIUS);
	}

	static int by(int i, int n) {
		return (int) -Math.round(Math.cos(i * Math.PI * 2 / n) * RADIUS);
	}

	private static int at(DemonBuddySettings s, float x, float y) {
		for (int i = 0; i < s.buttons.size(); i++) {
			float dx = x - bx(i, s.buttons.size());
			float dy = y - by(i, s.buttons.size());
			if (dx * dx + dy * dy <= BUTTON * BUTTON) return i;
		}
		return -1;
	}

	private static boolean overGear(float x, float y) {
		float dx = x - (HALF - 18);
		float dy = y - (RADIUS - 4);
		return dx * dx + dy * dy <= 100;
	}

	static void name(GuiGraphicsExtractor g, Font font, List<DemonBuddySettings.Button> all, int i) {
		label(g, font, all.get(i).name, bx(i, all.size()), by(i, all.size()) - BUTTON - 14);
	}

	private static void label(GuiGraphicsExtractor g, Font font, String text, int x, int y) {
		int w = font.width(text) / 2 + 5;
		Glass.round(g, x - w, y, x + w, y + 13, 0xF017131F);
		Glass.rimColor(g, x - w, y, x + w, y + 13, 1f, 0x6D4BB0);
		g.centeredText(font, Component.literal(text), x, y + 3, Glass.TEXT);
	}

	/** The lines under the ring, centred on x = 0. */
	static void text(GuiGraphicsExtractor g, Font font, DemonBuddySettings s, int y) {
		for (DemonBuddyText.Shown l : DemonBuddyText.lines(s, false)) {
			int w = font.width(l.text());
			if (l.dark()) Glass.round(g, -w / 2 - 4, y - 2, w - w / 2 + 4, y + 10, 0xBC0E0B16);
			g.text(font, l.text(), -w / 2, y, 0xFFFFFFFF, true);
			y += 13;
		}
	}

	// ---- the number panel ----

	private static int count(DemonBuddySettings.Button b) {
		return Math.max(0, Math.min(36, b.to - b.from + 1));
	}

	private static final int CELL = 20;

	private static int panelTop(DemonBuddySettings.Button b) {
		return -(count(b) + 5) / 6 * CELL / 2 - 12;
	}

	static void panel(GuiGraphicsExtractor g, Font font, DemonBuddySettings.Button b, float x, float y) {
		int n = count(b);
		int top = panelTop(b);
		int w = 3 * CELL + 4;
		int bottom = top + 18 + (n + 5) / 6 * CELL + 4;
		// solid enough to read it over the buddy
		Glass.round(g, -w, top, w, bottom, 0xF21E2026);
		Glass.rim(g, -w, top, w, bottom, 0.25f);
		g.text(font, Component.literal(DemonCanvas.fit(font, b.name, w * 2 - 24)), -w + 6, top + 5, Glass.accent(), true);
		boolean close = x >= w - 16 && x < w - 2 && y >= top + 2 && y < top + 16;
		g.centeredText(font, Component.literal("✕"), w - 9, top + 5, close ? 0xFFF09595 : Glass.TEXT);
		for (int i = 0; i < n; i++) {
			int cx0 = -w + 4 + i % 6 * CELL;
			int cy0 = top + 18 + i / 6 * CELL;
			boolean h = x >= cx0 && x < cx0 + CELL - 1 && y >= cy0 && y < cy0 + CELL - 1;
			Glass.round(g, cx0, cy0, cx0 + CELL - 1, cy0 + CELL - 1, h ? Glass.argb(0.5f, Glass.accentRgb()) : Glass.argb(0.10f, 0xFFFFFF));
			g.centeredText(font, Component.literal(Integer.toString(b.from + i)), cx0 + CELL / 2, cy0 + 6, Glass.TEXT);
		}
	}

	/** The number under the mouse, or null. */
	private static @Nullable Integer number(DemonBuddySettings.Button b, float x, float y) {
		int top = panelTop(b);
		int w = 3 * CELL + 4;
		int col = (int) Math.floor((x + w - 4) / CELL);
		int row = (int) Math.floor((y - top - 18) / CELL);
		int i = row * 6 + col;
		return col < 0 || col > 5 || row < 0 || i >= count(b) ? null : b.from + i;
	}

	private static boolean click(Minecraft mc, InventoryScreen screen, double mx, double my, int button) {
		if (!visible() || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
		place(screen);
		float x = (float) (mx - cx) / scale;
		float y = (float) (my - cy) / scale;
		DemonBuddySettings s = DemonBuddies.settings();
		if (open != null) {
			DemonBuddySettings.Button b = open;
			Integer n = number(b, x, y);
			int w = 3 * CELL + 4;
			int top = panelTop(b);
			boolean inside = x >= -w && x < w && y >= top && y < top + 18 + (count(b) + 5) / 6 * CELL + 4;
			if (n != null) {
				open = null;
				send(b.command.replace("{n}", n.toString()));
				return true;
			}
			if (!inside || x >= w - 16 && y < top + 16) open = null;
			return inside || x * x + y * y < HALF * HALF;
		}
		// your items always come first, wherever the ring was moved to
		if (overInventory(screen, mx, my)) return false;
		int i = at(s, x, y);
		if (i >= 0) {
			press(mc, screen, s.buttons.get(i));
			return true;
		}
		if (overGear(x, y)) {
			mc.gui.setScreen(new DemonBuddyScreen(null));
			return true;
		}
		if (x * x + y * y < 40 * 40) {
			if (mc.hasShiftDown()) {
				moving = true;
				grabX = mx - s.moveX;
				grabY = my - s.moveY;
			} else {
				DemonBuddies.trigger("click");
			}
			return true;
		}
		return false;
	}

	private static void press(Minecraft mc, Screen screen, DemonBuddySettings.Button b) {
		switch (b.type) {
			case "PANEL" -> open = b;
			case "PAGE" -> mc.gui.setScreen(switch (b.command) {
				case "Dyes" -> new DemonDyesScreen(null);
				case "Item search" -> new VoidSpotlightScreen(screen);
				case "Drop cards" -> new VoidDropsScreen(null);
				case "Inferno" -> new DemonInfernoScreen(null);
				case "Custom name" -> new DemonNameScreen(null);
				case "Auras" -> new DemonAuraScreen(null);
				default -> new VoidMenuScreen(null);
			});
			default -> send(b.command);
		}
	}

	/** Only commands, never chat; one click, one command. */
	private static void send(String command) {
		String c = command.strip();
		if (c.length() < 2 || !c.startsWith("/") || c.length() > 200) return;
		MessageScheduler.INSTANCE.sendMessageAfterCooldown(c, true);
	}

	// ---- drawing helpers ----

	/** An item by its Minecraft id ("minecraft:bone") or its SkyBlock id ("HYPERION"). */
	static ItemStack icon(String id) {
		ItemStack known = ICONS.get(id);
		if (known != null) return known;
		ItemStack stack = null;
		String key = id.strip();
		if (!key.contains(":") && ItemRepository.filesImported()) {
			FlexibleItemStack repo = ItemRepository.getItemStack(key.toUpperCase(java.util.Locale.ROOT).replace(' ', '_'));
			if (repo != null) stack = repo.getStackOrEmpty();
		}
		if (stack == null || stack.isEmpty()) {
			Identifier mc = Identifier.tryParse(key.toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
			if (mc != null && BuiltInRegistries.ITEM.containsKey(mc)) stack = new ItemStack(BuiltInRegistries.ITEM.getValue(mc));
		}
		boolean found = stack != null && !stack.isEmpty();
		if (!found) stack = new ItemStack(Items.BARRIER);
		// not found may only mean the item list is still loading: look again later
		if (found || ItemRepository.filesImported()) {
			if (ICONS.size() > 200) ICONS.clear();
			ICONS.put(id, stack);
		}
		return stack;
	}

	private static void disc(GuiGraphicsExtractor g, int x, int y, int r, int fill, int edge) {
		SlotTiles t = new SlotTiles();
		disc(t, x, y, r, edge);
		disc(t, x, y, r - 1, fill | 0xFF000000);
		t.draw(g);
	}

	private static void disc(SlotTiles t, int x, int y, int r, int color) {
		for (int j = -r; j < r; j++) {
			int w = (int) Math.round(Math.sqrt(r * r - (j + 0.5) * (j + 0.5)));
			t.fill(x - w, y + j, x + w, y + j + 1, color);
		}
	}

	private static void ring(SlotTiles t, int in, int out, int color) {
		for (int j = -out; j < out; j++) {
			double q = (j + 0.5) * (j + 0.5);
			int w = (int) Math.round(Math.sqrt(out * out - q));
			int h = q < in * in ? (int) Math.round(Math.sqrt(in * in - q)) : 0;
			if (h == 0) {
				t.fill(-w, j, w, j + 1, color);
			} else {
				t.fill(-w, j, -h, j + 1, color);
				t.fill(h, j, w, j + 1, color);
			}
		}
	}
}
