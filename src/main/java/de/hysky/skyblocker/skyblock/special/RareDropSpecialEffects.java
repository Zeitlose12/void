package de.hysky.skyblocker.skyblock.special;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.SkyBlockIcons;
import de.hysky.skyblocker.utils.Utils;
import de.hysky.skyblocker.voidmod.DropCard;
import de.hysky.skyblocker.voidmod.DropDesign;
import de.hysky.skyblocker.voidmod.VoidDrops;

public class RareDropSpecialEffects {
	private static final Logger LOGGER = LoggerFactory.getLogger(RareDropSpecialEffects.class);
	private static final Pattern MAGIC_FIND_PATTERN = Pattern.compile("^(?!.*:)(?:RARE|VERY RARE|CRAZY RARE|INSANE) DROP!\\s+\\(?(?<item>.+?)\\)?(?:\\s+\\(\\+[\\d.,]+%? ?(?:\\W ?)?Magic Find\\))?$");
	// Demon: treasures from Griffin Burrows: "RARE DROP! You dug out a Braided Griffin Feather!"
	private static final Pattern DUG_OUT_PATTERN = Pattern.compile("^You dug out (?:an? )?(?<item>.+?)!?$");
	private static final Pattern BOOK_PATTERN = Pattern.compile("^Enchanted Book \\((?<name>.+?) (?<level>\\d+|[IVXivx]+)\\)$");
	private static final Pattern ENCHANT_PATTERN = Pattern.compile("^(?<name>.+?) (?<level>\\d+|[IVXivx]+)$");
	// Demon: the loot list after opening a Frozen Corpse in a Glacite Mineshaft (same lines as Skyblocker's corpse profit tracker)
	private static final Pattern CORPSE_PATTERN = Pattern.compile(" {2}(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT! *");
	private static final Pattern CORPSE_REWARD_PATTERN = Pattern.compile(" {4}(.*?) ?x?([\\d,]*)");
	private static final Pattern CORPSE_SKIP_PATTERN = Pattern.compile(" {4}\\+[\\d,]+ .*");
	private static final long CORPSE_LIST_MS = 3000;
	private static long corpseListAt;
	private static String corpseType = "VANGUARD";
	/** Drops of this corpse with the Corpse look: they come together in one animation at the end of the list. */
	private static final java.util.List<net.minecraft.world.item.ItemStack> CORPSE_GROUP = new java.util.ArrayList<>();
	// Demon: the Crystal Nucleus loot bundle in the Crystal Hollows (same lines as SkyHanni's nucleus tracker)
	private static final Pattern NUCLEUS_PATTERN = Pattern.compile(" {2}CRYSTAL NUCLEUS LOOT BUNDLE.*");
	private static long nucleusListAt;
	private static final java.util.List<net.minecraft.world.item.ItemStack> NUCLEUS_GROUP = new java.util.ArrayList<>();
	private static final Pattern OVERBLOOM_PATTERN = Pattern.compile("^RARE CROP!\\s+(?<crop>[\\w\\s]+)\\s+\\(\\+\\d+(?:\\.\\d+)?" + SkyBlockIcons.OVERBLOOM + "\\).*");

