package de.hysky.skyblocker.skyblock.storageoverlay;

import java.awt.Color;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.item.ItemProtection;
import de.hysky.skyblocker.skyblock.item.background.ItemBackgroundManager;
import de.hysky.skyblocker.skyblock.item.background.SlotBackgroundBatch;
import de.hysky.skyblocker.skyblock.item.slottext.SlotTextManager;
import de.hysky.skyblocker.skyblock.item.tooltip.BackpackPreview;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.Utils;
import de.hysky.skyblocker.utils.render.gui.SearchableGridWidget;
import de.hysky.skyblocker.utils.render.texture.FallbackedTexture;
import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

import static de.hysky.skyblocker.skyblock.item.tooltip.BackpackPreview.getStorageIndexFromTitle;


public class StorageOverlayScreen extends AbstractContainerScreen<StorageOverlayScreenHandler> implements de.hysky.skyblocker.voidmod.DemonSkin {
	private static final Minecraft CLIENT = Minecraft.getInstance();
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final FallbackedTexture<Identifier> BACKGROUND = FallbackedTexture.ofGuiSprite(
			SkyblockerMod.id("storage_overlay/background"),
			Identifier.withDefaultNamespace("social_interactions/background"));
	private static final Pattern CHANGING_BACKPACK_PATTERN = Pattern.compile("(Placing backpack)|(Removed backpack)");
	//inventory texture key values
	private static final int HEADER_H = 17;
	private static final int SLOT_SIZE = 18;
	private static final int MAX_ROW_BATCH = 6; // texture body only has 6 rows
	private static final int MAX_COL_BATCH = 9; // texture body only has 9 cols
	private static final int BOTTOM_V = 215;
	private static final int EDGE_PADDING = 7;

	private static final int NOT_MATCHED_COLOR = ARGB.black(0.6f);

	protected static int openStorage;
	private static double savedScroll = 0;
	private static String savedSearch = "";
	private static int savedIndex = -1;
	private static boolean disableOnNextLoad = false;
	@Nullable
	private BackpackGridWidget grid;
	private int oldHeight;
	private final StorageOverlayScreenHandler handler;
	private final Component name;
	private final ChestMenu defaultHandler;
	private boolean saveMousePosition;
	private static @Nullable Vector2dc previousMousePosition;

	public static @Nullable Vector2dc getPreviousMousePosition() {
		Vector2dc screenPosition = previousMousePosition;
		previousMousePosition = null;
		return screenPosition;
	}

