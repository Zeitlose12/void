package de.hysky.skyblocker.voidmod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.OptionalDouble;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.skyblock.item.SkyblockItemRarity;
import de.hysky.skyblocker.skyblock.item.tooltip.info.TooltipInfoType;
import de.hysky.skyblocker.skyblock.item.wikilookup.WikiLookupManager;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.skyblock.itemlist.recipes.SkyblockCraftingRecipe;
import de.hysky.skyblocker.skyblock.itemlist.recipes.SkyblockRecipe;
import de.hysky.skyblocker.utils.BazaarProduct;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.ItemUtils;

/**
 * The item search window. Top: the search bar. While typing: the closest items. After picking one: in the
 * same window its recipe (all recipe types Skyblocker knows: crafting, forge, NPC shops ...), prices
 * (Bazaar insta-buy / insta-sell, lowest BIN, 3-day average, NPC) and the recipes it's used in.
 * Clicking an ingredient opens that item; Backspace on an empty bar goes back.
 */
public class VoidSpotlightScreen extends Screen {
	private static final int W = 360;
	private static final int AREA_W = 118;
	private static final int AREA_H = 54;
	private static final float RECIPE_SCALE = 1.5f;
	private final @Nullable Screen parent;
	private final Deque<FlexibleItemStack> history = new ArrayDeque<>();
	private final List<Hit> hits = new ArrayList<>();
	private @Nullable EditBox bar;
	private List<VoidSpotlight.Entry> results = List.of();
	private int selected;
	private @Nullable FlexibleItemStack item;
	private List<SkyblockRecipe> recipes = List.of();
	private List<SkyblockRecipe> usages = List.of();
	private boolean showUsages;
	private int page;
	private String query = "";
	private int x0;
	private int top;

	private record Hit(int ax, int ay, int bx, int by, Runnable action) {}