	@Init
	public static void init() {
		// Demon: look at the message before any other mod can hide or replace it (that is where drops got lost at times)
		Identifier early = SkyblockerMod.id("drops_early");
		ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Event.DEFAULT_PHASE);
		ClientReceiveMessageEvents.ALLOW_GAME.register(early, RareDropSpecialEffects::displayRareDropEffect);
	}

	private static boolean displayRareDropEffect(Component message, boolean overlay) {
		if (Utils.isOnSkyblock() && SkyblockerConfigManager.get().general.specialEffects.rareDropEffects && !overlay) {

			try {
				String stringForm = ChatFormatting.stripFormatting(message.getString());
				if (corpseLoot(stringForm)) return true;
				if (nucleusLoot(stringForm)) return true;
				String drop = dropName(stringForm);

				if (drop != null) {
					triggerDropEffect(drop);

					return true;
				}

				Matcher overbloomMatcher = OVERBLOOM_PATTERN.matcher(stringForm);

				if (overbloomMatcher.matches()) {
					triggerDropEffect(overbloomMatcher.group("crop"));
				}
			} catch (Exception e) { //In case there's a regex failure or something else bad happens
				LOGGER.error("[Skyblocker Special Effects] An unexpected exception was encountered: ", e);
			}
		}

		return true;
	}

	/** Demon: the item in a "RARE DROP! ..." message, null if it is another message. */
	static @Nullable String dropName(String message) {
		Matcher matcher = MAGIC_FIND_PATTERN.matcher(message.strip());
		if (!matcher.matches()) return null;
		String item = matcher.group("item");
		Matcher dugOut = DUG_OUT_PATTERN.matcher(item);
		return dugOut.matches() ? dugOut.group("item") : item;
	}

	/**
	 * Demon: a Frozen Corpse in a Glacite Mineshaft says no "RARE DROP!" - it lists its loot between "… CORPSE LOOT!"
	 * and a line of ▬. Every item of that list that is on your RNG drop list gets its card. True = the line was part of
	 * such a list (handled).
	 */
	private static boolean corpseLoot(String line) {
		if (Utils.getLocation() != de.hysky.skyblocker.utils.Location.GLACITE_MINESHAFTS) {
			corpseListAt = 0;
			return false;
		}
		Matcher start = CORPSE_PATTERN.matcher(line);
		if (start.matches()) {
			flushCorpse();
			corpseListAt = System.currentTimeMillis();
			corpseType = start.group(1);
			// the list ends with a line of ▬; if that line never comes, the drops still show
			de.hysky.skyblocker.utils.scheduler.Scheduler.INSTANCE.schedule(RareDropSpecialEffects::flushCorpse, 30);
			return true;
		}
		if (corpseListAt == 0) return false;
		if (System.currentTimeMillis() - corpseListAt > CORPSE_LIST_MS || line.startsWith("▬")) {
			flushCorpse();
			return false;
		}
		if (CORPSE_SKIP_PATTERN.matcher(line).matches()) return true; // "+2,500 HOTM Experience" and the like
		Matcher reward = CORPSE_REWARD_PATTERN.matcher(line);
		if (!reward.matches()) return false;
		// gemstones come with their symbol in front ("☠ Fine Onyx Gemstone x2", like SkyHanni's corpse tracker shows)
		String name = reward.group(1).replaceFirst("^[^\\p{L}\\p{N}]+", "").strip();
		if (!name.isEmpty()) {
			FlexibleItemStack stack = resolve(name);
			VoidDrops.Entry entry = stack == null ? null : entryFor(stack);
			if (entry != null && entry.design() == DropDesign.CORPSE) CORPSE_GROUP.add(stack.getStackOrThrow().copy());
			else triggerDropEffect(name);
		}
		return true;
	}

	/** End of a corpse's loot list: its Corpse drops come out together. */
	private static void flushCorpse() {
		corpseListAt = 0;
		if (!CORPSE_GROUP.isEmpty()) DropCard.showGroup(DropDesign.CORPSE, corpseType, java.util.List.copyOf(CORPSE_GROUP));
		CORPSE_GROUP.clear();
	}

	/**
	 * Demon: a Crystal Nucleus run lists its loot between "CRYSTAL NUCLEUS LOOT BUNDLE" and a line of ▬ (like SkyHanni's
	 * nucleus tracker). Every item on your RNG drop list gets its card. True = the line was part of such a list.
	 */
	private static boolean nucleusLoot(String line) {
		if (Utils.getLocation() != de.hysky.skyblocker.utils.Location.CRYSTAL_HOLLOWS) {
			nucleusListAt = 0;
			return false;
		}
		if (NUCLEUS_PATTERN.matcher(line).matches()) {
			flushNucleus();
			nucleusListAt = System.currentTimeMillis();
			de.hysky.skyblocker.utils.scheduler.Scheduler.INSTANCE.schedule(RareDropSpecialEffects::flushNucleus, 40);
			return true;
		}
		if (nucleusListAt == 0) return false;
		if (System.currentTimeMillis() - nucleusListAt > CORPSE_LIST_MS || line.startsWith("▬")) {
			flushNucleus();
			return false;
		}
		if (CORPSE_SKIP_PATTERN.matcher(line).matches()) return true; // "+30,000 Mithril Powder" and the like
		Matcher reward = CORPSE_REWARD_PATTERN.matcher(line);
		if (!reward.matches()) return false;
		String name = reward.group(1).replaceFirst("^[^\\p{L}\\p{N}]+", "").strip();
		if (name.isEmpty() || name.contains(" Powder")) return true; // Mithril / Gemstone Powder is no drop
		FlexibleItemStack stack = resolve(name);
		VoidDrops.Entry entry = stack == null ? null : entryFor(stack);
		if (entry != null && entry.design() == DropDesign.NUCLEUS) NUCLEUS_GROUP.add(stack.getStackOrThrow().copy());
		else triggerDropEffect(name);
		return true;
	}

	/** End of a nucleus run's loot list: its Nucleus drops come out together. */
	private static void flushNucleus() {
		nucleusListAt = 0;
		if (!NUCLEUS_GROUP.isEmpty()) DropCard.showGroup(DropDesign.NUCLEUS, null, java.util.List.copyOf(NUCLEUS_GROUP));
		NUCLEUS_GROUP.clear();
	}

	private static @Nullable FlexibleItemStack resolve(String itemName) {
		if (itemName.indexOf('(') >= 0 && itemName.indexOf(')') < 0) itemName = itemName + ")";
		FlexibleItemStack stack = getStackFromName(itemName);
		if (stack == null) stack = findBook(itemName);
		if (stack == null) stack = findByName(itemName);
		if (stack == null) stack = findEnchant(itemName);
		return stack != null && stack.getStack() != null && !stack.getStack().isEmpty() ? stack : null;
	}

	/** The drop on your list for this item (enabled), or null. */
	private static VoidDrops.@Nullable Entry entryFor(FlexibleItemStack stack) {
		if (!VoidDrops.get().rng) return null;
		String repoId = ItemRepository.getRepoId(stack);
		VoidDrops.Entry entry = repoId != null && VoidDrops.find(repoId) != null ? VoidDrops.find(repoId) : VoidDrops.find(stack.getNeuName());
		return entry != null && entry.enabled ? entry : null;
	}

	private static void triggerDropEffect(String itemName) {
		// the drop pattern can leave the closing bracket off: "Enchanted Book (Chimera 1"
		if (itemName.indexOf('(') >= 0 && itemName.indexOf(')') < 0) itemName = itemName + ")";
		FlexibleItemStack stack = getStackFromName(itemName);
		if (stack == null) stack = findBook(itemName); // Demon: "Enchanted Book (Chimera 1)" and other books
		if (stack == null) stack = findByName(itemName); // Void: any drop can be on your list
		if (stack == null) stack = findEnchant(itemName); // Demon: a book named by its enchant only ("Looting VII")

		if (stack != null && stack.getStack() != null && !stack.getStack().isEmpty()) {
			// Void: a card only for the drops on your own list, with the design you picked
			String repoId = ItemRepository.getRepoId(stack);
			VoidDrops.Entry entry = !VoidDrops.get().rng ? null : repoId != null && VoidDrops.find(repoId) != null ? VoidDrops.find(repoId) : VoidDrops.find(stack.getNeuName());
			if (entry != null && entry.enabled) DropCard.show(stack.getStackOrThrow(), entry.design(), null);
		}
	}

	/** Demon: "Enchanted Book (Chimera 1)" / "(Chimera I)" -> the book with that enchant and level from the item list. */
	private static @Nullable FlexibleItemStack findBook(String itemName) {
		Matcher m = BOOK_PATTERN.matcher(itemName);
		if (!m.matches()) return null;
		return findEnchant(m.group("name").trim() + " " + m.group("level"));
	}

	/** Demon: "Looting VII" / "Looting 7" -> the book with that enchant and level. */
	private static @Nullable FlexibleItemStack findEnchant(String enchant) {
		if (!ENCHANT_PATTERN.matcher(enchant).matches()) return null;
		String wanted = enchantKey(enchant);
		return ItemRepository.getItemsStream()
				.filter(stack -> {
					String name = DropCard.enchantName(stack.getNeuName(), stack.getStackOrEmpty());
					return name != null && wanted.equals(enchantKey(name));
				})
				.findFirst()
				.orElse(null);
	}

	/** Demon: one spelling for an enchant: "Turbo-Wheat V", "Turbo Wheat 5" -> "turbowheat 5". */
	static String enchantKey(String enchant) {
		Matcher m = ENCHANT_PATTERN.matcher(enchant.strip());
		if (!m.matches()) return enchant.toLowerCase(Locale.ROOT);
		String level = m.group("level").toUpperCase(Locale.ROOT);
		for (int i = 1; i <= 10; i++) if (DropCard.roman(i).equals(level)) level = String.valueOf(i);
		return m.group("name").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "") + " " + level;
	}

	/** Void: look the item up by its name, for drops Skyblocker doesn't know. */
	private static @Nullable FlexibleItemStack findByName(String itemName) {
		return ItemRepository.getItemsStream()
				.filter(stack -> stack.getOrDefault(DataComponents.CUSTOM_NAME, Component.empty()).getString().equals(itemName))
				.findFirst()
				.orElse(null);
	}

	private static @Nullable FlexibleItemStack getStackFromName(String itemName) {
		String itemId = switch (itemName) {
			//Mythological Ritual
			case "Enchanted Book (Chimera I)" -> "ULTIMATE_CHIMERA;1";
			case "Fateful Stinger" -> "FATEFUL_STINGER";
			case "Manti-core" -> "MANTI_CORE";
			case "Minos Relic" -> "MINOS_RELIC";
			case "Shimmering Wool" -> "SHIMMERING_WOOL";

			//Slayer
			//Zombie
			case "Scythe Blade" -> "SCYTHE_BLADE";
			case "Shredded Sinew" -> "SHARD_OF_THE_SHREDDED";
			case "Severed Hand" -> "SEVERED_HAND";
			case "Warden Heart" -> "WARDEN_HEART";
			//Spider
			case "Shriveled Wasp" -> "SHRIVELED_WASP";
			case "Digested Mosquito" -> "DIGESTED_MOSQUITO";
			case "Ensnared Snail" -> "ENSNARED_SNAIL";
			case "Primordial Eye" -> "PRIMORDIAL_EYE";
			//Wolf
			case "Overflux Capacitor" -> "OVERFLUX_CAPACITOR";
			//Enderman
			case "End Stone Idol" -> "END_STONE_IDOL";
			case "Judgement Core" -> "JUDGEMENT_CORE";
			//Blaze
			case "High Class Archfiend Dice" -> "HIGH_CLASS_ARCHFIEND_DICE";
			case "Sharpness VII" -> "SHARPNESS;7";

			//Fishing
			case "Prince's Crown Jewel" -> "PRINCES_CROWN_JEWEL";
			case "Pocket-sized Igloo" -> "POCKET_SIZED_IGLOO";
			case "Radioactive Vial" -> "RADIOACTIVE_VIAL";
			case "Tiki Mask" -> "TIKI_MASK";
			case "Titanoboa Shed" -> "TITANOBOA_SHED";
			//Farming
			case "Ray of Helios" -> "RAY_OF_HELIOS";
			default -> "NONE";
		};
		if ("NONE".equals(itemId)) return null;
		FlexibleItemStack stack = ItemRepository.getItemStack(itemId);
		if (stack == null) {
			LOGGER.warn("[Skyblocker Special Effects] Couldn't find item '{}' (id: '{}'). NEU Repo Files imported: {}", itemName, itemId, ItemRepository.filesImported());
		}

		return stack;
	}
}
