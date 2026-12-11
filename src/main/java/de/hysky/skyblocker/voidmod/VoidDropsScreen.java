package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Drop card settings: switches for RNG, dye and trophy cards, and your own RNG drop list.
 * "+ Add drop" opens a search with item pictures; click an item to add it. On every drop you pick a
 * design, ▶ shows a test card, ✕ removes it.
 */
public class VoidDropsScreen extends Screen {
	private static final int W = 320;
	private static final int ROW = 22;
	private final @Nullable Screen parent;
	private final Map<String, ItemStack> stacks = new HashMap<>();
	private @Nullable EditBox search;
	private boolean picking;
	private List<FlexibleItemStack> results = new ArrayList<>();
	private int scroll;
	private int x0;
	private int y0;
	private int x1;
	private int y1;

	public VoidDropsScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Drop cards"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int h = Math.min(250, this.height - 20);
		x0 = (this.width - W) / 2;
		x1 = x0 + W;
		y0 = (this.height - h) / 2;
		y1 = y0 + h;
		search = null;
		if (picking) {
			EditBox box = new EditBox(this.font, x0 + 12, y0 + 66, W - 24, 16, Component.literal("Search"));
			box.setHint(Component.literal("Item suchen…").withStyle(ChatFormatting.GRAY));
			box.setResponder(this::runSearch);
			this.addRenderableWidget(box);
			this.setInitialFocus(box);
			search = box;
			runSearch(box.getValue());
		}
	}

	private void runSearch(String query) {
		String q = query.trim().toLowerCase(Locale.ROOT);
		if (q.length() < 2) {
			results = new ArrayList<>();
			return;
		}
		results = ItemRepository.getItemsStream()
				.filter(s -> s.getStack() != null && s.getStackOrEmpty().getHoverName().getString().toLowerCase(Locale.ROOT).contains(q))
				.limit(64)
				.toList();
	}

	private ItemStack stack(String id) {
		return stacks.computeIfAbsent(id, k -> {
			FlexibleItemStack s = ItemRepository.getItemStack(k);
			return s == null ? ItemStack.EMPTY : s.getStackOrEmpty();
		});
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		Glass.panel(g, x0, y0, x1, y1, 1f);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		VoidDrops.Data d = VoidDrops.get();
		g.text(this.font, Component.literal("Drop cards").withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 10, Glass.TEXT, false);
		g.text(this.font, Component.literal("✕"), x1 - 16, y0 + 10, hover(mouseX, mouseY, x1 - 20, y0 + 6, x1 - 6, y0 + 20) ? Glass.TEXT : Glass.TEXT_DIM, false);

		// switches: RNG, dye (+ design), trophy (+ design)
		int y = y0 + 28;
		int x = x0 + 12;
		x = switchChip(g, mouseX, mouseY, x, y, "RNG", d.rng, null) + 8;
		x = switchChip(g, mouseX, mouseY, x, y, "Dye", d.dye, DropDesign.byName(d.dyeDesign, DropDesign.DYE)) + 8;
		switchChip(g, mouseX, mouseY, x, y, "Trophy", d.trophy, DropDesign.byName(d.trophyDesign, DropDesign.TROPHY));
		String time = "Dauer " + String.format(Locale.GERMAN, "%.1f", d.seconds) + " s  −  +";
		g.text(this.font, Component.literal(time), x1 - 12 - this.font.width(time), y + 5, Glass.TEXT_DIM, false);

		g.fill(x0 + 10, y0 + 50, x1 - 10, y0 + 51, Glass.argb(0.15f, 0xFFFFFF));
		if (picking) {
			renderPicker(g, mouseX, mouseY);
			DropCard.draw(g);
			return;
		}
		g.text(this.font, Component.literal("Deine RNG-Drops (" + d.drops.size() + ")"), x0 + 12, y0 + 58, Glass.TEXT, false);
		boolean addHover = hover(mouseX, mouseY, x1 - 92, y0 + 54, x1 - 12, y0 + 70);
		Glass.tile(g, x1 - 92, y0 + 54, x1 - 12, y0 + 70, 1f, addHover);
		g.centeredText(this.font, Component.literal("+ Drop hinzufügen"), x1 - 52, y0 + 58, Glass.ACCENT);

		int top = y0 + 76;
		int bottom = y1 - 10;
		int visible = (bottom - top) / ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, d.drops.size() - visible)));
		g.enableScissor(x0 + 6, top, x1 - 6, bottom);
		for (int i = scroll; i < d.drops.size() && i < scroll + visible + 1; i++) {
			VoidDrops.Entry e = d.drops.get(i);
			int ry = top + (i - scroll) * ROW;
			boolean rowHover = hover(mouseX, mouseY, x0 + 10, ry, x1 - 10, ry + ROW - 2);
			Glass.tile(g, x0 + 10, ry, x1 - 10, ry + ROW - 2, 1f, rowHover);
			ItemStack s = stack(e.id);
			g.item(s, x0 + 14, ry + 2);
			String name = s.isEmpty() ? e.id : s.getHoverName().getString();
			while (name.length() > 3 && this.font.width(name) > W - 150) name = name.substring(0, name.length() - 2) + "…";
			g.text(this.font, Component.literal(name), x0 + 36, ry + 6, Glass.TEXT, false);
			DropDesign design = e.design();
			int chipX = x1 - 112;
			boolean chipHover = hover(mouseX, mouseY, chipX, ry + 3, chipX + 60, ry + 17);
			g.fill(chipX, ry + 3, chipX + 60, ry + 17, Glass.argb(chipHover ? 0.45f : 0.3f, design.color(System.currentTimeMillis(), 0)));
			g.centeredText(this.font, Component.literal(design.label), chipX + 30, ry + 6, Glass.TEXT);
			g.text(this.font, Component.literal("▶"), x1 - 44, ry + 6, hover(mouseX, mouseY, x1 - 48, ry, x1 - 34, ry + ROW - 2) ? Glass.ACCENT : Glass.TEXT_DIM, false);
			g.text(this.font, Component.literal("✕"), x1 - 26, ry + 6, hover(mouseX, mouseY, x1 - 30, ry, x1 - 14, ry + ROW - 2) ? 0xFFFF6B6B : Glass.TEXT_DIM, false);
		}
		g.disableScissor();
		if (d.drops.isEmpty()) {
			g.centeredText(this.font, Component.literal("Noch keine Drops – füg oben einen hinzu."), (x0 + x1) / 2, top + 20, Glass.TEXT_DIM);
		}
		DropCard.draw(g);
	}

	private void renderPicker(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.text(this.font, Component.literal("Drop hinzufügen"), x0 + 12, y0 + 56, Glass.TEXT, false);
		boolean backHover = hover(mouseX, mouseY, x1 - 70, y0 + 52, x1 - 12, y0 + 64);
		g.text(this.font, Component.literal("‹ Zurück"), x1 - 60, y0 + 54, backHover ? Glass.TEXT : Glass.TEXT_DIM, false);
		int top = y0 + 88;
		int cols = (W - 24) / 20;
		if (results.isEmpty()) {
			g.centeredText(this.font, Component.literal("Mindestens 2 Buchstaben eintippen"), (x0 + x1) / 2, top + 12, Glass.TEXT_DIM);
			return;
		}
		for (int i = 0; i < results.size(); i++) {
			int cx = x0 + 12 + (i % cols) * 20;
			int cy = top + (i / cols) * 20;
			if (cy + 18 > y1 - 8) break;
			ItemStack s = results.get(i).getStackOrEmpty();
			boolean h = hover(mouseX, mouseY, cx, cy, cx + 18, cy + 18);
			Glass.tile(g, cx, cy, cx + 18, cy + 18, 1f, h);
			g.item(s, cx + 1, cy + 1);
			if (h) g.setTooltipForNextFrame(this.font, s, mouseX, mouseY);
		}
	}

	private int switchChip(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on, @Nullable DropDesign design) {
		int w = 30 + this.font.width(label) + (design == null ? 0 : this.font.width(design.label) + 12);
		Glass.tile(g, x, y, x + w, y + 18, 1f, hover(mx, my, x, y, x + w, y + 18));
		Glass.toggle(g, x + 5, y + 4, on, 1f);
		g.text(this.font, Component.literal(label), x + 27, y + 5, Glass.TEXT, false);
		if (design != null) {
			int dx = x + 30 + this.font.width(label);
			g.text(this.font, Component.literal(design.label), dx + 2, y + 5, Glass.argb(1f, design.color(System.currentTimeMillis(), 0)), false);
		}
		return x + w;
	}

	private static boolean hover(double mx, double my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() != 0) return false;
		double mx = event.x();
		double my = event.y();
		VoidDrops.Data d = VoidDrops.get();
		if (hover(mx, my, x1 - 20, y0 + 6, x1 - 6, y0 + 20)) {
			onClose();
			return true;
		}
		// switches
		int y = y0 + 28;
		int x = x0 + 12;
		int[] widths = {
				30 + this.font.width("RNG"),
				30 + this.font.width("Dye") + this.font.width(DropDesign.byName(d.dyeDesign, DropDesign.DYE).label) + 12,
				30 + this.font.width("Trophy") + this.font.width(DropDesign.byName(d.trophyDesign, DropDesign.TROPHY).label) + 12};
		for (int i = 0; i < 3; i++) {
			if (hover(mx, my, x, y, x + widths[i], y + 18)) {
				boolean onDesign = i > 0 && mx > x + 30 + this.font.width(i == 1 ? "Dye" : "Trophy");
				if (i == 0) d.rng = !d.rng;
				else if (i == 1 && onDesign) d.dyeDesign = DropDesign.byName(d.dyeDesign, DropDesign.DYE).next().name();
				else if (i == 1) d.dye = !d.dye;
				else if (onDesign) d.trophyDesign = DropDesign.byName(d.trophyDesign, DropDesign.TROPHY).next().name();
				else d.trophy = !d.trophy;
				VoidDrops.save();
				return true;
			}
			x += widths[i] + 8;
		}
		// card time − +
		String time = "Dauer " + String.format(Locale.GERMAN, "%.1f", d.seconds) + " s  −  +";
		int tx = x1 - 12 - this.font.width(time);
		if (my >= y && my < y + 18 && mx >= tx && mx < x1 - 12) {
			int plusX = x1 - 12 - this.font.width("+");
			int minusX = x1 - 12 - this.font.width("−  +");
			if (mx >= plusX - 2) d.seconds = Math.min(10f, d.seconds + 0.5f);
			else if (mx >= minusX - 2 && mx < minusX + 8) d.seconds = Math.max(2f, d.seconds - 0.5f);
			VoidDrops.save();
			return true;
		}
		if (picking) {
			if (hover(mx, my, x1 - 70, y0 + 52, x1 - 12, y0 + 64)) {
				picking = false;
				this.rebuildWidgets();
				return true;
			}
			int top = y0 + 88;
			int cols = (W - 24) / 20;
			for (int i = 0; i < results.size(); i++) {
				int cx = x0 + 12 + (i % cols) * 20;
				int cy = top + (i / cols) * 20;
				if (hover(mx, my, cx, cy, cx + 18, cy + 18)) {
					VoidDrops.add(results.get(i).getNeuName());
					picking = false;
					this.rebuildWidgets();
					return true;
				}
			}
			return false;
		}
		if (hover(mx, my, x1 - 92, y0 + 54, x1 - 12, y0 + 70)) {
			picking = true;
			this.rebuildWidgets();
			return true;
		}
		int top = y0 + 76;
		for (int i = scroll; i < d.drops.size(); i++) {
			int ry = top + (i - scroll) * ROW;
			if (ry > y1 - 10) break;
			if (my < ry || my >= ry + ROW - 2) continue;
			VoidDrops.Entry e = d.drops.get(i);
			if (hover(mx, my, x1 - 112, ry + 3, x1 - 52, ry + 17)) {
				e.design = e.design().next().name();
				VoidDrops.save();
			} else if (hover(mx, my, x1 - 48, ry, x1 - 34, ry + ROW - 2)) {
				DropCard.show(stack(e.id), e.design(), null);
			} else if (hover(mx, my, x1 - 30, ry, x1 - 14, ry + ROW - 2)) {
				VoidDrops.remove(e);
			}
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
	public void onClose() {
		VoidDrops.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
