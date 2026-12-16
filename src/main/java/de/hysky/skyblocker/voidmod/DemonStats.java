package de.hysky.skyblocker.voidmod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.skyblock.profileviewer.utils.LevelFinder;

/**
 * Demon: your SkyBlock stats for the title screen card. They come from Grundsteuer's own Cloudflare worker, which holds
 * the Hypixel API key - the key is never in this mod. The worker only answers for the accounts on its list and caches
 * for an hour; Demon asks it at most once an hour and keeps the last answer on disk (also for offline starts).
 */
public final class DemonStats {
	private static final String WORKER = "https://demon-stats.grundsteuer.workers.dev/stats?uuid=";
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_stats.json");
	/** Hypixel asks for caching: the card asks the worker at most once an hour. */
	private static final long EVERY = 60 * 60_000L;
	private static final long RETRY = 3 * 60_000L;

	/** One line of the card: label, value, optional level progress 0..1 (-1 = none). */
	public record Stat(String label, String value, double progress, boolean gold) {}

	/** The values you can put on the card: {key, label}. */
	public static final String[][] OPTIONS = {
			{"networth", "Networth"},
			{"mythos", "Mythological kills"},
			{"slayer", "Slayer XP"},
			{"catacombs", "Catacombs"},
			{"class", "Dungeon class"},
			{"purse", "Purse"},
			{"bank_total", "Bank total"},
			{"bank", "Coop bank"},
			{"bank_personal", "Personal bank"},
			{"level", "SkyBlock level"},
			{"skill_mining", "Mining"},
			{"skill_combat", "Combat"},
			{"skill_farming", "Farming"},
			{"skill_foraging", "Foraging"},
			{"skill_fishing", "Fishing"},
			{"skill_enchanting", "Enchanting"},
			{"skill_alchemy", "Alchemy"},
			{"skill_taming", "Taming"},
			{"skill_carpentry", "Carpentry"},
			{"slayer_zombie", "Revenant"},
			{"slayer_spider", "Tarantula"},
			{"slayer_wolf", "Sven"},
			{"slayer_enderman", "Voidgloom"},
			{"slayer_blaze", "Inferno"},
			{"slayer_vampire", "Riftstalker"},
			{"coll_GEMSTONE_COLLECTION", "Gemstones"},
			{"coll_MITHRIL_ORE", "Mithril"},
			{"coll_GOLD_INGOT", "Gold"},
			{"coll_HARD_STONE", "Hard Stone"},
			{"coll_GLACITE", "Glacite"},
			{"coll_UMBER", "Umber"},
			{"coll_TUNGSTEN", "Tungsten"},
			{"none", "—"},
	};

	/** Card looks: {key, label}. */
	public static final String[][] STYLES = {{"A", "List"}, {"B", "Tiles"}, {"C", "Progress"}, {"D", "Highlight"}};

	public static final int W = 172;

	private static JsonObject cache = new JsonObject();
	private static boolean loaded;
	private static volatile boolean running;
	private static long nextTry;
	private static volatile String error = "";

	private DemonStats() {}

	/** Your Minecraft UUID without dashes. */
	private static String uuid() {
		return Minecraft.getInstance().getUser().getProfileId().toString().replace("-", "").toLowerCase(Locale.ROOT);
	}

	private static void load() {
		if (loaded) return;
		loaded = true;
		try {
			if (Files.exists(FILE)) cache = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
		} catch (Exception _) {
			cache = new JsonObject();
		}
	}

	/** The worker's "not open yet" answers, said plainly. */
	public static String friendly(String error) {
		return error.contains("not open") || error.contains("not allowed") ? "No API yet - use /pv <your name> (Profile Viewer mod)" : error;
	}

