package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A small item icon for each feature card and category in /demon, picked from words in its name. Stacks are made
 * the first time a card is drawn (never during game start, when items don't exist yet) and then reused.
 */
public final class DemonIcons {
	private static final Map<String, ItemStack> CACHE = new HashMap<>();
	private static final String[][] WORDS = {
			{"protect", "SHIELD"}, {"lock", "SHIELD"}, {"tooltip", "NAME_TAG"}, {"item list", "BOOK"}, {"wiki", "WRITABLE_BOOK"},
			{"backup", "CHEST"}, {"storage", "CHEST"}, {"inventory", "CHEST"}, {"shortcut", "COMPASS"}, {"navigation", "COMPASS"},
			{"speed", "SUGAR"}, {"quiver", "ARROW"}, {"arrow", "ARROW"}, {"aote", "ENDER_PEARL"}, {"teleport", "ENDER_PEARL"},
			{"effect", "FIREWORK_ROCKET"}, {"info", "PAPER"}, {"tab", "ITEM_FRAME"}, {"hud", "ITEM_FRAME"}, {"chat", "WRITABLE_BOOK"},
			{"mining", "DIAMOND_PICKAXE"}, {"crystal", "AMETHYST_SHARD"}, {"mines", "IRON_PICKAXE"}, {"fishing", "FISHING_ROD"},
			{"trophy", "FISHING_ROD"}, {"slayer", "DIAMOND_SWORD"}, {"combat", "DIAMOND_SWORD"}, {"farm", "WHEAT"}, {"garden", "WHEAT"},
			{"dungeon", "SKELETON_SKULL"}, {"waypoint", "BEACON"}, {"auction", "GOLD_INGOT"}, {"bazaar", "GOLD_INGOT"},
			{"price", "GOLD_INGOT"}, {"rift", "ENDER_EYE"}, {"pet", "BONE"}, {"minion", "HOPPER"}, {"event", "BELL"},
			{"notification", "BELL"}, {"visual", "PAINTING"}, {"ui", "PAINTING"}, {"search", "SPYGLASS"}, {"blaze", "BLAZE_POWDER"},
			{"kuudra", "MAGMA_CREAM"}, {"timer", "CLOCK"}, {"time", "CLOCK"}, {"map", "MAP"}, {"hunting", "BOW"},
			{"location", "MAP"}, {"helper", "COMPARATOR"}, {"general", "COMPARATOR"}, {"exp", "EXPERIENCE_BOTTLE"},
			{"health", "TOTEM_OF_UNDYING"}, {"glow", "GLOWSTONE_DUST"}, {"sea", "TRIDENT"}, {"diana", "FEATHER"}, {"mytholog", "FEATHER"}
	};

	private DemonIcons() {}

	/** The icon for a feature or category name. */
	public static ItemStack forName(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		return CACHE.computeIfAbsent(n, k -> {
			for (String[] w : WORDS) {
				if (k.contains(w[0])) return new ItemStack(item(w[1]));
			}
			return new ItemStack(Items.COMPARATOR);
		});
	}

	private static Item item(String field) {
		return switch (field) {
			case "SHIELD" -> Items.SHIELD;
			case "NAME_TAG" -> Items.NAME_TAG;
			case "BOOK" -> Items.BOOK;
			case "WRITABLE_BOOK" -> Items.WRITABLE_BOOK;
			case "CHEST" -> Items.CHEST;
			case "COMPASS" -> Items.COMPASS;
			case "SUGAR" -> Items.SUGAR;
			case "ARROW" -> Items.ARROW;
			case "ENDER_PEARL" -> Items.ENDER_PEARL;
			case "FIREWORK_ROCKET" -> Items.FIREWORK_ROCKET;
			case "PAPER" -> Items.PAPER;
			case "ITEM_FRAME" -> Items.ITEM_FRAME;
			case "DIAMOND_PICKAXE" -> Items.DIAMOND_PICKAXE;
			case "AMETHYST_SHARD" -> Items.AMETHYST_SHARD;
			case "IRON_PICKAXE" -> Items.IRON_PICKAXE;
			case "FISHING_ROD" -> Items.FISHING_ROD;
			case "DIAMOND_SWORD" -> Items.DIAMOND_SWORD;
			case "WHEAT" -> Items.WHEAT;
			case "SKELETON_SKULL" -> Items.SKELETON_SKULL;
			case "BEACON" -> Items.BEACON;
			case "GOLD_INGOT" -> Items.GOLD_INGOT;
			case "ENDER_EYE" -> Items.ENDER_EYE;
			case "BONE" -> Items.BONE;
			case "HOPPER" -> Items.HOPPER;
			case "BELL" -> Items.BELL;
			case "PAINTING" -> Items.PAINTING;
			case "SPYGLASS" -> Items.SPYGLASS;
			case "BLAZE_POWDER" -> Items.BLAZE_POWDER;
			case "MAGMA_CREAM" -> Items.MAGMA_CREAM;
			case "CLOCK" -> Items.CLOCK;
			case "MAP" -> Items.MAP;
			case "BOW" -> Items.BOW;
			case "EXPERIENCE_BOTTLE" -> Items.EXPERIENCE_BOTTLE;
			case "TOTEM_OF_UNDYING" -> Items.TOTEM_OF_UNDYING;
			case "GLOWSTONE_DUST" -> Items.GLOWSTONE_DUST;
			case "TRIDENT" -> Items.TRIDENT;
			case "FEATHER" -> Items.FEATHER;
			default -> Items.COMPARATOR;
		};
	}
}
