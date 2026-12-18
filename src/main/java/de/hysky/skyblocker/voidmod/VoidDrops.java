package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import de.hysky.skyblocker.SkyblockerMod;

/**
 * Settings for Void's drop cards, saved in {@code config/void/void_drops.json}.
 * <p>
 * RNG cards only show for the drops in {@link Data#drops} - the list you build yourself with
 * "+ Add drop". The first start fills it with the drops Skyblocker already knew.
 */
public final class VoidDrops {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("void_drops.json");
	private static @Nullable Data data;

	/** One drop in your list: the NEU item id and the card design for it. */
	public static final class Entry {
		public String id = "";
		public String design = DropDesign.RNG.name();
		/** Category name ({@link DropCategory}); "" = you still have to pick one, null = not looked at yet. */
		public @Nullable String category;
		/** Off = stays in the list, but no card or animation when it drops. */
		public boolean enabled = true;

		public Entry() {}

		public Entry(String id, DropDesign design) {
			this.id = id;
			this.design = design.name();
		}

		public DropDesign design() {
			DropDesign d = DropDesign.byName(design, DropDesign.RNG);
			// dye and trophy looks are only for dyes and trophy fish / frogs, Ore and Corpse only for Mining drops
			if (d.miningOnly() && !DropCategory.MINING.name().equals(category)) return DropDesign.RNG;
			return d == DropDesign.DYE || d == DropDesign.TROPHY ? DropDesign.RNG : d;
		}
	}

	public static final class Data {
		public boolean rng = true;
		public boolean dye = true;
		public boolean trophy = true;
		public String dyeDesign = DropDesign.DYE.name();
		public String trophyDesign = DropDesign.TROPHY.name();
		/** Seconds a card stays on screen. */
		public float seconds = 4.5f;
		/** Look per kind of drop: "ANIMATION" (slash / slot reel / jump) or "CARD" (the classic card). */
		public String slayerStyle = "ANIMATION";
		public String rngStyle = "ANIMATION";
		public String trophyStyle = "ANIMATION";
		public String goldStyle = "ANIMATION";
		public String rainbowStyle = "ANIMATION";
		public String crimsonStyle = "ANIMATION";
		public String dyeStyle = "ANIMATION";
		/** Which Frozen Corpse the Corpse look shows: VANGUARD (default), LAPIS, UMBER, TUNGSTEN or AUTO (the one you opened). */
		public String corpseLook = "VANGUARD";
		/** Your own categories for the drop list (e.g. "Kuudra"); a drop in one has category "C:" + name. */
		public List<String> customCategories = new ArrayList<>();
		/** Dyes and trophy fish / frogs you switched off (item ids). */
		public Set<String> offDyes = new LinkedHashSet<>();
		public Set<String> offTrophy = new LinkedHashSet<>();
		/** Sound volume of a drop card, 0 (off) to 5 (500 %). */
		public float volume = 1f;
		public List<Entry> drops = new ArrayList<>();
	}

	private VoidDrops() {}

	public static Data get() {
		if (data != null) return data;
		Data d = null;
		try {
			if (Files.exists(FILE)) d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not read void_drops.json, using defaults", e);
		}
		if (d == null) {
			d = new Data();
			defaults(d.drops);
			data = d;
			save();
		}
		if (d.drops == null) d.drops = new ArrayList<>();
		if (d.offDyes == null) d.offDyes = new LinkedHashSet<>();
		if (d.customCategories == null) d.customCategories = new ArrayList<>();
		if (d.offTrophy == null) d.offTrophy = new LinkedHashSet<>();
		if (d.goldStyle == null) d.goldStyle = "ANIMATION";
		if (d.rainbowStyle == null) d.rainbowStyle = "ANIMATION";
		if (d.crimsonStyle == null) d.crimsonStyle = "ANIMATION";
		if (d.dyeStyle == null) d.dyeStyle = "ANIMATION";
		data = d;
		return d;
	}

	public static void save() {
		if (data == null) return;
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not save void_drops.json", e);
		}
	}

	public static @Nullable Entry find(String neuId) {
		for (Entry e : get().drops) {
			if (e.id.equalsIgnoreCase(neuId)) return e;
		}
		return null;
	}

	public static boolean add(String neuId) {
		return add(neuId, null);
	}

	/** Adds a drop with its category (null = find it later, "" = you pick it). */
	public static boolean add(String neuId, @Nullable String category) {
		if (neuId.isEmpty() || find(neuId) != null) return false;
		Entry e = new Entry(neuId, category != null && category.equals(DropCategory.SLAYER.name()) ? DropDesign.SLAYER : DropDesign.RNG);
		e.category = category;
		get().drops.add(e);
		save();
		return true;
	}

	/** Whether the card shows for this dye (switched on in the Dyes tab). */
	public static boolean dyeOn(@Nullable String id) {
		return id == null || !contains(get().offDyes, id);
	}

	/** Whether the card shows for this trophy fish / frog (switched on in the Trophy tab). */
	public static boolean trophyOn(@Nullable String id) {
		return id == null || !contains(get().offTrophy, id);
	}

	private static boolean contains(Set<String> set, String id) {
		String up = id.toUpperCase(Locale.ROOT);
		for (String s : set) if (s.toUpperCase(Locale.ROOT).equals(up)) return true;
		return false;
	}

	public static void remove(Entry entry) {
		get().drops.remove(entry);
		save();
	}

	/** The drops Skyblocker shows an effect for, so nothing is lost on the first start. */
	private static void defaults(List<Entry> list) {
		for (String id : new String[]{"ULTIMATE_CHIMERA;1", "FATEFUL_STINGER", "MANTI_CORE", "MINOS_RELIC", "SHIMMERING_WOOL",
				"PRINCES_CROWN_JEWEL", "POCKET_SIZED_IGLOO", "RADIOACTIVE_VIAL", "TIKI_MASK", "TITANOBOA_SHED", "RAY_OF_HELIOS"}) {
			list.add(new Entry(id, DropDesign.RNG));
		}
		for (String id : new String[]{"SCYTHE_BLADE", "SHARD_OF_THE_SHREDDED", "SEVERED_HAND", "WARDEN_HEART", "SHRIVELED_WASP",
				"DIGESTED_MOSQUITO", "ENSNARED_SNAIL", "PRIMORDIAL_EYE", "OVERFLUX_CAPACITOR", "END_STONE_IDOL", "JUDGEMENT_CORE",
				"HIGH_CLASS_ARCHFIEND_DICE"}) {
			list.add(new Entry(id, DropDesign.SLAYER));
		}
	}
}
