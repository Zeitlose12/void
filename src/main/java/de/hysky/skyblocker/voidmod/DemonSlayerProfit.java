package de.hysky.skyblocker.voidmod;

import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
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
 * Counts are for this session (since the game started) and per boss tier; {@code /demon slayerprofit reset} clears them.
 */
public final class DemonSlayerProfit {
	private static final Pattern SACK_CHANGE = Pattern.compile("([+-])([\\d,]+) (.+) \\((.+)\\)");
	private static final Pattern AUTO_SLAYER_BANK = Pattern.compile("Took ([\\d.,]+[kKmM]?) coins from your bank for auto-slayer");
	private static final Map<String, Set<String>> ALLOWED = new HashMap<>();
	private static final Map<String, Session> SESSIONS = new LinkedHashMap<>();
	private static final Map<String, Double> PRICES = new HashMap<>();
	private static long pricesAt;

	private static @Nullable String current;
	private static @Nullable String currentBoss;
	private static @Nullable Map<String, Integer> lastInventory;
	private static double purseBefore = -1;
	private static int costTicks = -1;
	private static long lastActivity;

	/** One boss tier ("Sven Packmaster V"). */
	public static final class Session {
		public final String boss;
		public final String tier;
		public int bosses;
		public double spawnCost;
		public long activeMs;
		public final Map<String, Integer> items = new LinkedHashMap<>();

		Session(String boss, String tier) {
			this.boss = boss;
			this.tier = tier;
		}
	}

	private DemonSlayerProfit() {}

	@Init
	public static void init() {
		loadAllowed();
		ClientTickEvents.END_CLIENT_TICK.register(DemonSlayerProfit::tick);
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay) onChat(message);
			return true;
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, _) -> dispatcher.register(ClientCommands.literal(SkyblockerMod.NAMESPACE)
				.then(ClientCommands.literal("slayerprofit").then(ClientCommands.literal("reset").executes(_ -> {
					SESSIONS.clear();
					lastInventory = null;
					Minecraft mc = Minecraft.getInstance();
					if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Demon] Slayer profit tracker reset.").withStyle(ChatFormatting.LIGHT_PURPLE));
					return 1;
				})))));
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

	/** The session of the boss you are doing now (or did last), for the HUD. */
	public static @Nullable Session shown() {
		return current == null ? null : SESSIONS.get(current);
	}

	/** Show the HUD while a quest runs or up to 5 minutes after the last boss. */
	public static boolean active() {
		return SlayerManager.isInSlayerQuest() || shown() != null && System.currentTimeMillis() - lastActivity < 300_000;
	}

	private static void tick(Minecraft mc) {
		if (!Utils.isOnSkyblock() || mc.player == null) return;
		SlayerManager.SlayerQuest quest = SlayerManager.getSlayerQuest();
		boolean inQuest = quest != null && SlayerManager.isInSlayerQuest();
		if (quest != null && quest.slayerType != null && quest.slayerTier != null) {
			currentBoss = quest.slayerType.bossName;
			current = currentBoss + " " + quest.slayerTier.name;
			SESSIONS.computeIfAbsent(current, _ -> new Session(currentBoss, quest.slayerTier.name));
		}
		Session s = shown();
		if (inQuest && s != null) s.activeMs += 50;

		// spawn cost: the purse drop a moment after "SLAYER QUEST STARTED!"
		if (costTicks >= 0 && --costTicks < 0) {
			double paid = purseBefore - Utils.getPurse();
			if (s != null && paid > 0 && paid <= 350_000) s.spawnCost += paid;
			purseBefore = -1;
		}
		if (costTicks < 0) purseBefore = Utils.getPurse();

		// new slayer items in your inventory (not while a menu is open, so moving items from chests doesn't count)
		Map<String, Integer> now = inventory(mc);
		if (mc.gui.screen() == null && inQuest && s != null && lastInventory != null) {
			for (Map.Entry<String, Integer> e : now.entrySet()) {
				int before = lastInventory.getOrDefault(e.getKey(), 0);
				if (e.getValue() > before) add(s, e.getKey(), e.getValue() - before);
			}
		}
		lastInventory = now;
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
		Session s = shown();
		switch (text.trim()) {
			case "SLAYER QUEST STARTED!" -> {
				costTicks = 40;
				lastActivity = System.currentTimeMillis();
				return;
			}
			case "SLAYER QUEST COMPLETE!" -> {
				if (s != null) s.bosses++;
				lastActivity = System.currentTimeMillis();
				return;
			}
			default -> { }
		}
		Matcher bank = AUTO_SLAYER_BANK.matcher(text);
		if (bank.find() && s != null) {
			s.spawnCost += number(bank.group(1));
			return;
		}
		// "[Sacks] +12 items" - the items are in the hover text
		if (text.startsWith("[Sacks]") && SlayerManager.isInSlayerQuest() && s != null && !message.getSiblings().isEmpty()) {
			HoverEvent hover = message.getSiblings().getFirst().getStyle().getHoverEvent();
			if (!(hover instanceof HoverEvent.ShowText show)) return;
			Matcher m = SACK_CHANGE.matcher(ChatFormatting.stripFormatting(show.value().getString()));
			while (m.find()) {
				if (!m.group(1).equals("+")) continue;
				String id = NEURepoManager.getItemByName(m.group(3)).stream().filter(java.util.Objects::nonNull)
						.map(io.github.moulberry.repo.data.NEUItem::getSkyblockItemId).findFirst().orElse(null);
				if (id != null) add(s, id, (int) number(m.group(2)));
			}
		}
	}

	private static void add(Session s, String neuId, int amount) {
		if (amount <= 0) return;
		if (ALLOWED.isEmpty()) loadAllowed();
		Set<String> allowed = ALLOWED.get(s.boss);
		if (allowed == null || !allowed.contains(neuId)) return;
		s.items.merge(neuId, amount, Integer::sum);
		lastActivity = System.currentTimeMillis();
	}

	/** Bazaar sell price or lowest BIN of one item, refreshed once a minute. */
	public static double price(String neuId) {
		if (System.currentTimeMillis() - pricesAt > 60_000) {
			PRICES.clear();
			pricesAt = System.currentTimeMillis();
		}
		return PRICES.computeIfAbsent(neuId, id -> {
			FlexibleItemStack stack = ItemRepository.filesImported() ? ItemRepository.getItemStack(id) : null;
			if (stack == null) return 0d;
			OptionalDouble p = ItemUtils.getItemPrice(stack.getStackOrThrow().getSkyblockApiId());
			return p.isPresent() ? p.getAsDouble() : 0d;
		});
	}

	/** Display name of an item (from the item repo), or the id. */
	public static String name(String neuId) {
		FlexibleItemStack stack = ItemRepository.filesImported() ? ItemRepository.getItemStack(neuId) : null;
		if (stack == null) return neuId;
		return ChatFormatting.stripFormatting(stack.getStackOrThrow().getHoverName().getString());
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
