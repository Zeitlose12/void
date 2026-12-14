package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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
import net.minecraft.world.item.component.ItemLore;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.slayers.SlayerManager;
import de.hysky.skyblocker.skyblock.slayers.SlayerType;
import de.hysky.skyblocker.utils.Utils;

/**
 * Slayer RNG Meter for the HUD: which drop you selected, how much Slayer XP is stored, how much it needs and about
 * how many bosses that still is. Read from what Hypixel shows you: Maddox's RNG Meter menu (the selected drop's
 * "Slayer XP: 31,200/50,000") and the chat line after every boss ("RNG Meter - 31,200 Stored XP"). The XP per boss is
 * learned from the difference between two kills (so boosts count), until then the base XP of the tier is used.
 * Only reads, nothing is sent or clicked.
 */
public final class DemonRngMeter {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Gson GSON = new Gson();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_rng.json");
	private static final Pattern STORED = Pattern.compile("RNG Meter - ([\\d,]+) Stored XP");
	private static final Pattern SET = Pattern.compile("You set your (.+?) RNG Meter to drop (.+?)!");
	private static final Pattern SLAYER_XP = Pattern.compile("Slayer XP: ([\\d,.]+[kKmM]?)\\s*/\\s*([\\d,.]+[kKmM]?)");
	/** How long "RNG item dropped!" stays on the HUD. */
	private static final long DROPPED_MS = 60_000;

	/** One slayer's meter. */
	static final class Meter {
		/** Selected drop ("" = none selected, "?" = changed, open the menu once). */
		String item = "?";
		long goal = -1;
		long stored = -1;
		long gain = -1;
		int gainTier = -1;
		long droppedAt;
	}

	private static final class Data {
		String account = "";
		Map<String, Meter> meters = new HashMap<>();
		/** The last slayer of tier III or higher you did (for "Always" and the time after a boss). */
		String shownType = "";
		int shownTier = -1;
	}

	/** When a tier III+ quest was last running (the widget stays a while after the boss). */
	private static long activeAt;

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

	private DemonRngMeter() {}

