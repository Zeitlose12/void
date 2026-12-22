package de.hysky.skyblocker.voidmod;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.scheduler.MessageScheduler;

/**
 * Quick Supercraft from the item search: runs Hypixel's /recipe for the item once, and the recipe menu that
 * Hypixel opens next is shown in Demon's glass look ({@link DemonSupercraftScreen}). One click from you is one
 * command or one click in Hypixel's menu - nothing runs by itself.
 */
public final class DemonSupercraft {
	private static @Nullable String expected;
	/** The item's id ("starred_terminator"): Hypixel's recipe list is titled with it. */
	private static String expectedId = "";
	private static String lastName = "";
	private static long expectedAt;
	/** Set when you clicked an ingredient or "Back" in Demon's recipe window: Hypixel's next menu keeps the look. */
	private static long continueAt;
	private static boolean continued;

	private DemonSupercraft() {}

	public static void open(String skyblockId, String itemName) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || skyblockId.isBlank()) return;
		expected = itemName.toLowerCase(Locale.ENGLISH).trim();
		expectedId = skyblockId.toLowerCase(Locale.ENGLISH).trim();
		lastName = itemName.replaceAll("§.", "").trim();
		expectedAt = System.currentTimeMillis();
		// Skyblocker's message queue keeps the usual cooldown between commands
		MessageScheduler.INSTANCE.sendMessageAfterCooldown("/recipe " + skyblockId, true);
	}

	/** "(1/2) Terminator Recipe" → "terminator": page numbers, the word recipe and symbols left out. */
	private static String clean(String title) {
		return title.toLowerCase(Locale.ENGLISH).replaceAll("\\(\\d+/\\d+\\)", "").replace("recipe", "").replaceAll("[_:;-]", " ").replaceAll("[^a-z0-9' ]", "").trim()
				.replaceAll(" +", " ");
	}

	/** When you last clicked Craft / Amount in Demon's recipe window: Hypixel opens the same recipe again after it. */
	private static long craftAt;

	/**
	 * Called before "Craft", "Max" or "Amount": Hypixel shows the recipe again afterwards (after the amount sign too),
	 * so a menu with this recipe's name in the next minute stays in Demon's look.
	 */
	public static void continueAfterCraft() {
		craftAt = System.currentTimeMillis();
	}

	/**
	 * "/recipe golden_tooth" or "/recipe Golden Tooth" typed by you: the recipe menu Hypixel opens for it is shown in
	 * Demon's look too.
	 */
	@de.hysky.skyblocker.annotations.Init
	public static void initRecipeCommand() {
		net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(command -> {
			String c = command.trim();
			String low = c.toLowerCase(Locale.ENGLISH);
			if (!low.startsWith("recipe ") && !low.startsWith("viewrecipe ")) return;
			String item = c.substring(c.indexOf(' ') + 1).trim();
			if (item.isEmpty()) return;
			String id = item.toLowerCase(Locale.ENGLISH);
			// Demon's own /recipe from the item search: the item's real name is known already, just count the time from now
			if (expected == null || !id.equals(expectedId)) {
				String name = realName(item);
				expected = name.toLowerCase(Locale.ENGLISH);
				expectedId = id;
				lastName = titleCase(name);
			}
			expectedAt = System.currentTimeMillis();
		});
	}

	/** The name behind an id you typed ("AMALGAMATED_CRIMSONITE_NEW" is "Amalgamated Crimsonite"), or what you typed. */
	private static String realName(String typed) {
		if (ItemRepository.filesImported()) {
			FlexibleItemStack stack = ItemRepository.getItemStack(typed.toUpperCase(Locale.ENGLISH).replace(' ', '_'));
			if (stack != null) {
				String name = ChatFormatting.stripFormatting(stack.getStackOrThrow().getHoverName().getString());
				if (name != null && !name.isBlank()) return name.trim();
			}
		}
		return typed.replace('_', ' ');
	}

	/** Does Hypixel's title belong to the item we asked for? Compared with its name and its id. */
	static boolean matches(String title, String name, String id) {
		String t = clean(title);
		if (t.isEmpty()) return false;
		for (String wanted : new String[] {clean(name), clean(id)}) {
			if (wanted.isEmpty()) continue;
			if (t.equals(wanted) || t.startsWith(wanted + " ") || wanted.startsWith(t + " ")) return true;
		}
		return false;
	}

	private static String titleCase(String s) {
		StringBuilder out = new StringBuilder();
		for (String w : s.toLowerCase(Locale.ENGLISH).split(" +")) {
			if (w.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return out.toString();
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

	private static final java.util.regex.Pattern CHOOSER = java.util.regex.Pattern.compile("\"(.+)\" recipes");

	/**
	 * Items with more than one recipe: Hypixel first opens '"TERMINATOR" Recipes' to pick one. It is shown in
	 * Demon's glass ({@link VoidChestScreen}); the recipe you click in it then opens in the recipe window.
	 */
	public static boolean chooser(String titleLowercase) {
		if (expected == null || System.currentTimeMillis() - expectedAt > 6000) return false;
		java.util.regex.Matcher m = CHOOSER.matcher(titleLowercase.trim());
		if (!m.matches()) return false;
		if (!matches(m.group(1), expected, expectedId)) return false;
		expected = null;
		return true;
	}

	/** Name of the item you opened Quick Supercraft for (for the window title). */
	public static String lastName() {
		return lastName;
	}

	/** A recipe picked in the list: the next menu is that recipe. */
	public static boolean isChooser(String titleLowercase) {
		return CHOOSER.matcher(titleLowercase.trim()).matches();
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
		// the same recipe again after Craft / Max / the amount sign
		if (craftAt != 0 && System.currentTimeMillis() - craftAt < 60_000 && !shop && !lastName.isEmpty()) {
			String t = clean(titleLowercase);
			String n = clean(lastName.toLowerCase(Locale.ENGLISH));
			if (!t.isEmpty() && (t.equals(n) || t.startsWith(n) || n.startsWith(t))) {
				continued = true;
				return true;
			}
		}
		if (expected == null || System.currentTimeMillis() - expectedAt > 6000) return false;
		// '"TERMINATOR" Recipes' is Hypixel's list to pick one of several recipes: see chooser()
		if (CHOOSER.matcher(titleLowercase.trim()).matches()) return false;
		// items with more than one recipe (e.g. the Terminator) get "(1/2) Terminator" or "Terminator Recipe"
		if (!matches(titleLowercase, expected, expectedId)) return false;
		expected = null;
		return true;
	}
}
