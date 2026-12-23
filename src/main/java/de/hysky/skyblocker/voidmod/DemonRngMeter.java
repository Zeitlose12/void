package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.slayers.SlayerManager;
import de.hysky.skyblocker.skyblock.slayers.SlayerType;
import de.hysky.skyblocker.utils.Area;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.Location;
import de.hysky.skyblocker.utils.Utils;

/**
 * RNG Meters on the HUD: Slayer, Catacombs (F1–M7), Crystal Nucleus and Frozen Corpse. Shows the selected drop, how
 * much is stored, how much it needs and about how many bosses/runs that still is. Read only from what Hypixel shows
 * you: the RNG Meter menus (the SELECTED drop's "…: 31,200/50,000") and the chat line "RNG Meter - 31,200 Stored …".
 * What one boss/run gives is learned from the difference between two (so boosts count). Nothing is sent or clicked.
 */
public final class DemonRngMeter {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Gson GSON = new Gson();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_rng.json");
	private static final Pattern STORED = Pattern.compile("RNG Meter\\s*[-–—:]\\s*([\\d,]+)\\s*Stored");
	/** Hypixel's line when a slayer boss is done. */
	private static final Pattern QUEST_COMPLETE = Pattern.compile("SLAYER QUEST COMPLETE!");
	/** Runs before other mods' chat listeners, so a mod that hides the RNG Meter line can't hide it from Demon. */
	private static final net.minecraft.resources.Identifier EARLY = net.minecraft.resources.Identifier.fromNamespaceAndPath("skyblocker", "demon_rng_early");
	/** A finished slayer boss whose "RNG Meter - … Stored XP" line hasn't come yet. */
	private static @Nullable String pendingKey;
	private static int pendingTier;
	private static long pendingAt;
	/** When the last "RNG Meter - … Stored" line came (it can also come before "SLAYER QUEST COMPLETE!"). */
	private static long storedAt;
	private static final Pattern SET = Pattern.compile("You set your (.+?) RNG Meter to drop (.+?)!");
	/** "Slayer XP: 0/49,308" or the bar line "▬▬▬▬ 16,426/231.6k" in the lore. */
	private static final Pattern PROGRESS = Pattern.compile("([\\d,.]+[kKmM]?)\\s*/\\s*([\\d,.]+[kKmM]?)\\s*$");
	/** "(F7)" / "(M7)" in a title or the scoreboard. */
	private static final Pattern FLOOR = Pattern.compile("\\(([FM])([1-7])\\)");
	private static final Pattern SCOREBOARD_FLOOR = Pattern.compile("The Catacombs \\(([FM])([1-7])\\)");
	/** "Floor VII", "Master Mode Floor III" … */
	private static final Pattern FLOOR_WORDS = Pattern.compile("floor (vii|vi|v|iv|iii|ii|i|[1-7])\\b");
	/** How long "RNG item dropped!" stays on the HUD. */
	private static final long DROPPED_MS = 60_000;
	public static final String NUCLEUS = "NUCLEUS";
	public static final String CORPSE = "CORPSE";
	/** All Catacombs floors, in the order of the settings. */
	public static final String[] FLOORS = {"F1", "F2", "F3", "F4", "F5", "F6", "F7", "M1", "M2", "M3", "M4", "M5", "M6", "M7"};

	private static final FlexibleItemStack DUNGEON_ICON = new FlexibleItemStack(Items.WITHER_SKELETON_SKULL);
	private static final FlexibleItemStack NUCLEUS_ICON = new FlexibleItemStack(Items.AMETHYST_CLUSTER);
	private static final FlexibleItemStack CORPSE_ICON = new FlexibleItemStack(Items.PACKED_ICE);

	/** One meter (a slayer, a floor, the nucleus or the corpses). */
	static final class Meter {
		/** Selected drop ("" = none selected, "?" = changed, open the menu once). */
		String item = "?";
		long goal = -1;
		long stored = -1;
		long gain = -1;
		int gainTier = -1;
		long droppedAt;
		/** True when {@link #stored} is Hypixel's exact chat number (the menu rounds: "2.1M"); only then can a boss's gain be learned. */
		boolean exact;
	}

