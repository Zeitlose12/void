package de.hysky.skyblocker.voidmod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
import de.hysky.skyblocker.utils.time.SkyblockTime;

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
		/** Calculator inputs (name -> text). */
		public Map<String, String> calc = new LinkedHashMap<>();
		/** Shown in the Dyes HUD widget. */
		public boolean pinned;
		/** Vincent's rotation: the dye is this many times as common in SkyBlock year {@code rotationYear} (0 = unknown). */
		public int rotation;
		public int rotationYear;
		/** What live kills were worth more (or less) than the formula says: the real Magic Find of the drop message and your dye buffs. */
		public double bonus;
		/** The part of {@link #bonus} that is only there because the typed Magic Find was off. */
		public double magicFindBonus;
		/** Kills counted live since the API last agreed (stat -> kills), and when the last one was. */
		public Map<String, Double> live = new HashMap<>();
		public long liveAt;
		/** Progress at each of your drops of this dye (for the luck rating). */
		public List<Double> dropProgress = new ArrayList<>();
		public long lastDrop;
		/** When each of your drops of this dye happened. */
		public List<Long> dropTimes = new ArrayList<>();
	}

	/** The dye's active Vincent multiplier (2 or 3) - only while its rotation is for the current SkyBlock year, otherwise 1. */
	public static int activeRotation(Saved s) {
		return s.rotation >= 2 && s.rotation <= 3 && s.rotationYear == SkyblockTime.skyblockYear.get() ? s.rotation : 1;
	}

	/** "1st", "2nd", "3rd", "4th" ... */
	public static String ordinal(int n) {
		int mod100 = n % 100;
		String suffix = mod100 >= 11 && mod100 <= 13 ? "th" : switch (n % 10) {
			case 1 -> "st";
			case 2 -> "nd";
			case 3 -> "rd";
			default -> "th";
		};
		return n + suffix;
	}

	/** "41 days ago", "3 h ago". */
	public static String ago(long ms) {
		long min = ms / 60_000;
		if (min < 60) return min + " min ago";
		if (min < 48 * 60) return (min / 60) + " h ago";
		return (min / 1440) + " days ago";
	}

	/** Dyes you buy or win instead of dropping them (not in the luck rating). */
	public static boolean shopDye(Dye d) {
		return switch (d.id()) {
			case "BINGO_BLUE", "CHOCOLATE", "PURE_BLACK", "PURE_WHITE", "PURE_BLUE", "PURE_YELLOW" -> true;
			default -> false;
		};
	}

	/** The dye by its name as Hypixel writes it ("Necron Dye", "Brick Red Dye"). */
	public static @org.jspecify.annotations.Nullable Dye byName(String name) {
		String n = name.trim();
		if (n.endsWith(" Dye")) n = n.substring(0, n.length() - 4);
		for (Dye d : all()) if (d.name().equalsIgnoreCase(n)) return d;
		return null;
	}

	/** Luck: dyes dropped / dyes expected by your progress (1.0 = average). NaN if nothing to rate yet. */
	public static double luck() {
		double expected = 0;
		int dropped = 0;
		for (Dye d : all()) {
			if (!d.tracked() || shopDye(d)) continue;
			Saved s = saved(d);
			expected += s.progress;
			dropped += s.dropped;
		}
		return expected < 0.05 ? Double.NaN : dropped / expected;
	}

	/** Puts what the API / profile viewer knows into every dye and works out the progress again; returns how many dyes changed. */
	public static int applyAll(Api api) {
		int changed = 0;
		for (Dye d : all()) {
			if (!d.tracked()) continue;
			Map<String, Double> loaded = new HashMap<>();
			try {
				d.loader().load(api, loaded);
			} catch (RuntimeException _) {
				continue;
			}
			if (loaded.isEmpty()) continue;
			Saved s = saved(d);
			mergeApi(s, loaded);
			fillMagicFind(d, s);
			double p = total(d, s.values, s);
			if (Math.abs(p - s.progress) > 1e-12) changed++;
			s.progress = p;
		}
		player().values.put("apiAt", (double) System.currentTimeMillis());
		// Miracle Chance attribute for the dye buff
		player().values.put("Miracle Chance", (double) attributeLevel(true, (int) api.num("attributes", "stacks", "miracle_chance")));
		save();
		return changed;
	}

	/** Wraps any profile JSON in the shape the dyes read (worker answer or a raw Hypixel member). */
	public static Api api(JsonObject profile) {
		return new Api(profile);
	}

	public static String duration(double hours) {
		if (!Double.isFinite(hours) || hours <= 0) return "—";
		long min = Math.round(hours * 60);
		if (min < 60) return min + "m";
		long h = min / 60;
		if (h < 48) return h + "h " + (min % 60) + "m";
		return (h / 24) + "d " + (h % 24) + "h";
	}

	// ---- look and helpers --------------------------------------------------------------------------------

	private static final Map<String, de.hysky.skyblocker.utils.FlexibleItemStack> ICONS = new HashMap<>();

	/** The dye's real item picture (its skull texture), or a dye item if there is none. */
	public static de.hysky.skyblocker.utils.FlexibleItemStack icon(Dye d) {
		return ICONS.computeIfAbsent(d.id(), _ -> {
			String tex = DemonDyeTextures.TEXTURES.get(d.id());
			try {
				if (tex != null) return de.hysky.skyblocker.utils.ItemUtils.createSkull(tex);
			} catch (RuntimeException _) {
				// fall back below
			}
			return new de.hysky.skyblocker.utils.FlexibleItemStack(net.minecraft.world.item.Items.DYE.magenta());
		});
	}

	private static final Map<String, java.util.Set<String>> API_FIELDS = new HashMap<>();

	/** The stats "Grab from API" fills for this dye (the rest you type in). */
	public static java.util.Set<String> apiFields(Dye d) {
		return API_FIELDS.computeIfAbsent(d.id(), _ -> {
			Map<String, Double> probe = new HashMap<>();
			try {
				d.loader().load(new Api(new JsonObject()), probe);
			} catch (RuntimeException _) {
				// nothing from the API
			}
			return probe.keySet();
		});
	}

	/** Sets one stat of a dye (from a menu Demon read) and works out its progress again. */
	public static void setStat(String dyeId, String field, double value) {
		for (Dye d : all()) {
			if (!d.id().equals(dyeId)) continue;
			Saved s = saved(d);
			s.values.put(field, value);
			s.progress = total(d, s.values, s);
			save();
			return;
		}
	}

	/** Dye buff % like DyeAddons: Miracle Chance attribute, Bucket of Dye, Four-leaf Clover, Paint Palette. */
	public static double dyeBuff(Dye d) {
		Map<String, Double> me = player().values;
		double buff = 0;
		if (!d.id().equals("DARK_PURPLE")) buff += me.getOrDefault("Paint Palette", 0d);
		if (!List.of("SANGRIA", "CELADON", "DARK_PURPLE").contains(d.id())) {
			buff += me.getOrDefault("Miracle Chance", 0d) / 10.0;
			buff += me.getOrDefault("Bucket of Dye", 0d);
			buff += me.getOrDefault("Four-leaf Clover", 0d) * 4;
		}
		return buff;
	}

	// ---- your stats from /stats ------------------------------------------------------------------------

	/** Tracking and Magic Find as the /stats menu showed them last ("Stats & Equipment", like SBO reads them). */
	public static Saved player() {
		saved(all().getFirst());
		return store.computeIfAbsent(uuid(), _ -> new HashMap<>()).computeIfAbsent("_player", _ -> new Saved());
	}

	// ---- calculator -------------------------------------------------------------------------------------

	/** One calculator input: a number, or a choice you click through. */
	public record CalcInput(String name, @org.jspecify.annotations.Nullable List<String> choices, String hint) {
		public boolean choice() {
			return choices != null;
		}
	}

	private static final List<String> RARITIES = List.of("Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic");
	private static final List<String> SHARING = List.of("None", "Legendary+", "Only Mythic");
	private static final List<String> VINCENT = List.of("1x", "2x", "3x");
	private static final List<String> YES_NO = List.of("No", "Yes");

	public static List<CalcInput> calcInputs(Dye d) {
		if (d.id().equals("MYTHOLOGICAL")) {
			return List.of(new CalcInput("Burrows per hour", null, "your speed"),
					new CalcInput("Magic Find", null, magicFindHint(d)),
					new CalcInput("Tracking", null, "from /stats"),
					new CalcInput("Golden Fleece", YES_NO, "+15 on burrows"),
					new CalcInput("Mythological Tracker", YES_NO, "+5 on burrows"),
					new CalcInput("Other burrow Tracking", null, "only on burrows"),
					new CalcInput("Griffin", RARITIES, "pet rarity"),
					new CalcInput("Party size", null, "1 = solo"),
					new CalcInput("Sharing", SHARING, "loot share"),
					new CalcInput("Vincent buff", VINCENT, "dye rotation"),
					new CalcInput("Dye buff %", null, "accessories"));
		}
		List<CalcInput> out = new ArrayList<>();
		List<String> sources = calcSources(d);
		if (sources.size() > 1) out.add(new CalcInput("Source", sources, "what you do"));
		out.add(new CalcInput("Per hour", null, "your speed"));
		if (usesMagicFind(d)) out.add(new CalcInput(d.fields().stream().anyMatch(f -> f.key().equals("Overbloom")) ? "Overbloom" : "Magic Find", null, magicFindHint(d)));
		out.add(new CalcInput("Vincent buff", VINCENT, "dye rotation"));
		out.add(new CalcInput("Dye buff %", null, "accessories"));
		return out;
	}

	private static String magicFindHint(Dye d) {
		return dropMagicFind(d) > 0 ? "from your last drop" : "only from /stats";
	}

	private static boolean usesMagicFind(Dye d) {
		return d.fields().stream().anyMatch(f -> f.key().equals("Magic Find") || f.key().equals("Overbloom"));
	}

	/** What an input shows when you haven't typed anything (your /stats values, Vincent's rotation, the first choice). */
	public static String calcValue(Dye d, Map<String, String> in, CalcInput input) {
		String v = in.get(input.name());
		if (v != null && !v.isEmpty()) return v;
		Saved me = player();
		switch (input.name()) {
			case "Magic Find" -> {
				double mf = me.values.getOrDefault(DROP_MF + d.id(), me.values.getOrDefault("Magic Find", 0d));
				return mf > 0 ? show(mf, false) : "";
			}
			case "Tracking" -> {
				double t = me.values.getOrDefault("Tracking", 0d);
				return t > 0 ? show(t, false) : "";
			}
			case "Dye buff %" -> {
				double b = dyeBuff(d);
				return b > 0 ? show(b, false) : "";
			}
			case "Vincent buff" -> {
				int r = activeRotation(saved(d));
				return r >= 2 && r <= 3 ? r + "x" : "1x";
			}
			default -> {
				return input.choice() ? input.choices().getFirst() : "";
			}
		}
	}

	/** Hours until one dye on average, from the calculator inputs (DyeAddons' formulas). NaN if something is missing. */
	public static double hours(Dye d, Map<String, String> raw) {
		Map<String, String> in = new HashMap<>();
		for (CalcInput c : calcInputs(d)) in.put(c.name(), calcValue(d, raw, c));
		double vincent = Math.max(1, parse(in.getOrDefault("Vincent buff", "1x").replace("x", "")));
		double buff = 1 + parse(in.getOrDefault("Dye buff %", "")) / 100.0;
		double mf = 1 + parse(in.getOrDefault("Magic Find", in.getOrDefault("Overbloom", ""))) / 100.0;
		if (d.id().equals("MYTHOLOGICAL")) {
			double burrows = parse(in.getOrDefault("Burrows per hour", ""));
			if (burrows <= 0) return Double.NaN;
			// Tracking on burrows: your /stats Tracking plus what only counts on Griffin Burrows
			double tracking = parse(in.getOrDefault("Tracking", "")) + ("Yes".equals(in.get("Golden Fleece")) ? 15 : 0)
					+ ("Yes".equals(in.get("Mythological Tracker")) ? 5 : 0) + parse(in.getOrDefault("Other burrow Tracking", ""));
			int griffin = RARITIES.indexOf(in.getOrDefault("Griffin", "Mythic")) + 1;
			if (griffin <= 0) griffin = 6;
			int party = (int) Math.max(1, parse(in.getOrDefault("Party size", "1")));
			int share = switch (in.getOrDefault("Sharing", "None")) {
				case "Legendary+" -> 5;
				case "Only Mythic" -> 6;
				default -> 0;
			};
			// DyeAddons' MythologicalTable: weights per creature rarity
			double[] weight = {2000, 1600, 1200, 800, 150, 30};
			double total = 0;
			double hits = 0;
			for (int i = 0; i < 6; i++) {
				double w = weight[i] * (i >= 4 ? 1 + tracking / 100.0 : 1) * (i + 1 > griffin ? 0 : 1);
				total += w;
				double shareMult = share > 0 && i + 1 >= share ? 1 + (party - 1) / 5.0 : 1;
				hits += w / d.rates().get(RARITIES.get(i)) * shareMult;
			}
			double perMob = total / hits;
			double mobsPerHour = burrows * 0.9 * 0.75;
			return perMob / mobsPerHour / mf / vincent / buff;
		}
		List<String> sources = calcSources(d);
		String source = in.getOrDefault("Source", sources.isEmpty() ? "" : sources.getFirst());
		Integer rate = d.rates().get(source);
		if (rate == null && !sources.isEmpty()) rate = d.rates().get(sources.getFirst());
		double perHour = parse(in.getOrDefault("Per hour", ""));
		if (rate == null || perHour <= 0) return Double.NaN;
		return rate / (usesMagicFind(d) ? mf : 1) / perHour / vincent / buff;
	}

	/** Drop sources you can pick in the calculator (legacy rates left out). */
	public static List<String> calcSources(Dye d) {
		List<String> out = new ArrayList<>();
		for (String k : d.rates().keySet()) if (!k.contains("Legacy")) out.add(k);
		return out;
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

		/** A part of the profile (null if missing). */
		public @org.jspecify.annotations.Nullable JsonElement element(String key) {
			return p.has(key) && !p.get(key).isJsonNull() ? p.get(key) : null;
		}

		public @org.jspecify.annotations.Nullable JsonObject object(String key) {
			JsonElement e = element(key);
			return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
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

		/** Sum of bestiary kills for exact keys ("ashfang_200"). */
		public double bestiaryExact(List<String> keys) {
			JsonObject k = obj("bestiary", "kills");
			double sum = 0;
			if (k != null) {
				for (String key : keys) {
					if (k.has(key) && k.get(key).isJsonPrimitive() && k.get(key).getAsJsonPrimitive().isNumber()) sum += k.get(key).getAsDouble();
				}
			}
			return sum;
		}

		/** Slayer boss kills of a tier (1-based) of "zombie", "spider", "wolf", "enderman", "blaze", "vampire". */
		public double slayer(String boss, int tier) {
			return num("slayer", "slayer_bosses", boss, "boss_kills_tier_" + (tier - 1));
		}

		public boolean hasSlayer(String boss, int tier) {
			JsonObject o = obj("slayer", "slayer_bosses", boss);
			return o != null && o.has("boss_kills_tier_" + (tier - 1));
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
					// a tier the API says nothing about keeps what you typed or Demon counted, instead of going back to 0
					for (int t = 1; t <= tiers; t++) {
						if (api.hasSlayer(apiBoss, t)) v.put("T" + t + " " + bossName + " Kills", api.slayer(apiBoss, t));
					}
				},
				c -> {
					double cur = 0;
					for (int t = 1; t <= tiers; t++) cur += c.m("T" + t + " " + bossName + " Kills") / c.r("T" + t);
					double legacy = 0;
					for (int t = 1; t <= legacyTiers; t++) legacy += c.ml("T" + t + " " + bossName + " Kills") / c.r("T" + t + " (Legacy)");
					return legacy + cur * c.mf("Magic Find") + c.f("Metered Dyes");
				});
	}

	/** Mobs in three tiers plus bosses (Crimson Isle, End): tiers use Magic Find, bosses count with the T3 rate. */
	private static void tierMobDye(String id, String name, int color, String source, String bossField, List<String> t1, List<String> t2, List<String> t3,
			java.util.function.ToDoubleFunction<Api> bosses, String[] legacyNames, Map<String, Integer> rates) {
		List<Field> fields = new ArrayList<>(List.of(in("T1 Mob Kills"), in("T2 Mob Kills"), in("T3 Mob Kills"), in(bossField), num("Magic Find")));
		for (String l : legacyNames) fields.add(inL(l));
		fields.addAll(List.of(inL(bossField), numL("Magic Find"), new Field("Looting", true, false, true)));
		add(id, name, color, "Drops from " + source, "Uses kill data in the Hypixel API", rates, fields,
				(api, v) -> {
					v.put("T1 Mob Kills", api.kills(t1));
					v.put("T2 Mob Kills", api.kills(t2));
					v.put("T3 Mob Kills", api.kills(t3));
					v.put(bossField, bosses.applyAsDouble(api));
				},
				c -> {
					double legacy = (c.ml(legacyNames[0]) / c.r("T1 (Legacy)") + c.ml(legacyNames[1]) / c.r("T2 (Legacy)") + c.ml(legacyNames[2]) / c.r("T3 (Legacy)"))
							* c.mf("Magic Find (Legacy)") * (1 + c.f("Looting (Legacy)") * 0.15) + c.ml(bossField) / c.r("T3 (Legacy)");
					double cur = (c.m("T1 Mob Kills") / c.r("T1") + c.m("T2 Mob Kills") / c.r("T2") + c.m("T3 Mob Kills") / c.r("T3")) * c.mf("Magic Find")
							+ c.m(bossField) / c.r("T3");
					return legacy + cur;
				});
	}

	/** Legacy kills of a rarity group, counted with one legacy rate and Magic Find / Looting group 1 (common-epic) or 2 (legendary+). */
	private record LegacyTerm(String field, String rate, int group) {}

	private static final String MF1 = "Magic Find on Common-Epic";
	private static final String LOOT1 = "Looting on Common-Epic";
	private static final String MF2 = "Magic Find on Legendary-Mythic";
	private static final String LOOT2 = "Looting on Legendary-Mythic";

	/** Sea creature / mythological style: kills per rarity, lootshare (bestiary - kills) counts 1/5, all times Magic Find. */
	private static void rarityDye(String id, String name, int color, String source, String what, Map<String, Integer> rates,
			Map<String, List<String>> mobs, List<LegacyTerm> legacy) {
		List<Field> fields = new ArrayList<>();
		for (String rarity : mobs.keySet()) {
			fields.add(in(rarity + " " + what));
			fields.add(in(rarity + " " + what + " (Lootshare)"));
		}
		fields.add(num("Magic Find"));
		legacyFields(fields, legacy);
		add(id, name, color, source, "Uses kill data in the Hypixel API; lootshare is estimated by bestiary - kills", rates, fields,
				(api, v) -> rarityLoad(api, v, what, mobs),
				c -> rarityProgress(c, what, mobs.keySet()) * c.mf("Magic Find") + legacyProgress(c, legacy));
	}

	private static void legacyFields(List<Field> fields, List<LegacyTerm> legacy) {
		if (legacy.isEmpty()) return;
		for (LegacyTerm t : legacy) fields.add(inL(t.field()));
		fields.add(numL(MF1));
		fields.add(new Field(LOOT1, true, false, true));
		fields.add(numL(MF2));
		fields.add(new Field(LOOT2, true, false, true));
	}

	private static void rarityLoad(Api api, Map<String, Double> v, String what, Map<String, List<String>> mobs) {
		for (Map.Entry<String, List<String>> e : mobs.entrySet()) {
			double kills = api.kills(e.getValue());
			v.put(e.getKey() + " " + what, kills);
			v.put(e.getKey() + " " + what + " (Lootshare)", Math.max(0, api.bestiary(e.getValue()) - kills));
		}
	}

	private static double rarityProgress(Ctx c, String what, Iterable<String> rarities) {
		double sum = 0;
		for (String rarity : rarities) {
			sum += c.m(rarity + " " + what) / c.r(rarity);
			sum += c.m(rarity + " " + what + " (Lootshare)") / c.r(rarity) / 5.0;
		}
		return sum;
	}

	private static double legacyProgress(Ctx c, List<LegacyTerm> legacy) {
		double g1 = 0;
		double g2 = 0;
		for (LegacyTerm t : legacy) {
			double part = c.ml(t.field()) / c.r(t.rate());
			if (t.group() == 1) g1 += part;
			else g2 += part;
		}
		return g1 * c.mf(MF1 + " (Legacy)") * (1 + c.f(LOOT1 + " (Legacy)") * 0.15)
				+ g2 * c.mf(MF2 + " (Legacy)") * (1 + c.f(LOOT2 + " (Legacy)") * 0.15);
	}

	private static final List<LegacyTerm> SEA_LEGACY = List.of(
			new LegacyTerm("Common/Uncommon Sea Creature Kills", "Common (Legacy)", 1),
			new LegacyTerm("Rare/Epic Sea Creature Kills", "Rare (Legacy)", 1),
			new LegacyTerm("Legendary/Mythic Sea Creature Kills", "Legendary (Legacy)", 2));

	private static Map<String, Integer> seaRates(int c, int u, int r, int e, int l, int m, int cl, int ul, int rl, int el, int ll, int ml) {
		return rates("Common", c, "Uncommon", u, "Rare", r, "Epic", e, "Legendary", l, "Mythic", m,
				"Common (Legacy)", cl, "Uncommon (Legacy)", ul, "Rare (Legacy)", rl, "Epic (Legacy)", el, "Legendary (Legacy)", ll, "Mythic (Legacy)", ml);
	}

	/** Rarity -> mob list, in order. */
	private static Map<String, List<String>> map(Object... pairs) {
		Map<String, List<String>> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2) {
			@SuppressWarnings("unchecked")
			List<String> list = (List<String>) pairs[i + 1];
			m.put((String) pairs[i], list);
		}
		return m;
	}

	/** Attribute shard stacks to level (DyeAddons' AttributeLevelParser, uncommon and legendary). */
	static int attributeLevel(boolean legendary, int stack) {
		int[] uncommon = {0, 2, 5, 9, 14, 20, 27, 35, 47, 63, 64};
		int[] leg = {0, 1, 2, 4, 6, 8, 11, 14, 18, 23, 24};
		int[] max = legendary ? leg : uncommon;
		if (stack <= 0) return 0;
		for (int lvl = 1; lvl <= 10; lvl++) if (stack <= max[lvl]) return lvl;
		return 0;
	}

	private static void register() {
		// --- sea creatures, mythological ---
		Map<String, List<String>> sea = map(
				"Common", List.of("bogged", "frog_man", "sea_walker", "pond_squid", "trash_gobbler", "atoll_croaker", "haggard", "frozen_steve", "sea_guardian"),
				"Uncommon", List.of("small_mithril_grubber", "medium_mithril_grubber", "large_mithril_grubber", "bloated_mithril_grubber", "night_squid",
						"chicken_deep", "sea_archer", "sea_witch", "wetwing_chicken", "dumpster_diver", "lotus_guardian", "brineling", "frosty_the_snowman", "nurse_shark", "scarecrow"),
				"Rare", List.of("agarimoo", "carrot_king", "catfish", "oasis_sheep", "oasis_rabbit", "poisoned_water_worm", "sea_leech", "snapping_turtle",
						"water_worm", "tadgang_frog", "banshee", "gorf", "sprawl", "grinch", "blue_shark", "nightmare"),
				"Epic", List.of("deep_sea_protector", "ent", "oasis_sheep", "oasis_rabbit", "bayou_sludge", "baby_bayou_sludge", "drowned_captain", "manta_ray",
						"torrid", "nutcracker", "tiger_shark", "werewolf"),
				"Legendary", List.of("zombie_miner", "blue_ringed_octopus", "guardian_defender", "guardian_emperor", "alligator", "puddle_jumper", "silkbreeze",
						"yeti", "great_white_shark", "phantom_fisherman"),
				"Mythic", List.of("water_hydra", "wiki_tiki", "titanoboa", "frog_prince", "giant_isopod", "reindrake_100", "grim_reaper"));
		rarityDye("AQUAMARINE", "Aquamarine", 0x7FFFD4, "Drops from Water Sea Creatures", "Sea Creatures",
				seaRates(10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000, 5_000_000, 5_000_000, 2_500_000, 2_500_000, 50_000, 50_000), sea, SEA_LEGACY);
		Map<String, List<String>> lava = map(
				"Common", List.of("fried_chicken"),
				"Uncommon", List.of("magma_slug", "baby_magma_slug", "moogma", "volcanic_snail"),
				"Rare", List.of("lava_leech", "pyroclastic_worm", "lava_flame", "fire_eel", "pig_rider", "flaming_worm", "fireproof_witch"),
				"Epic", List.of("pig_rider", "lava_pigman", "lava_blaze", "magma_pillar"),
				"Legendary", List.of("thunder", "fiery_scuttler", "ragnarok"),
				"Mythic", List.of("lord_jawbus", "ragnarok", "pond_squid_300"));
		rarityDye("CARMINE", "Carmine", 0x960018, "Drops from Lava Sea Creatures", "Sea Creatures",
				seaRates(10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000, 5_000_000, 5_000_000, 2_500_000, 2_500_000, 50_000, 50_000), lava, SEA_LEGACY);
		Map<String, List<String>> winter = map(
				"Common", List.of("frozen_steve"), "Uncommon", List.of("frosty_the_snowman"), "Rare", List.of("grinch"),
				"Epic", List.of("nutcracker"), "Legendary", List.of("yeti"), "Mythic", List.of("reindrake_100"));
		rarityDye("ICEBERG", "Iceberg", 0x71A6D2, "Drops from Winter Sea Creatures", "Sea Creatures",
				seaRates(2_500_000, 1_000_000, 500_000, 100_000, 25_000, 10_000, 2_500_000, 2_500_000, 500_000, 500_000, 50_000, 50_000), winter, SEA_LEGACY);
		Map<String, List<String>> myth = map(
				"Common", List.of("minos_hunter", "siamese_lynx"), "Uncommon", List.of("stranded_nymph", "cretan_bull"),
				"Rare", List.of("harpy", "gaia_construct"), "Epic", List.of("minotaur", "minos_champion"),
				"Legendary", List.of("sphinx", "minos_inquisitor"), "Mythic", List.of("king_minos", "manticore"));
		rarityDye("MYTHOLOGICAL", "Mythological", 0x6F6F0C, "Drops from Mythological Creatures (Diana)", "Mythological Creatures",
				rates("Common", 1_000_000, "Uncommon", 1_000_000, "Rare", 500_000, "Epic", 250_000, "Legendary", 50_000, "Mythic", 10_000), myth,
				List.of(new LegacyTerm("Common/Uncommon Mythological Creature Kills", "Common", 1),
						new LegacyTerm("Rare Mythological Creature Kills", "Rare", 1),
						new LegacyTerm("Epic Mythological Creature Kills", "Epic", 1),
						new LegacyTerm("Legendary Mythological Creature Kills", "Legendary", 2),
						new LegacyTerm("Mythic Mythological Creature Kills", "Mythic", 2)));

		// Midnight: spooky sea creatures plus spooky mobs, bats and the Headless Horseman
		Map<String, List<String>> spookySea = map(
				"Common", List.of("sea_guardian"), "Uncommon", List.of("scarecrow"), "Rare", List.of("nightmare"),
				"Epic", List.of("werewolf"), "Legendary", List.of("phantom_fisherman"), "Mythic", List.of("grim_reaper"));
		List<String> spooky = List.of("trick_or_treater", "wither_gourd", "phantom_spirit", "scary_jerry", "wraith", "batty_witch");
		List<String> bats = List.of("bat_pinata", "mega_bat");
		List<String> horseman = List.of("headless_horseman", "horseman_horse");
		List<Field> midnight = new ArrayList<>();
		for (String r : spookySea.keySet()) {
			midnight.add(in(r + " Sea Creatures"));
			midnight.add(in(r + " Sea Creatures (Lootshare)"));
		}
		midnight.addAll(List.of(in("Spooky Mob Kills"), in("Bat Pinata Kills"), in("Headless Horseman Kills"), in("Headless Horseman (Lootshare)"), num("Magic Find"),
				inL("Common/Uncommon/Rare/Epic Sea Creature Kills"), inL("Legendary/Mythic Sea Creature Kills"), inL("Spooky Mob Kills"), inL("Headless Horseman Kills"),
				numL(MF1), new Field(LOOT1, true, false, true), numL(MF2), new Field(LOOT2, true, false, true),
				numL("Magic Find on Horseman"), new Field("Looting on Horseman", true, false, true)));
		add("MIDNIGHT", "Midnight", 0x50216C, "Drops from Spooky Mobs or Spooky Sea Creatures", "Uses kill data in the Hypixel API; lootshare is estimated by bestiary - kills",
				rates("Common", 1_000_000, "Uncommon", 1_000_000, "Rare", 1_000_000, "Epic", 100_000, "Legendary", 50_000, "Mythic", 10_000,
						"Spooky", 100_000, "Bat", 10_000, "Horseman", 10_000, "Common (Legacy)", 1_000_000, "Uncommon (Legacy)", 1_000_000, "Rare (Legacy)", 1_000_000,
						"Epic (Legacy)", 1_000_000, "Legendary (Legacy)", 50_000, "Mythic (Legacy)", 50_000, "Spooky (Legacy)", 500_000, "Horseman (Legacy)", 50_000),
				midnight,
				(api, v) -> {
					rarityLoad(api, v, "Sea Creatures", spookySea);
					v.put("Spooky Mob Kills", api.kills(spooky));
					v.put("Bat Pinata Kills", api.kills(bats));
					double h = api.kills(horseman);
					v.put("Headless Horseman Kills", h);
					v.put("Headless Horseman (Lootshare)", Math.max(0, api.bestiary(List.of("horseman_horse")) - h));
				},
				c -> {
					double cur = rarityProgress(c, "Sea Creatures", spookySea.keySet()) + c.m("Spooky Mob Kills") / c.r("Spooky")
							+ c.m("Bat Pinata Kills") / c.r("Bat") + c.m("Headless Horseman Kills") / c.r("Horseman")
							+ c.m("Headless Horseman (Lootshare)") / c.r("Horseman") / 5.0;
					double legacy = (c.ml("Common/Uncommon/Rare/Epic Sea Creature Kills") / c.r("Common (Legacy)") + c.ml("Spooky Mob Kills") / c.r("Spooky (Legacy)"))
							* c.mf(MF1 + " (Legacy)") * (1 + c.f(LOOT1 + " (Legacy)") * 0.15)
							+ c.ml("Legendary/Mythic Sea Creature Kills") / c.r("Legendary (Legacy)") * c.mf(MF2 + " (Legacy)") * (1 + c.f(LOOT2 + " (Legacy)") * 0.15)
							+ c.ml("Headless Horseman Kills") / c.r("Horseman (Legacy)") * c.mf("Magic Find on Horseman (Legacy)") * (1 + c.f("Looting on Horseman (Legacy)") * 0.15);
					return cur * c.mf("Magic Find") + legacy;
				});

		// --- slayers ---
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

		// --- dungeons, kuudra ---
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
		String[] kuudra = {"Basic", "Hot", "Burning", "Fiery", "Infernal"};
		String[] kuudraApi = {"none", "hot", "burning", "fiery", "infernal"};
		List<Field> tentacle = new ArrayList<>();
		for (String k : kuudra) tentacle.add(in(k + " Kuudra Completions + Kismets Used"));
		for (String k : kuudra) tentacle.add(inL(k + " Kuudra Completions + Kismets Used"));
		add("TENTACLE", "Tentacle", 0x324D6C, "Kuudra loot chests", "Uses kuudra completions in the Hypixel API",
				rates("Basic", 50_000, "Hot", 40_000, "Burning", 30_000, "Fiery", 20_000, "Infernal", 10_000,
						"Basic (Legacy)", 100_000, "Hot (Legacy)", 80_000, "Burning (Legacy)", 60_000, "Fiery (Legacy)", 40_000, "Infernal (Legacy)", 20_000),
				tentacle,
				(api, v) -> {
					for (int i = 0; i < kuudra.length; i++) {
						v.put(kuudra[i] + " Kuudra Completions + Kismets Used", api.num("nether_island_player_data", "kuudra_completed_tiers", kuudraApi[i]));
					}
				},
				c -> {
					double sum = 0;
					for (String k : kuudra) {
						sum += c.m(k + " Kuudra Completions + Kismets Used") / c.r(k) + c.ml(k + " Kuudra Completions + Kismets Used") / c.r(k + " (Legacy)");
					}
					return sum;
				});

		// --- mobs ---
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
		tierMobDye("CYCLAMEN", "Cyclamen", 0xF56FA1, "Mobs in the Crimson Isle", "Miniboss Kills",
				List.of("blaze", "mutated_blaze", "bezal", "magma_cube", "pack_magma_cube", "flaming_spider", "kada_knight", "magma_cube_rider",
						"charging_mushroom_cow", "wither_skeleton", "wither_spectre", "flare"),
				List.of("dive_ghast", "ghast", "magma_glare", "unstable_magma", "smoldering_blaze", "old_blaze", "wither_guard", "ashfang_blue_blaze",
						"ashfang_red_blaze", "ashfang_gray_blaze"),
				List.of("hellwisp", "vanquisher", "cinder_bat", "matcho"),
				api -> api.bestiaryExact(List.of("ashfang_200", "bladesoul_200", "mage_outlaw_200", "barbarian_duke_x_200", "magma_boss_500")),
				new String[] {"1/10m Mob Kills", "1/2.5m Mob Kills", "1/250k Mob Kills"},
				rates("T1", 5_000_000, "T2", 1_250_000, "T3", 125_000, "T1 (Legacy)", 10_000_000, "T2 (Legacy)", 2_500_000, "T3 (Legacy)", 250_000));
		tierMobDye("PEARLESCENT", "Pearlescent", 0x115555, "Mobs in the End", "Boss Kills",
				List.of("enderman", "endermite", "obsidian_wither", "watcher", "zealot_enderman", "zealot_bruiser"),
				List.of("nest_endermite", "voidling_fanatic", "voidling_extremist"),
				List.of("zealot_special_enderman"),
				// superior dragons count 4x: they have a 1 in 12,500 chance
				api -> api.bestiaryExact(List.of("unstable_dragon_100", "superior_dragon_100", "protector_dragon_100", "young_dragon_100", "old_dragon_100",
						"strong_dragon_100", "wise_dragon_100", "corrupted_protector_100")) + 3 * api.bestiaryExact(List.of("superior_dragon_100")),
				new String[] {"1/10m Mob Kills", "1/5m Mob Kills", "1/100k Mob Kills"},
				rates("T1", 5_000_000, "T2", 2_500_000, "T3", 50_000, "Superior", 12_500, "T1 (Legacy)", 10_000_000, "T2 (Legacy)", 5_000_000,
						"T3 (Legacy)", 100_000, "Superior (Legacy)", 50_000));
		List<String> pests = List.of("pest_mosquito", "pest_rat", "pest_moth", "pest_cricket", "pest_worm", "pest_mite", "pest_locust", "pest_fly", "pest_slug",
				"pest_beetle", "pest_firefly", "pest_praying_mantis", "pest_dragonfly");
		add("DUNG", "Dung", 0x4F2A2A, "Drops from Pests", "Uses kill data in the Hypixel API", rates("Pest", 250_000, "Elusive", 50_000),
				List.of(in("Pest Kills"), in("Elusive Pest Kills"), num("Overbloom")),
				(api, v) -> {
					v.put("Pest Kills", api.kills(pests));
					v.put("Elusive Pest Kills", api.kills(List.of("pest_mouse", "pest_lunar_moth")));
				},
				c -> (c.m("Pest Kills") / c.r("Pest") + c.m("Elusive Pest Kills") / c.r("Elusive")) * c.mf("Overbloom"));
		String[] pelt = {"Trackable", "Untrackable", "Undetected", "Endangered", "Elusive"};
		double[] peltWeight = {240, 180, 120, 60 * 1.25, 6 * 1.25};
		List<Field> peltFields = new ArrayList<>();
		for (String p : pelt) peltFields.add(in(p + " Animal Kills"));
		peltFields.add(num("Magic Find"));
		for (String p : pelt) peltFields.add(inL(p + " Animal Kills"));
		add("PELT", "Pelt", 0x50414C, "Drops from Trapper animals", "Uses kill data in the Hypixel API, approximates the number of kills for each rarity",
				rates("Trackable", 50_000, "Untrackable", 25_000, "Undetected", 10_000, "Endangered", 5_000, "Elusive", 2_500,
						"Trackable (Legacy)", 250_000, "Untrackable (Legacy)", 200_000, "Undetected (Legacy)", 150_000, "Endangered (Legacy)", 100_000, "Elusive (Legacy)", 10_000),
				peltFields,
				(api, v) -> {
					double total = api.kills(List.of("trapper_horse", "trapper_chiecken", "trapper_cow", "trapper_sheep", "trapper_pig", "trapper_rabbit"));
					double sum = 0;
					for (double w : peltWeight) sum += w;
					for (int i = 0; i < pelt.length; i++) v.put(pelt[i] + " Animal Kills", (double) (int) (peltWeight[i] / sum * total));
				},
				c -> {
					double cur = 0;
					double legacy = 0;
					for (String p : pelt) {
						cur += c.m(p + " Animal Kills") / c.r(p);
						legacy += c.ml(p + " Animal Kills") / c.r(p + " (Legacy)");
					}
					return cur * c.mf("Magic Find") + legacy;
				});
		String[] critter = {"Common", "Uncommon", "Rare", "Epic", "Legendary"};
		List<List<String>> critters = List.of(
				List.of("strongarm_1", "tepid_1", "foxtrot_1", "cavernfish_1", "flitter_1", "shyworm_1"),
				List.of("polaris_1", "shuddersquid_1", "bluebird_1", "honeybug_1", "treefrog_1", "woodchucker_1", "bloodbat_1", "areita_1", "duplico_1",
						"gazer_1", "litterbug_1", "solsnatcher_1", "driftling_1"),
				List.of("billygoat_1", "mantis_hrimp_1", "nozzlenose_1", "troodon_1", "fluffling_1", "hideonfloor_1", "parakeet_1", "gimmiegold_1",
						"hideonwall_1", "hideyho_1", "chuckwalla_1", "rockmite_1", "scrappy_1", "snoozle_1"),
				List.of("gemzie_1"),
				List.of("wumpa_1", "doomspiral_1", "macaw_1"));
		List<Field> emerald = new ArrayList<>();
		for (String r : critter) emerald.add(in(r + " Safari Critters Hunted"));
		emerald.add(inL("Emerald Blocks Mined"));
		add("EMERALD", "Emerald", 0x50C878, "Drops from Critter Safari critters", "Uses bestiary for critters. Add 99 for every shiny critter hunted.",
				rates("Common", 500_000, "Uncommon", 250_000, "Rare", 100_000, "Epic", 50_000, "Legendary", 25_000, "Sparkling", 100, "Emerald (Legacy)", 5_000_000),
				emerald,
				(api, v) -> {
					for (int i = 0; i < critter.length; i++) v.put(critter[i] + " Safari Critters Hunted", api.bestiaryExact(critters.get(i)));
				},
				c -> {
					double sum = c.ml("Emerald Blocks Mined") / c.r("Emerald (Legacy)");
					for (String r : critter) sum += c.m(r + " Safari Critters Hunted") / c.r(r);
					return sum;
				});
		add("CELADON", "Celadon", 0xACE1AF, "Drops from Bacte, Blobbercysts and Leech Supreme",
				"Uses kill data for blobbercysts and rift data for bactes and leech supremes in the Hypixel API",
				rates("Blobbercyst", 10_000, "Bacte", 1_000, "Leech Alpha", 5_000, "Leech Swarm", 25_000, "Leech Supreme", 2_500,
						"Blobbercyst (Legacy)", 100_000, "Bacte (Legacy)", 10_000),
				List.of(in("Bacte Kills"), in("Bacte Kills (Lootshare)"), in("Blobbercyst Kills"), in("Blobbercyst Kills (Lootshare)"),
						in("Leech Supreme Kills"), in("Leech Supreme Kills (Lootshare)"), in("Leech Alpha Kills"), in("Leech Alpha Kills (Lootshare)"),
						in("Leech Swarm Kills"), in("Leech Swarm Kills (Lootshare)"), num("Magic Find"), inL("Bacte Kills"), inL("Blobbercyst Kills")),
				(api, v) -> {
					v.put("Blobbercyst Kills", api.kills(List.of("blobbercyst")));
					v.put("Bacte Kills", api.num("player_stats", "rift", "colosseum_bacte_defeated"));
					v.put("Leech Supreme Kills", api.num("player_stats", "rift", "lagoon_leech_supreme_killed"));
					v.put("Leech Alpha Kills", api.kills(List.of("leech_alpha")));
					v.put("Leech Swarm Kills", api.kills(List.of("leech_swarm")));
				},
				c -> {
					String[][] parts = {{"Bacte Kills", "Bacte"}, {"Leech Supreme Kills", "Leech Supreme"}, {"Blobbercyst Kills", "Blobbercyst"},
							{"Leech Alpha Kills", "Leech Alpha"}, {"Leech Swarm Kills", "Leech Swarm"}};
					double cur = 0;
					for (String[] p : parts) cur += c.m(p[0]) / c.r(p[1]) + c.m(p[0] + " (Lootshare)") / c.r(p[1]) / 5.0;
					return cur * c.mf("Magic Find") + c.ml("Bacte Kills") / c.r("Bacte (Legacy)") + c.ml("Blobbercyst Kills") / c.r("Blobbercyst (Legacy)");
				});

		// --- mining, foraging, fishing, farming ---
		add("JADE", "Jade", 0x00A86B, "Crystal Nucleus Bundle", "Looks at jade crystals placed in the Hypixel API",
				rates("Nucleus", 100_000, "Nucleus (Legacy)", 500_000),
				List.of(in("Nucleus Runs Completed"), inL("Nucleus Runs Completed"), plain("Mole Pet Level"), plain("High Roller Perk (1 = yes)"),
						plain("Miner's Blessing HOTM Perk (1 = yes)"), plain("Bigger Box Level"), plain("Echo of Box Level"), plain("Echo of Echo Level"), plain("Metered Dyes")),
				(api, v) -> {
					v.put("Nucleus Runs Completed", api.num("mining_core", "crystals", "jade_crystal", "total_placed"));
					v.put("High Roller Perk (1 = yes)", api.num("perks", "high_roller") >= 1 ? 1d : 0d);
					v.put("Bigger Box Level", (double) attributeLevel(false, (int) api.num("attributes", "stacks", "bigger_box")));
					v.put("Echo of Box Level", (double) attributeLevel(false, (int) api.num("attributes", "stacks", "echo_of_boxes")));
					v.put("Echo of Echo Level", (double) attributeLevel(true, (int) api.num("attributes", "stacks", "echo_of_echoes")));
				},
				c -> {
					double extra = c.f("Mole Pet Level") / 100.0 + (c.f("High Roller Perk (1 = yes)") > 0 ? 1 : 0)
							+ (c.f("Miner's Blessing HOTM Perk (1 = yes)") > 0 ? 1 : 0)
							+ (c.f("Bigger Box Level") / 20.0) * (1.0 + (c.f("Echo of Box Level") / 50.0) * (1.0 + c.f("Echo of Echo Level") / 20.0));
					return c.m("Nucleus Runs Completed") * (17.0 + extra) / c.r("Nucleus")
							+ c.ml("Nucleus Runs Completed") * (17.0 + extra) / c.r("Nucleus (Legacy)") + c.f("Metered Dyes");
				});
		add("FROSTBITTEN", "Frostbitten", 0x09D8EB, "Frozen Corpses", "Uses frozen corpses looted in the Hypixel API",
				rates("Lapis", 250_000, "Umber", 25_000, "Tungsten", 25_000, "Umber/Tungsten", 25_000, "Vanguard", 10_000,
						"Umber (Legacy)", 100_000, "Tungsten (Legacy)", 100_000, "Umber/Tungsten (Legacy)", 100_000),
				List.of(in("Lapis Corpses Looted"), in("Umber/Tungsten Corpses Looted"), inL("Umber/Tungsten Corpses Looted"), in("Vanguard Corpses Looted"),
						plain("Gifts from the Departed Perk"), plain("Frozen Corpse Milestone"), plain("Metered Dyes")),
				(api, v) -> {
					v.put("Lapis Corpses Looted", api.num("glacite_player_data", "corpses_looted", "lapis"));
					v.put("Umber/Tungsten Corpses Looted", api.num("glacite_player_data", "corpses_looted", "umber")
							+ api.num("glacite_player_data", "corpses_looted", "tungsten"));
					v.put("Vanguard Corpses Looted", api.num("glacite_player_data", "corpses_looted", "vanguard"));
				},
				c -> {
					double extra = c.f("Gifts from the Departed Perk") / 500.0 + (c.f("Frozen Corpse Milestone") >= 3 ? 0.1 : 0) + (c.f("Frozen Corpse Milestone") >= 6 ? 0.1 : 0);
					return c.ml("Umber/Tungsten Corpses Looted") * (5.5 + extra) / c.r("Umber/Tungsten (Legacy)")
							+ c.m("Lapis Corpses Looted") * (4.5 + extra) / c.r("Lapis")
							+ c.m("Umber/Tungsten Corpses Looted") * (5.5 + extra) / c.r("Umber/Tungsten")
							+ c.m("Vanguard Corpses Looted") * (6.5 + extra) / c.r("Vanguard") + c.f("Metered Dyes");
				});
		add("FOSSIL", "Fossil", 0x866F12, "Fossil Excavator", "Uses the Prehistorian perk in the Hypixel API, other stats by hand",
				rates("Excavator", 250_000, "Excavator (Legacy)", 500_000),
				List.of(in("Suspicious Scrap Excavated"), inL("Suspicious Scrap Excavated"), plain("Prehistorian Perk Level"),
						plain("Citrine in chisel (1 = yes)"), plain("Number of onyx in chisel")),
				(api, v) -> v.put("Prehistorian Perk Level", api.num("perks", "prehistorian")),
				c -> {
					double rolls = c.f("Citrine in chisel (1 = yes)") > 0 ? 11.5 + c.f("Number of onyx in chisel") : 24.0 / 54.0 * (11.5 + c.f("Number of onyx in chisel"));
					double perk = 1.0 + c.f("Prehistorian Perk Level") / 100.0;
					return c.m("Suspicious Scrap Excavated") * rolls / c.r("Excavator") * perk + c.ml("Suspicious Scrap Excavated") * rolls / c.r("Excavator (Legacy)") * perk;
				});
		add("NYANZA", "Nyanza", 0xE9FFDB, "Mining commissions", "Commissions completed are not in the API - type them in",
				rates("Commission", 100_000, "Commission (Legacy)", 250_000),
				List.of(in("Mining Commissions Completed"), inL("Mining Commissions Completed")), (_, _) -> { },
				c -> c.m("Mining Commissions Completed") / c.r("Commission") + c.ml("Mining Commissions Completed") / c.r("Commission (Legacy)"));
		add("MANGO", "Mango", 0xFDBE02, "Tree gifts", "Uses tree gifts in the Hypixel API",
				rates("Fig", 1_000_000, "Mangrove", 500_000, "Helix", 100_000, "Log (Legacy)", 10_000_000),
				List.of(in("Fig Tree Gifts"), in("Mangrove Tree Gifts"), in("Helix Tree Gifts"), inL("Logs Broken")),
				(api, v) -> {
					v.put("Fig Tree Gifts", api.num("foraging", "tree_gifts", "FIG"));
					v.put("Mangrove Tree Gifts", api.num("foraging", "tree_gifts", "MANGROVE"));
					v.put("Helix Tree Gifts", api.num("foraging", "tree_gifts", "HELIX"));
				},
				c -> c.m("Fig Tree Gifts") / c.r("Fig") + c.m("Mangrove Tree Gifts") / c.r("Mangrove") + c.m("Helix Tree Gifts") / c.r("Helix")
						+ c.ml("Logs Broken") / c.r("Log (Legacy)"));
		add("TREASURE", "Treasure", 0xFCD12A, "Fishing treasure", "Uses treasure data in the Hypixel API",
				rates("Good", 1_000_000, "Great", 100_000, "Outstanding", 10_000),
				List.of(in("Good Treasure Catches"), in("Great Treasure Catches"), in("Outstanding Treasure Catches")),
				(api, v) -> {
					v.put("Good Treasure Catches", api.num("player_stats", "items_fished", "treasure"));
					v.put("Great Treasure Catches", api.num("player_stats", "items_fished", "large_treasure"));
					v.put("Outstanding Treasure Catches", api.num("player_stats", "items_fished", "outstanding"));
				},
				c -> c.m("Good Treasure Catches") / c.r("Good") + c.m("Great Treasure Catches") / c.r("Great") + c.m("Outstanding Treasure Catches") / c.r("Outstanding"));
		add("WILD_STRAWBERRY", "Wild Strawberry", 0xFF43A4, "Harvesting crops", "Crop blocks broken are not in the API; Vincent visits from the visitor logbook",
				rates("Crop", 150_000_000, "Vincent", 2_500),
				List.of(in("Crop Blocks Broken"), in("Vincent Visitor Visits"), num("Overbloom")), (_, _) -> { },
				c -> c.m("Crop Blocks Broken") / c.r("Crop") * c.mf("Overbloom") + c.m("Vincent Visitor Visits") / c.r("Vincent"));
		add("BRASS", "Brass", 0xB87333, "Garden Visitors", "Visitor visits come from the visitor logbook - type them in",
				rates("Uncommon", 100_000, "Rare", 50_000, "Legendary", 25_000, "Mythic", 5_000, "Special", 500),
				List.of(in("Uncommon Visitor Visits"), in("Rare Visitor Visits"), in("Legendary Visitor Visits"), in("Mythic Visitor Visits"), in("Special Visitor Visits")),
				(_, _) -> { },
				c -> c.m("Uncommon Visitor Visits") / c.r("Uncommon") + c.m("Rare Visitor Visits") / c.r("Rare") + c.m("Legendary Visitor Visits") / c.r("Legendary")
						+ c.m("Mythic Visitor Visits") / c.r("Mythic") + c.m("Special Visitor Visits") / c.r("Special"));
		add("NADESHIKO", "Nadeshiko", 0xF6ADC6, "Superpairs Experiment", "Uses experimentation data in the Hypixel API",
				rates("Supreme", 30_000, "Transcendent", 20_000, "Metaphysical", 10_000, "Supreme (Legacy)", 75_000, "Transcendent (Legacy)", 50_000, "Metaphysical (Legacy)", 25_000),
				List.of(in("Supreme Superpairs Experiments"), in("Transcendent Superpairs Experiments"), in("Metaphysical Superpairs Experiments"),
						inL("Supreme Superpairs Experiments"), inL("Transcendent Superpairs Experiments"), inL("Metaphysical Superpairs Experiments"), plain("Metered Dyes")),
				(api, v) -> {
					v.put("Supreme Superpairs Experiments", api.num("experimentation", "pairings", "claims_3"));
					v.put("Transcendent Superpairs Experiments", api.num("experimentation", "pairings", "claims_4"));
					v.put("Metaphysical Superpairs Experiments", api.num("experimentation", "pairings", "claims_5"));
				},
				c -> c.m("Supreme Superpairs Experiments") / c.r("Supreme") + c.m("Transcendent Superpairs Experiments") / c.r("Transcendent")
						+ c.m("Metaphysical Superpairs Experiments") / c.r("Metaphysical") + c.ml("Supreme Superpairs Experiments") / c.r("Supreme (Legacy)")
						+ c.ml("Transcendent Superpairs Experiments") / c.r("Transcendent (Legacy)") + c.ml("Metaphysical Superpairs Experiments") / c.r("Metaphysical (Legacy)")
						+ c.f("Metered Dyes"));
		List<Field> mocha = new ArrayList<>();
		for (int t = 1; t <= 8; t++) mocha.add(in("T" + t + " Potions Brewed"));
		add("MOCHA", "Mocha", 0x967969, "Brewing potions", "No statistics in the API - type them in",
				rates("T1", 100_000_000, "T2", 5_000_000, "T3", 2_500_000, "T4", 1_000_000, "T5", 750_000, "T6", 500_000, "T7", 250_000, "T8", 100_000),
				mocha, (_, _) -> { },
				c -> {
					double sum = 0;
					for (int t = 1; t <= 8; t++) sum += c.m("T" + t + " Potions Brewed") / c.r("T" + t);
					return sum;
				});
		List<Field> runic = new ArrayList<>();
		for (int t = 1; t <= 5; t++) runic.add(in("T" + t + " Runic Kills"));
		runic.addAll(List.of(num("Magic Find"), inL("Runic Kills"), numL("Magic Find"), new Field("Looting", true, false, true)));
		add("PERIWINKLE", "Periwinkle", 0xCCCCFF, "Runic mobs", "Can't be estimated reliably from the API - type them in",
				rates("T1", 400_000, "T2", 200_000, "T3", 100_000, "T4", 50_000, "T5", 25_000,
						"T1 (Legacy)", 500_000, "T2 (Legacy)", 400_000, "T3 (Legacy)", 300_000, "T4 (Legacy)", 200_000, "T5 (Legacy)", 100_000),
				runic, (_, _) -> { },
				c -> {
					double cur = 0;
					for (int t = 1; t <= 5; t++) cur += c.m("T" + t + " Runic Kills") / c.r("T" + t);
					return cur * c.mf("Magic Find") + c.ml("Runic Kills") / c.r("T1 (Legacy)") * c.mf("Magic Find (Legacy)") * (1 + c.f("Looting (Legacy)") * 0.15);
				});

		// --- by hand / bought ---
		add("ARCHFIEND", "Archfiend", 0xB80036, "Rolling Archfiend Dice", "No statistics in the API - type them in", rates("Archfiend", 6_666, "High Class", 666),
				List.of(in("Archfiend Dice Rolls"), in("High Class Archfiend Dice Rolls")), (_, _) -> { },
				c -> c.m("Archfiend Dice Rolls") / c.r("Archfiend") + c.m("High Class Archfiend Dice Rolls") / c.r("High Class"));
		add("HOLLY", "Holly", 0x3C6746, "Red Gifts", "No statistics in the API - type them in", rates("Red Gift", 8_000),
				List.of(in("Red Gifts given/opened")), (_, _) -> { }, c -> c.m("Red Gifts given/opened") / c.r("Red Gift"));
		add("DARK_PURPLE", "Dark Purple", 0x301934, "Dark Auction", "No statistics in the API - type them in", rates("Dark Auction", 400),
				List.of(in("Dark Auction Items Seen")), (_, _) -> { }, c -> c.m("Dark Auction Items Seen") / c.r("Dark Auction"));
		add("BINGO_BLUE", "Bingo Blue", 0x002FA7, "Bingo Shop (500 Bingo Points)", "Type in your Bingo Points", rates("Bingo Points", 500),
				List.of(plain("Bingo Points")), (_, _) -> { }, c -> c.f("Bingo Points") / c.r("Bingo Points"));
		add("CHOCOLATE", "Chocolate", 0x7B3F00, "Chocolate Shop (40B chocolate)", "Uses event data in the Hypixel API", rates(),
				List.of(plain("Chocolate")), (api, v) -> v.put("Chocolate", api.num("events", "easter", "chocolate")),
				c -> c.f("Chocolate") / 40_000_000_000.0);
		add("PURE_BLACK", "Pure Black", 0x111111, "Bits Shop (250k Bits)", "Grab reads your Bits from the scoreboard", rates("Bits", 250_000),
				List.of(plain("Bits")), (_, v) -> v.put("Bits", (double) de.hysky.skyblocker.utils.Utils.getBits()), c -> c.f("Bits") / c.r("Bits"));
		add("PURE_WHITE", "Pure White", 0xFFFFFF, "Bits Shop (250k Bits)", "Grab reads your Bits from the scoreboard", rates("Bits", 250_000),
				List.of(plain("Bits")), (_, v) -> v.put("Bits", (double) de.hysky.skyblocker.utils.Utils.getBits()), c -> c.f("Bits") / c.r("Bits"));
		later("PURE_BLUE", "Pure Blue", 0x0013FF, "Raffle of the Century", rates());
		later("PURE_YELLOW", "Pure Yellow", 0xFFF700, "Raffle of the Century", rates());
		DYES.sort((a, b) -> a.name().compareTo(b.name()));
	}

	// ---- counted live (DemonDyeKills) ---------------------------------------------------------------------

	private static final String DROP_MF = "Drop Magic Find ";
	/** The API can be this much behind what was counted live. */
	private static final long API_LAG = 2 * 60 * 60_000L;
	private static boolean dirty;

	private static @org.jspecify.annotations.Nullable Dye byId(String id) {
		for (Dye d : all()) if (d.id().equals(id)) return d;
		return null;
	}

	/** Magic Find from a drop message: what really counted for this dye's mobs. */
	public static void dropMagicFind(String dyeId, double mf) {
		if (mf <= 0) return;
		player().values.put(DROP_MF + dyeId, mf);
		Dye d = byId(dyeId);
		if (d != null) {
			Saved s = saved(d);
			if (fillMagicFind(d, s)) s.progress = total(d, s.values, s);
		}
		dirty = true;
	}

	/** Empty or lower than in your drop message: takes the number from the message. A higher one you typed stays. */
	static boolean fillMagicFind(Dye d, Saved s) {
		if (d.fields().stream().noneMatch(f -> f.key().equals("Magic Find"))) return false;
		double mf = dropMagicFind(d);
		if (mf <= s.values.getOrDefault("Magic Find", 0d)) return false;
		s.values.put("Magic Find", mf);
		// that's what live kills got on top for it until now; from here on it is in the stats themselves
		s.bonus -= s.magicFindBonus;
		s.magicFindBonus = 0;
		return true;
	}

	/** Magic Find of the last drop message for this dye's mobs, 0 if there was none yet. */
	public static double dropMagicFind(Dye d) {
		return player().values.getOrDefault(DROP_MF + d.id(), 0d);
	}

	/** Which Magic Find counts for this dye, in one line for the menu. */
	public static String magicFindRule(Dye d) {
		if (d.fields().stream().anyMatch(f -> f.key().equals("Overbloom"))) return "Overbloom counts here, not Magic Find.";
		if (!usesMagicFind(d)) return d.rates().isEmpty() ? "" : "Magic Find does nothing for this dye.";
		double drop = dropMagicFind(d);
		if (drop <= 0 && d.fields().stream().anyMatch(f -> f.key().equals("Magic Find")) && saved(d).values.getOrDefault("Magic Find", 0d) <= 0) {
			return "Magic Find is empty: type it in, or your next drop message does";
		}
		return drop > 0 ? "Magic Find is filled in from your drop messages (last: +" + show(drop, false) + ")"
				: "Magic Find: filled in from your next drop message, not /stats";
	}

	/** One kill just now: counts it (in a 2x / 3x year for that row too) with the Magic Find you really have. */
	public static void count(String dyeId, String stat, double times, boolean magicFind) {
		count(dyeId, stat, times, magicFind, 1);
	}

	/** {@code meter}: how much more likely the RNG meter makes this dye right now (1 = not selected). */
	public static void count(String dyeId, String stat, double times, boolean magicFind, double meter) {
		Dye d = byId(dyeId);
		if (d == null) return;
		Saved s = saved(d);
		double before = progress(d, s.values);
		int rot = activeRotation(s);
		bump(s, stat, times);
		if (rot > 1) bump(s, stat + " (" + rot + "x)", times);
		double plain = progress(d, s.values) - before;
		double gain = plain;
		if (magicFind) {
			double typed = s.values.getOrDefault("Magic Find", 0d);
			double real = dropMagicFind(d);
			if (real <= 0) real = typed > 0 ? typed : player().values.getOrDefault("Magic Find", 0d);
			gain = gain / (1 + typed / 100) * (1 + real / 100);
			s.magicFindBonus += gain - plain;
		}
		gain *= (1 + dyeBuff(d) / 100) * meter;
		s.bonus += gain - plain;
		s.liveAt = System.currentTimeMillis();
		s.progress = total(d, s.values, s);
		dirty = true;
		DemonDyeSession session = DemonDyeSession.of(d);
		if (session != null) session.add(gain, times);
	}

	private static void bump(Saved s, String stat, double times) {
		s.values.merge(stat, times, Double::sum);
		s.live.merge(stat, times, Double::sum);
	}

	/** Takes the API's numbers, but doesn't go back behind kills counted live that the API can't know yet. */
	static void mergeApi(Saved s, Map<String, Double> loaded) {
		boolean fresh = System.currentTimeMillis() - s.liveAt < API_LAG;
		for (Map.Entry<String, Double> e : loaded.entrySet()) {
			double mine = s.values.getOrDefault(e.getKey(), 0d);
			double live = s.live.getOrDefault(e.getKey(), 0d);
			if (fresh && live > 0 && e.getValue() < mine && e.getValue() >= mine - live - 0.5) continue;
			s.values.put(e.getKey(), e.getValue());
			s.live.remove(e.getKey());
		}
	}

	/** Progress of these stats plus what live kills were worth on top. */
	public static double total(Dye d, Map<String, Double> values, Saved s) {
		return Math.max(0, progress(d, values) + s.bonus);
	}

	/** Writes the file if something was counted since the last time. */
	public static void saveIfDirty() {
		if (dirty) save();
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
				keepUnreadable();
			}
			if (store == null) store = new HashMap<>();
		}
		return store.computeIfAbsent(uuid(), _ -> new HashMap<>()).computeIfAbsent(dye.id(), _ -> new Saved());
	}

	/** A file Demon can't read is kept next to the new one instead of being overwritten. */
	private static void keepUnreadable() {
		try {
			Files.copy(FILE, FILE.resolveSibling("demon_dyes.broken.json"), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception _) {
			// nothing to keep
		}
	}

	public static void save() {
		if (store == null) return;
		dirty = false;
		try {
			Files.createDirectories(FILE.getParent());
			// first a second file, then swap: a crash while writing can't cost you your dyes
			Path tmp = FILE.resolveSibling("demon_dyes.json.tmp");
			Files.writeString(tmp, GSON.toJson(store));
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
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

	/** "63.412 %" - fine enough to see every kill on the HUD */
	public static String percentFine(double progress) {
		return String.format(Locale.ROOT, "%.3f %%", progress * 100);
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
				JsonObject json = JsonParser.parseString(DemonAuth.request(WORKER + id, id)).getAsJsonObject();
				Minecraft.getInstance().execute(() -> {
					if (json.has("error")) failed.accept(DemonStats.friendly(json.get("error").getAsString()));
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
