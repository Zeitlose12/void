package de.hysky.skyblocker.voidmod;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;

import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

/**
 * Quick Supercraft from the item search: runs Hypixel's /recipe for the item once, and the recipe menu that
 * Hypixel opens next is shown in Demon's glass look ({@link DemonSupercraftScreen}). One click from you is one
 * command or one click in Hypixel's menu - nothing runs by itself.
 */
public final class DemonSupercraft {
	private static @Nullable String expected;
	private static long expectedAt;

	private DemonSupercraft() {}

	public static void open(String skyblockId, String itemName) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || skyblockId.isBlank()) return;
		expected = itemName.toLowerCase(Locale.ENGLISH).trim();
		expectedAt = System.currentTimeMillis();
		// Skyblocker's message queue keeps the usual cooldown between commands
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/recipe " + skyblockId, true);
	}

	/** Is this the recipe menu we asked Hypixel for a moment ago? */
	public static boolean wants(String titleLowercase) {
		if (expected == null || System.currentTimeMillis() - expectedAt > 6000) return false;
		if (!titleLowercase.trim().equals(expected)) return false;
		expected = null;
		return true;
	}
}
