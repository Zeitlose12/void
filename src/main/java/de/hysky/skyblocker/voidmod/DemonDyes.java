package de.hysky.skyblocker.voidmod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import net.minecraft.client.Minecraft;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.utils.Http;

/**
 * Demon: dye progress, rebuilt in Java from DyeAddons by Anlg (Apache-2.0, github.com/AlexanderMartens/DyeAddons).
 * Changed for Demon: Demon's glass menu, data from Grundsteuer's own stats worker instead of a profile viewer mod,
 * no party commands. The drop rates, stat lists and progress formulas are DyeAddons' work.
 *
 * <p>Progress is the number of dyes you'd expect to have by now: the sum of (kills / drop rate) for every source,
 * times your Magic Find where the dye uses it. 1.0 = 100 % = you have done enough for one dye on average.
 */
public final class DemonDyes {
	private static final String WORKER = "https://demon-stats.grundsteuer.workers.dev/profile?uuid=";
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_dyes.json");
	private static final Gson GSON = new GsonBuilder().create();

	/** A stat you can type in or load from the API. {@code multiplied}: also kept for 2x / 3x dye events. */
	public record Field(String key, boolean integer, boolean multiplied, boolean legacy) {
		public String name() {
			return key + (legacy ? " (Legacy)" : "");
		}
	}

	/** One dye: look, where it comes from, drop rates ("1 in N"), its stats, how the API fills them and its progress. */
	public record Dye(String id, String name, int color, String source, String apiNote, Map<String, Integer> rates,
			List<Field> fields, Loader loader, ToDoubleFunction<Ctx> progress) {
		public boolean tracked() {
			return !fields.isEmpty();
		}
	}

	/** Fills the stats from your profile. */
	public interface Loader {
		void load(Api api, Map<String, Double> into);
	}

	/** Saved per account and dye. */
	public static final class Saved {
		public Map<String, Double> values = new LinkedHashMap<>();
		public double progress;
		public int dropped;
	}

	// ---- stats helpers -----------------------------------------------------------------------------------

	/** Reads the values for a progress formula. */
	public static final class Ctx {
		private final Dye dye;
		private final Map<String, Double> v;

		public Ctx(Dye dye, Map<String, Double> values) {
			this.dye = dye;
			this.v = values;
		}

		/** A plain value. */
		public double f(String name) {
			return v.getOrDefault(name, 0d);
		}

		/** A stat counted in 2x / 3x dye events too (3x counts twice extra). */
		public double m(String key) {
			return f(key) + f(key + " (2x)") + 2 * f(key + " (3x)");
		}

		/** The same for the legacy version of a stat. */
		public double ml(String key) {
			return f(key + " (Legacy)") + f(key + " (2x) (Legacy)") + 2 * f(key + " (3x) (Legacy)");
		}

		/** 1 in N for this source. */
		public double r(String source) {
			Integer n = dye.rates().get(source);
			return n == null || n <= 0 ? Double.MAX_VALUE : n;
		}

		/** Magic find as a factor (300 MF = 4.0). */
		public double mf(String name) {
			return 1.0 + f(name) / 100.0;
		}
	}

	/** Your profile data from the worker. */
	public static final class Api {
		private final JsonObject p;

		Api(JsonObject profile) {
			this.p = profile;
		}

		private JsonObject obj(String... path) {
			JsonObject cur = p;
			for (String k : path) {
				if (cur == null || !cur.has(k) || !cur.get(k).isJsonObject()) return null;
				cur = cur.getAsJsonObject(k);
			}
			return cur;
		}

		public double num(String... path) {
			JsonObject o = obj(java.util.Arrays.copyOf(path, path.length - 1));
			String last = path[path.length - 1];
			if (o == null || !o.has(last) || !o.get(last).isJsonPrimitive()) return 0;
			try {
				return o.get(last).getAsDouble();
			} catch (Exception _) {
				return 0;
			}
		}

		/** Sum of kills from player_stats.kills. */
		public double kills(List<String> mobs) {
			JsonObject k = obj("player_stats", "kills");
			double sum = 0;
			if (k != null) for (String m : mobs) if (k.has(m)) sum += k.get(m).getAsDouble();
			return sum;
		}

