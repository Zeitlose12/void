package de.hysky.skyblocker.voidmod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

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

import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

/**
 * Hypixel's recipe menu (opened by Quick Supercraft) in Demon's glass look: the recipe, the ingredients
 * with a Bazaar shortcut, what Hypixel says about your materials, and "Craften". "Craften" is exactly one
 * click on Hypixel's Supercraft button (the golden pickaxe), "Max" one shift-click - Hypixel does the crafting.
 */
public class DemonSupercraftScreen extends AbstractContainerScreen<ChestMenu> {
	private static final int W = 300;
	private static final int H = 224;
	private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
	private static final int RESULT = 25;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private @Nullable ItemStack hovered;

	public DemonSupercraftScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 166);
	}

	@Override
	protected void init() {
		super.init();
		canvas.layout(this.width, this.height);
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

	@Override
	public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		hovered = null;
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		g.text(this.font, Component.literal("⚒ Supercraft · ").withStyle(ChatFormatting.BOLD)
				.append(Component.literal(DemonCanvas.fit(this.font, this.title.getString(), 150))), 12, 12, Glass.TEXT, false);
		canvas.button(g, this.font, mx, my, W - 96, 8, 66, 16, "⇄ Klassisch", false, this::classic);
		canvas.button(g, this.font, mx, my, W - 26, 8, 16, 16, "✕", false, this::onClose);

		// recipe grid → result
		int gx = 14;
		int gy = 36;
		for (int i = 0; i < GRID.length; i++) {
			int x = gx + (i % 3) * 21;
			int y = gy + (i / 3) * 21;
			g.fill(x, y, x + 20, y + 20, Glass.argb(0.35f, 0x000000));
			Glass.rim(g, x, y, x + 20, y + 20, 0.18f);
			slotItem(g, mx, my, item(GRID[i]), x + 2, y + 2);
		}
		g.text(this.font, Component.literal("→"), gx + 70, gy + 27, Glass.TEXT_DIM, false);
		g.fill(gx + 84, gy + 19, gx + 108, gy + 43, Glass.argb(0.3f, 0xC77DFF));
		Glass.rim(g, gx + 84, gy + 19, gx + 108, gy + 43, 0.4f);
		slotItem(g, mx, my, item(RESULT), gx + 88, gy + 23);

		// ingredients with amount and a Bazaar shortcut
		int lx = 132;
		int ly = 34;
		g.text(this.font, Component.literal("Zutaten"), lx, ly, Glass.TEXT_DIM, false);
		ly += 12;
		for (Map.Entry<String, ItemStack> e : ingredients().entrySet()) {
			if (ly > 132) break;
			ItemStack s = e.getValue();
			Glass.tile(g, lx, ly, W - 12, ly + 20, 1f, false);
			slotItem(g, mx, my, s.copyWithCount(1), lx + 2, ly + 2);
			g.text(this.font, Component.literal(DemonCanvas.fit(this.font, e.getKey(), 74)), lx + 22, ly + 6, Glass.TEXT, false);
			g.text(this.font, Component.literal("×" + s.getCount()), lx + 100, ly + 6, Glass.GOLD, false);
			String name = e.getKey();
			canvas.button(g, this.font, mx, my, W - 52, ly + 3, 38, 14, "Bazaar", false,
					() -> MessageScheduler.INSTANCE.sendMessageAfterCooldown("/bz " + name, true));
			ly += 22;
		}

		// what Hypixel says on the Supercraft button (enough materials or not)
		int craft = find(Items.GOLDEN_PICKAXE, "supercraft");
		int sy = 112;
		if (craft >= 0) {
			List<Component> lore = item(craft).getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
			int shown = 0;
			for (Component line : lore) {
				if (line.getString().isBlank()) continue;
				if (shown == 4) break;
				g.text(this.font, line, 14, sy, 0xFFFFFFFF, false);
				sy += 10;
				shown++;
			}
		} else {
			g.text(this.font, Component.literal("Supercraft-Knopf nicht gefunden – nutze ⇄ Klassisch."), 14, sy, Glass.TEXT_DIM, false);
		}

		// buttons
		int by = H - 34;
		if (craft >= 0) {
			canvas.button(g, this.font, mx, my, 12, by, 150, 22, "Craften", true, () -> click(craft, false));
			canvas.button(g, this.font, mx, my, 168, by, 70, 22, "Max (Shift)", false, () -> click(craft, true));
		}
		int back = find(Items.ARROW, "go back");
		if (back >= 0) canvas.button(g, this.font, mx, my, W - 56, by, 44, 22, "‹ Zurück", false, () -> click(back, false));
		canvas.end(g);
		if (hovered != null) g.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
	}

	private void slotItem(GuiGraphicsExtractor g, int mx, int my, ItemStack s, int x, int y) {
		if (decoration(s)) return;
		g.item(s, x, y);
		g.itemDecorations(this.font, s, x, y);
		if (DemonCanvas.over(mx, my, x, y, x + 16, y + 16)) hovered = s;
	}

	/** The recipe's ingredients, same items added up, in the order they appear. */
	private Map<String, ItemStack> ingredients() {
		Map<String, ItemStack> out = new LinkedHashMap<>();
		for (int slot : GRID) {
			ItemStack s = item(slot);
			if (decoration(s)) continue;
			String name = s.getHoverName().getString();
			ItemStack sum = out.get(name);
			if (sum == null) out.put(name, s.copy());
			else sum.grow(s.getCount());
		}
		return out;
	}

	private void click(int slot, boolean shift) {
		if (this.minecraft == null || this.minecraft.gameMode == null || this.minecraft.player == null) return;
		this.minecraft.gameMode.handleContainerInput(this.menu.containerId, slot, 0, shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, this.minecraft.player);
		// Hypixel's buttons can't be picked up; don't show it on the cursor until the server answers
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
		if (event.button() != 0) return true;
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
