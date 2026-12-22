package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.Utils;

/**
 * The value of everything in your sacks (idea from Light). Amounts: read when you open a sack ("Stored: 1,234/60K")
 * and kept up to date with the [Sacks] chat messages. Prices: Skyblocker's bazaar prices that are loaded anyway - no
 * extra request. Only reads menus and chat, sends nothing.
 */
public final class DemonSacks {
	private static final Logger LOGGER = LoggerFactory.getLogger("Demon Sacks");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Pattern STORED = Pattern.compile("(?i)Stored:\\s*([\\d,]+)\\s*/");
	/** "+12 Enchanted Bone (Combat Sack)" - Skyblocker may add a price behind it, so the sack is the bracket with "Sack". */
	private static final Pattern LINE = Pattern.compile("^\\s*([+-])([\\d,]+)\\s+(.+?)\\s*\\(([^()]*Sack[^()]*)\\)");
	/** The gemstone sack: " Rough: 78,999 (78,999)" per quality */
	private static final Pattern GEM_AMOUNT = Pattern.compile("^\\s*(Rough|Flawed|Fine): ([\\d,]+)");
	private static final Pattern GEM_NAME = Pattern.compile("(?:Rough |Flawed |Fine )?(\\w+) Gemstones?$");
	/** "/gfs": the sack message for it comes later */
	private static final Pattern MOVED = Pattern.compile("^Moved ([\\d,]+) (.+) from your Sacks to your inventory");
	/** Hypixel collects sack changes for up to 30 s before it sends the [Sacks] message. */
	private static final long LATE_MESSAGE = 35_000;
	private static final ExecutorService SAVER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Demon Sacks");
		t.setDaemon(true);
		return t;
	});

	/** sack (without Small/Medium/Large) -> lower-case item name -> amount */
	private static final class Data {
		Map<String, Map<String, Long>> sacks = new HashMap<>();
		long readMs;
	}

	/** A change Demon has seen already (open sack, /gfs) that Hypixel's [Sacks] message will report again. */
	private static final class Seen {
		long amount;
		long at;
	}

	private static final Map<String, Seen> SEEN = new HashMap<>();
	private static Data data;
	private static boolean dirty;
	private static AbstractContainerScreen<?> lastScanned;
	private static boolean gotMessage;
	private static boolean hinted;
	private static int ticks;
	/** lower-case item name -> bazaar id (from the item list) */
	private static Map<String, String> ids = Map.of();
	private static boolean idsLoading;
	/** the total, worked out twice a second (not every frame) */
	private static double cachedTotal = -1;
	private static int cachedSacks;
	private static long cachedAt;

	private DemonSacks() {}

	@Init
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DemonSacks::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(_ -> saveNow());
	}

	private static Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("demon_sacks.json");
	}

	private static Data data() {
		if (data != null) return data;
		Data d = null;
		try {
			if (Files.exists(file())) d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not read demon_sacks.json", e);
		}
		if (d == null) d = new Data();
		d.sacks = tidy(d.sacks == null ? Map.of() : d.sacks);
		data = d;
		return d;
	}

	/** Older files: gemstones were saved with their symbol, "Gemstones" and "Gemstone" are one sack. */
	static Map<String, Map<String, Long>> tidy(Map<String, Map<String, Long>> old) {
		Map<String, Map<String, Long>> out = new HashMap<>();
		old.forEach((sack, items) -> {
			if (items == null) return;
			Map<String, Long> into = out.computeIfAbsent(sackNames(sack).get(0), _ -> new HashMap<>());
			items.forEach((item, n) -> {
				if (n != null) into.merge(key(item), n, Math::max);
			});
		});
		return out;
	}

	private static void saveNow() {
		if (data == null || !dirty) return;
		dirty = false;
		String json = GSON.toJson(data);
		SAVER.execute(() -> {
			try {
				Path tmp = file().resolveSibling("demon_sacks.json.tmp");
				Files.writeString(tmp, json, StandardCharsets.UTF_8);
				Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not save demon_sacks.json", e);
			}
		});
	}

	private static String key(String name) {
		String s = ChatFormatting.stripFormatting(name);
		// "❤ Rough Ruby Gemstone" -> "rough ruby gemstone"
		return s == null ? "" : s.replaceAll("^[^\\p{L}\\p{N}]+", "").trim().toLowerCase(Locale.ROOT);
	}

	/** "Large Combat Sack" -> "Combat"; "Combat Sack, Nether Sack" -> the first ("Combat"). Bait first, so bait stays bait. */
	static List<String> sackNames(String raw) {
		List<String> out = new ArrayList<>();
		String s = ChatFormatting.stripFormatting(raw);
		for (String part : (s == null ? "" : s).split(",")) {
			String n = part.trim().replaceAll("^(?i)(Small|Medium|Large)\\s+", "").replaceAll("(?i)\\s*sack$", "").trim();
			if (n.equals("Gemstones") || n.equals("Runes")) n = n.substring(0, n.length() - 1);
			if (!n.isEmpty() && !out.contains(n)) out.add(n);
		}
		if (out.isEmpty()) out.add("Sack");
		out.sort(java.util.Comparator.comparingInt(n -> n.toLowerCase(Locale.ROOT).contains("bait") ? 0 : 1));
		return out;
	}

	/** For an item that fits several sacks: the one that already holds it (else the first), so it counts once. */
	private static Map<String, Long> sackFor(String names, String item) {
		List<String> all = sackNames(names);
		for (String n : all) {
			Map<String, Long> m = data().sacks.get(n);
			if (m != null && m.containsKey(item)) return m;
		}
		return data().sacks.computeIfAbsent(all.get(0), _ -> new HashMap<>());
	}

	private static boolean counted(String sack) {
		return VoidSettings.get().sackBait || !sack.toLowerCase(Locale.ROOT).contains("bait");
	}

	// ---- reading ----

	private static void tick(Minecraft mc) {
		if (!VoidSettings.get().sackValue) return;
		++ticks;
		if (ticks % 10 == 0) {
			Screen screen = mc.gui == null ? null : mc.gui.screen();
			if (screen instanceof AbstractContainerScreen<?> container && Utils.isOnSkyblock()) scan(container);
		}
		if (dirty && ticks % 100 == 0) saveNow();
	}

	/** An open sack: every item's "Stored: 1,234/60K" line. */
	private static void scan(AbstractContainerScreen<?> container) {
		String title = ChatFormatting.stripFormatting(container.getTitle().getString());
		if (title == null || !title.contains("Sack") || title.contains("Sacks")) return;
		boolean opened = lastScanned != container;
		boolean changed = false;
		Map<String, Long> into = data().sacks.computeIfAbsent(sackNames(title).get(0), _ -> new HashMap<>());
		int found = 0;
		for (Slot slot : container.getMenu().slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			if (stack == null || stack.isEmpty()) continue;
			ItemLore lore = stack.get(DataComponents.LORE);
			if (lore == null) continue;
			String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
			Matcher gem = GEM_NAME.matcher(name == null ? "" : name.trim());
			String gemstone = gem.find() ? gem.group(1) : null;
			for (Component line : lore.lines()) {
				String plain = ChatFormatting.stripFormatting(line.getString());
				if (plain == null) continue;
				Matcher m = STORED.matcher(plain);
				Matcher q = GEM_AMOUNT.matcher(plain);
				if (m.find()) {
					changed |= stored(into, key(name), number(m.group(1)));
					++found;
					break;
				} else if (gemstone != null && q.find()) {
					changed |= stored(into, key(q.group(1) + " " + gemstone + " Gemstone"), number(q.group(2)));
					++found;
				}
			}
		}
		if (found == 0) {
			data().sacks.values().remove(Map.of()); // not a sack after all
			return;
		}
		lastScanned = container;
		data().readMs = System.currentTimeMillis();
		if (changed && opened) hintIfSilent();
	}

	/** An amount read in an open sack; true when it was another one before. */
	private static boolean stored(Map<String, Long> into, String item, long n) {
		Long old = into.put(item, n);
		if (old != null && old == n) return false;
		dirty = true;
		cachedAt = 0;
		if (old == null) return false;
		seen(item, n - old);
		return true;
	}

	private static long number(String s) {
		return Long.parseLong(s.replace(",", ""));
	}

	private static void seen(String item, long change) {
		Seen s = SEEN.computeIfAbsent(item, _ -> new Seen());
		long now = System.currentTimeMillis();
		s.amount = now - s.at < LATE_MESSAGE ? s.amount + change : change;
		s.at = now;
	}

	/** What is left of a reported change after taking off what Demon has seen itself already. */
	static long unseen(String item, long change) {
		Seen s = SEEN.get(item);
		if (s == null || s.amount == 0 || Long.signum(s.amount) != Long.signum(change) || System.currentTimeMillis() - s.at > LATE_MESSAGE) return change;
		long known = Long.signum(change) * Math.min(Math.abs(change), Math.abs(s.amount));
		s.amount -= known;
		return change - known;
	}

	/** Sacks changed, but Hypixel never told us: its sack messages are probably off. Said once. */
	private static void hintIfSilent() {
		Minecraft mc = Minecraft.getInstance();
		if (gotMessage || hinted || mc.player == null || ticks < 20 * 180) return;
		hinted = true;
		mc.player.sendSystemMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get().append(Component.literal(
				"Your sacks changed, but Hypixel sent no [Sacks] message. Turn on the sack notifications in your SkyBlock settings, so the Sack Value updates by itself.")
				.withStyle(ChatFormatting.YELLOW)));
	}

	private static void change(String sacks, String item, long change) {
		long rest = unseen(item, change);
		if (rest == 0) return;
		sackFor(sacks, item).merge(item, rest, (x, y) -> Math.max(0L, x + y));
		dirty = true;
		cachedAt = 0;
	}

	/** "Moved 64 Ender Pearl from your Sacks to your inventory." */
	private static void moved(String item, long n) {
		for (Map<String, Long> sack : data().sacks.values()) {
			Long have = sack.get(item);
			if (have == null) continue;
			sack.put(item, Math.max(0, have - n));
			seen(item, -n);
			dirty = true;
			cachedAt = 0;
			return;
		}
	}

	/** [Sacks] chat message, straight from the packet (DemonChatPacketMixin): its hover lists "+12 Item (Sack)" and "-5 Item (Sack)". */
	public static void onChat(Component message) {
		if (!VoidSettings.get().sackValue || message == null) return;
		String chat = ChatFormatting.stripFormatting(message.getString());
		if (chat == null) return;
		Matcher gfs = MOVED.matcher(chat.trim());
		if (gfs.find()) {
			moved(key(gfs.group(2)), number(gfs.group(1)));
			return;
		}
		if (!chat.trim().startsWith("[Sacks]")) return;
		gotMessage = true;
		Set<String> tips = new LinkedHashSet<>();
		for (Component part : message.toFlatList()) {
			if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText text) tips.add(text.value().getString());
		}
		for (String tip : tips) {
			String plain = ChatFormatting.stripFormatting(tip);
			for (String l : (plain == null ? "" : plain).split("\\R")) {
				Matcher m = LINE.matcher(l);
				if (!m.find()) continue;
				try {
					long n = number(m.group(2));
					change(m.group(4), key(m.group(3)), "+".equals(m.group(1)) ? n : -n);
				} catch (NumberFormatException _) {
					// not a number: skip the line
				}
			}
		}
	}

	// ---- value ----

	public static boolean hasCounts() {
		return !data().sacks.isEmpty();
	}

	/** How many sacks are known (for the HUD's "15 sacks"). */
	public static int sacks() {
		return cachedSacks;
	}

	/** "3 min ago" for the last time a sack was opened, or null. */
	public static String lastRead() {
		long ms = data().readMs;
		if (ms <= 0) return null;
		long min = (System.currentTimeMillis() - ms) / 60_000L;
		if (min < 1) return "just now";
		if (min < 60) return min + " min ago";
		if (min < 48 * 60) return (min / 60) + " h ago";
		return (min / 1440) + " days ago";
	}

	/** Total value of the sacks with the chosen price, or -1 when nothing is known yet (worked out twice a second). */
	public static double total() {
		long now = System.currentTimeMillis();
		if (now - cachedAt < 500) return cachedTotal;
		cachedAt = now;
		Data d = data();
		if (d.sacks.isEmpty()) return cachedTotal = -1;
		Map<String, String> names = ids();
		if (names.isEmpty()) return cachedTotal = -1;
		boolean offer = VoidSettings.get().sackOffer;
		double sum = 0;
		int known = 0;
		boolean priced = false;
		for (Map.Entry<String, Map<String, Long>> s : d.sacks.entrySet()) {
			if (!counted(s.getKey())) continue;
			known++;
			for (Map.Entry<String, Long> e : s.getValue().entrySet()) {
				if (e.getValue() <= 0) continue;
				String id = names.getOrDefault(e.getKey(), e.getKey().toUpperCase(Locale.ROOT).replace(' ', '_'));
				// sell offer: what buyers pay right now (Skyblocker's "buy price"); insta-sell: Skyblocker's sell price
				OptionalDouble p = ItemUtils.getItemPrice(id, offer);
				if (p.isEmpty()) continue;
				priced = true;
				sum += e.getValue() * p.getAsDouble();
			}
		}
		cachedSacks = known;
		return cachedTotal = priced ? sum : -1;
	}

	/** Item names (lower case) -> ids, from Skyblocker's item list; built once in the background. */
	private static Map<String, String> ids() {
		if (!ids.isEmpty() || idsLoading || !ItemRepository.filesImported()) return ids;
		idsLoading = true;
		ItemRepository.runAsyncAfterImport(() -> {
			Map<String, String> m = new HashMap<>();
			try {
				ItemRepository.getItemsStream().forEach(stack -> {
					String id = ItemRepository.getRepoId(stack);
					if (id == null) return;
					String name = key(stack.getStackOrThrow().getHoverName().getString());
					if (!name.isEmpty()) m.putIfAbsent(name, id);
				});
			} catch (RuntimeException e) {
				LOGGER.warn("[Demon] Could not read the item list for sack prices", e);
			}
			Minecraft.getInstance().execute(() -> {
				ids = m;
				idsLoading = false;
				cachedAt = 0;
			});
		});
		return ids;
	}

	/** "1,04B" (short) or "1.040.322.118" (full), as chosen in the settings. */
	public static String format(double v) {
		if (VoidSettings.get().sackShort) {
			double a = Math.abs(v);
			if (a >= 1e9) return String.format(Locale.GERMANY, "%.2fB", v / 1e9);
			if (a >= 1e6) return String.format(Locale.GERMANY, "%.1fM", v / 1e6);
			if (a >= 1e3) return String.format(Locale.GERMANY, "%.1fK", v / 1e3);
			return String.valueOf(Math.round(v));
		}
		return String.format(Locale.GERMANY, "%,d", Math.round(v));
	}
}
