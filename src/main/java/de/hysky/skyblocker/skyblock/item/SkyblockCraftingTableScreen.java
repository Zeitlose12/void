package de.hysky.skyblocker.skyblock.item;

import java.time.Duration;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.skyblock.itemlist.recipebook.SkyblockRecipeBookComponent;
import de.hysky.skyblocker.utils.render.texture.FallbackedTexture;

public class SkyblockCraftingTableScreen extends AbstractContainerScreen<SkyblockCraftingTableScreenHandler> {
	private static final FallbackedTexture<Identifier> TEXTURE = FallbackedTexture.ofTexture(
			SkyblockerMod.id("textures/gui/container/skyblock_crafting_table.png"),
			Identifier.withDefaultNamespace("textures/gui/container/crafting_table.png"));
	private static final FallbackedTexture<Identifier> MIRRORVERSE_TEXTURE = FallbackedTexture.ofTexture(
			SkyblockerMod.id("textures/gui/container/skyblock_crafting_table_mirroverse.png"),
			Identifier.withDefaultNamespace("textures/gui/container/crafting_table.png"));
	protected static final WidgetSprites MORE_CRAFTS_TEXTURES = new WidgetSprites(
			SkyblockerMod.id("quick_craft/more_button"),
			SkyblockerMod.id("quick_craft/more_button_disabled"),
			SkyblockerMod.id("quick_craft/more_button_highlighted")
	);

	protected static final Identifier QUICK_CRAFT = SkyblockerMod.id("textures/gui/sprites/quick_craft/quick_craft_overlay.png");
	private final SkyblockRecipeBookComponent recipeBook = new SkyblockRecipeBookComponent(menu);
	private boolean narrow;
	private ImageButton moreCraftsButton;

	public SkyblockCraftingTableScreen(SkyblockCraftingTableScreenHandler handler, Inventory inventory, Component title) {
		super(handler, inventory, title);
	}

	@Override
	protected void init() {
		super.init();
		this.narrow = this.width < 379;
		this.recipeBook.init(this.width, this.height, this.minecraft, this.narrow);
		this.leftPos = this.recipeBook.updateScreenPosition(this.width, this.imageWidth);
		this.addRenderableWidget(new ImageButton(this.leftPos + 5, this.height / 2 - 49, 20, 18, RecipeBookComponent.RECIPE_BUTTON_SPRITES, button -> {
			this.recipeBook.toggleVisibility();
			this.leftPos = this.recipeBook.updateScreenPosition(this.width, this.imageWidth);
			button.setPosition(this.leftPos + 5, this.height / 2 - 49);
			if (moreCraftsButton != null) moreCraftsButton.setPosition(this.leftPos + 152, this.topPos + 63);
		}));
		if (!menu.mirrorverse) {
			moreCraftsButton = new ImageButton(this.leftPos + 152, topPos + 63, 16, 16, MORE_CRAFTS_TEXTURES,
					_ -> this.slotClicked(menu.slots.get(26), menu.slots.get(26).index, 0, ContainerInput.PICKUP));
			moreCraftsButton.setTooltipDelay(Duration.ofMillis(250L));
			moreCraftsButton.setTooltip(Tooltip.create(Component.literal("More Crafts")));
			this.addRenderableWidget(moreCraftsButton);
		}
		assert minecraft.player != null;
		this.addWidget(this.recipeBook);
		this.setInitialFocus(this.recipeBook);
		this.titleLabelX = 29;
	}

	@Override
	public void containerTick() {
		super.containerTick();
		this.recipeBook.tick();
		if (moreCraftsButton == null) return;
		ItemStack stack = menu.slots.get(26).getItem();
		moreCraftsButton.active = stack.isEmpty() || stack.is(Items.PLAYER_HEAD);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (this.recipeBook.isVisible() && this.narrow) {
			this.extractBackground(graphics, mouseX, mouseY, a);
			this.recipeBook.extractRenderState(graphics, mouseX, mouseY, a);
		} else {
			super.extractRenderState(graphics, mouseX, mouseY, a);
			this.recipeBook.extractRenderState(graphics, mouseX, mouseY, a);
			this.recipeBook.extractGhostRecipe(graphics, true);
		}
		this.extractTooltip(graphics, mouseX, mouseY);
		this.recipeBook.extractTooltip(graphics, mouseX, mouseY, null);
	}