	/** Asks the worker in the background if the data is older than an hour (never blocks the game). */
	public static void refresh(boolean force) {
		load();
		long now = System.currentTimeMillis();
		JsonObject mine = data();
		boolean fresh = mine != null && now - mine.get("updated").getAsLong() < EVERY;
		if (running || (!force && (fresh || now < nextTry))) return;
		running = true;
		nextTry = now + RETRY;
		String id = uuid();
		CompletableFuture.runAsync(() -> {
			try {
				JsonObject json = JsonParser.parseString(DemonAuth.request(WORKER + id, id)).getAsJsonObject();
				if (json.has("error")) {
					error = friendly(json.get("error").getAsString());
				} else {
					json.addProperty("updated", System.currentTimeMillis());
					Minecraft.getInstance().execute(() -> {
						cache.add(id, json);
						save();
					});
					error = "";
				}
			} catch (Exception _) {
				error = "Can't reach the stats server";
			} finally {
				running = false;
			}
		});
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, cache.toString());
		} catch (Exception _) {
			// the card still works with the data in memory
		}
	}

	/** Networth worked out in game (see DemonDyeLive), kept per account next to the worker data. */
	public static void setNetworth(double value, Map<String, Double> parts) {
		load();
		JsonObject b = cache.has("networthParts") && cache.get("networthParts").isJsonObject() ? cache.getAsJsonObject("networthParts") : new JsonObject();
		JsonObject mine = new JsonObject();
		for (Map.Entry<String, Double> e : parts.entrySet()) mine.addProperty(e.getKey(), e.getValue());
		b.add(uuid(), mine);
		cache.add("networthParts", b);
		JsonObject n = cache.has("networth") && cache.get("networth").isJsonObject() ? cache.getAsJsonObject("networth") : new JsonObject();
		n.addProperty(uuid(), value);
		cache.add("networth", n);
		save();
	}

	/** What the networth is made of (largest first), or empty. */
	public static List<Map.Entry<String, Double>> networthParts() {
		load();
		List<Map.Entry<String, Double>> out = new ArrayList<>();
		if (!cache.has("networthParts") || !cache.get("networthParts").isJsonObject()) return out;
		JsonObject b = cache.getAsJsonObject("networthParts");
		if (!b.has(uuid())) return out;
		for (Map.Entry<String, JsonElement> e : b.getAsJsonObject(uuid()).entrySet()) out.add(Map.entry(e.getKey(), e.getValue().getAsDouble()));
		out.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
		return out;
	}

	private static double networth() {
		load();
		if (!cache.has("networth") || !cache.get("networth").isJsonObject()) return -1;
		JsonObject n = cache.getAsJsonObject("networth");
		return n.has(uuid()) ? n.get(uuid()).getAsDouble() : -1;
	}

	/** The last data for the account you are logged in with, or null. */
	public static JsonObject data() {
		load();
		JsonElement e = cache.get(uuid());
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	public static String error() {
		return error;
	}

	/** "Updated 4 min ago". */
	public static String age() {
		JsonObject d = data();
		if (d == null) return running ? "Loading…" : error.isEmpty() ? "No data yet" : error;
		long min = (System.currentTimeMillis() - d.get("updated").getAsLong()) / 60_000L;
		return min < 1 ? "Updated just now" : "Updated " + (min < 60 ? min + " min" : min / 60 + " h") + " ago";
	}

	public static String label(String key) {
		for (String[] o : OPTIONS) if (o[0].equals(key)) return o[1];
		return key;
	}

	/** Works out one line of the card from the data (null if the data has no such value). */
	public static Stat stat(JsonObject d, String key) {
		if (key.equals("none")) return null;
		if (d == null && !key.equals("networth")) return null;
		switch (key) {
			case "networth" -> {
				double nw = networth();
				return nw < 0 ? new Stat("Networth", "join SkyBlock once", -1, false) : new Stat("Networth", DemonValuePanel.coins(nw), -1, true);
			}
			case "mythos" -> {
				return new Stat("Mythological kills", number(num(d, "mythosKills")), -1, false);
			}
			case "purse" -> {
				return new Stat("Purse", DemonValuePanel.coins(num(d, "purse")), -1, true);
			}
			case "bank" -> {
				return has(d, "bank") ? new Stat("Coop bank", DemonValuePanel.coins(num(d, "bank")), -1, true) : null;
			}
			case "bank_personal" -> {
				return has(d, "personalBank") ? new Stat("Personal bank", DemonValuePanel.coins(num(d, "personalBank")), -1, true) : null;
			}
			case "bank_total" -> {
				if (!has(d, "bank") && !has(d, "personalBank")) return null;
				return new Stat("Bank", DemonValuePanel.coins(num(d, "bank") + num(d, "personalBank")), -1, true);
			}
			case "level" -> {
				double xp = num(d, "skyblockXp");
				return new Stat("SkyBlock level", String.valueOf((int) (xp / 100)), (xp % 100) / 100.0, false);
			}
			case "slayer" -> {
				double total = 0;
				if (d.has("slayer")) for (var e : d.getAsJsonObject("slayer").entrySet()) total += e.getValue().getAsDouble();
				return new Stat("Slayer XP", DemonValuePanel.coins(total), -1, false);
			}
			case "catacombs" -> {
				LevelFinder.LevelInfo info = LevelFinder.getLevelInfo("Catacombs", (long) num(d, "catacombsXp"));
				return new Stat("Catacombs", String.valueOf(info.level), info.fill, false);
			}
			case "class" -> {
				String c = d.has("selectedClass") ? d.get("selectedClass").getAsString() : "";
				if (c.isEmpty()) return null;
				long xp = d.has("classes") && d.getAsJsonObject("classes").has(c) ? d.getAsJsonObject("classes").get(c).getAsLong() : 0;
				LevelFinder.LevelInfo info = LevelFinder.getLevelInfo("Catacombs", xp);
				return new Stat("Class", capital(c) + " " + info.level, info.fill, false);
			}
			default -> {
				if (key.startsWith("skill_")) {
					String s = key.substring(6);
					if (!d.has("skills") || !d.getAsJsonObject("skills").has(s)) return null;
					long xp = d.getAsJsonObject("skills").get(s).getAsLong();
					LevelFinder.LevelInfo info = LevelFinder.getLevelInfo(capital(s), xp);
					int cap = switch (s) {
						case "fishing", "alchemy", "carpentry" -> 50;
						case "foraging" -> 54;
						default -> 60;
					};
					int level = Math.min(cap, info.level);
					return new Stat(capital(s), String.valueOf(level), level >= cap ? 1 : info.fill, false);
				}
				if (key.startsWith("slayer_")) {
					String s = key.substring(7);
					if (!d.has("slayer") || !d.getAsJsonObject("slayer").has(s)) return null;
					long xp = d.getAsJsonObject("slayer").get(s).getAsLong();
					LevelFinder.LevelInfo info = LevelFinder.getLevelInfo(capital(s), xp);
					return new Stat(label(key), info.level + " · " + DemonValuePanel.coins(xp), info.fill, false);
				}
				if (key.startsWith("coll_")) {
					String id = key.substring(5);
					if (!d.has("collections") || !d.getAsJsonObject("collections").has(id)) return null;
					return new Stat(label(key), number(d.getAsJsonObject("collections").get(id).getAsDouble()), -1, false);
				}
				return null;
			}
		}
	}

	/** The lines picked in /demon → Settings that have data. */
	public static List<Stat> lines() {
		// Demon 70: the old default line "Bank" (coop only) becomes "Bank total" (coop + personal)
		List<String> rows = VoidSettings.get().statsRows;
		if (rows.equals(List.of("mythos", "slayer", "catacombs", "class", "bank"))) {
			rows.set(4, "bank_total");
			VoidSettings.save();
		}
		// Demon 74: networth on top once (the card has room for 6 lines now)
		if (!VoidSettings.get().statsNetworth74) {
			VoidSettings.get().statsNetworth74 = true;
			if (!rows.contains("networth")) rows.add(0, "networth");
			while (rows.size() > 6) rows.removeLast();
			VoidSettings.save();
		}
		JsonObject d = data();
		List<Stat> out = new ArrayList<>();
		for (String key : VoidSettings.get().statsRows) {
			Stat s = stat(d, key);
			if (s != null) out.add(s);
		}
		return out;
	}

	private static boolean has(JsonObject d, String key) {
		return d.has(key) && !d.get(key).isJsonNull();
	}

	private static double num(JsonObject d, String key) {
		return d.has(key) && !d.get(key).isJsonNull() ? d.get(key).getAsDouble() : 0;
	}

	/** 129999 -> 130.0k; under 10,000 with a thousands comma. */
	private static String number(double v) {
		return v >= 10_000 ? DemonValuePanel.coins(v) : String.format(Locale.ROOT, "%,d", (long) v);
	}

	private static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
	}

	// ---- drawing ----------------------------------------------------------------------------------------

	/** Height of the card for this style and these lines. */
	public static int height(String style, int lines) {
		int n = Math.max(1, lines);
		return switch (style) {
			case "B" -> 18 + ((n + 1) / 2) * 30 + 12;
			case "C" -> 18 + n * 17 + 14;
			case "D" -> 18 + 40 + (n > 1 ? 30 : 0) + 12;
			default -> 18 + n * 12 + 14;
		};
	}

	/** Draws the card at (x, y) in the given style; the title is "◆ Stats · name". */
	public static void draw(GuiGraphicsExtractor g, Font font, int x, int y, String style, String name, List<Stat> lines) {
		int h = height(style, lines.size());
		Glass.floating(g, x, y, x + W, y + h, 1f);
		g.text(font, Component.literal(DemonCanvas.fit(font, "◆ Stats · " + name, W - 14)), x + 7, y + 6, Glass.accent(), true);
		int top = y + 18;
		if (lines.isEmpty()) {
			g.text(font, Component.literal(age()), x + 7, top + 2, Glass.TEXT_DIM, false);
			return;
		}
		switch (style) {
			case "B" -> {
				int tw = (W - 14 - 4) / 2;
				for (int i = 0; i < lines.size(); i++) {
					Stat s = lines.get(i);
					boolean wide = i == lines.size() - 1 && lines.size() % 2 == 1;
					int tx = x + 7 + (wide ? 0 : (i % 2) * (tw + 4));
					int ty = top + (i / 2) * 30;
					int w = wide ? W - 14 : tw;
					Glass.round(g, tx, ty, tx + w, ty + 27, Glass.argb(0.07f, 0xFFFFFF));
					Glass.rim(g, tx, ty, tx + w, ty + 27, 0.12f);
					g.text(font, Component.literal(DemonCanvas.fit(font, s.label(), w - 8)), tx + 4, ty + 4, Glass.TEXT_DIM, false);
					g.text(font, Component.literal(DemonCanvas.fit(font, s.value(), w - 8)), tx + 4, ty + 15, s.gold() ? Glass.GOLD : Glass.TEXT, true);
				}
			}
			case "C" -> {
				int ly = top;
				for (Stat s : lines) {
					row(g, font, x, ly, s);
					int bw = W - 14;
					g.fill(x + 7, ly + 11, x + 7 + bw, ly + 13, Glass.argb(0.12f, 0xFFFFFF));
					if (s.progress() >= 0) g.fill(x + 7, ly + 11, x + 7 + (int) Math.round(bw * Math.min(1, s.progress())), ly + 13, Glass.accent());
					ly += 17;
				}
			}
			case "D" -> {
				Stat big = lines.getFirst();
				g.centeredText(font, Component.literal(big.label()), x + W / 2, top + 1, Glass.TEXT_DIM);
				var pose = g.pose();
				pose.pushMatrix();
				pose.translate(x + W / 2f, top + 13);
				pose.scale(2f, 2f);
				g.centeredText(font, Component.literal(big.value()), 0, 0, big.gold() ? Glass.GOLD : Glass.accent());
				pose.popMatrix();
				if (lines.size() > 1) {
					int ry = top + 38;
					Glass.line(g, x + 7, ry, x + W - 7, ry + 1);
					int n = Math.min(3, lines.size() - 1);
					int cw = (W - 14) / n;
					for (int i = 0; i < n; i++) {
						Stat s = lines.get(i + 1);
						int cx = x + 7 + i * cw + cw / 2;
						g.centeredText(font, Component.literal(DemonCanvas.fit(font, s.value(), cw - 4)), cx, ry + 6, s.gold() ? Glass.GOLD : Glass.TEXT);
						g.centeredText(font, Component.literal(DemonCanvas.fit(font, s.label(), cw - 4)), cx, ry + 17, Glass.TEXT_DIM);
					}
				}
			}
			default -> {
				int ly = top;
				for (Stat s : lines) {
					row(g, font, x, ly, s);
					ly += 12;
				}
			}
		}
		g.text(font, Component.literal(age()), x + 7, y + h - 11, 0xFF8A8F9C, false);
	}

	private static void row(GuiGraphicsExtractor g, Font font, int x, int y, Stat s) {
		int vw = font.width(s.value());
		g.text(font, Component.literal(DemonCanvas.fit(font, s.label(), W - 20 - vw)), x + 7, y, Glass.TEXT_DIM, false);
		g.text(font, Component.literal(s.value()), x + W - 7 - vw, y, s.gold() ? Glass.GOLD : Glass.TEXT, true);
	}
}
