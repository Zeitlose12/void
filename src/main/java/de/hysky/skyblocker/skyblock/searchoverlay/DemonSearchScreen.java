package de.hysky.skyblocker.skyblock.searchoverlay;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.voidmod.DemonCanvas;
import de.hysky.skyblocker.voidmod.DemonFont;
import de.hysky.skyblocker.voidmod.Glass;

/**
 * Demon's look for Skyblocker's search (Auction House, Bazaar, Museum): type straight away, suggestions under
 * the field, your last searches below. It does exactly what Skyblocker's search does - Enter (or a click on a
 * suggestion) writes the text into Hypixel's search sign, like typing it yourself.
 */
public class DemonSearchScreen extends Screen {
	private static final int W = 300;
	private static final int H = 250;
	private static final int ROW = 18;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private Font ui = Minecraft.getInstance().font;
	private boolean allSelected;

	public DemonSearchScreen() {
		super(Component.literal("Search"));
	}

	@Override
	public void removed() {
		de.hysky.skyblocker.voidmod.DemonTextInput.stop(this);
		super.removed();
	}

	@Override
	protected void init() {
		de.hysky.skyblocker.voidmod.DemonTextInput.start(this); // 26.3: letters only arrive while text input is on
		canvas.layout(this.width, this.height);
	}

	private static int suggestions() {
		return SkyblockerConfigManager.get().uiAndVisuals.searchOverlay.maxSuggestions;
	}