	private static final class Data {
		String account = "";
		Map<String, Meter> meters = new HashMap<>();
		/** The last slayer of tier III or higher you did (for "Always" and the time after a boss). */
		String shownType = "";
		int shownTier = -1;
		/** The last Catacombs floor you played (for "Always"). */
		String lastFloor = "";
		/** 1 = gains learned from a rounded menu number were thrown away once (Demon 88). */
		int gainFix;
	}

	/** When a tier III+ quest was last running (the widget stays a while after the boss). */
	private static long activeAt;
	/** When you were last in a dungeon (the meter's chat line can come right as the run ends). */
	private static long dungeonAt;
	/** Slayer or dungeon last: which one "Always" shows when both are set to always. */
	private static boolean dungeonLast;

	private static Data data = new Data();
	/** The slayer you last did a quest for (the quest is already over when the chat line comes). */
	private static @Nullable SlayerType lastType;
	private static int lastTier = -1;
	private static int ticks;
	/** Changes whenever something new is known, so the HUD widget only rebuilds then. */
	private static int version;
	/** What the HUD shows, worked out once a second (or when something changed), not every frame. */
	private static @Nullable Shown cached;
	private static int cachedFor = -1;
	/** The floor you are in now ("" outside of the Catacombs). */
	private static String floor = "";

	private DemonRngMeter() {}

