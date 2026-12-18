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
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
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

	private static Data data;
	private static boolean dirty;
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
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) onChat(message);
		});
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
		if (d.sacks == null) d.sacks = new HashMap<>();
		data = d;
		return d;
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
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
	}

	/** "Large Combat Sack" -> "Combat"; "Combat Sack, Nether Sack" -> the first ("Combat"). Bait first, so bait stays bait. */
	static List<String> sackNames(String raw) {
		List<String> out = new ArrayList<>();
		String s = ChatFormatting.stripFormatting(raw);
		for (String part : (s == null ? "" : s).split(",")) {
			String n = part.trim().replaceAll("^(?i)(Small|Medium|Large)\\s+", "").replaceAll("(?i)\\s*sack$", "").trim();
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
		Map<String, Long> into = null;
		int found = 0;
		for (Slot slot : container.getMenu().slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			if (stack == null || stack.isEmpty()) continue;
			ItemLore lore = stack.get(DataComponents.LORE);
			if (lore == null) continue;
			for (Component line : lore.lines()) {
				String plain = ChatFormatting.stripFormatting(line.getString());
				Matcher m = STORED.matcher(plain == null ? "" : plain);
				if (!m.find()) continue;
				try {
					long n = Long.parseLong(m.group(1).replace(",", ""));
					if (into == null) into = data().sacks.computeIfAbsent(sackNames(title).get(0), _ -> new HashMap<>());
					Long old = into.put(key(stack.getHoverName().getString()), n);
					if (old == null || old != n) dirty = true;
					++found;
				} catch (NumberFormatException _) {
					// not a number: skip the item
				}
				break;
			}
		}
		if (found > 0) data().readMs = System.currentTimeMillis();
	}

	/** [Sacks] chat message: its hover lists "+12 Item (Sack)" and "-5 Item (Sack)". */
	private static void onChat(Component message) {
		if (!VoidSettings.get().sackValue || message == null) return;
		if (!message.getString().startsWith("[Sacks]")) return;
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
					long n = Long.parseLong(m.group(2).replace(",", ""));
					String item = key(m.group(3));
					if ("+".equals(m.group(1))) sackFor(m.group(4), item).merge(item, n, Long::sum);
					else sackFor(m.group(4), item).merge(item, -n, (x, y) -> Math.max(0L, x + y));
					dirty = true;
					cachedAt = 0;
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