	@Init
	public static void setup() { //already had init therefore called setup
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (Utils.isOnSkyblock() && !overlay && CHANGING_BACKPACK_PATTERN.matcher(message.getString()).find()) {
				disableOnNextLoad = true;
			}
			return true;
		});
		ClientSendMessageEvents.MODIFY_COMMAND.register(command -> {
			if (!SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.enabled || savedIndex < 0 || Minecraft.getInstance().gui.screen() instanceof StorageOverlayScreen || !command.equals("storage")) {
				return command;
			} else {
				String c = getCommandForIndex(savedIndex);
				savedIndex = -1;
				return c.substring(1);
			}
		});
	}

	public StorageOverlayScreen(StorageOverlayScreenHandler handler, ChestMenu defaultHandler, Component name, Inventory inventory, int height) {
		super(handler, inventory, name, 176, height);
		this.titleLabelY = -1000; //let title exist for backpack previews caching to work.
		this.inventoryLabelY += 2;
		this.handler = handler;
		this.defaultHandler = defaultHandler;
		this.name = name;
		this.oldHeight = height - 87;
	}

	public static boolean enabled(String title) {
		openStorage = getStorageIndexFromTitle(title);
		boolean enabled = SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.enabled && (title.equals("storage") || openStorage != -1) && !disableOnNextLoad;
		disableOnNextLoad = false;
		return enabled;
	}

	protected void switchOpenStorage(int index) {
		if (grid == null) return;

		savedScroll = grid.getScrollAmount();
		MessageScheduler.INSTANCE.sendMessageAfterCooldown(getCommandForIndex(index), true);
		saveMousePosition = SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.doNotResetCursor;
	}

	public void refreshSearch() {
		if (grid == null) return;
		grid.refreshSearch();
	}

	private static String getCommandForIndex(int index) {
		if (index <= 8) {
			return "/echest " + (index + 1);
		} else {
			return "/backpack " + (index - 8);
		}
	}

	protected static String getStorageName(int index) {
		if (index <= 8) {
			return "Ender Chest " + (index + 1);
		} else {
			return "Backpack " + (index - 8);
		}
	}

	/**
	 * Temporarily hide the overlay and show normal backpack
	 *
	 * @param button button
	 */
	private void hide(Button button) {
		if (CLIENT.player == null) return;
		CLIENT.player.containerMenu = defaultHandler;
		CLIENT.gui.setScreen(new ContainerScreen(defaultHandler, CLIENT.player.getInventory(), name));
	}


	private void home(Button button) {
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/storage", true);
		disableOnNextLoad = true;
		savedIndex = -1;
	}

	private void toolkit(Button button) {
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/farmingtoolkit", true);
	}

	private void huntingToolkit(Button button) {
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/huntingtoolkit", true);
	}

	/// This should only be used for init
	private int getMinLeftPos() {
		return (this.width - this.getMaxWidth()) / 2;
	}

	/// The actual left pos of the overlay once it's initialized
	private int getLeftPos() {
		return (this.width - this.getWidth()) / 2;
	}

	/// This should only be used for init
	private int getMaxWidth() {
		return (this.width / 8) * 7;
	}

	/// The actual width of the overlay once it's initialized
	private int getWidth() {
		return this.grid != null ? this.grid.getWidth() + 16 : getMaxWidth();
	}

	private int getHeight() {
		return this.height - (this.height / 5) - 87;
	}

	public Rect2i getMainExclusionZone() {
		return new Rect2i(getLeftPos(), 0, getWidth(), height);
	}

	public Rect2i getButtonsExclusionZone() {
		return new Rect2i(width - 90, height - 80, width, height);
	}

	@Override
	protected void repositionElements() {
		super.repositionElements();
		//work out new size for gui and change height and size respectively

		this.topPos = (this.height / 10);
		if (grid != null) {
			grid.setY(this.topPos + 8);
		}
		handler.updateBackpackSlots(height);

		//shift inventory slots and label
		int change = getHeight() - oldHeight;
		oldHeight = getHeight();
		handler.shiftInventory(change);
		this.inventoryLabelY += change;
	}

	@Override
	protected boolean isHovering(Slot slot, double xm, double ym) {
		// prevent clicking slots through search bar
		// only affect the container and not the inventory slots
		return super.isHovering(slot, xm, ym) && (grid == null || slot.container instanceof Inventory || grid.getGridRectangle().containsPoint((int) xm, (int) ym));
	}

	/** Demon: frosted-glass look (switch in /demon → Settings); Skyblocker's look is the default. */
	private static boolean glass() {
		return de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED && "DEMON".equals(de.hysky.skyblocker.voidmod.VoidSettings.get().storageStyle);
	}

	@Override
	public boolean demonSkin() {
		return glass();
	}

	/** Demon value panel: is a backpack / Ender Chest page open (not the plain storage menu)? */
	public boolean demonHasOpen() {
		return grid != null && grid.openBackpack != null;
	}

	/** Demon value panel: name of the open backpack / Ender Chest page. */
	public String demonOpenName() {
		return grid != null && grid.openBackpack != null ? grid.openBackpack.label : "Storage";
	}

	/** Demon value panel: the items of the open backpack / Ender Chest page (without Hypixel's top bar). */
	public List<ItemStack> demonOpenItems() {
		List<ItemStack> list = new ArrayList<>();
		if (!demonHasOpen()) return list;
		for (int i = 9; i < handler.getContainer().getContainerSize(); i++) list.add(handler.getContainer().getItem(i));
		return list;
	}

	/** Demon value panel: default place, left of the player inventory. */
	public int demonPanelX() {
		return this.leftPos - 176 - 6;
	}

	public int demonPanelY() {
		return this.topPos + getHeight() - 3;
	}

	@Override
	protected void init() {
		super.init();

		//setup backpack widgets
		int storagesPerRow = SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.storagesPerRow;
		storagesPerRow = storagesPerRow > 0 ? storagesPerRow : Integer.MAX_VALUE;
		int internalCols = SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.backpackWidth;
		grid = new BackpackGridWidget(getMinLeftPos() + 8, this.topPos + 8, getMaxWidth() - 16, getHeight() - 16, storagesPerRow, internalCols, true);
		grid.setSearch(savedSearch);
		grid.setScrollAmount(savedScroll);
		grid.scrollToOpenBackpack();
		this.addRenderableWidget(grid);

		//extra control buttons out the way
		LinearLayout extraButtons = new LinearLayout(width - 90, height - 84, LinearLayout.Orientation.VERTICAL);
		extraButtons.spacing(5);
		//add toolkit button
		extraButtons.addChild(Button.builder(Component.translatable("skyblocker.config.uiAndVisuals.storageOverlay.farmingToolkitButton"), this::toolkit)
				.size(80, 16)
				.build());
		//add hunting toolkit button
		extraButtons.addChild(Button.builder(Component.translatable("skyblocker.config.uiAndVisuals.storageOverlay.huntingToolkitButton"), this::huntingToolkit)
				.size(80, 16)
				.build());
		//add button to go home
		extraButtons.addChild(Button.builder(Component.translatable("skyblocker.config.uiAndVisuals.storageOverlay.homeButton"), this::home)
				.size(80, 16)
				.build());
		//add button to temperately disable menu
		extraButtons.addChild(Button.builder(Component.translatable("skyblocker.config.uiAndVisuals.storageOverlay.hideButton"), this::hide)
				.size(80, 16)
				.build());
		extraButtons.arrangeElements();
		extraButtons.visitWidgets(this::addRenderableWidget);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.extractTooltip(graphics, mouseX, mouseY);
	}

	@Override
	public void onClose() {
		savedScroll = 0;
		if (SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.rememberSearch && grid != null) {
			savedScroll = grid.getScrollAmount();
		} else {
			savedSearch = "";
		}
		if (SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.rememberOpened && grid != null && grid.openBackpack != null) {
			savedIndex = grid.openBackpack.index;
			savedScroll = grid.getScrollAmount();
		} else {
			savedIndex = -1;
		}
		super.onClose();
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (!glass()) {
			super.extractLabels(graphics, mouseX, mouseY);
			return;
		}
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, de.hysky.skyblocker.voidmod.Glass.TEXT_DIM, false);
	}

	@Override
	protected void extractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
		if (slot.container instanceof Inventory || grid == null) {
			super.extractSlot(graphics, slot, mouseX, mouseY);
		} else {
			//keep backpack slots within gui
			ScreenRectangle rectangle = grid.getGridRectangle();
			rectangle = new ScreenRectangle(rectangle.position().x() - leftPos, rectangle.position().y() - topPos, rectangle.width(), rectangle.height());
			graphics.enableScissor(rectangle.left(), rectangle.top(), rectangle.right(), rectangle.bottom());
			super.extractSlot(graphics, slot, mouseX, mouseY);
			graphics.disableScissor();
			if (grid.openBackpack != null && !grid.openBackpack.matchedSlots.get(slot.getContainerSlot())) {
				graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, NOT_MATCHED_COLOR);
			}
		}

	}

	@Override
	protected boolean hasClickedOutside(double mouseX, double mouseY, int xo, int yo) {
		return super.hasClickedOutside(mouseX, mouseY, xo, yo) && (mouseX < getLeftPos() || mouseX > getLeftPos() + width || mouseY < this.topPos || mouseY > this.topPos + getHeight());
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		//let scrolling happen if not scrolling item slot
		if (this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
			return super.mouseScrolled(x, y, scrollX, scrollY);
		}
		return this.getChildAt(x, y).filter(child -> child.mouseScrolled(x, y, scrollX, scrollY)).isPresent();

	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		ComponentPath focusPath = this.getCurrentFocusPath();

		if (this.minecraft.options.keyInventory.matches(event) && focusPath != null && focusPath.leafComponent() instanceof EditBox) {
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		super.removed();
		if (saveMousePosition) {
			previousMousePosition = new Vector2d(minecraft.mouseHandler.xpos(), minecraft.mouseHandler.ypos());
		}
	}

	/** Demon style B: one slot as a soft hollow - a dark square with a thin shadow along its top. */
	private static void hollow(de.hysky.skyblocker.voidmod.SlotTiles tiles, int sx, int sy) {
		tiles.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x40000000);
		tiles.fill(sx + 1, sy + 1, sx + 17, sy + 2, 0x59000000);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		if (glass()) {
			// Demon: frosted glass - one glass window for the backpacks, one for your inventory, soft slot tiles
			de.hysky.skyblocker.voidmod.Glass.floating(graphics, getLeftPos(), this.topPos, getLeftPos() + getWidth(), this.topPos + getHeight(), 1f);
			int iy = this.topPos + getHeight() - 3;
			de.hysky.skyblocker.voidmod.Glass.floating(graphics, this.leftPos, iy, this.leftPos + 176, iy + 90, 1f);
			// style B: one dark field behind the inventory and one behind the hotbar (from the real slot places), slots as soft hollows
			int[] main = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
			int[] bar = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
			for (Slot slot : this.menu.slots) {
				if (!(slot.container instanceof Inventory) || slot.getContainerSlot() >= 36) continue;
				int[] box = slot.getContainerSlot() < 9 ? bar : main;
				box[0] = Math.min(box[0], slot.x);
				box[1] = Math.min(box[1], slot.y);
				box[2] = Math.max(box[2], slot.x + 16);
				box[3] = Math.max(box[3], slot.y + 16);
			}
			for (int[] box : new int[][]{main, bar}) {
				if (box[0] > box[2]) continue;
				de.hysky.skyblocker.voidmod.Glass.round(graphics, this.leftPos + box[0] - 2, this.topPos + box[1] - 2, this.leftPos + box[2] + 2, this.topPos + box[3] + 2,
						de.hysky.skyblocker.voidmod.Glass.argb(0.22f, 0x000000));
			}
			de.hysky.skyblocker.voidmod.SlotTiles tiles = new de.hysky.skyblocker.voidmod.SlotTiles();
			for (Slot slot : this.menu.slots) {
				if (!(slot.container instanceof Inventory)) continue;
				hollow(tiles, this.leftPos + slot.x - 1, this.topPos + slot.y - 1);
			}
			tiles.draw(graphics);
			return;
		}
		//render background
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND.get(), getLeftPos(), this.topPos, getWidth(), getHeight());
		//render inventory
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + getHeight() - 3, 0, 132, 175, 90, 256, 256);
	}

	private class BackpackGridWidget extends SearchableGridWidget {

		private final List<BackpackWidget> backpackWidgets = new ArrayList<>();
		private StorageOverlayScreen.@Nullable BackpackWidget openBackpack = null;
		@Nullable
		private final Button reloadButton;

		private BackpackGridWidget(int x, int y, int width, int height, int maxStoragesPerRow, int internalCols, boolean packed) {
			// cut down number of columns if it will not fit on to the current gui size
			int expectedWidth = internalCols * SLOT_SIZE + EDGE_PADDING * 2;
			while (expectedWidth > width - AbstractScrollArea.SCROLLBAR_WIDTH) {
				expectedWidth = --internalCols * SLOT_SIZE + EDGE_PADDING * 2;
			}

			super(x, y, width, height, Component.literal("BackPack grid"), expectedWidth, maxStoragesPerRow, packed, true);

			//add backpacks
			boolean storageLoaded = false;
			BackpackPreview.@Nullable Storage[] storages = BackpackPreview.getStorages();
			for (int i = 0; i < storages.length; i++) {
				BackpackPreview.Storage storage = storages[i];
				boolean open = StorageOverlayScreen.openStorage == i;
				if (storage != null) {
					storageLoaded = true;
					BackpackWidget widget = new BackpackWidget(internalCols, i, storage, open);
					if (open) {
						openBackpack = widget;
					}
					backpackWidgets.add(widget);
				}
			}
			//if no storages found add reload button instead
			if (!storageLoaded) {
				reloadButton = Button.builder(Component.translatable("skyblocker.config.uiAndVisuals.storageOverlay.reloadButton"), this::reload)
						.size(300, 30)
						.build();

			} else {
				reloadButton = null;
			}

		}

		private void reload(Button button) {
			MessageScheduler.INSTANCE.sendMessageAfterCooldown("/storage", true);
		}

		/// Scrolls the open backpack into view if its header is not visible (e.g. when opened with a command like `/bp 15`)
		private void scrollToOpenBackpack() {
			if (openBackpack == null) return;
			ScreenRectangle rectangle = getGridRectangle();
			if (openBackpack.getY() < rectangle.top() || openBackpack.getY() + HEADER_H > rectangle.bottom()) {
				setScrollAmount(getScrollAmount() + openBackpack.getY() - rectangle.top());
			}
		}


		@Override
		protected Collection<? extends AbstractWidget> filterWidgets(String input) {
			savedSearch = input;
			if (reloadButton != null) {
				return List.of(reloadButton);
			}
			return backpackWidgets.stream().filter(backpack -> backpack.matches(input)).toList();
		}

		@Override
		public boolean isMouseOver(double mouseX, double mouseY) {
			//let the mouse go though gui if the user is interacting with open backpack
			if (hoveredSlot != null && getGridRectangle().containsPoint((int) mouseX, (int) mouseY)) {
				return false;
			}
			return super.isMouseOver(mouseX, mouseY);
		}

		@Override
		protected double scrollRate() {
			return 15;
		}

		@Override
		protected boolean smoothScroll() {
			return de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float deltaTicks) {
			super.extractWidgetRenderState(context, mouseX, mouseY, deltaTicks);

			//make sure that when the open backpack is not being rendered the slots are also not rendered.
			if (openBackpack != null && (openBackpack.getBottom() < getY() + HEADER_H || openBackpack.getY() >= getBottom())) {
				handler.moveBackpackSlots(0, -1000, 9);
			}

		}
	}


	private class BackpackWidget extends AbstractWidget {
		private final int rows;
		private final int columns;
		private final String label;
		private final int index;
		private final BackpackPreview.Storage storage;
		private final boolean open;
		private final BitSet matchedSlots = new BitSet();


		private BackpackWidget(int columns, int index, BackpackPreview.Storage storage, Boolean open) {
			int rows = Math.ceilDiv(storage.size() - 9, columns);
			// if the storage is open use the handler to work out size
			if (open) {
				rows = Math.ceilDiv(handler.getContainer().getContainerSize() - 9, columns);
			}
			super(0, 0, columns * SLOT_SIZE + EDGE_PADDING * 2, rows * SLOT_SIZE + HEADER_H + EDGE_PADDING, Component.literal("Backpack preview"));
			this.rows = rows;
			this.columns = columns;
			this.label = getStorageName(index);
			this.index = index;
			this.storage = storage;
			this.open = open;
		}

		private int size() {
			if (open) {
				return handler.getContainer().getContainerSize();
			} else {
				return storage.size();
			}
		}

		public boolean matches(String filter) {
			matchedSlots.clear();
			final String filterLowerCase = filter.toLowerCase(Locale.ENGLISH);

			//matches if any item in backpack contains the filter word
			for (int i = 9; i < size(); ++i) {
				ItemStack currentStack = open ? handler.getContainer().getItem(i) : storage.getStack(i);
				if (currentStack.getDisplayName().getString().toLowerCase(Locale.ENGLISH).contains(filterLowerCase) || ItemUtils.getLoreLineIf(currentStack, s -> s.toLowerCase(Locale.ENGLISH).contains(filterLowerCase)) != null) {
					matchedSlots.set(i);
				}
			}
			//keep open backpack displayed even if no match
			return matchedSlots.cardinality() != 0 || open;
		}


		private void customInventorySize(GuiGraphicsExtractor graphics, int x, int y, int rows, int columns) {
			if (glass()) {
				// Demon: a glass card with soft slot tiles instead of the chest texture
				int w = columns * SLOT_SIZE + EDGE_PADDING * 2;
				int h = HEADER_H + rows * SLOT_SIZE + EDGE_PADDING;
				de.hysky.skyblocker.voidmod.Glass.round(graphics, x, y, x + w, y + h, open
						? de.hysky.skyblocker.voidmod.Glass.argb(0.16f, de.hysky.skyblocker.voidmod.Glass.accentRgb())
						: de.hysky.skyblocker.voidmod.Glass.argb(0.06f, 0xFFFFFF));
				de.hysky.skyblocker.voidmod.Glass.rim(graphics, x, y, x + w, y + h, 0.14f);
				// style B: one dark field per backpack, the slots as soft hollows
				int gx = x + EDGE_PADDING;
				int gy = y + HEADER_H;
				de.hysky.skyblocker.voidmod.Glass.round(graphics, gx - 1, gy - 1, gx + columns * SLOT_SIZE + 1, gy + rows * SLOT_SIZE + 1, de.hysky.skyblocker.voidmod.Glass.argb(0.22f, 0x000000));
				de.hysky.skyblocker.voidmod.SlotTiles tiles = new de.hysky.skyblocker.voidmod.SlotTiles();
				for (int i = 0; i < rows * columns; i++) hollow(tiles, gx + i % columns * SLOT_SIZE, gy + i / columns * SLOT_SIZE);
				tiles.draw(graphics);
				return;
			}
			//top
			extractSection(graphics, x, y, columns, HEADER_H, 0);

			//slots split into batches of up to 6 rows
			int rowsRemaining = rows;
			while (rowsRemaining > 0) {
				int rowBatch = Math.min(rowsRemaining, MAX_ROW_BATCH);
				int batchH = rowBatch * SLOT_SIZE;
				int rowY = y + HEADER_H + (rows - rowsRemaining) * SLOT_SIZE;

				extractSection(graphics, x, rowY, columns, batchH, HEADER_H);

				rowsRemaining -= rowBatch;
			}

			//bottom
			int bottomY = y + HEADER_H + rows * SLOT_SIZE;
			extractSection(graphics, x, bottomY, columns, EDGE_PADDING, BOTTOM_V);
		}

		private void extractSection(GuiGraphicsExtractor graphics, int x, int y, int columns, int height, int textureYOffset) {
			//blit middle separated into 9 cols (MAX_COL_BATCH) as that is the most that will fit in the texture
			int columnsRemaining = columns;
			while (columnsRemaining > 0) {
				int batch = Math.min(columnsRemaining, MAX_COL_BATCH);
				int batchX = (columns - columnsRemaining) * SLOT_SIZE + EDGE_PADDING + x;
				graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, batchX, y, EDGE_PADDING, textureYOffset, batch * SLOT_SIZE, height, 256, 256);
				columnsRemaining -= batch;
			}
			//blit left and right edges for section
			graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, 0, textureYOffset, EDGE_PADDING, height, 256, 256);
			graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, columns * SLOT_SIZE + EDGE_PADDING + x, y, 169, textureYOffset, EDGE_PADDING, height, 256, 256);
		}


		private void renderCustomBackpack(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int y, int rows, int columns, String label, BackpackPreview.Storage storage) {
			//render background
			customInventorySize(graphics, x, y, rows, columns);

			//render label
			Font textRenderer = CLIENT.font;
			graphics.text(textRenderer, label, x + 8, y + 6, glass() ? (open ? de.hysky.skyblocker.voidmod.Glass.TEXT : de.hysky.skyblocker.voidmod.Glass.TEXT_DIM) : 0xFF404040, false);

			//darken unused slots to show they don't actually exist
			for (int i = size() - 9; i < rows * columns; ++i) {
				int itemX = x + i % columns * SLOT_SIZE + 8;
				int itemY = y + i / columns * SLOT_SIZE + SLOT_SIZE;
				graphics.fill(itemX, itemY, itemX + 16, itemY + 16, 0xB0_000000);

			}

			if (!open) {
				//render cached items
				SlotBackgroundBatch.begin(graphics, x + 8, y + SLOT_SIZE, x + 8 + columns * SLOT_SIZE, y + SLOT_SIZE + rows * SLOT_SIZE);
				for (int i = 9; i < size(); ++i) {
					ItemStack currentStack = storage.getStack(i);
					int itemX = x + (i - 9) % columns * SLOT_SIZE + 8;
					int itemY = y + (i - 9) / columns * SLOT_SIZE + SLOT_SIZE;
					if (!currentStack.isEmpty()) {
						// draw custom backgrounds ect as well as item
						ItemBackgroundManager.drawBackgrounds(currentStack, graphics, itemX, itemY);

						if (ItemProtection.isItemProtected(currentStack)) {
							ItemProtection.drawSlotIcon(graphics, itemX, itemY);
						}

						graphics.item(currentStack, itemX, itemY);
						graphics.itemDecorations(textRenderer, currentStack, itemX, itemY);
						SlotTextManager.extractSlotText(graphics, textRenderer, null, currentStack, i, itemX, itemY);

						//draw tooltip if hovered
						if (graphics.containsPointInScissor(mouseX, mouseY) && mouseX > itemX && mouseX <= itemX + SLOT_SIZE && mouseY > itemY && mouseY <= itemY + SLOT_SIZE && mouseY > topPos && mouseY < topPos + StorageOverlayScreen.this.getHeight()) {
							graphics.setTooltipForNextFrame(CLIENT.font, currentStack, mouseX, mouseY);
						}
					}

					if (!matchedSlots.get(i)) {
						graphics.fill(itemX, itemY, itemX + 16, itemY + 16, NOT_MATCHED_COLOR);
					}
				}
				SlotBackgroundBatch.end();
			} else {
				//move slots to fit this open backpack
				handler.moveBackpackSlots(getX() - leftPos + 8, getY() - topPos + SLOT_SIZE, columns);
			}


		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			renderCustomBackpack(graphics, mouseX, mouseY, getX(), getY(), rows, columns, label, storage);
			//outline open
			if (open) {
				if (glass()) {
					de.hysky.skyblocker.voidmod.Glass.rimColor(graphics, getX(), getY(), getRight(), getBottom(), 0.9f, de.hysky.skyblocker.voidmod.Glass.accentRgb());
				} else {
					graphics.outline(getX(), getY(), getWidth(), getHeight(), Color.yellow.getRGB());
				}
			}
			if (isHovered() && !open) {
				if (glass()) {
					de.hysky.skyblocker.voidmod.Glass.round(graphics, getX(), getY(), getRight(), getBottom(), ARGB.white(0.06f));
				} else {
					graphics.fill(getX(), getY(), getRight(), getBottom(), ARGB.white(0.1f));
				}
			}
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			super.onClick(event, doubleClick);
			if (!open) {
				switchOpenStorage(index);
			}
		}


		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}
}