	@Init
	public static void init() {
		load();
		ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(EARLY, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ClientReceiveMessageEvents.ALLOW_GAME.register(EARLY, (message, overlay) -> {
			if (!overlay && Utils.isOnSkyblock()) onChat(message.getString().strip());
			return true;
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick(mc));
	}

	static int version() {
		return version;
	}

	private static void tick(Minecraft mc) {
		if (!Utils.isOnSkyblock()) {
			cached = null;
			floor = "";
			return;
		}
		SlayerManager.SlayerQuest q = SlayerManager.getSlayerQuest();
		if (q != null) {
			lastType = q.slayerType;
			lastTier = q.slayerTier.ordinal();
		}
		// twice a second is plenty for the menus, once a second for the HUD
		if (++ticks % 10 != 0) return;
		addPendingBoss();
		readFloor();
		if (ticks % 20 == 0 || cachedFor != version) refresh();
		if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
			String title = screen.getTitle().getString();
			// "Slayer RNG Meter" menus, "(2/2) Catacombs (M7) …", "Crystal Nucleus …", "Frozen Corpses RNG Meter"
			if (title.contains("RNG Meter") || title.contains("Catacombs") || title.contains("Crystal Nucleus") || title.contains("Frozen Corpse")) {
				readMenu(screen, title);
			}
		}
	}

	/**
	 * A boss is done but Hypixel's "RNG Meter - … Stored XP" line didn't come (or another mod hid it): the meter
	 * still goes up by that tier's XP (T3 100, T4 500, T5 1,500), so the bosses left count down.
	 */
	private static void addPendingBoss() {
		if (pendingKey == null || System.currentTimeMillis() - pendingAt < 3000) return;
		String key = pendingKey;
		pendingKey = null;
		Meter m = data.meters.get(key);
		if (m == null || m.stored < 0 || m.goal <= 0) return;
		long xp = m.gain > 0 && m.gainTier == pendingTier ? m.gain : base(SlayerType.valueOf(key), pendingTier);
		if (xp <= 0) return;
		m.stored = Math.min(m.goal, m.stored + xp);
		m.exact = false; // a guess: the next chat number mustn't teach a gain from it
		version++;
		save();
	}

	private static long base(SlayerType type, int tier) {
		return tier >= 0 && tier < type.xpPerTier.length ? type.xpPerTier[tier] : -1;
	}

	/** The floor from the scoreboard ("The Catacombs (M7)"). */
	private static void readFloor() {
		if (!Utils.isInDungeons()) {
			floor = "";
			return;
		}
		dungeonAt = System.currentTimeMillis();
		for (String line : Utils.STRING_SCOREBOARD) {
			Matcher m = SCOREBOARD_FLOOR.matcher(line);
			if (m.find()) {
				String f = m.group(1) + m.group(2);
				if (!f.equals(floor)) {
					floor = f;
					data.lastFloor = f;
					dungeonLast = true;
					save();
				}
				return;
			}
		}
	}

	/**
	 * Reads an RNG Meter menu. Catacombs, Crystal Nucleus and Frozen Corpses have an info item named
	 * "Catacombs (M7) RNG Meter" with "Selected Drop" / the drop's name / a bar line "16,426/231.6k". Maddox's slayer
	 * menu marks the drop with "SELECTED" and "Slayer XP: 0/49,308". Both are understood.
	 */
	private static void readMenu(AbstractContainerScreen<?> screen, String title) {
		checkAccount();
		int slots = Math.min(54, screen.getMenu().slots.size());
		boolean found = false;
		// 1. the info item ("… RNG Meter" with "Selected Drop")
		for (int i = 0; i < slots; i++) {
			ItemStack st = screen.getMenu().getSlot(i).getItem();
			if (st.isEmpty()) continue;
			String name = st.getHoverName().getString().trim();
			if (!name.endsWith("RNG Meter")) continue;
			String key = keyFromName(name);
			if (key == null) continue;
			List<Component> lore = st.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
			String selected = null;
			long[] progress = null;
			for (int l = 0; l < lore.size(); l++) {
				String s = lore.get(l).getString().trim();
				if (s.equals("Selected Drop") && l + 1 < lore.size()) selected = lore.get(l + 1).getString().trim();
				if (s.contains("don't have an RNG drop selected") || s.contains("No drop selected")) selected = "";
				Matcher x = PROGRESS.matcher(s);
				if (x.find()) progress = new long[]{number(x.group(1)), number(x.group(2))};
			}
			if (selected == null && progress == null) continue;
			update(key, selected, progress);
			found = true;
		}
		if (found) return;
		// 2. Maddox's slayer menu: the drop marked SELECTED
		String key = keyFromName(title);
		if (key == null) return;
		String selected = "";
		long[] progress = null;
		for (int i = 0; i < slots; i++) {
			ItemStack st = screen.getMenu().getSlot(i).getItem();
			if (st.isEmpty()) continue;
			boolean isSelected = false;
			long[] p = null;
			for (Component line : st.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
				String s = line.getString().trim();
				if (s.contains("SELECTED")) isSelected = true;
				Matcher x = PROGRESS.matcher(s);
				if (x.find()) p = new long[]{number(x.group(1)), number(x.group(2))};
			}
			if (isSelected) {
				selected = DropCard.displayName(st);
				progress = p;
				break;
			}
		}
		update(key, selected, progress);
	}

	private static void update(String key, @Nullable String selected, long @Nullable [] progress) {
		Meter m = meter(key);
		// a floor's meter you looked at counts as "your floor" for Always (also without having played it with Demon)
		if (!isSlayer(key) && !key.equals(NUCLEUS) && !key.equals(CORPSE) && (data.lastFloor == null || data.lastFloor.isEmpty()
				|| !floorOn(VoidSettings.get(), data.lastFloor))) {
			data.lastFloor = key;
		}
		boolean changed = false;
		if (selected != null && !selected.equals(m.item)) {
			m.item = selected;
			changed = true;
		}
		if (progress != null && progress[1] > 0) {
			changed |= m.stored != progress[0] || m.goal != progress[1];
			// the menu rounds ("2.1M"): never learn a boss's gain from it
			if (m.stored != progress[0]) m.exact = false;
			m.stored = progress[0];
			m.goal = progress[1];
		}
		if (changed) {
			version++;
			save();
		}
	}

	private static void onChat(String msg) {
		if (QUEST_COMPLETE.matcher(msg).find() && lastType != null && lastTier >= 2 && System.currentTimeMillis() - storedAt > 3000) {
			// the meter line normally follows right away; if it doesn't, Demon adds the boss's XP itself (tick)
			pendingKey = lastType.name();
			pendingTier = lastTier;
			pendingAt = System.currentTimeMillis();
		}
		Matcher stored = STORED.matcher(msg);
		if (stored.find()) {
			pendingKey = null;
			storedAt = System.currentTimeMillis();
			String key = context();
			if (key == null) return;
			checkAccount();
			Meter m = meter(key);
			long now = number(stored.group(1));
			int tier = isSlayer(key) ? lastTier : 0;
			if (m.stored >= 0) {
				if (now > m.stored && m.exact) {
					// learned: what one boss/run gives (with all your boosts)
					m.gain = now - m.stored;
					m.gainTier = tier;
				} else if (now < m.stored) {
					m.droppedAt = System.currentTimeMillis();
				}
			}
			m.stored = now;
			m.exact = true;
			version++;
			save();
			return;
		}
		Matcher set = SET.matcher(msg);
		if (set.find()) {
			String key = keyFromName(set.group(1));
			if (key == null) return;
			Meter m = meter(key);
			// the new drop needs a different amount: the RNG Meter menu tells it
			m.item = "?";
			m.goal = -1;
			version++;
			save();
		}
	}

	/** Which meter a "RNG Meter - … Stored" line belongs to: where you are / what you just did. */
	private static @Nullable String context() {
		long now = System.currentTimeMillis();
		if (SlayerManager.isInSlayerQuest() || lastType != null && now - activeAt < 20_000) {
			if (lastType != null) return lastType.name();
		}
		if (!floor.isEmpty()) return floor;
		if (now - dungeonAt < 20_000 && !data.lastFloor.isEmpty()) return data.lastFloor;
		if (Utils.isInCrystalHollows()) return NUCLEUS;
		if (inMineshaft()) return CORPSE;
		return lastType != null ? lastType.name() : null;
	}

	private static boolean inMineshaft() {
		return Utils.getLocation() == Location.GLACITE_MINESHAFTS || Utils.getArea() == Area.DwarvenMines.GLACITE_MINESHAFTS;
	}

	/** The Catacombs floor you are in ("M7"), "" outside of a dungeon. */
	public static String currentFloor() {
		return floor;
	}

	/** With a dye selected its meter makes it up to 3x as likely (like DyeAddons counts it); 1 when it isn't selected. */
	static double dyeBoost(String slayer, String dyeId) {
		Meter m = data.meters.get(slayer);
		if (m == null || m.item == null || m.goal <= 0 || m.stored <= 0) return 1;
		DemonDyes.Dye dye = DemonDyes.byName(m.item);
		return dye == null || !dye.id().equals(dyeId) ? 1 : 1 + Math.min(2, 2.0 * m.stored / m.goal);
	}

	/** What the HUD shows now; null when nothing should show. */
	static @Nullable Shown shown() {
		return cached;
	}

	/** The meter on the HUD, else the one of the slayer you did last (even when the HUD hides it by now). */
	static @Nullable Shown latest() {
		if (cached != null) return cached;
		return data.shownType == null || data.shownType.isEmpty() ? null : lastSlayer();
	}

	private static void refresh() {
		cachedFor = version;
		Shown next = compute();
		if (!Objects.equals(next, cached)) {
			cached = next;
			version++;
			cachedFor = version;
		}
	}

	private static @Nullable Shown compute() {
		VoidSettings.Data d = VoidSettings.get();
		long now = System.currentTimeMillis();
		// 1. in the Catacombs: the meter of this floor
		if (!floor.isEmpty()) {
			return d.rngDungeon && floorOn(d, floor) ? build(floor, 0) : null;
		}
		// 2. a slayer quest of tier III or higher
		SlayerManager.SlayerQuest q = SlayerManager.getSlayerQuest();
		if (d.rngMeter && q != null && SlayerManager.isInSlayerQuest() && q.slayerTier.ordinal() >= 2) {
			activeAt = now;
			dungeonLast = false;
			if (!q.slayerType.name().equals(data.shownType) || q.slayerTier.ordinal() != data.shownTier) {
				data.shownType = q.slayerType.name();
				data.shownTier = q.slayerTier.ordinal();
				save();
			}
			return build(q.slayerType.name(), q.slayerTier.ordinal());
		}
		// 3. mining: only where they fill
		if (d.rngNucleus && Utils.isInCrystalHollows()) return build(NUCLEUS, 0);
		if (d.rngCorpse && inMineshaft()) return build(CORPSE, 0);
		// 4. between two bosses / always
		boolean slayerOk = d.rngMeter && data.shownType != null && !data.shownType.isEmpty();
		boolean recent = now - activeAt < Math.max(30, d.rngLinger) * 1000L;
		Shown slayer = slayerOk && (recent || d.rngAlways) ? lastSlayer() : null;
		String alwaysFloor = alwaysFloor(d);
		Shown dungeon = d.rngDungeon && d.rngDungeonAlways && alwaysFloor != null ? build(alwaysFloor, 0) : null;
		if (slayer != null && recent) return slayer;
		if (dungeon != null && (dungeonLast || slayer == null)) return dungeon;
		return slayer;
	}

	/** For "Always": the last floor you played or looked at, else a selected floor Demon knows a meter for. */
	private static @Nullable String alwaysFloor(VoidSettings.Data d) {
		if (data.lastFloor != null && !data.lastFloor.isEmpty() && floorOn(d, data.lastFloor)) return data.lastFloor;
		for (String f : FLOORS) {
			Meter m = data.meters.get(f);
			if (floorOn(d, f) && m != null && !m.item.equals("?")) return f;
		}
		return null;
	}

	private static @Nullable Shown lastSlayer() {
		try {
			return build(SlayerType.valueOf(data.shownType).name(), data.shownTier);
		} catch (IllegalArgumentException _) {
			return null;
		}
	}

	private static boolean floorOn(VoidSettings.Data d, String f) {
		return d.rngFloors != null && d.rngFloors.contains(f);
	}

	static boolean isSlayer(String key) {
		for (SlayerType t : SlayerType.values()) {
			if (t.name().equals(key)) return true;
		}
		return false;
	}

	/** Headline, icon and unit of a meter. */
	private static Shown build(String key, int tier) {
		Meter m = data.meters.get(key);
		FlexibleItemStack icon;
		String head;
		String unit;
		long base;
		String what;
		if (isSlayer(key)) {
			SlayerType type = SlayerType.valueOf(key);
			icon = type.dropIcon;
			head = type.bossName + " T" + (tier + 1);
			unit = "XP";
			base = tier >= 0 && tier < type.xpPerTier.length ? type.xpPerTier[tier] : -1;
			what = "boss";
		} else if (key.equals(NUCLEUS)) {
			icon = NUCLEUS_ICON;
			head = "Crystal Nucleus";
			unit = "XP";
			base = 1000;
			what = "run";
		} else if (key.equals(CORPSE)) {
			icon = CORPSE_ICON;
			head = "Frozen Corpse";
			unit = "XP";
			// Lapis 500, Umber/Tungsten 2,500, Vanguard 25,000 XP: until learned, an Umber/Tungsten corpse
			base = 2500;
			what = "corpse";
		} else {
			icon = DUNGEON_ICON;
			head = "Catacombs " + key;
			unit = "Score";
			// every S+ run adds its score: about 300 until your real gain is learned
			base = 300;
			what = "run";
		}
		String menu = isSlayer(key) ? "Open Maddox's RNG Meter once" : "Open the RNG Meter menu once";
		if (m == null || m.item.equals("?")) return new Shown(icon, head, menu, null, null, -1, 0xFFFF55);
		if (System.currentTimeMillis() - m.droppedAt < DROPPED_MS) return new Shown(icon, head, "RNG item dropped! Meter reset", null, null, -1, 0x55FF55);
		if (m.item.isEmpty()) return new Shown(icon, head, "No RNG drop selected", null, null, -1, 0xFF5555);
		if (m.goal <= 0 || m.stored < 0) return new Shown(icon, head, m.item, menu, null, -1, 0xFFAA00);
		float pct = Math.min(100f, m.stored * 100f / m.goal);
		boolean learned = m.gain > 0 && (!isSlayer(key) || m.gainTier == tier);
		long gain = learned ? m.gain : base;
		// a slayer tier always gives the same RNG XP (T3 100, T4 500, T5 1,500): exact, no "~"
		boolean exact = learned || isSlayer(key) && base > 0;
		String left;
		if (m.stored >= m.goal) {
			left = "next " + what + ": guaranteed!";
		} else if (gain > 0) {
			long n = (m.goal - m.stored + gain - 1) / gain;
			left = (exact ? "" : "~") + String.format(Locale.ROOT, "%,d", n) + " " + what + (n == 1 ? "" : plural(what)) + " left";
		} else {
			left = "2 " + what + "s to learn the gain";
		}
		String progress = String.format(Locale.ROOT, "%s / %s %s", shortNumber(m.stored), shortNumber(m.goal), unit);
		return new Shown(icon, head, m.item, progress, left, pct, 0xFFAA00);
	}

	private static String plural(String word) {
		return word.endsWith("s") ? "es" : "s";
	}

	/** One HUD state: headline, item (or message), progress line and percent (-1 = no bar). */
	record Shown(FlexibleItemStack icon, String head, String item, @Nullable String progress, @Nullable String bosses, float percent, int itemColor) {}

	/** 31200 → "31.2k", 1500000 → "1.5M" (keeps the HUD narrow). */
	public static String shortNumber(long n) {
		if (n >= 1_000_000) return trim(n / 1_000_000.0) + "M";
		if (n >= 1_000) return trim(n / 1_000.0) + "k";
		return Long.toString(n);
	}

	private static String trim(double v) {
		String s = String.format(Locale.ROOT, "%.1f", Math.floor(v * 10) / 10);
		return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
	}

	private static Meter meter(String key) {
		return data.meters.computeIfAbsent(key, _ -> new Meter());
	}

	/** Which meter a menu title or a chat name means: a slayer, a floor, the nucleus or the corpses. */
	private static @Nullable String keyFromName(String text) {
		String t = text.toLowerCase(Locale.ROOT);
		if (t.contains("nucleus")) return NUCLEUS;
		if (t.contains("corpse")) return CORPSE;
		Matcher f = FLOOR.matcher(text);
		if (f.find()) return f.group(1) + f.group(2);
		if (t.contains("catacombs") || t.contains("floor") || t.contains("master mode")) {
			Matcher w = FLOOR_WORDS.matcher(t);
			if (w.find()) return (t.contains("master") ? "M" : "F") + roman(w.group(1));
			return floor.isEmpty() ? null : floor;
		}
		for (SlayerType type : SlayerType.values()) {
			if (t.contains(type.bossName.toLowerCase(Locale.ROOT))) return type.name();
		}
		// short names ("Sven RNG Meter", "Revenant …")
		for (SlayerType type : SlayerType.values()) {
			String first = type.bossName.split(" ")[0].toLowerCase(Locale.ROOT);
			if (t.contains(first)) return type.name();
		}
		return null;
	}

	private static int roman(String s) {
		return switch (s) {
			case "i", "1" -> 1;
			case "ii", "2" -> 2;
			case "iii", "3" -> 3;
			case "iv", "4" -> 4;
			case "v", "5" -> 5;
			case "vi", "6" -> 6;
			default -> 7;
		};
	}

	/** "31,200" / "49.3k" / "1.2M" → number. */
	private static long number(String s) {
		String t = s.replace(",", "").trim();
		double mult = 1;
		if (t.endsWith("k") || t.endsWith("K")) {
			mult = 1_000;
			t = t.substring(0, t.length() - 1);
		} else if (t.endsWith("m") || t.endsWith("M")) {
			mult = 1_000_000;
			t = t.substring(0, t.length() - 1);
		}
		try {
			return Math.round(Double.parseDouble(t) * mult);
		} catch (NumberFormatException _) {
			return -1;
		}
	}

	/** Meters belong to one account (a shared modpack config starts empty for someone else). */
	private static void checkAccount() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getUser() == null || mc.getUser().getProfileId() == null) return;
		String me = mc.getUser().getProfileId().toString();
		if (me.equals(data.account)) return;
		if (!data.account.isEmpty()) {
			data.meters.clear();
			data.shownType = "";
			data.shownTier = -1;
			data.lastFloor = "";
		}
		data.account = me;
		save();
	}

	private static void load() {
		try {
			if (Files.exists(FILE)) {
				Data d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
				if (d != null) data = d;
				if (data.account == null) data.account = "";
				if (data.meters == null) data.meters = new HashMap<>();
				if (data.shownType == null) data.shownType = "";
				if (data.lastFloor == null) data.lastFloor = "";
				if (data.gainFix < 1) {
					// older Demon could learn a wrong gain from the rounded menu number ("2.1M"): learn it again from chat
					for (Meter m : data.meters.values()) {
						m.gain = -1;
						m.gainTier = -1;
					}
					data.gainFix = 1;
				}
			}
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not read demon_rng.json", e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not save demon_rng.json", e);
		}
	}
}
