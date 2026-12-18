package de.hysky.skyblocker.voidmod;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.skyblock.slayers.SlayerManager;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.NEURepoManager;
import de.hysky.skyblocker.utils.Utils;

/**
 * Slayer profit tracker, the way SkyHanni does it (idea only, own code): while a slayer quest runs, every slayer item
 * that comes into your inventory or sacks is counted; the spawn cost is the purse drop when a quest starts; a boss is
 * counted at "SLAYER QUEST COMPLETE!". Which items belong to which slayer comes from SkyHanni-REPO's
 * SlayerProfitTrackerItems.json (MIT). Only chat, scoreboard purse and your own inventory are read - nothing is sent.
 * Like SkyHanni it only counts while you are in the area of the slayer you are doing (Ruins/Howling Cave for Sven,
 * Void Sepulture for Voidgloom, ...), and items that come from somewhere else are skipped: /gfs and other sack-to-inventory
 * moves, /pickupstash, anything taken out of a menu, and the first seconds after a world change. Counts per boss tier, twice: "Session" (since the game started) and "Total" (saved per profile in
 * demon_slayer_profit.json). {@code /demon slayerprofit reset} clears the session, {@code ... reset total} the saved total
 * of the slayer you are doing.
 */
public final class DemonSlayerProfit {
	private static final Pattern SACK_CHANGE = Pattern.compile("([+-])([\\d,]+) (.+) \\((.+)\\)");
	private static final Pattern SUPERCRAFT = Pattern.compile("^You Supercrafted (.+?)(?: x[\\d,]+)?!$");
	/** item name (lower case) -> until when it is not counted from the sacks */
	private static final Map<String, Long> SUPERCRAFTED = new HashMap<>();
	private static final Pattern AUTO_SLAYER_BANK = Pattern.compile("Took ([\\d.,]+[kKmM]?) coins from your bank for auto-slayer");
	private static final Map<String, Set<String>> ALLOWED = new HashMap<>();
	private static final Pattern SACK_TO_INVENTORY = Pattern.compile("^Moved [\\d,]+ .+ from your Sacks to your inventory");
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_slayer_profit.json");
	private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** Scoreboard area → boss whose items count there (SkyHanni's list). */
	private static final Map<String, String> AREAS = Map.ofEntries(
			Map.entry("Graveyard", "Revenant Horror"), Map.entry("Revenant Cave", "Revenant Horror"), Map.entry("Crypts", "Revenant Horror"),
			Map.entry("Spider Mound", "Tarantula Broodfather"), Map.entry("Arachne's Burrow", "Tarantula Broodfather"),
			Map.entry("Arachne's Sanctuary", "Tarantula Broodfather"), Map.entry("Burning Desert", "Tarantula Broodfather"),
			Map.entry("Ruins", "Sven Packmaster"), Map.entry("Howling Cave", "Sven Packmaster"), Map.entry("Soul Cave", "Sven Packmaster"),
			Map.entry("Spirit Cave", "Sven Packmaster"), Map.entry("Restless Cave", "Sven Packmaster"),
			// the caves don't always have their own scoreboard name: the area around them counts too
			Map.entry("Moonglade Marsh", "Sven Packmaster"), Map.entry("Dark Thicket", "Sven Packmaster"),
			Map.entry("Savanna Woodland", "Sven Packmaster"), Map.entry("Jungle Island", "Sven Packmaster"),
			Map.entry("Void Sepulture", "Voidgloom Seraph"), Map.entry("Zealot Bruiser Hideout", "Voidgloom Seraph"),
			Map.entry("Dragon's Nest", "Voidgloom Seraph"), Map.entry("The End", "Voidgloom Seraph"),
			Map.entry("Stronghold", "Inferno Demonlord"), Map.entry("The Wasteland", "Inferno Demonlord"), Map.entry("Smoldering Tomb", "Inferno Demonlord"),
			Map.entry("Stillgore Château", "Riftstalker Bloodfiend"), Map.entry("Oubliette", "Riftstalker Bloodfiend"));
	private static final Map<String, Session> SESSIONS = new LinkedHashMap<>();
	/** profile id → boss tier → saved total. */
	private static Map<String, Map<String, Session>> totals = new HashMap<>();
	private static final ExecutorService SAVER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Demon slayer profit save");
		t.setDaemon(true);
		return t;
	});
	private static boolean dirty;
	private static long savedAt;
	private static long ignoreUntil;
	/** Last time something was tracked (drop, mob coins, boss): like SkyHanni the time pauses after 60 s without. */
	private static long lastTracked;
	private static final long AFK_MS = 60_000;
	private static long sackMenuUntil;
	private static @Nullable Screen lastScreen;
	private static boolean sackScreen;
	private static @Nullable ClientLevel lastLevel;
	private static boolean inArea;
	public static final String MOB_COINS = "SKYBLOCK_COIN";
	private static double lastPurse = -1;
	private static long screenClosedAt;
	private static final ItemStack[] SLOTS = new ItemStack[36];
	private static final int[] COUNTS = new int[36];
	private static int areaTicks;
	private static final Map<String, Double> PRICES = new HashMap<>();
	private static final Map<String, Double> LAST_PRICES = new HashMap<>();
	/** Item names, looked up once (they don't change). */
	private static final Map<String, String> NAMES = new HashMap<>();
	private static long pricesAt;

	private static @Nullable String current;
	private static @Nullable String currentBoss;
	private static @Nullable Map<String, Integer> lastInventory;
	private static double purseBefore = -1;
	private static int costTicks = -1;

	/** One boss tier ("Sven Packmaster V"), for the session or the saved total. */
	public static final class Session {
		public String boss;
		public String tier;
		public int bosses;
		public double spawnCost;
		public long activeMs;
		public Map<String, Integer> items = new LinkedHashMap<>();
		/** How often each item dropped (one drop can be several items), for the drop rate. */
		public Map<String, Integer> drops = new LinkedHashMap<>();
		/** Bosses already done when drops started being counted (older saves and data from before): the rate uses the bosses after it. */
		public int dropsFrom;

		Session(String boss, String tier) {
			this.boss = boss;
			this.tier = tier;
		}
	}

	private DemonSlayerProfit() {}

	@Init
	public static void init() {
		loadAllowed();
		load();
		ClientTickEvents.END_CLIENT_TICK.register(DemonSlayerProfit::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> save());
		// /gfs and friends put sack or stash items into the inventory: not a drop
		ClientSendMessageEvents.COMMAND.register(command -> {
			String c = command.toLowerCase(Locale.ROOT);
			if (c.startsWith("gfs") || c.startsWith("getfromsacks") || c.startsWith("pickupstash") || c.startsWith("pickstash")) {
				ignoreUntil = System.currentTimeMillis() + 3000;
			}
		});
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay) onChat(message);
			return true;
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, _) -> dispatcher.register(ClientCommands.literal(SkyblockerMod.NAMESPACE)
				.then(ClientCommands.literal("slayerprofit").then(ClientCommands.literal("reset").executes(_ -> {
					SESSIONS.clear();
					say("Slayer profit session reset. The saved total stays.");
					return 1;
				}).then(ClientCommands.literal("total").executes(_ -> {
					Map<String, Session> mine = totals.get(Utils.getProfileId());
					if (current == null || mine == null || mine.remove(current) == null) {
						say("No saved total for the slayer you are doing.");
					} else {
						dirty = true;
						save();
						say("Saved total for " + current + " reset.");
					}
					return 1;
				}))))));
	}

	/**
	 * Copies SkyHanni's saved slayer profit totals (config/skyhanni/config.json, only read) into Demon's total for this
	 * profile: bosses, spawn costs, drops, mob kill coins and time, per boss tier. It replaces Demon's total for those
	 * tiers, so clicking it twice doesn't count anything double. Items hidden in SkyHanni are left out, like SkyHanni does.
	 */
	public static void importSkyHanni() {
		Minecraft mc = Minecraft.getInstance();
		String profile = Utils.getProfileId();
		String profileName = Utils.getProfile();
		if (mc.player == null || profile == null || profile.isEmpty() || profileName == null || profileName.isEmpty()) {
			say("Join SkyBlock first, so Demon knows your profile.");
			return;
		}
		String uuid = mc.player.getUUID().toString();
		Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("skyhanni").resolve("config.json");
		say("Reading SkyHanni's slayer profit trackers ...");
		SAVER.execute(() -> {
			Map<String, Session> found = new LinkedHashMap<>();
			String error = null;
			try {
				if (!Files.exists(file)) {
					error = "SkyHanni's config.json was not found.";
				} else {
					JsonObject root;
					try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
						root = JsonParser.parseReader(r).getAsJsonObject();
					}
					JsonObject profiles = root.getAsJsonObject("storage").getAsJsonObject("players").getAsJsonObject(uuid).getAsJsonObject("profiles");
					JsonObject mine = null;
					for (Map.Entry<String, JsonElement> e : profiles.entrySet()) {
						if (e.getKey().equalsIgnoreCase(profileName)) mine = e.getValue().getAsJsonObject();
					}
					if (mine == null || !mine.has("slayerProfitData")) {
						error = "SkyHanni has no slayer profit data for the profile " + profileName + ".";
					} else {
						for (Map.Entry<String, JsonElement> e : mine.getAsJsonObject("slayerProfitData").entrySet()) {
							Session t = fromSkyHanni(e.getKey(), e.getValue().getAsJsonObject());
							if (t != null) found.put(t.boss + " " + t.tier, t);
						}
					}
				}
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not read SkyHanni's slayer profit data", e);
				error = "SkyHanni's data could not be read (see the log).";
			}
			String err = error;
			mc.execute(() -> {
				if (err != null) {
					say(err);
					return;
				}
				if (found.isEmpty()) {
					say("SkyHanni has no slayer profit trackers on this profile yet.");
					return;
				}
				totals.computeIfAbsent(profile, _ -> new LinkedHashMap<>()).putAll(found);
				dirty = true;
				save();
				say("Copied " + found.size() + " slayer trackers from SkyHanni into your Total (" + String.join(", ", found.keySet()) + ").");
			});
		});
	}

	/** One SkyHanni tracker ("Sven Packmaster 5") as a Demon total, or null when it isn't a slayer we know. */
	private static @Nullable Session fromSkyHanni(String category, JsonObject data) {
		int cut = category.lastIndexOf(' ');
		if (cut < 0) return null;
		String boss = category.substring(0, cut);
		String tier = switch (category.substring(cut + 1)) {
			case "1", "I" -> "I";
			case "2", "II" -> "II";
			case "3", "III" -> "III";
			case "4", "IV" -> "IV";
			case "5", "V" -> "V";
			default -> null;
		};
		if (tier == null || !AREAS.containsValue(boss)) return null;
		Session s = new Session(boss, tier);
		s.bosses = data.has("slayerCompletedCount") ? data.get("slayerCompletedCount").getAsInt() : 0;
		s.spawnCost = data.has("slayerSpawnCost") ? Math.abs(data.get("slayerSpawnCost").getAsDouble()) : 0;
		if (data.has("items")) {
			for (Map.Entry<String, JsonElement> e : data.getAsJsonObject("items").entrySet()) {
				JsonObject item = e.getValue().getAsJsonObject();
				if (item.has("hidden") && item.get("hidden").getAsBoolean()) continue;
				long amount = item.has("totalAmount") ? item.get("totalAmount").getAsLong() : 0;
				if (amount > 0) s.items.put(e.getKey(), (int) Math.min(Integer.MAX_VALUE, amount));
				long times = item.has("timesGained") ? item.get("timesGained").getAsLong() : 0;
				if (amount > 0 && times > 0) s.drops.put(e.getKey(), (int) Math.min(Integer.MAX_VALUE, times));
			}
		}
		// the time: SkyHanni keeps it as milliseconds in "sessionUptimeInternal" (the largest one is the total)
		if (data.has("sessionUptimeInternal")) s.activeMs = longestTime(data.get("sessionUptimeInternal"));
		return s;
	}

	private static long longestTime(JsonElement e) {
		long best = 0;
		if (e.isJsonPrimitive()) {
			try {
				return Long.parseLong(e.getAsString());
			} catch (NumberFormatException _) {
				return 0;
			}
		}
		if (e.isJsonArray()) {
			for (JsonElement x : e.getAsJsonArray()) best = Math.max(best, longestTime(x));
		} else if (e.isJsonObject()) {
			for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) best = Math.max(best, longestTime(x.getValue()));
		}
		return best;
	}

	private static boolean wasStretch;
	private static final Map<String, Integer> SUMMED = new HashMap<>();

	private static void summary() {
		if (current == null || !VoidSettings.get().slayerSummary) return;
		Session s = SESSIONS.get(current);
		if (s == null || s.bosses <= SUMMED.getOrDefault(current, 0)) return;
		SUMMED.put(current, s.bosses);
		double profit = total(s) - s.spawnCost;
		double hours = s.activeMs / 3_600_000.0;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		Component dot = Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY);
		// line 1: ◆ Demon » Slayer session  Sven Packmaster V / line 2: Bosses 2 · Profit +234.5k · 10.2M/h · 1m 22s
		var msg = de.hysky.skyblocker.utils.Constants.PREFIX.get()
				.append(Component.literal("Slayer session ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(s.boss + " " + s.tier).withColor(0xCECBF6))
				.append(Component.literal("\n  Bosses ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(String.valueOf(s.bosses)).withStyle(ChatFormatting.WHITE))
				.append(dot)
				.append(Component.literal("Profit ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal((profit >= 0 ? "+" : "-") + DemonValuePanel.coins(Math.abs(profit))).withStyle(profit >= 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
		if (hours >= 1 / 60.0) msg.append(dot).append(Component.literal(DemonValuePanel.coins(profit / hours) + "/h").withStyle(ChatFormatting.GOLD));
		msg.append(dot).append(Component.literal(SlayerProfitWidget.time(s.activeMs)).withStyle(ChatFormatting.GRAY));
		mc.player.sendSystemMessage(msg);
	}

	/** How often this item dropped, counted from {@link Session#dropsFrom}, and in how many bosses. */
	public static int[] dropCount(Session s, String neuId) {
		return new int[]{s.drops.getOrDefault(neuId, 0), Math.max(0, s.bosses - s.dropsFrom)};
	}

	/** True when nothing was tracked for 60 s (standing around): the time and coins per hour stop. */
	public static boolean paused() {
		return System.currentTimeMillis() - lastTracked > AFK_MS;
	}

	/** − / + in the inventory: corrects a drop by one, in the session and the saved total. */
	public static void adjust(String neuId, int by) {
		each(x -> {
			int n = x.items.getOrDefault(neuId, 0) + by;
			int d = x.drops.getOrDefault(neuId, 0) + by;
			if (n <= 0) x.items.remove(neuId);
			else x.items.put(neuId, n);
			if (d <= 0 || n <= 0) x.drops.remove(neuId);
			else x.drops.put(neuId, d);
		});
	}

	/** Clears this session (Settings button and /demon slayerprofit reset). */
	public static void resetSession() {
		SESSIONS.clear();
		SUMMED.clear();
	}

	private static void say(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.sendSystemMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get().append(Component.literal(text).withStyle(ChatFormatting.GRAY)));
	}

	private static void load() {
		try {
			if (!Files.exists(FILE)) return;
			JsonObject root = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, Map<String, Session>> read = new HashMap<>();
			for (Map.Entry<String, JsonElement> p : root.getAsJsonObject("profiles").entrySet()) {
				Map<String, Session> bosses = new LinkedHashMap<>();
				for (Map.Entry<String, JsonElement> b : p.getValue().getAsJsonObject().entrySet()) {
					Session s = GSON.fromJson(b.getValue(), Session.class);
					if (s != null && s.boss != null && s.tier != null) {
						if (s.items == null) s.items = new LinkedHashMap<>();
						if (s.drops == null) s.drops = new LinkedHashMap<>();
						// saved before drops were counted: count the rate only from now on
						boolean old = false;
						for (Map.Entry<String, Integer> it : s.items.entrySet()) {
							if (!MOB_COINS.equals(it.getKey()) && it.getValue() > 0 && s.drops.getOrDefault(it.getKey(), 0) <= 0) old = true;
						}
						if (old && s.dropsFrom == 0) {
							s.drops.clear();
							s.dropsFrom = s.bosses;
						}
						bosses.put(b.getKey(), s);
					}
				}
				read.put(p.getKey(), bosses);
			}
			totals = read;
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not read demon_slayer_profit.json, the saved totals start empty", e);
		}
	}

	/** Writes the totals in the background (only when something changed). */
	private static void save() {
		if (!dirty) return;
		dirty = false;
		savedAt = System.currentTimeMillis();
		JsonObject root = new JsonObject();
		root.add("profiles", GSON.toJsonTree(totals));
		String json = GSON.toJson(root);
		// one writer thread, so the saves land in order
		SAVER.execute(() -> {
			try {
				Files.createDirectories(FILE.getParent());
				Path tmp = FILE.resolveSibling("demon_slayer_profit.json.tmp");
				Files.writeString(tmp, json, StandardCharsets.UTF_8);
				Files.move(tmp, FILE, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not save demon_slayer_profit.json", e);
			}
		});
	}

	/** Runs the change on the session and on the saved total of the current boss tier. */
	private static void each(Consumer<Session> change) {
		if (current == null) return;
		Session s = SESSIONS.get(current);
		if (s != null) change.accept(s);
		Session t = total();
		if (t != null) {
			change.accept(t);
			dirty = true;
		}
	}

	private static @Nullable Session total() {
		String profile = Utils.getProfileId();
		if (current == null || currentBoss == null || profile == null || profile.isEmpty()) return null;
		Session s = SESSIONS.get(current);
		String tier = s != null ? s.tier : "";
		return totals.computeIfAbsent(profile, _ -> new LinkedHashMap<>()).computeIfAbsent(current, _ -> new Session(currentBoss, tier));
	}

	/** True when "Total" is shown instead of "Session". */
	public static boolean showingTotal() {
		return VoidSettings.get().slayerProfitTotal;
	}

	public static void toggleTotal() {
		VoidSettings.get().slayerProfitTotal = !VoidSettings.get().slayerProfitTotal;
		VoidSettings.save();
	}

	/** You are in the area of the slayer you are doing (Ruins for Sven, Void Sepulture for Voidgloom, ...). */
	public static boolean inArea() {
		return inArea;
	}

	@SuppressWarnings("deprecation")
	private static boolean checkArea() {
		String area = Utils.getIslandArea().replaceFirst("^[^\\p{L}]+", "").strip();
		return currentBoss != null && currentBoss.equals(AREAS.get(area));
	}

	private static void loadAllowed() {
		try (Reader r = Minecraft.getInstance().getResourceManager() == null ? null
				: Minecraft.getInstance().getResourceManager().openAsReader(SkyblockerMod.id("demon/slayer_profit_items.json"))) {
			if (r == null) return;
			JsonObject slayers = JsonParser.parseReader(r).getAsJsonObject().getAsJsonObject("slayers");
			for (Map.Entry<String, JsonElement> e : slayers.entrySet()) {
				Set<String> ids = new HashSet<>();
				for (JsonElement id : e.getValue().getAsJsonArray()) ids.add(id.getAsString());
				ALLOWED.put(e.getKey(), ids);
			}
		} catch (Exception _) {
			// loaded again on first use
		}
	}

	/** The session or the saved total (see {@link #showingTotal()}) of the boss you are doing now, for the HUD. */
	public static @Nullable Session shown() {
		if (current == null) return null;
		return showingTotal() ? total() : SESSIONS.get(current);
	}

	/** Show the HUD in the area of your slayer, like SkyHanni. */
	public static boolean active() {
		return inArea && current != null;
	}

	private static void tick(Minecraft mc) {
		if (!Utils.isOnSkyblock() || mc.player == null) return;
		long now = System.currentTimeMillis();
		SlayerManager.SlayerQuest quest = SlayerManager.getSlayerQuest();
		// like SkyHanni: a quest is on the scoreboard (also right after the boss died, when the loot comes)
		boolean inQuest = quest != null && quest.slayerType != null;
		if (quest != null && quest.slayerType != null && quest.slayerTier != null) {
			currentBoss = quest.slayerType.bossName;
			current = currentBoss + " " + quest.slayerTier.name;
			SESSIONS.computeIfAbsent(current, _ -> new Session(currentBoss, quest.slayerTier.name));
		}
		if (++areaTicks >= 10) {
			areaTicks = 0;
			inArea = checkArea();
		}
		boolean counting = inQuest && inArea;
		// a short summary in chat when you leave the slayer area or stop (pause), if bosses were done since the last one
		boolean stretch = inArea && !paused();
		if (wasStretch && !stretch) summary();
		wasStretch = stretch;
		if (counting && !paused()) each(s -> s.activeMs += 50);

		// spawn cost: the purse drop a moment after "SLAYER QUEST STARTED!"
		if (costTicks >= 0 && --costTicks < 0) {
			double paid = purseBefore - Utils.getPurse();
			if (paid > 0 && paid <= 350_000) each(s -> s.spawnCost += paid);
			purseBefore = -1;
		}
		if (costTicks < 0) purseBefore = Utils.getPurse();

		// world change: the inventory is sent again, nothing of that is a drop
		if (mc.level != lastLevel) {
			lastLevel = mc.level;
			ignoreUntil = Math.max(ignoreUntil, now + 3000);
		}
		// a menu was open (chest, sacks, Bazaar, ...): what came out of it is not a drop
		Screen screen = mc.gui.screen();
		if (screen != lastScreen) sackScreen = screen != null && screen.getTitle().getString().contains("Sack");
		if (sackScreen) sackMenuUntil = now + 10_000;
		if (screen == null && lastScreen != null) {
			ignoreUntil = Math.max(ignoreUntil, now + 750);
			screenClosedAt = now;
		}
		lastScreen = screen;

		// mob kill coins: purse goes up with no menu open (SkyHanni's rule; not 1 coin = Talisman, not 100k+)
		double purse = Utils.getPurse();
		if (lastPurse >= 0 && purse > lastPurse && counting && screen == null && now - screenClosedAt > 2000 && VoidSettings.get().slayerProfitMobCoins) {
			double gain = purse - lastPurse;
			if (gain != 1 && gain < 100_000) {
				each(x -> x.items.merge(MOB_COINS, (int) Math.round(gain), Integer::sum));
				lastTracked = now;
			}
		}
		lastPurse = purse;

		// the inventory is only read again when a slot changed (cheap check first)
		if (!inventoryChanged(mc) && lastInventory != null) {
			if (dirty && now - savedAt > 300_000) save();
			return;
		}
		Map<String, Integer> inv = inventory(mc);
		if (screen == null && lastInventory != null) {
			for (Map.Entry<String, Integer> e : inv.entrySet()) {
				int more = e.getValue() - lastInventory.getOrDefault(e.getKey(), 0);
				if (more <= 0) continue;
				// like SkyHanni: every new item counts (Hypixel moves shards on to the Hunting Box right away - that must not
				// block the next drop of the same item)
				if (counting && now >= ignoreUntil) add(e.getKey(), more);
			}
		}
		lastInventory = inv;
		if (dirty && now - savedAt > 300_000) save();
	}

	private static boolean inventoryChanged(Minecraft mc) {
		var inv = mc.player.getInventory();
		boolean changed = false;
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getItem(i);
			if (st != SLOTS[i] || st.getCount() != COUNTS[i]) {
				SLOTS[i] = st;
				COUNTS[i] = st.getCount();
				changed = true;
			}
		}
		return changed;
	}

	private static Map<String, Integer> inventory(Minecraft mc) {
		Map<String, Integer> counts = new HashMap<>();
		if (mc.player == null) return counts;
		var inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getItem(i);
			if (st.isEmpty()) continue;
			String id = st.getNeuName();
			if (id == null || id.isEmpty()) continue;
			counts.merge(id, st.getCount(), Integer::sum);
		}
		return counts;
	}

	private static void onChat(Component message) {
		String text = ChatFormatting.stripFormatting(message.getString());
		if (text == null) return;
		// "You Supercrafted Golden Tooth x2!" - like SkyHanni, that item is not counted from the sacks for 30 s
		Matcher crafted = SUPERCRAFT.matcher(text.trim());
		if (crafted.find()) {
			SUPERCRAFTED.put(crafted.group(1).trim().toLowerCase(java.util.Locale.ROOT), System.currentTimeMillis() + 30_000);
			return;
		}
		if (SACK_TO_INVENTORY.matcher(text.trim()).find()) {
			ignoreUntil = Math.max(ignoreUntil, System.currentTimeMillis() + 1500);
			return;
		}
		switch (text.trim()) {
			case "SLAYER QUEST STARTED!" -> {
				costTicks = 40;
				lastTracked = System.currentTimeMillis();
				return;
			}
			case "SLAYER QUEST COMPLETE!" -> {
				each(x -> x.bosses++);
				lastTracked = System.currentTimeMillis();
				save();
				return;
			}
			default -> { }
		}
		Matcher bank = AUTO_SLAYER_BANK.matcher(text);
		if (bank.find()) {
			double paid = number(bank.group(1));
			each(x -> x.spawnCost += paid);
			return;
		}
		// "[Sacks] +12 items" - the items are in the hover text
		// not while a sack menu is open or just closed (taking out / putting in by hand), like SkyHanni
		if (text.startsWith("[Sacks]") && SlayerManager.isInSlayerQuest() && inArea && System.currentTimeMillis() >= sackMenuUntil
				&& !message.getSiblings().isEmpty()) {
			HoverEvent hover = message.getSiblings().getFirst().getStyle().getHoverEvent();
			if (!(hover instanceof HoverEvent.ShowText show)) return;
			Matcher m = SACK_CHANGE.matcher(ChatFormatting.stripFormatting(show.value().getString()));
			long now = System.currentTimeMillis();
			SUPERCRAFTED.values().removeIf(until -> until < now);
			while (m.find()) {
				if (!m.group(1).equals("+")) continue;
				// like SkyHanni: an item you supercrafted in the last 30 s is not a drop
				if (SUPERCRAFTED.containsKey(m.group(3).trim().toLowerCase(java.util.Locale.ROOT))) continue;
				String id = NEURepoManager.getItemByName(m.group(3)).stream().filter(java.util.Objects::nonNull)
						.map(io.github.moulberry.repo.data.NEUItem::getSkyblockItemId).findFirst().orElse(null);
				if (id != null) add(id, (int) number(m.group(2)));
			}
		}
	}

	private static void add(String neuId, int amount) {
		if (amount <= 0 || currentBoss == null) return;
		if (ALLOWED.isEmpty()) loadAllowed();
		Set<String> allowed = ALLOWED.get(currentBoss);
		if (allowed == null || !allowed.contains(neuId)) return;
		each(x -> {
			x.items.merge(neuId, amount, Integer::sum);
			x.drops.merge(neuId, 1, Integer::sum);
		});
		lastTracked = System.currentTimeMillis();
	}

	/** Bazaar sell price or lowest BIN of one item, refreshed once a minute. */
	public static double price(String neuId) {
		if (System.currentTimeMillis() - pricesAt > 60_000) {
			PRICES.clear();
			pricesAt = System.currentTimeMillis();
		}
		if (MOB_COINS.equals(neuId)) return 1;
		return PRICES.computeIfAbsent(neuId, id -> {
			FlexibleItemStack stack = ItemRepository.filesImported() ? ItemRepository.getItemStack(id) : null;
			// Bazaar "instant buy" (= sell offer) like SkyHanni's default, else lowest BIN
			OptionalDouble p = stack == null ? OptionalDouble.empty() : ItemUtils.getItemPrice(stack.getStackOrThrow().getSkyblockApiId(), true);
			// while Skyblocker reloads its price lists an item has no price for a moment: keep the last one instead of 0,
			// so the profit doesn't jump down for a minute
			if (p.isPresent() && p.getAsDouble() > 0) {
				LAST_PRICES.put(id, p.getAsDouble());
				return p.getAsDouble();
			}
			return LAST_PRICES.getOrDefault(id, 0d);
		});
	}

	/** Display name of an item (from the item repo), or the id. */
	public static String name(String neuId) {
		if (MOB_COINS.equals(neuId)) return "Mob kill coins";
		String known = NAMES.get(neuId);
		if (known != null) return known;
		FlexibleItemStack stack = ItemRepository.filesImported() ? ItemRepository.getItemStack(neuId) : null;
		if (stack == null) return neuId;
		String n = ChatFormatting.stripFormatting(stack.getStackOrThrow().getHoverName().getString());
		n = readable(neuId, n);
		NAMES.put(neuId, n);
		return n;
	}

	private static final String[] ROMAN = {"0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
	private static final String[] RARITY = {"Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic"};

	/**
	 * Like SkyHanni: books show their enchantment ("Critical VI" instead of "Enchanted Book"), pets their rarity
	 * ("Enderman (Legendary)" instead of "[Lvl {LVL}] Enderman").
	 */
	static String readable(String neuId, String repoName) {
		int cut = neuId.lastIndexOf(';');
		if (cut < 0) return repoName;
		int level;
		try {
			level = Integer.parseInt(neuId.substring(cut + 1));
		} catch (NumberFormatException _) {
			return repoName;
		}
		if (repoName.contains("{LVL}")) {
			String pet = repoName.replace("[Lvl {LVL}]", "").strip();
			return level >= 0 && level < RARITY.length ? pet + " (" + RARITY[level] + ")" : pet;
		}
		if (!repoName.equalsIgnoreCase("Enchanted Book")) return repoName;
		String base = neuId.substring(0, cut);
		if (base.equals("ULTIMATE_REITERATE")) base = "DUPLEX";
		if (base.startsWith("ULTIMATE_")) base = base.substring(9);
		StringBuilder sb = new StringBuilder();
		for (String w : base.toLowerCase(Locale.ROOT).split("_")) {
			if (w.isEmpty()) continue;
			if (!sb.isEmpty()) sb.append(' ');
			// "Bane of Arthropods", like in game
			if (!sb.isEmpty() && (w.equals("of") || w.equals("the"))) sb.append(w);
			else sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		String lvl = level >= 0 && level < ROMAN.length ? ROMAN[level] : String.valueOf(level);
		return sb + " " + lvl;
	}

	public static double total(Session s) {
		double sum = 0;
		for (Map.Entry<String, Integer> e : s.items.entrySet()) sum += price(e.getKey()) * e.getValue();
		return sum;
	}

	private static double number(String s) {
		String t = s.replace(",", "").toLowerCase(Locale.ROOT);
		double mul = t.endsWith("k") ? 1e3 : t.endsWith("m") ? 1e6 : 1;
		if (mul != 1) t = t.substring(0, t.length() - 1);
		try {
			return Double.parseDouble(t) * mul;
		} catch (NumberFormatException _) {
			return 0;
		}
	}
}