	public VoidSpotlightScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Search"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		x0 = (this.width - W) / 2;
		top = Math.max(10, this.height / 6);
		EditBox box = new EditBox(this.font, x0 + 26, top + 7, W - 90, 14, Component.literal("Search"));
		box.setBordered(false);
		box.setMaxLength(60);
		box.setHint(Component.literal("Search item…").withStyle(ChatFormatting.GRAY));
		box.setValue(query);
		box.setResponder(q -> {
			query = q;
			results = VoidSpotlight.search(q, 6);
			selected = 0;
			if (!q.isBlank()) item = null;
		});
		this.addRenderableWidget(box);
		this.setInitialFocus(box);
		bar = box;
	}

	private void pick(FlexibleItemStack stack, boolean remember) {
		if (remember && item != null) history.push(item);
		item = stack;
		ItemStack s = stack.getStackOrEmpty();
		recipes = ItemRepository.getRecipes(s).toList();
		usages = ItemRepository.getUsages(s).toList();
		showUsages = recipes.isEmpty() && !usages.isEmpty();
		page = 0;
		results = List.of();
		if (bar != null) {
			bar.setValue("");
			query = "";
		}
		item = stack;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		hits.clear();
		// search bar
		Glass.panel(g, x0, top, x1(), top + 28, 1f);
		g.text(this.font, Component.literal("⌕"), x0 + 10, top + 9, Glass.TEXT_DIM, true);
		g.text(this.font, Component.literal("Ctrl + K"), x1() - 56, top + 10, Glass.argb(0.4f, 0xFFFFFF), true);
		super.extractRenderState(g, mouseX, mouseY, delta);

		int y = top + 34;
		if (!results.isEmpty()) {
			int h = results.size() * 20 + 6;
			Glass.panel(g, x0, y, x1(), y + h, 1f);
			for (int i = 0; i < results.size(); i++) {
				VoidSpotlight.Entry e = results.get(i);
				int ry = y + 3 + i * 20;
				boolean hover = hover(mouseX, mouseY, x0 + 4, ry, x1() - 4, ry + 20);
				if (hover) selected = i;
				if (i == selected) Glass.tile(g, x0 + 4, ry, x1() - 4, ry + 20, 1f, true);
				g.item(e.stack().getStackOrEmpty(), x0 + 10, ry + 2);
				net.minecraft.network.chat.Component hn = e.stack().getStackOrEmpty().getHoverName();
				g.text(this.font, hn.getString().equals(e.name()) ? hn : net.minecraft.network.chat.Component.literal(e.name()).withStyle(hn.getStyle()), x0 + 32, ry + 6, -1, true);
				if (i == 0 && !e.lower().contains(query.trim().toLowerCase(java.util.Locale.ENGLISH))) {
					String hint = "Did you mean this?";
					g.text(this.font, Component.literal(hint), x1() - 12 - this.font.width(hint), ry + 6, Glass.TEXT_DIM, true);
				}
				final VoidSpotlight.Entry pickEntry = e;
				hits.add(new Hit(x0 + 4, ry, x1() - 4, ry + 20, () -> pick(pickEntry.stack(), true)));
			}
			return;
		}
		if (item == null) {
			if (!query.isBlank()) g.centeredText(this.font, Component.literal("Nothing found"), this.width / 2, y + 8, Glass.TEXT_DIM);
			return;
		}
		recipeWindow(g, mouseX, mouseY, y);
	}

	private int x1() {
		return x0 + W;
	}

	private void recipeWindow(GuiGraphicsExtractor g, int mouseX, int mouseY, int y) {
		ItemStack s = item.getStackOrEmpty();
		List<SkyblockRecipe> list = showUsages ? usages : recipes;
		int areaH = (int) (AREA_H * RECIPE_SCALE) + 14;
		// room for the Quick Supercraft button (Recipe and Used in tab: then it crafts what that recipe makes)
		boolean craftable = !list.isEmpty() && list.get(Math.max(0, Math.min(page, list.size() - 1))) instanceof SkyblockCraftingRecipe;
		int h = 40 + 74 + (list.isEmpty() ? 24 : areaH) + 30 + (craftable ? 28 : 0);
		Glass.panel(g, x0, y, x1(), y + h, 1f);

		// head: item, name, rarity
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x0 + 12, y + 8);
		pose.scale(1.6f, 1.6f);
		g.item(s, 0, 0);
		pose.popMatrix();
		g.text(this.font, s.getHoverName().copy().withStyle(ChatFormatting.BOLD), x0 + 42, y + 10, -1, true);
		SkyblockItemRarity rarity = s.getSkyblockRarity();
		if (rarity != SkyblockItemRarity.UNKNOWN) g.text(this.font, Component.literal(rarity.name), x0 + 42, y + 22, 0xFF000000 | rarity.color, true);
		if (!history.isEmpty()) {
			boolean bh = hover(mouseX, mouseY, x1() - 60, y + 8, x1() - 8, y + 20);
			g.text(this.font, Component.literal("‹ Back"), x1() - 54, y + 10, bh ? Glass.TEXT : Glass.TEXT_DIM, true);
			hits.add(new Hit(x1() - 60, y + 8, x1() - 8, y + 20, this::back));
		}

		// prices
		int py = y + 40;
		g.fill(x0 + 10, py - 4, x1() - 10, py - 3, Glass.argb(0.14f, 0xFFFFFF));
		List<String[]> prices = prices(item);
		for (int i = 0; i < prices.size() && i < 6; i++) {
			int col = i % 2;
			int row = i / 2;
			int px = x0 + 12 + col * (W / 2);
			int ry = py + row * 20;
			g.text(this.font, Component.literal(prices.get(i)[0]), px, ry + 2, Glass.TEXT_DIM, true);
			g.text(this.font, Component.literal(prices.get(i)[1]), px, ry + 11, Glass.GOLD, true);
		}
		if (prices.isEmpty()) g.text(this.font, Component.literal("No price data"), x0 + 12, py + 4, Glass.TEXT_DIM, true);

		// tabs: plain text with an underline, spaced out, a line below
		int ty = py + 64;
		int tx = x0 + 12;
		tx = tab(g, mouseX, mouseY, tx, ty, "Recipe (" + recipes.size() + ")", !showUsages, () -> {
			showUsages = false;
			page = 0;
		}) + 18;
		tx = tab(g, mouseX, mouseY, tx, ty, "Used in (" + usages.size() + ")", showUsages, () -> {
			showUsages = true;
			page = 0;
		}) + 18;
		tab(g, mouseX, mouseY, tx, ty, "Wiki ↗", false, () -> {
			if (this.minecraft != null && this.minecraft.player != null) WikiLookupManager.openWiki(s, this.minecraft.player);
		});
		g.fill(x0 + 10, ty + 15, x1() - 10, ty + 16, Glass.argb(0.12f, 0xFFFFFF));
		ty += 6;

		// recipe
		int ry = ty + 20;
		if (list.isEmpty()) {
			g.text(this.font, Component.literal(showUsages ? "Not used in any recipe" : "No recipe – not crafted"), x0 + 12, ry + 6, Glass.TEXT_DIM, true);
			return;
		}
		page = Math.max(0, Math.min(page, list.size() - 1));
		SkyblockRecipe recipe = list.get(page);
		int ax = x0 + (W - (int) (AREA_W * RECIPE_SCALE)) / 2;
		pose.pushMatrix();
		pose.translate(ax, ry);
		pose.scale(RECIPE_SCALE, RECIPE_SCALE);
		double lmx = (mouseX - ax) / RECIPE_SCALE;
		double lmy = (mouseY - ry) / RECIPE_SCALE;
		ScreenPosition arrow = recipe.getArrowLocation(AREA_W, AREA_H);
		if (arrow != null) g.text(this.font, Component.literal("→"), arrow.x() + 4, arrow.y() + 4, Glass.TEXT_DIM, true);
		@Nullable ItemStack hovered = null;
		List<SkyblockRecipe.RecipeSlot> slots = new ArrayList<>(recipe.getInputSlots(AREA_W, AREA_H));
		int inputs = slots.size();
		slots.addAll(recipe.getOutputSlots(AREA_W, AREA_H));
		for (int i = 0; i < slots.size(); i++) {
			SkyblockRecipe.RecipeSlot slot = slots.get(i);
			boolean output = i >= inputs;
			if (slot.showBackground()) {
				g.fill(slot.x(), slot.y(), slot.x() + 18, slot.y() + 18, output ? Glass.argb(0.3f, 0xC77DFF) : Glass.argb(0.35f, 0x000000));
				Glass.rim(g, slot.x(), slot.y(), slot.x() + 18, slot.y() + 18, 0.18f);
			}
			ItemStack st = slot.stack().getStackOrEmpty();
			if (st.isEmpty()) continue;
			g.item(st, slot.x() + 1, slot.y() + 1);
			g.itemDecorations(this.font, st, slot.x() + 1, slot.y() + 1);
			if (lmx >= slot.x() && lmx < slot.x() + 18 && lmy >= slot.y() && lmy < slot.y() + 18) {
				hovered = st;
				g.fill(slot.x() + 1, slot.y() + 1, slot.x() + 17, slot.y() + 17, Glass.argb(0.25f, 0xFFFFFF));
				int sx = (int) (ax + slot.x() * RECIPE_SCALE);
				int sy = (int) (ry + slot.y() * RECIPE_SCALE);
				final FlexibleItemStack target = slot.stack();
				hits.add(new Hit(sx, sy, sx + (int) (18 * RECIPE_SCALE), sy + (int) (18 * RECIPE_SCALE), () -> pick(ItemRepository.getItemStack(target.getNeuName(), target), true)));
			}
		}
		recipe.extractRenderState(g, AREA_W, AREA_H, lmx, lmy);
		pose.popMatrix();
		if (hovered != null) g.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
		Component extra = recipe.getExtraText();
		if (!extra.getString().isEmpty()) g.centeredText(this.font, extra, this.width / 2, ry + (int) (AREA_H * RECIPE_SCALE) + 2, Glass.TEXT_DIM);

		// pages
		if (list.size() > 1) {
			int by = ry + (int) (AREA_H * RECIPE_SCALE) + 14;
			String p = "‹  " + (page + 1) + " / " + list.size() + "  ›";
			g.centeredText(this.font, Component.literal(p), this.width / 2, by, Glass.TEXT);
			int pw = this.font.width(p);
			hits.add(new Hit(this.width / 2 - pw / 2 - 4, by - 2, this.width / 2 - pw / 2 + 10, by + 10, () -> page = (page - 1 + list.size()) % list.size()));
			hits.add(new Hit(this.width / 2 + pw / 2 - 10, by - 2, this.width / 2 + pw / 2 + 4, by + 10, () -> page = (page + 1) % list.size()));
		}

		// Quick Supercraft: opens Hypixel's recipe menu for this item (shown in Demon's glass look)
		if (recipe instanceof SkyblockCraftingRecipe) {
			int by = ry + (int) (AREA_H * RECIPE_SCALE) + (list.size() > 1 ? 30 : 16);
			boolean bh = hover(mouseX, mouseY, x0 + 12, by, x1() - 12, by + 20);
			Glass.tile(g, x0 + 12, by, x1() - 12, by + 20, 1f, true);
			Glass.rim(g, x0 + 12, by, x1() - 12, by + 20, bh ? 0.9f : 0.5f);
			FlexibleItemStack target = item;
			if (showUsages) {
				for (SkyblockRecipe.RecipeSlot out : recipe.getOutputSlots(AREA_W, AREA_H)) {
					if (!out.stack().getStackOrEmpty().isEmpty()) {
						FlexibleItemStack full = ItemRepository.getItemStack(out.stack().getNeuName(), out.stack());
						target = full;
						break;
					}
				}
			}
			final String id = target.getSkyblockApiId();
			final String name = target.getStackOrEmpty().getHoverName().getString();
			String label = showUsages ? DemonCanvas.fit(this.font, "+ Quick Supercraft: " + name, W - 40) : "+ Open Quick Supercraft";
			g.centeredText(this.font, Component.literal(label), (x0 + x1()) / 2, by + 6, Glass.accent());
			hits.add(new Hit(x0 + 12, by, x1() - 12, by + 20, () -> DemonSupercraft.open(id, name)));
		}
	}

	private int tab(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on, Runnable action) {
		int w = this.font.width(label);
		boolean h = hover(mx, my, x - 3, y - 2, x + w + 3, y + 15);
		g.text(this.font, Component.literal(label), x, y + 3, on || h ? Glass.TEXT : Glass.TEXT_DIM, true);
		if (on) g.fill(x - 2, y + 13, x + w + 2, y + 15, Glass.accent());
		hits.add(new Hit(x - 3, y - 2, x + w + 3, y + 15, action));
		return x + w;
	}

	/** Prices like Skyblocker's tooltips: Bazaar insta-buy / insta-sell, lowest BIN, 3-day average, NPC. */
	private static List<String[]> prices(FlexibleItemStack stack) {
		List<String[]> out = new ArrayList<>();
		String api = stack.getSkyblockApiId();
		String neu = stack.getNeuName();
		try {
			Object2ObjectMap<String, BazaarProduct> bazaar = TooltipInfoType.BAZAAR.getData();
			BazaarProduct product = bazaar == null ? null : bazaar.get(api);
			if (product != null) {
				add(out, "Insta-Buy", product.buyPrice());
				add(out, "Insta-Sell", product.sellPrice());
				add(out, "Buy Order (≈)", product.sellPrice());
				add(out, "Sell Offer (≈)", product.buyPrice());
			}
			Object2DoubleMap<String> lbin = TooltipInfoType.LOWEST_BINS.getData();
			if (lbin != null && lbin.containsKey(api)) out.add(new String[]{"Lowest BIN", DropCard.coins(lbin.getDouble(api))});
			Object2DoubleMap<String> avg = TooltipInfoType.THREE_DAY_AVERAGE.getData();
			if (avg != null && avg.containsKey(api)) out.add(new String[]{"3 day avg BIN", DropCard.coins(avg.getDouble(api))});
			Object2DoubleMap<String> npc = TooltipInfoType.NPC.getData();
			if (npc != null && npc.containsKey(api)) out.add(new String[]{"NPC sell", DropCard.coins(npc.getDouble(api))});
			double craft = ItemUtils.getCraftCost(neu);
			if (craft > 0) out.add(new String[]{"Crafting", DropCard.coins(craft)});
		} catch (Exception _) {
			// price data not loaded yet
		}
		return out;
	}

	private static void add(List<String[]> out, String label, OptionalDouble value) {
		if (value.isPresent() && value.getAsDouble() > 0) out.add(new String[]{label, DropCard.coins(value.getAsDouble())});
	}

	private void back() {
		if (!history.isEmpty()) pick(history.pop(), false);
	}

	private static boolean hover(double mx, double my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (!results.isEmpty()) {
			if (key == InputConstants.KEY_DOWN) {
				selected = (selected + 1) % results.size();
				return true;
			}
			if (key == InputConstants.KEY_UP) {
				selected = (selected - 1 + results.size()) % results.size();
				return true;
			}
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				pick(results.get(Math.min(selected, results.size() - 1)).stack(), true);
				return true;
			}
		} else if (key == InputConstants.KEY_BACKSPACE && query.isEmpty() && item != null) {
			back();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (hover(event.x(), event.y(), h.ax, h.ay, h.bx, h.by)) {
					h.action.run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		List<SkyblockRecipe> list = showUsages ? usages : recipes;
		if (item != null && !list.isEmpty()) page = Math.floorMod(page + (scrollY < 0 ? 1 : -1), list.size());
		return true;
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
