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
	/** Set when you clicked an ingredient or "Zurück" in Demon's recipe window: Hypixel's next menu keeps the look. */
	private static long continueAt;
	private static boolean continued;

	private DemonSupercraft() {}

	public static void open(String skyblockId, String itemName) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || skyblockId.isBlank()) return;
		expected = itemName.toLowerCase(Locale.ENGLISH).trim();
		expectedAt = System.currentTimeMillis();
		// Skyblocker's message queue keeps the usual cooldown between commands
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/recipe " + skyblockId, true);
	}

	/** Called right before a click in Demon's recipe window that makes Hypixel open another menu. */
	public static void continueNext() {
		continueAt = System.currentTimeMillis();
	}

	/** True once for a window opened as the follow-up of a click (no pop-in animation then). */
	public static boolean takeContinued() {
		boolean c = continued;
		continued = false;
		return c;
	}

	/** Is this the recipe menu we asked Hypixel for a moment ago (or the follow-up of a click in it)? */
	public static boolean wants(String titleLowercase) {
		boolean shop = titleLowercase.contains("bazaar") || titleLowercase.contains("auction");
		if (continueAt != 0 && System.currentTimeMillis() - continueAt < 4000 && !shop) {
			continueAt = 0;
			continued = true;
			return true;
		}
		continueAt = 0;
		if (expected == null || System.currentTimeMillis() - expectedAt > 6000) return false;
		if (!titleLowercase.trim().equals(expected)) return false;
		expected = null;
		return true;
	}
}