	@Override
	protected void extractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
		ItemStack stack = slot.getItem();
		if (slot.index == 23 && stack.is(Items.BARRIER)) return;
		if (stack.is(Items.STAINED_GLASS_PANE.gray()) && stack.getSkyblockId().isEmpty()) return;
		super.extractSlot(graphics, slot, mouseX, mouseY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractBackground(graphics, mouseX, mouseY, a);
		int i = this.leftPos;
		int j = (this.height - this.imageHeight) / 2;
		if (de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED) {
			demonBackground(graphics, i, j);
			return;
		}
		graphics.blit(RenderPipelines.GUI_TEXTURED, menu.mirrorverse ? MIRRORVERSE_TEXTURE.get() : TEXTURE.get(), i, j, 0, 0, this.imageWidth, this.imageHeight, 256, 256);
		//4 px of margin to allow some space for custom resource packs that have size differences on the crafting table/inventory textures
		if (TEXTURE.isUsingFallback() && !menu.mirrorverse) graphics.blit(RenderPipelines.GUI_TEXTURED, QUICK_CRAFT, i + 143, j - 3, 0, 0, 37, 90, 37, 90);
	}

	/** Demon: glass window with rounded slots instead of the crafting table texture. */
	private void demonBackground(GuiGraphicsExtractor graphics, int i, int j) {
		de.hysky.skyblocker.voidmod.Glass.floating(graphics, i, j, i + this.imageWidth, j + this.imageHeight, 1f);
		for (Slot slot : menu.slots) {
			if (!slot.isActive()) continue;
			ItemStack stack = slot.getItem();
			if (stack.is(Items.STAINED_GLASS_PANE.gray()) && stack.getSkyblockId().isEmpty()) continue;
			int x = i + slot.x - 1;
			int y = j + slot.y - 1;
			boolean result = slot.index == 23;
			de.hysky.skyblocker.voidmod.Glass.round(graphics, x, y, x + 18, y + 18,
					result ? de.hysky.skyblocker.voidmod.Glass.argb(0.22f, de.hysky.skyblocker.voidmod.Glass.accentRgb()) : de.hysky.skyblocker.voidmod.Glass.argb(0.35f, 0x000000));
			if (result) de.hysky.skyblocker.voidmod.Glass.rimColor(graphics, x, y, x + 18, y + 18, 0.8f, de.hysky.skyblocker.voidmod.Glass.accentRgb());
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (!de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED) {
			super.extractLabels(graphics, mouseX, mouseY);
			return;
		}
		// Demon: light text on the dark glass
		graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, de.hysky.skyblocker.voidmod.Glass.TEXT, false);
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, de.hysky.skyblocker.voidmod.Glass.TEXT_DIM, false);
	}

	@Override
	protected boolean isHovering(int x, int y, int width, int height, double pointX, double pointY) {
		return (!this.narrow || !this.recipeBook.isVisible()) && super.isHovering(x, y, width, height, pointX, pointY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
		if (this.recipeBook.mouseClicked(click, doubled)) {
			this.setFocused(this.recipeBook);
			return true;
		}
		if (this.narrow && this.recipeBook.isVisible()) {
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
		boolean bl = mouseX < (double) left || mouseY < (double) top || mouseX >= (double) (left + this.imageWidth) || mouseY >= (double) (top + this.imageHeight);
		return this.recipeBook.hasClickedOutside(mouseX, mouseY, this.leftPos, this.topPos, this.imageWidth, this.imageHeight) && bl;
	}

	@Override
	protected void slotClicked(Slot slot, int slotId, int button, ContainerInput actionType) {
		super.slotClicked(slot, slotId, button, actionType);
		this.recipeBook.slotClicked(slot);
	}
}
