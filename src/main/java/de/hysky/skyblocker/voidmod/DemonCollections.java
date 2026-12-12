package de.hysky.skyblocker.voidmod;

import java.util.Locale;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import de.hysky.skyblocker.annotations.Init;

/**
 * In Hypixel's Collections menus, maxed collections get the enchantment glint, so you see at a glance what's done.
 * Purely visual: only Demon's copy of the item on your screen changes, nothing is sent to Hypixel.
 */
public final class DemonCollections {
	/** Items already looked at (weak: forgotten when Hypixel replaces them). */
	private static final java.util.Set<ItemStack> CHECKED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	private DemonCollections() {}

	@Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container)) return;
			if (!screen.getTitle().getString().toLowerCase(Locale.ENGLISH).contains("collection")) return;
			ScreenEvents.beforeExtract(screen).register((_, _, _, _, _) -> {
				for (Slot slot : container.getMenu().slots) {
					ItemStack stack = slot.getItem();
					if (stack.isEmpty() || stack.has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE) || !CHECKED.add(stack)) continue;
					// each item's lore is read once, not every frame
					if (maxed(stack)) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
				}
			});
		});
	}

	/** A collection item with its total but no "Progress to …" line is maxed. */
	private static boolean maxed(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return false;
		boolean total = false;
		for (Component line : lore.lines()) {
			String s = line.getString().toLowerCase(Locale.ENGLISH);
			if (s.contains("progress to")) return false;
			if (s.contains("total collected")) total = true;
		}
		return total;
	}
}