	@Init
	public static void init() {
		load();
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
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
			return;
		}
		SlayerManager.SlayerQuest q = SlayerManager.getSlayerQuest();
		if (q != null) {
			lastType = q.slayerType;
			lastTier = q.slayerTier.ordinal();
		}
		// Maddox's RNG Meter menu: read the selected drop and its progress (twice a second is plenty)
		if (++ticks % 10 != 0) return;
		if (ticks % 20 == 0 || cachedFor != version) refresh();
		if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
			String title = screen.getTitle().getString();
			if (title.endsWith(" RNG Meter")) readMenu(screen, title);
		}
	}

	private static void readMenu(AbstractContainerScreen<?> screen, String title) {
		SlayerType type = typeFromName(title);
		if (type == null) return;
		checkAccount();
		Meter m = meter(type);
		String selected = "";
		long[] progress = null;
		int slots = Math.min(54, screen.getMenu().slots.size());
		for (int i = 0; i < slots; i++) {
			ItemStack st = screen.getMenu().getSlot(i).getItem();
			if (st.isEmpty()) continue;
			boolean isSelected = false;
			long[] p = null;
			for (Component line : st.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
				String s = line.getString();
				if (s.contains("SELECTED")) isSelected = true;
				Matcher x = SLAYER_XP.matcher(s);
				if (x.find()) p = new long[]{number(x.group(1)), number(x.group(2))};
			}
			if (isSelected) {
				selected = DropCard.displayName(st);
				progress = p;
				break;
			}
		}
		boolean changed = !selected.equals(m.item);
		m.item = selected;
		if (progress != null) {
			changed |= m.stored != progress[0] || m.goal != progress[1];
			m.stored = progress[0];
			m.goal = progress[1];
		}
		if (changed) {
			version++;
			save();
		}
	}

	private static void onChat(String msg) {
		Matcher stored = STORED.matcher(msg);
		if (stored.find()) {
			SlayerType type = lastType;
			if (type == null) return;
			checkAccount();
			Meter m = meter(type);
			long now = number(stored.group(1));
			if (m.stored >= 0) {
				if (now > m.stored) {
					// learned: what one boss of this tier gives (with all your boosts)
					m.gain = now - m.stored;
					m.gainTier = lastTier;
				} else if (now < m.stored) {
					m.droppedAt = System.currentTimeMillis();
				}
			}
			m.stored = now;
			version++;
			save();
			return;
		}
		Matcher set = SET.matcher(msg);
		if (set.find()) {
			SlayerType type = typeFromName(set.group(1));
			if (type == null) return;
			Meter m = meter(type);
			// the new drop needs a different amount: Maddox's menu tells it
			m.item = "?";
			m.goal = -1;
			version++;
			save();
		}
	}

	/** What the HUD shows for the slayer you are doing now; null when not in a quest of tier III or higher. */
	static @Nullable Shown shown() {
		return cached;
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
		if (!d.rngMeter) return null;
		SlayerManager.SlayerQuest q = SlayerManager.getSlayerQuest();
		SlayerType type;
		int tier;
		if (q != null && SlayerManager.isInSlayerQuest() && q.slayerTier.ordinal() >= 2) {
			type = q.slayerType;
			tier = q.slayerTier.ordinal();
			activeAt = System.currentTimeMillis();
			if (!type.name().equals(data.shownType) || tier != data.shownTier) {
				data.shownType = type.name();
				data.shownTier = tier;
				save();
			}
		} else {
			// between two bosses (or always): keep showing the last slayer
			boolean recent = System.currentTimeMillis() - activeAt < Math.max(30, d.rngLinger) * 1000L;
			if (!d.rngAlways && !recent || data.shownType == null || data.shownType.isEmpty()) return null;
			try {
				type = SlayerType.valueOf(data.shownType);
			} catch (IllegalArgumentException _) {
				return null;
			}
			tier = data.shownTier;
		}
		Meter m = data.meters.get(type.name());
		String head = type.bossName + " T" + (tier + 1);
		return build(type, tier, head, m);
	}

	private static Shown build(SlayerType slayer, int tier, String head, @Nullable Meter m) {
		if (m == null || m.item.equals("?")) return new Shown(slayer, head, "Open Maddox's RNG Meter once", null, null, -1, 0xFFFF55);
		if (System.currentTimeMillis() - m.droppedAt < DROPPED_MS) return new Shown(slayer, head, "RNG item dropped! Meter reset", null, null, -1, 0x55FF55);
		if (m.item.isEmpty()) return new Shown(slayer, head, "No RNG drop selected", null, null, -1, 0xFF5555);
		if (m.goal <= 0 || m.stored < 0) return new Shown(slayer, head, m.item, "Open Maddox's RNG Meter once", null, -1, 0xFFAA00);
		float pct = Math.min(100f, m.stored * 100f / m.goal);
		long gain = m.gain > 0 && m.gainTier == tier ? m.gain : base(slayer, tier);
		boolean estimated = !(m.gain > 0 && m.gainTier == tier);
		String bosses;
		if (m.stored >= m.goal) {
			bosses = "next boss: guaranteed!";
		} else if (gain > 0) {
			long left = (m.goal - m.stored + gain - 1) / gain;
			bosses = (estimated ? "~" : "") + String.format(Locale.ROOT, "%,d", left) + (left == 1 ? " boss left" : " bosses left");
		} else {
			bosses = "kill 2 bosses to learn XP";
		}
		String progress = String.format(Locale.ROOT, "%s / %s XP · %.0f%%", shortNumber(m.stored), shortNumber(m.goal), Math.floor(pct));
		return new Shown(slayer, head, m.item, progress, bosses, pct, 0xFFAA00);
	}

	/** One HUD state: headline, item (or message), progress line and percent (-1 = no bar). */
	record Shown(SlayerType type, String head, String item, @Nullable String progress, @Nullable String bosses, float percent, int itemColor) {}

	/** 31200 → "31.2k", 1500000 → "1.5M" (keeps the HUD narrow). */
	static String shortNumber(long n) {
		if (n >= 1_000_000) return trim(n / 1_000_000.0) + "M";
		if (n >= 1_000) return trim(n / 1_000.0) + "k";
		return Long.toString(n);
	}

	private static String trim(double v) {
		String s = String.format(Locale.ROOT, "%.1f", Math.floor(v * 10) / 10);
		return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
	}

	/** Base Slayer XP of a tier (until Demon learned your real value). */
	private static long base(SlayerType type, int tier) {
		return tier >= 0 && tier < type.xpPerTier.length ? type.xpPerTier[tier] : -1;
	}

	private static Meter meter(SlayerType type) {
		return data.meters.computeIfAbsent(type.name(), _ -> new Meter());
	}

	private static @Nullable SlayerType typeFromName(String text) {
		String t = text.toLowerCase(Locale.ROOT);
		for (SlayerType type : SlayerType.values()) {
			if (t.contains(type.bossName.toLowerCase(Locale.ROOT))) return type;
		}
		// short names ("Sven RNG Meter", "Revenant …")
		for (SlayerType type : SlayerType.values()) {
			String first = type.bossName.split(" ")[0].toLowerCase(Locale.ROOT);
			if (t.contains(first)) return type;
		}
		return null;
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
