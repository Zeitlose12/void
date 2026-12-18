package de.hysky.skyblocker.voidmod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

/**
 * Hypixel's recipe menu (opened by Quick Supercraft) in Demon's glass look: the recipe, the ingredients
 * with a Bazaar shortcut, what Hypixel says about your materials, and "Craft". "Craft" is exactly one
 * click on Hypixel's Supercraft button (the golden pickaxe), "Max" one shift-click - Hypixel does the crafting.
 * Clicking an ingredient is one click on it in Hypixel's menu (Hypixel then opens that item's recipe); the
 * window stays in place while Hypixel sends the next menu, so switching between recipes doesn't flicker.
 */
public class DemonSupercraftScreen extends AbstractContainerScreen<ChestMenu> {
	private static final int W = 280;
	private static final int H = 206;
	private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
	private static final int RESULT = 25;
	/** If Hypixel's menu has items but no Supercraft button after this long, it isn't a recipe: show it normally. */
	private static final long NOT_A_RECIPE_MS = 700;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private final long openedAt = System.currentTimeMillis();
	/** When this window last saw Hypixel's Supercraft button (0: never). */
	private long craftSeenAt;
	private Font ui;
	private @Nullable ItemStack hovered;
	private boolean failed;

	public DemonSupercraftScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
		this.ui = this.font;
		canvas.maxPixels = 3;
		if (DemonSupercraft.takeContinued()) canvas.noAnimation();
	}

	@Override
	protected void init() {
		super.init();
		canvas.layout(this.width, this.height);
		ui = DemonFont.get(DemonFont.pixels(canvas));
	}

	private int menuSlots() {
		return this.menu.getRowCount() * 9;
	}

	private ItemStack item(int slot) {
		return slot >= 0 && slot < menuSlots() ? this.menu.getSlot(slot).getItem() : ItemStack.EMPTY;
	}

	private static boolean decoration(ItemStack s) {
		return s.isEmpty() || s.is(Items.STAINED_GLASS_PANE.black()) || s.is(Items.STAINED_GLASS_PANE.gray())
				|| s.is(Items.GLASS_PANE) || s.getHoverName().getString().isBlank();
	}

	/** The first slot holding this kind of item (or whose name contains the text), -1 if none. */
	private int find(net.minecraft.world.item.Item kind, String name) {
		for (int i = 0; i < menuSlots(); i++) {
			ItemStack s = item(i);
			if (s.isEmpty()) continue;
			if (s.is(kind) || (!name.isEmpty() && s.getHoverName().getString().toLowerCase(Locale.ENGLISH).contains(name))) return i;
		}
		return -1;
	}

	private boolean loaded() {
		for (int i = 0; i < menuSlots(); i++) {
			if (!decoration(item(i))) return true;
		}
		return false;
	}

	@Override
	public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (failed) return;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		hovered = null;
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY))) {
			// never crash the game: show Hypixel's normal menu instead
			failed = true;
			if (this.minecraft != null) this.minecraft.execute(this::classic);
			return;
		}
		if (hovered != null) g.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		boolean loaded = loaded();
		int craft = find(Items.GOLDEN_PICKAXE, "supercraft");
		// Hypixel changes the Supercraft button for a moment while it crafts or asks for the amount: only a menu that never
		// had a Supercraft button is not a recipe (shown normally then)
		if (craft >= 0) craftSeenAt = System.currentTimeMillis();
		if (loaded && craft < 0 && craftSeenAt == 0 && System.currentTimeMillis() - openedAt > NOT_A_RECIPE_MS && this.minecraft != null) {
			failed = true;
			this.minecraft.execute(this::classic);
			return;
		}
		float px = DemonFont.pixels(canvas);
		canvas.begin(g);
		boolean floating = Glass.floatingShops();
		if (floating) {
			// style C: title, recipe, ingredients, Hypixel's text and the buttons each float on their own
			Glass.floating(g, 0, 0, W, 30, 1f);
			Glass.floating(g, 0, 34, 120, 108, 1f);
			Glass.floating(g, 124, 34, W, 108, 1f);
			Glass.floating(g, 0, 112, W, H - 34, 1f);
			Glass.floating(g, 0, H - 31, W, H, 1f);
		} else {
			Glass.panel(g, 0, 0, W, H, 1f);
		}

		// title bar
		int close = W - 24;
		canvas.button(g, ui, mx, my, close, 8, 16, 16, "✕", false, this::onClose);
		int classicW = ui.width("⇄ Classic") + 14;
		canvas.button(g, ui, mx, my, close - 4 - classicW, 8, classicW, 16, "⇄ Classic", false, this::classic);
		int titleW = close - 4 - classicW - 18;
		Component head = DemonFont.bold("Supercraft", px);
		g.text(ui, head, 12, 12, Glass.TEXT, true);
		int nameX = 12 + ui.width(head) + 6;
		g.text(ui, Component.literal(DemonCanvas.fit(ui, this.title.getString(), titleW - (nameX - 12))), nameX, 12, Glass.TEXT_DIM, true);
		if (!floating) g.fill(1, 30, W - 1, 31, Glass.argb(0.45f, Glass.accentRgb()));

		if (!loaded) {
			g.centeredText(ui, Component.literal("loading …"), W / 2, H / 2 - 4, Glass.TEXT_DIM);
			canvas.end(g);
			return;
		}

		// recipe grid → result (click an ingredient = Hypixel opens its recipe)
		int gx = 12;
		int gy = 40;
		for (int i = 0; i < GRID.length; i++) {
			int x = gx + (i % 3) * 21;
			int y = gy + (i / 3) * 21;
			Glass.round(g, x, y, x + 20, y + 20, Glass.argb(0.30f, 0x000000));
			slotItem(g, mx, my, item(GRID[i]), x + 2, y + 2);
			int slot = GRID[i];
			if (!decoration(item(slot))) canvas.hit(x, y, x + 20, y + 20, () -> open(slot));
		}
		g.text(ui, Component.literal("→"), gx + 68, gy + 27, Glass.TEXT_DIM, true);
		Glass.round(g, gx + 80, gy + 19, gx + 104, gy + 43, Glass.argb(0.25f, Glass.accentRgb()));
		Glass.rimColor(g, gx + 80, gy + 19, gx + 104, gy + 43, 0.7f, Glass.accentRgb());
		slotItem(g, mx, my, item(RESULT), gx + 84, gy + 23);

		// ingredients with amount and a Bazaar shortcut
		int lx = 126;
		int rx = W - 10;
		int ly = 38;
		g.text(ui, Component.literal("Ingredients"), lx, ly, Glass.TEXT_DIM, true);
		ly += 12;
		int bazaarW = ui.width("Bazaar") + 12;
		for (Map.Entry<String, IngredientRow> e : ingredients().entrySet()) {
			if (ly > 104) break;
			ItemStack s = e.getValue().stack;
			int slot = e.getValue().slot;
			boolean h = DemonCanvas.over(mx, my, lx, ly, rx - bazaarW - 4, ly + 18);
			Glass.tile(g, lx, ly, rx, ly + 18, 1f, h);
			slotItem(g, mx, my, s.copyWithCount(1), lx + 1, ly + 1);
			String count = "×" + s.getCount();
			int countX = rx - bazaarW - 6 - ui.width(count);
			g.text(ui, Component.literal(DemonCanvas.fit(ui, e.getKey(), countX - (lx + 20) - 4)), lx + 20, ly + 5, Glass.TEXT, true);
			g.text(ui, Component.literal(count), countX, ly + 5, Glass.GOLD, true);
			canvas.hit(lx, ly, rx - bazaarW - 4, ly + 18, () -> open(slot));
			String name = e.getKey();
			canvas.button(g, ui, mx, my, rx - bazaarW - 2, ly + 2, bazaarW, 14, "Bazaar", false,
					() -> MessageScheduler.INSTANCE.sendMessageAfterCooldown("/bz " + name, true));
			ly += 20;
		}

		// what Hypixel says on the Supercraft button (enough materials or not)
		int sy = floating ? 117 : 112;
		boolean missing = false;
		if (craft >= 0) {
			List<Component> lore = item(craft).getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
			int shown = 0;
			for (Component line : lore) {
				String text = line.getString();
				if (text.isBlank()) continue;
				if (text.toLowerCase(Locale.ENGLISH).contains("missing")) missing = true;
				if (shown == 5) continue;
				g.text(ui, line, 12, sy, 0xFFFFFFFF, true);
				sy += 10;
				shown++;
			}
		}

		// buttons: each as wide as its text, "Craft" takes the rest
		int by = floating ? H - 26 : H - 30;
		int backW = 0;
		int back = find(Items.ARROW, "go back");
		if (back >= 0) {
			backW = ui.width("‹ Back") + 14;
			canvas.button(g, ui, mx, my, W - 10 - backW, by, backW, floating ? 18 : 20, "‹ Back", false, () -> open(back));
		}
		if (craft >= 0) {
			int maxW = ui.width("Max (Shift)") + 14;
			int amountW = ui.width("Amount…") + 14;
			int craftW = W - 20 - maxW - 6 - amountW - 6 - (backW > 0 ? backW + 6 : 0);
			if (missing) {
				// nothing to craft: a dimmed button that does nothing
				Glass.tile(g, 10, by, 10 + craftW, by + (floating ? 18 : 20), 0.6f, false);
				g.centeredText(ui, Component.literal("Missing ingredients"), 10 + craftW / 2, by + (floating ? 5 : 6), Glass.TEXT_DIM);
			} else {
				canvas.button(g, ui, mx, my, 10, by, craftW, floating ? 18 : 20, "Craft", true, () -> click(craft, false));
			}
			// Hypixel's own way to craft a chosen amount: a right click on Supercraft opens its sign ("Enter amount of crafts");
			// a right click on "Craft" does the same
			canvas.button(g, ui, mx, my, 10 + craftW + 6, by, amountW, floating ? 18 : 20, "Amount…", false, () -> amount(craft));
			canvas.button(g, ui, mx, my, 10 + craftW + 6 + amountW + 6, by, maxW, floating ? 18 : 20, "Max (Shift)", false, () -> click(craft, true));
			if (!missing) canvas.rightHit(10, by, 10 + craftW, by + (floating ? 18 : 20), () -> amount(craft));
		}
		canvas.end(g);
	}

	private void slotItem(GuiGraphicsExtractor g, int mx, int my, ItemStack s, int x, int y) {
		if (decoration(s)) return;
		g.item(s, x, y);
		g.itemDecorations(this.font, s, x, y);
		if (DemonCanvas.over(mx, my, x, y, x + 16, y + 16)) hovered = s;
	}

	private record IngredientRow(ItemStack stack, int slot) {}

	/** The recipe's ingredients, same items added up, in the order they appear (with their first slot). */
	private Map<String, IngredientRow> ingredients() {
		Map<String, IngredientRow> out = new LinkedHashMap<>();
		for (int slot : GRID) {
			ItemStack s = item(slot);
			if (decoration(s)) continue;
			String name = s.getHoverName().getString();
			IngredientRow row = out.get(name);
			if (row == null) out.put(name, new IngredientRow(s.copy(), slot));
			else row.stack.grow(s.getCount());
		}
		return out;
	}

	/** One click on an item or button in Hypixel's menu that opens another menu; keep this look for it. */
	private void open(int slot) {
		DemonSupercraft.continueNext();
		click(slot, false);
	}

	/** One right click on Hypixel's Supercraft button: Hypixel opens its sign to type how many to craft. */
	private void amount(int slot) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return;
		DemonSupercraft.continueAfterCraft();
		this.minecraft.gameMode.handleContainerInput(this.menu.containerId, slot, 1, ContainerInput.PICKUP, this.minecraft.player);
		this.menu.setCarried(ItemStack.EMPTY);
	}

	private void click(int slot, boolean shift) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return;
		// after crafting Hypixel shows the recipe again: keep it in this look
		DemonSupercraft.continueAfterCraft();
		this.minecraft.gameMode.handleContainerInput(this.menu.containerId, slot, 0, shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, this.minecraft.player);
		// Hypixel's buttons can't be picked up; don't show it on the cursor until the server answers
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
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
			canvas.clickRight(event.x(), event.y());
			return true;
		}
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return true;
		canvas.click(event.x(), event.y());
		return true;
	}

	/** Swallowed: the vanilla chest under the window must never get the release click. */
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
