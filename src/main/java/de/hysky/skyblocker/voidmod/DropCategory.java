package de.hysky.skyblocker.voidmod;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Where a drop comes from, for the tabs in the drop card settings. Found from a list of known drops and the
 * item's tooltip; if nothing fits, you pick it yourself (there is no "Other").
 */
public enum DropCategory {
	SLAYER("Slayer"),
	DIANA("Diana"),
	FISHING("Fishing"),
	DUNGEONS("Dungeons"),
	MINING("Mining"),
	FARMING("Farming"),
	FORAGING("Foraging"),
	COMBAT("Combat");

	private static final Pattern DYE_NAME = Pattern.compile("\\bDye\\b");
	private static final List<String> TROPHY = List.of("BLOBFISH", "FLYFISH", "GOLDEN_FISH", "GUSHER", "KARATE_FISH", "LAVA_HORSE",
			"MANA_RAY", "MOLDFIN", "SKELETON_FISH", "SLUGFISH", "SOUL_FISH", "STEAMING_HOT_FLOUNDER", "SULPHUR_SKITTER", "VANILLE",
			"VOLCANIC_STONEFISH", "OBFUSCATED_FISH_1", "OBFUSCATED_FISH_2", "OBFUSCATED_FISH_3", "COMMON_FROG", "EXPLODING_FROG",
			"LEAP_FROG", "WETLANDS_FROG", "BLESSED_FROG", "BULLFROG", "SEA_FROG", "CAVE_FROG", "HIGHLANDS_FROG", "TREE_FROG",
			"PUDDLE_JUMPER");
	private static final Map<String, DropCategory> KNOWN = Map.ofEntries(
			Map.entry("ULTIMATE_CHIMERA", DIANA), Map.entry("MINOS_RELIC", DIANA), Map.entry("MANTI_CORE", DIANA),
			Map.entry("FATEFUL_STINGER", DIANA), Map.entry("DAEDALUS_STICK", DIANA), Map.entry("CROCHET_TIGER_PLUSHIE", DIANA),
			Map.entry("DWARF_TURTLE_SHELMET", DIANA), Map.entry("ANTIQUE_REMEDIES", DIANA), Map.entry("SHIMMERING_WOOL", DIANA),
			Map.entry("BRAIN_FOOD", DIANA), Map.entry("MYTHOS_FRAGMENT", DIANA),
			Map.entry("RADIOACTIVE_VIAL", FISHING), Map.entry("TIKI_MASK", FISHING), Map.entry("TITANOBOA_SHED", FISHING),
			Map.entry("POCKET_SIZED_IGLOO", FISHING), Map.entry("RAY_OF_HELIOS", FISHING), Map.entry("FLASH_BOOK", FISHING),
			Map.entry("LUCKY_CLOVER_CORE", FISHING), Map.entry("DEEP_SEA_ORB", FISHING), Map.entry("MAGMA_LORD_FRAGMENT", FISHING),
			Map.entry("SCYTHE_BLADE", SLAYER), Map.entry("SHARD_OF_THE_SHREDDED", SLAYER), Map.entry("SEVERED_HAND", SLAYER),
			Map.entry("WARDEN_HEART", SLAYER), Map.entry("SHRIVELED_WASP", SLAYER), Map.entry("DIGESTED_MOSQUITO", SLAYER),
			Map.entry("ENSNARED_SNAIL", SLAYER), Map.entry("PRIMORDIAL_EYE", SLAYER), Map.entry("OVERFLUX_CAPACITOR", SLAYER),
			Map.entry("END_STONE_IDOL", SLAYER), Map.entry("JUDGEMENT_CORE", SLAYER), Map.entry("HIGH_CLASS_ARCHFIEND_DICE", SLAYER),
			Map.entry("PRINCES_CROWN_JEWEL", SLAYER));

	public final String label;

	DropCategory(String label) {
		this.label = label;
	}

	public DropCategory next() {
		return values()[(ordinal() + 1) % values().length];
	}

	public static @Nullable DropCategory byName(@Nullable String name) {
		if (name == null) return null;
		for (DropCategory c : values()) if (c.name().equals(name)) return c;
		return null;
	}

	/** A dye: "Dye" in the name or the id (they get the dye look and live in the Dyes tab). */
	public static boolean isDye(String id, ItemStack stack) {
		String up = id.toUpperCase(Locale.ROOT);
		if (up.startsWith("DYE_") || up.endsWith("_DYE")) return true;
		return !stack.isEmpty() && DYE_NAME.matcher(stack.getHoverName().getString()).find();
	}

	/** A trophy fish or frog of any tier. */
	public static boolean isTrophy(String id) {
		String up = id.toUpperCase(Locale.ROOT);
		int us = up.lastIndexOf('_');
		if (us < 0) return false;
		String tier = up.substring(us + 1);
		return (tier.equals("BRONZE") || tier.equals("SILVER") || tier.equals("GOLD") || tier.equals("DIAMOND")) && TROPHY.contains(up.substring(0, us));
	}

	/** The diamond trophy fish and frogs, for the Trophy tab. */
	public static List<String> trophyIds() {
		return TROPHY.stream().map(s -> s + "_DIAMOND").toList();
	}

	/** Finds the category from the known drops and the tooltip; null if you have to pick it. */
	public static @Nullable DropCategory detect(String id, ItemStack stack) {
		String up = id.toUpperCase(Locale.ROOT);
		String base = up.contains(";") ? up.substring(0, up.indexOf(';')) : up;
		DropCategory known = KNOWN.get(base);
		if (known != null) return known;
		if (stack.isEmpty()) return null;
		StringBuilder b = new StringBuilder();
		for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) b.append(line.getString()).append('\n');
		String lore = b.toString();
		if (lore.contains("Slayer")) return SLAYER;
		if (lore.contains("DUNGEON") || lore.contains("Dungeon") || lore.contains("Catacombs")) return DUNGEONS;
		if (lore.contains("Mythological") || lore.contains("Diana") || lore.contains("Griffin") || lore.contains("Burrow")) return DIANA;
		if (lore.contains("Sea Creature") || lore.contains("Fishing") || lore.contains("Trophy")) return FISHING;
		if (lore.contains("Mining") || lore.contains("Crystal Hollows") || lore.contains("Dwarven") || lore.contains("Mineshaft")) return MINING;
		if (lore.contains("Farming") || lore.contains("Garden") || lore.contains("Pest")) return FARMING;
		if (lore.contains("Foraging") || lore.contains("Galatea")) return FORAGING;
		return null;
	}
}
