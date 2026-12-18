package de.hysky.skyblocker.voidmod;

import java.util.function.BiConsumer;

import net.minecraft.world.item.ItemStack;

/**
 * Lets the tooltip mod Iconographic (by Meowdding) style the item tooltips in Demon's own windows (Bazaar, AH), which
 * have no real slots. Iconographic hands us its callback through the "iconographic:imc/item" entrypoint, as its
 * COMPATIBILITY.md describes; without Iconographic installed this just runs the tooltip as it is.
 */
public final class DemonIconographic {
	private static BiConsumer<ItemStack, Runnable> withItem = (_, runnable) -> runnable.run();

	private DemonIconographic() {}

	/** Runs the tooltip call so that Iconographic knows which item it belongs to. */
	public static void withItem(ItemStack stack, Runnable runnable) {
		try {
			withItem.accept(stack, runnable);
		} catch (RuntimeException _) {
			// never break the tooltip because of the other mod
			runnable.run();
		}
	}

	/** Entrypoint "iconographic:imc/item" – called by Iconographic once at start. */
	public static void setupItemCompat(BiConsumer<ItemStack, Runnable> consumer) {
		if (consumer != null) withItem = consumer;
	}
}