	private static int historyLength() {
		return SkyblockerConfigManager.get().uiAndVisuals.searchOverlay.historyLength;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY)) && this.minecraft != null) {
			// never crash the game: fall back to Skyblocker's own search
			this.minecraft.execute(() -> this.minecraft.gui.setScreen(new OverlayScreen()));
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		float px = DemonFont.pixels(canvas);
		@Nullable ItemStack tooltip = null;
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		String where = switch (SearchOverManager.location) {
			case AUCTION -> "Search Auction House";
			case BAZAAR -> "Search Bazaar";
			case MUSEUM -> "Search Museum";
			default -> "Search";
		};
		g.text(ui, DemonFont.bold(where, px), 12, 12, Glass.TEXT, true);
		canvas.button(g, ui, mx, my, W - 26, 8, 16, 16, "✕", false, this::cancel);

		// the search field
		int fy = 30;
		g.fill(10, fy, W - 10, fy + 20, Glass.argb(0.12f, 0xFFFFFF));
		Glass.rim(g, 10, fy, W - 10, fy + 20, 0.45f);
		String text = SearchOverManager.search;
		int tx = 16 + ui.width("⌕ ");
		g.text(ui, Component.literal("⌕"), 16, fy + 6, Glass.TEXT_DIM, true);
		if (allSelected && !text.isEmpty()) g.fill(tx - 1, fy + 4, tx + ui.width(text) + 1, fy + 15, Glass.argb(0.45f, Glass.accentRgb()));
		String shown = text.isEmpty() ? "Type to search – Enter to start" : text + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(ui, Component.literal(DemonCanvas.fit(ui, shown, W - 40 - tx)), tx, fy + 6, text.isEmpty() ? Glass.TEXT_DIM : Glass.TEXT, true);
		int y = fy + 26;

		// Auction House only: max pet level and dungeon stars
		if (SearchOverManager.location == SearchOverManager.SearchLocation.AUCTION) {
			String pet = "Max Pet Level " + (SearchOverManager.maxPetLevel ? "✔" : "✕");
			int pw = ui.width(pet) + 16;
			boolean ph = DemonCanvas.over(mx, my, 10, y, 10 + pw, y + 16);
			g.fill(10, y, 10 + pw, y + 16, Glass.argb(ph ? 0.24f : 0.15f, SearchOverManager.maxPetLevel ? Glass.accentRgb() : 0xE24B4A));
			g.text(ui, Component.literal(pet), 18, y + 4, SearchOverManager.maxPetLevel ? Glass.accentLight() : 0xFFF7C1C1, true);
			canvas.hit(10, y, 10 + pw, y + 16, () -> SearchOverManager.maxPetLevel = !SearchOverManager.maxPetLevel);
			String stars = "★ Stars: " + (SearchOverManager.dungeonStars == 0 ? "all" : SearchOverManager.dungeonStars);
			int sw = ui.width(stars) + 16;
			int sx = 10 + pw + 6;
			boolean sh = DemonCanvas.over(mx, my, sx, y, sx + sw, y + 16);
			g.fill(sx, y, sx + sw, y + 16, Glass.argb(sh ? 0.14f : 0.08f, 0xFFFFFF));
			g.text(ui, Component.literal(stars), sx + 8, y + 4, Glass.TEXT, true);
			canvas.hit(sx, y, sx + sw, y + 16, () -> SearchOverManager.dungeonStars = (SearchOverManager.dungeonStars + 1) % 11);
			y += 22;
		}

		// suggestions for what you typed
		for (int i = 0; i < suggestions(); i++) {
			String s = SearchOverManager.getSuggestion(i);
			if (s.isEmpty()) continue;
			@Nullable ItemStack icon = icon(SearchOverManager.getSuggestionId(i));
			if (row(g, mx, my, y, s, icon, false, () -> pick(s)) && icon != null) tooltip = icon;
			y += ROW + 2;
		}

		// your last searches
		boolean any = false;
		for (int i = 0; i < historyLength(); i++) {
			String h = SearchOverManager.getHistory(i);
			if (h.isEmpty()) continue;
			if (!any) {
				y += 4;
				g.text(ui, Component.literal("Recent searches"), 12, y, Glass.TEXT_DIM, true);
				y += 12;
				any = true;
			}
			if (y + ROW > H - 8) break;
			@Nullable ItemStack icon = icon(SearchOverManager.getHistoryId(i));
			final int index = i;
			if (row(g, mx, my, y, h, icon, true, () -> pick(h)) && icon != null) tooltip = icon;
			// remove from history
			boolean xh = DemonCanvas.over(mx, my, W - 30, y, W - 10, y + ROW);
			g.centeredText(ui, Component.literal("✕"), W - 20, y + 5, xh ? 0xFFF7C1C1 : Glass.TEXT_DIM);
			canvas.hit(W - 30, y, W - 10, y + ROW, () -> SearchOverManager.removeHistoryItem(index));
			y += ROW + 2;
		}
		canvas.end(g);
		if (tooltip != null) g.setTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
	}

	/** One suggestion or history row; true if the mouse is over it. */
	private boolean row(GuiGraphicsExtractor g, int mx, int my, int y, String text, @Nullable ItemStack icon, boolean history, Runnable action) {
		int right = history ? W - 32 : W - 10;
		boolean h = DemonCanvas.over(mx, my, 10, y, right, y + ROW);
		Glass.tile(g, 10, y, right, y + ROW, 1f, h);
		int x = 16;
		if (icon != null) {
			g.pose().pushMatrix();
			g.pose().translate(13, y + 1);
			g.pose().scale(0.875f, 0.875f);
			g.item(icon, 0, 0);
			g.pose().popMatrix();
			x = 32;
		} else if (history) {
			g.text(ui, Component.literal("↺"), 16, y + 5, Glass.TEXT_DIM, true);
			x = 30;
		}
		g.text(ui, Component.literal(DemonCanvas.fit(ui, text, right - x - 6)), x, y + 5, Glass.TEXT, true);
		canvas.hit(10, y, right, y + ROW, action);
		return h;
	}

	private static @Nullable ItemStack icon(String id) {
		if (id.isEmpty()) return null;
		FlexibleItemStack f = ItemRepository.getItemStack(id);
		return f == null ? null : f.getStackOrEmpty();
	}

	private void pick(String text) {
		SearchOverManager.search = text;
		SearchOverManager.updateSearch(text);
		onClose();
	}

	private void cancel() {
		SearchOverManager.search = "";
		onClose();
	}

	private void type(String value) {
		SearchOverManager.updateSearch(value.length() > 30 ? value.substring(0, 30) : value);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!event.isAllowedChatCharacter()) return false;
		String base = allSelected ? "" : SearchOverManager.search;
		allSelected = false;
		type(base + event.codepointAsString());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			cancel();
			return true;
		}
		if (event.isConfirmation()) {
			onClose();
			return true;
		}
		if (event.isSelectAll()) {
			allSelected = !SearchOverManager.search.isEmpty();
			return true;
		}
		if (event.isPaste() && this.minecraft != null) {
			String base = allSelected ? "" : SearchOverManager.search;
			allSelected = false;
			type(base + this.minecraft.keyboardHandler.getClipboard().replace("\n", " "));
			return true;
		}
		if (event.key() == GLFW_BACKSPACE) {
			String s = SearchOverManager.search;
			if (allSelected) s = "";
			else if (event.hasControlDown()) {
				String t = s.stripTrailing();
				int cut = t.lastIndexOf(' ');
				s = cut < 0 ? "" : t.substring(0, cut + 1);
			} else if (!s.isEmpty()) s = s.substring(0, s.length() - 1);
			allSelected = false;
			SearchOverManager.search = s;
			type(s);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		allSelected = false;
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) canvas.click(event.x(), event.y());
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Same as Skyblocker's search: send the text to Hypixel's sign. */
	@Override
	public void onClose() {
		SearchOverManager.pushSearch();
		// keep a small window open until Hypixel shows the results (no turning around with the mouse meanwhile)
		if (this.minecraft != null) this.minecraft.gui.setScreen(new de.hysky.skyblocker.voidmod.DemonWaitScreen("Searching"));
		else super.onClose();
	}
}