		/** Sum of bestiary kills, mob levels merged ("minos_hunter_125" counts as "minos_hunter"). */
		public double bestiary(List<String> mobs) {
			JsonObject k = obj("bestiary", "kills");
			if (k == null) return 0;
			Map<String, Double> merged = new HashMap<>();
			for (Map.Entry<String, JsonElement> e : k.entrySet()) {
				if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isNumber()) continue;
				String key = e.getKey();
				int cut = key.lastIndexOf('_');
				String base = cut > 0 ? key.substring(0, cut) : key;
				merged.merge(base, e.getValue().getAsDouble(), Double::sum);
			}
			double sum = 0;
			for (String m : mobs) sum += merged.getOrDefault(m, 0d);
			return sum;
		}

		/** Slayer boss kills of a tier (1-based) of "zombie", "spider", "wolf", "enderman", "blaze", "vampire". */
		public double slayer(String boss, int tier) {
			return num("slayer", "slayer_bosses", boss, "boss_kills_tier_" + (tier - 1));
		}
	}

	// ---- the dyes ----------------------------------------------------------------------------------------

	private static final List<Dye> DYES = new ArrayList<>();

	public static List<Dye> all() {
		if (DYES.isEmpty()) register();
		return DYES;
	}

	private static Map<String, Integer> rates(Object... pairs) {
		Map<String, Integer> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2) m.put((String) pairs[i], (Integer) pairs[i + 1]);
		return m;
	}

	private static Field in(String key) {
		return new Field(key, true, true, false);
	}

	private static Field inL(String key) {
		return new Field(key, true, true, true);
	}

	private static Field num(String key) {
		return new Field(key, false, false, false);
	}

	private static Field numL(String key) {
		return new Field(key, false, false, true);
	}

	private static Field plain(String key) {
		return new Field(key, true, false, false);
	}

	private static void add(String id, String name, int color, String source, String apiNote, Map<String, Integer> rates,
			List<Field> fields, Loader loader, ToDoubleFunction<Ctx> progress) {
		DYES.add(new Dye(id, name, color, source, apiNote, rates, fields, loader, progress));
	}

	/** A dye we don't track yet (shown in the list with its source and drop rates). */
	private static void later(String id, String name, int color, String source, Map<String, Integer> rates) {
		DYES.add(new Dye(id, name, color, source, "", rates, List.of(), (_, _) -> { }, _ -> 0));
	}

	/** Slayer dyes: kills per tier (current rates use Magic Find, legacy rates don't) plus dyes from the RNG meter. */
	private static void slayerDye(String id, String name, int color, String bossName, String apiBoss, int tiers, int legacyTiers,
			Map<String, Integer> rates) {
		List<Field> fields = new ArrayList<>();
		for (int t = 1; t <= tiers; t++) fields.add(in("T" + t + " " + bossName + " Kills"));
		fields.add(num("Magic Find"));
		for (int t = 1; t <= legacyTiers; t++) fields.add(inL("T" + t + " " + bossName + " Kills"));
		fields.add(plain("Metered Dyes"));
		add(id, name, color, "Drops from " + bossName, "Uses slayer boss completions in the Hypixel API", rates, fields,
				(api, v) -> {
					for (int t = 1; t <= tiers; t++) v.put("T" + t + " " + bossName + " Kills", api.slayer(apiBoss, t));
				},
				c -> {
					double cur = 0;
					for (int t = 1; t <= tiers; t++) cur += c.m("T" + t + " " + bossName + " Kills") / c.r("T" + t);
					double legacy = 0;
					for (int t = 1; t <= legacyTiers; t++) legacy += c.ml("T" + t + " " + bossName + " Kills") / c.r("T" + t + " (Legacy)");
					return legacy + cur * c.mf("Magic Find") + c.f("Metered Dyes");
				});
	}

	/** Sea creature / mythological style: kills per rarity, lootshare (bestiary - kills) counts 1/5, all times Magic Find. */
	private static void rarityDye(String id, String name, int color, String source, String what, Map<String, Integer> rates,
			Map<String, List<String>> mobs) {
		List<Field> fields = new ArrayList<>();
		for (String rarity : mobs.keySet()) {
			fields.add(in(rarity + " " + what));
			fields.add(in(rarity + " " + what + " (Lootshare)"));
		}
		fields.add(num("Magic Find"));
		add(id, name, color, source, "Uses kill data in the Hypixel API; lootshare is estimated by bestiary - kills", rates, fields,
				(api, v) -> {
					for (Map.Entry<String, List<String>> e : mobs.entrySet()) {
						double kills = api.kills(e.getValue());
						v.put(e.getKey() + " " + what, kills);
						v.put(e.getKey() + " " + what + " (Lootshare)", Math.max(0, api.bestiary(e.getValue()) - kills));
					}
				},
				c -> {
					double sum = 0;
					for (String rarity : mobs.keySet()) {
						sum += c.m(rarity + " " + what) / c.r(rarity);
						sum += c.m(rarity + " " + what + " (Lootshare)") / c.r(rarity) / 5.0;
					}
					return sum * c.mf("Magic Find");
				});
	}

	private static void register() {
		// --- tracked (Demon 71) ---
		Map<String, List<String>> sea = new LinkedHashMap<>();
		sea.put("Common", List.of("bogged", "frog_man", "sea_walker", "pond_squid", "trash_gobbler", "atoll_croaker", "haggard", "frozen_steve", "sea_guardian"));
		sea.put("Uncommon", List.of("small_mithril_grubber", "medium_mithril_grubber", "large_mithril_grubber", "bloated_mithril_grubber", "night_squid",
				"chicken_deep", "sea_archer", "sea_witch", "wetwing_chicken", "dumpster_diver", "lotus_guardian", "brineling", "frosty_the_snowman", "nurse_shark", "scarecrow"));
		sea.put("Rare", List.of("agarimoo", "carrot_king", "catfish", "oasis_sheep", "oasis_rabbit", "poisoned_water_worm", "sea_leech", "snapping_turtle",
				"water_worm", "tadgang_frog", "banshee", "gorf", "sprawl", "grinch", "blue_shark", "nightmare"));
		sea.put("Epic", List.of("deep_sea_protector", "ent", "oasis_sheep", "oasis_rabbit", "bayou_sludge", "baby_bayou_sludge", "drowned_captain", "manta_ray",
				"torrid", "nutcracker", "tiger_shark", "werewolf"));
		sea.put("Legendary", List.of("zombie_miner", "blue_ringed_octopus", "guardian_defender", "guardian_emperor", "alligator", "puddle_jumper", "silkbreeze",
				"yeti", "great_white_shark", "phantom_fisherman"));
		sea.put("Mythic", List.of("water_hydra", "wiki_tiki", "titanoboa", "frog_prince", "giant_isopod", "reindrake_100", "grim_reaper"));
		rarityDye("AQUAMARINE", "Aquamarine", 0x7FFFD4, "Drops from Water Sea Creatures", "Sea Creatures",
				rates("Common", 10_000_000, "Uncommon", 5_000_000, "Rare", 2_500_000, "Epic", 500_000, "Legendary", 50_000, "Mythic", 25_000), sea);

		Map<String, List<String>> myth = new LinkedHashMap<>();
		myth.put("Common", List.of("minos_hunter", "siamese_lynx"));
		myth.put("Uncommon", List.of("stranded_nymph", "cretan_bull"));
		myth.put("Rare", List.of("harpy", "gaia_construct"));
		myth.put("Epic", List.of("minotaur", "minos_champion"));
		myth.put("Legendary", List.of("sphinx", "minos_inquisitor"));
		myth.put("Mythic", List.of("king_minos", "manticore"));
		rarityDye("MYTHOLOGICAL", "Mythological", 0x6F6F0C, "Drops from Mythological Creatures (Diana)", "Mythological Creatures",
				rates("Common", 1_000_000, "Uncommon", 1_000_000, "Rare", 500_000, "Epic", 250_000, "Legendary", 50_000, "Mythic", 10_000), myth);

		slayerDye("MATCHA", "Matcha", 0x74A12E, "Revenant Horror", "zombie", 5, 5,
				rates("T1", 2_500_000, "T2", 1_000_000, "T3", 500_000, "T4", 250_000, "T5", 100_000,
						"T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 1_000_000, "T4 (Legacy)", 500_000, "T5 (Legacy)", 250_000));
		slayerDye("BRICK_RED", "Brick Red", 0xCB4154, "Tarantula Broodfather", "spider", 5, 5,
				rates("T1", 2_500_000, "T2", 1_000_000, "T3", 500_000, "T4", 250_000, "T5", 100_000,
						"T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 1_000_000, "T4 (Legacy)", 500_000, "T5 (Legacy)", 250_000));
		slayerDye("CELESTE", "Celeste", 0xB2FFFF, "Sven Packmaster", "wolf", 5, 4,
				rates("T1", 2_500_000, "T2", 1_000_000, "T3", 500_000, "T4", 250_000, "T5", 100_000,
						"T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 1_000_000, "T4 (Legacy)", 500_000));
		slayerDye("BYZANTIUM", "Byzantium", 0x702963, "Voidgloom Seraph", "enderman", 4, 4,
				rates("T1", 2_500_000, "T2", 1_000_000, "T3", 500_000, "T4", 250_000,
						"T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 1_000_000, "T4 (Legacy)", 500_000));
		slayerDye("FLAME", "Flame", 0xE25822, "Inferno Demonlord", "blaze", 4, 4,
				rates("T1", 2_500_000, "T2", 1_000_000, "T3", 500_000, "T4", 250_000,
						"T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 1_000_000, "T4 (Legacy)", 500_000));
		slayerDye("SANGRIA", "Sangria", 0xD40808, "Riftstalker Bloodfiend", "vampire", 5, 5,
				rates("T1", 25_000, "T2", 20_000, "T3", 15_000, "T4", 10_000, "T5", 5_000,
						"T1 (Legacy)", 100_000, "T2 (Legacy)", 80_000, "T3 (Legacy)", 60_000, "T4 (Legacy)", 40_000, "T5 (Legacy)", 10_000));

		add("NECRON", "Necron", 0xE7413C, "Bedrock Chest in Master Mode Floor VII", "Uses master mode floor 7 completions in the Hypixel API",
				rates("M7", 2_500),
				List.of(in("Master Mode Floor 7 Completions"), in("Kismet Feathers used on Bedrock Chests"), plain("Metered Dyes")),
				(api, v) -> v.put("Master Mode Floor 7 Completions", api.num("dungeons", "dungeon_types", "master_catacombs", "tier_completions", "7")),
				c -> (c.m("Master Mode Floor 7 Completions") + c.m("Kismet Feathers used on Bedrock Chests")) / c.r("M7") + c.f("Metered Dyes"));
		add("LIVID", "Livid", 0xCEB7AA, "Bedrock Chest in Master Mode Floor V", "Uses master mode floor 5 completions in the Hypixel API",
				rates("M5", 5_000),
				List.of(in("Master Mode Floor 5 S+ Completions"), in("Kismet Feathers used on Bedrock Chests"), plain("Metered Dyes")),
				(api, v) -> v.put("Master Mode Floor 5 S+ Completions", api.num("dungeons", "dungeon_types", "master_catacombs", "tier_completions", "5")),
				c -> (c.m("Master Mode Floor 5 S+ Completions") + c.m("Kismet Feathers used on Bedrock Chests")) / c.r("M5") + c.f("Metered Dyes"));
		add("SECRET", "Secret", 0x7D7D7D, "Secrets in the Catacombs", "Uses secret count in the Hypixel API",
				rates("Secret", 250_000, "Secret (Legacy)", 1_000_000),
				List.of(in("Catacombs Secrets Collected"), inL("Catacombs Secrets Collected")),
				(api, v) -> v.put("Catacombs Secrets Collected", api.num("dungeons", "secrets")),
				c -> c.m("Catacombs Secrets Collected") / c.r("Secret") + c.ml("Catacombs Secrets Collected") / c.r("Secret (Legacy)"));
		List<String> skeletons = List.of("skeleton", "jockey_skeleton", "scared_skeleton", "dungeon_respawning_skeleton", "skeleton_grunt", "sniper_skeleton",
				"skeleton_soldier", "skeleton_master", "night_respawning_skeleton", "crypt_witherskeleton", "respawning_skeleton", "skeleton_lord",
				"diamond_skeleton", "master_dungeon_respawning_skeleton", "master_scared_skeleton", "master_skeleton_grunt", "master_skeleton_soldier",
				"master_sniper_skeleton", "master_skeleton_master", "wither_skeleton", "master_crypt_witherskeleton", "master_skeleton_lord", "bladesoul",
				"bogged", "haggard", "chillblade", "chillshot", "ragnarok", "sea_archer", "skeletor", "skeletor_prime", "master_skeletor",
				"master_skeletor_prime", "super_archer", "master_super_archer", "guardian_emperor", "master_wither_husk", "obsidian_wither", "wither_gourd",
				"wither_spectre", "wither_miner", "wither_guard", "wither_defender_guard", "master_wither_miner", "master_wither_guard", "wither_sentry");
		add("BONE", "Bone", 0xE3DAC9, "Drops from Skeletons", "Uses kill data in the Hypixel API", rates("Skeleton", 3_000_000),
				List.of(in("Skeleton Kills"), num("Magic Find"), inL("Skeleton Kills"), numL("Magic Find"), new Field("Looting", true, false, true)),
				(api, v) -> v.put("Skeleton Kills", api.kills(skeletons)),
				c -> c.ml("Skeleton Kills") / c.r("Skeleton") * c.mf("Magic Find (Legacy)") * (1 + c.f("Looting (Legacy)") * 0.15)
						+ c.m("Skeleton Kills") / c.r("Skeleton") * c.mf("Magic Find"));

		// --- shown, tracking comes in the next versions ---
		later("ARCHFIEND", "Archfiend", 0xB80036, "Rolling Archfiend Dice", rates("Archfiend", 6_666, "High Class", 666));
		later("BINGO_BLUE", "Bingo Blue", 0x002FA7, "Bingo Shop", rates("Bingo Points", 500));
		later("BRASS", "Brass", 0xB87333, "Garden Visitors", rates("Uncommon", 100_000, "Rare", 50_000, "Legendary", 25_000, "Mythic", 5_000, "Special", 500));
		later("CARMINE", "Carmine", 0x960018, "Lava Sea Creatures", rates("Common", 10_000_000, "Uncommon", 5_000_000, "Rare", 2_500_000, "Epic", 500_000, "Legendary", 50_000, "Mythic", 25_000));
		later("CELADON", "Celadon", 0xACE1AF, "Bacte, Blobbercysts and Leech Supreme", rates("Blobbercyst", 10_000, "Bacte", 1_000, "Leech Alpha", 5_000, "Leech Swarm", 25_000, "Leech Supreme", 2_500));
		later("CHOCOLATE", "Chocolate", 0x7B3F00, "Chocolate Shop", rates());
		later("CYCLAMEN", "Cyclamen", 0xF56FA1, "Mobs in the Crimson Isle", rates("T1", 5_000_000, "T2", 1_250_000, "T3", 125_000));
		later("DARK_PURPLE", "Dark Purple", 0x301934, "Dark Auction", rates("Dark Auction", 400));
		later("DUNG", "Dung", 0x4F2A2A, "Pests", rates("Pest", 250_000, "Elusive", 50_000));
		later("EMERALD", "Emerald", 0x50C878, "Critter Safari critters", rates("Common", 500_000, "Uncommon", 250_000, "Rare", 100_000, "Epic", 50_000, "Legendary", 25_000, "Sparkling", 100));
		later("FOSSIL", "Fossil", 0x866F12, "Fossil Excavator", rates("Excavator", 250_000));
		later("FROSTBITTEN", "Frostbitten", 0x09D8EB, "Frozen Corpses", rates("Lapis", 250_000, "Umber", 25_000, "Tungsten", 25_000, "Vanguard", 10_000));
		later("HOLLY", "Holly", 0x3C6746, "Red Gifts", rates("Red Gift", 8_000));
		later("ICEBERG", "Iceberg", 0x71A6D2, "Winter Sea Creatures", rates("Common", 2_500_000, "Uncommon", 1_000_000, "Rare", 500_000, "Epic", 100_000, "Legendary", 25_000, "Mythic", 10_000));
		later("JADE", "Jade", 0x00A86B, "Crystal Nucleus Bundle", rates("Nucleus", 100_000));
		later("MANGO", "Mango", 0xFDBE02, "Tree gifts", rates("Fig", 1_000_000, "Mangrove", 500_000, "Helix", 100_000));
		later("MIDNIGHT", "Midnight", 0x50216C, "Spooky Mobs and Spooky Sea Creatures", rates("Common", 1_000_000, "Epic", 100_000, "Legendary", 50_000, "Mythic", 10_000, "Spooky", 100_000, "Bat", 10_000, "Horseman", 10_000));
		later("MOCHA", "Mocha", 0x967969, "Brewing potions", rates("T1", 100_000_000, "T4", 1_000_000, "T8", 100_000));
		later("NADESHIKO", "Nadeshiko", 0xF6ADC6, "Superpairs Experiment", rates("Supreme", 30_000, "Transcendent", 20_000, "Metaphysical", 10_000));
		later("NYANZA", "Nyanza", 0xE9FFDB, "Mining commissions", rates("Commission", 100_000));
		later("PEARLESCENT", "Pearlescent", 0x115555, "Mobs in the End", rates("T1", 5_000_000, "T2", 2_500_000, "T3", 50_000, "Superior", 12_500));
		later("PELT", "Pelt", 0x50414C, "Trapper animals", rates("Trackable", 50_000, "Untrackable", 25_000, "Undetected", 10_000, "Endangered", 5_000, "Elusive", 2_500));
		later("PERIWINKLE", "Periwinkle", 0xCCCCFF, "Runic mobs", rates("T1", 400_000, "T2", 200_000, "T3", 100_000, "T4", 50_000, "T5", 25_000));
		later("PURE_BLACK", "Pure Black", 0x111111, "Bits Shop", rates("Bits", 250_000));
		later("PURE_BLUE", "Pure Blue", 0x0013FF, "Raffle of the Century", rates());
		later("PURE_WHITE", "Pure White", 0xFFFFFF, "Bits Shop", rates("Bits", 250_000));
		later("PURE_YELLOW", "Pure Yellow", 0xFFF700, "Raffle of the Century", rates());
		later("TENTACLE", "Tentacle", 0x324D6C, "Kuudra loot chests", rates("Basic", 50_000, "Hot", 40_000, "Burning", 30_000, "Fiery", 20_000, "Infernal", 10_000));
		later("TREASURE", "Treasure", 0xFCD12A, "Fishing treasure", rates("Good", 1_000_000, "Great", 100_000, "Outstanding", 10_000));
		later("WILD_STRAWBERRY", "Wild Strawberry", 0xFF43A4, "Harvesting crops", rates("Crop", 150_000_000, "Vincent", 2_500));
		DYES.sort((a, b) -> a.name().compareTo(b.name()));
	}

	// ---- saved data --------------------------------------------------------------------------------------

	private static Map<String, Map<String, Saved>> store;

	private static String uuid() {
		return Minecraft.getInstance().getUser().getProfileId().toString().replace("-", "").toLowerCase(Locale.ROOT);
	}

	/** Your saved data for a dye (on the account you're logged in with). */
	public static Saved saved(Dye dye) {
		if (store == null) {
			try {
				store = Files.exists(FILE)
						? GSON.fromJson(Files.readString(FILE), new TypeToken<Map<String, Map<String, Saved>>>() { }.getType())
						: null;
			} catch (Exception _) {
				store = null;
			}
			if (store == null) store = new HashMap<>();
		}
		return store.computeIfAbsent(uuid(), _ -> new HashMap<>()).computeIfAbsent(dye.id(), _ -> new Saved());
	}

	public static void save() {
		if (store == null) return;
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(store));
		} catch (Exception _) {
			// kept in memory; written next time
		}
	}

	public static double progress(Dye dye, Map<String, Double> values) {
		try {
			double p = dye.progress().applyAsDouble(new Ctx(dye, values));
			return Double.isFinite(p) ? Math.max(0, p) : 0;
		} catch (RuntimeException _) {
			return 0;
		}
	}

	/** "63.4 %" */
	public static String percent(double progress) {
		return String.format(Locale.ROOT, progress >= 10 ? "%.0f %%" : "%.1f %%", progress * 100);
	}

	/** Parses what you typed: 12, 1.5k, 2m, 1,234. */
	public static double parse(String s) {
		String t = s.trim().toLowerCase(Locale.ROOT).replace(",", "").replace(" ", "");
		if (t.isEmpty()) return 0;
		double mult = 1;
		if (t.endsWith("k")) mult = 1e3;
		else if (t.endsWith("m")) mult = 1e6;
		else if (t.endsWith("b")) mult = 1e9;
		if (mult != 1) t = t.substring(0, t.length() - 1);
		try {
			return Double.parseDouble(t) * mult;
		} catch (NumberFormatException _) {
			return 0;
		}
	}

	/** Shows a stored value in an input field. */
	public static String show(double v, boolean integer) {
		if (v == 0) return "";
		return integer ? String.valueOf(Math.round(v)) : (v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v));
	}

	// ---- API ---------------------------------------------------------------------------------------------

	private static volatile boolean loading;

	/** Loads your profile from the worker in the background; {@code done} gets the data on the game thread (or an error text). */
	public static void grab(Consumer<Api> done, Consumer<String> failed) {
		if (loading) return;
		loading = true;
		String id = uuid();
		CompletableFuture.runAsync(() -> {
			try {
				JsonObject json = JsonParser.parseString(Http.sendGetRequest(WORKER + id)).getAsJsonObject();
				Minecraft.getInstance().execute(() -> {
					if (json.has("error")) failed.accept(json.get("error").getAsString());
					else done.accept(new Api(json));
				});
			} catch (Exception _) {
				Minecraft.getInstance().execute(() -> failed.accept("Can't reach the stats server"));
			} finally {
				loading = false;
			}
		});
	}

	public static boolean loading() {
		return loading;
	}
}
