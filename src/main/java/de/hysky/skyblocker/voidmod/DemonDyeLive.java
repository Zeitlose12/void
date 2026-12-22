package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.Utils;

/**
 * Demon: keeps the dyes up to date while you play (based on DyeAddons by Anlg, Apache-2.0):
 * <ul>
 * <li>your stats come from the worker once when you join SkyBlock (at most hourly) or when you press Grab from API -
 *     Hypixel's API policy forbids polling player data to follow stats live;</li>
 * <li>a profile you open in SkyBlock Profile Viewer / BetterPV is read too (they share it with other mods);</li>
 * <li>your dye drops in chat count as "dropped", other players' drops play a sound;</li>
 * <li>Vincent's "Dye Guide" fills how many of each dye you have, his "Dyes" menu the year's rotation;</li>
 * <li>with the same data your networth is worked out for the title screen card.</li>
 * </ul>
 * Only reads chat, menus and the API - it never clicks or sends anything.
 */
public final class DemonDyeLive {
	private static final Pattern DROP = Pattern.compile("^(?:SUPER )?WOW! (?:\\[[^]]+]\\s)?([A-Za-z0-9_]+) (?:found|lootshared) (?:a|an) ([A-Za-z ]+ Dye)(?: #[\\d,]+)?!$");
	private static final Pattern BOUGHT = Pattern.compile("^You (?:bought|claimed) ([A-Za-z ]+ Dye)!$");
	private static final Pattern ARCHFIEND = Pattern.compile("^(?:JACKPOT!|WOMP WOMP!) You just (DELETED|DOUBLED) (?:a|an) ([A-Za-z ]+ Dye)!$");
	private static final Pattern ROTATION = Pattern.compile("This dye is\\s*(\\d+)x as common during SkyBlock Year\\s*(\\d+)");
	private static final Pattern DROPPED = Pattern.compile("You've (?:dropped|bought):\\s*(\\d+)");
	/** Already looked once in this session whether your stats need loading. */
	private static boolean joinedChecked;
	/** 1 normal, 0 next dye deleted, 2 next dye doubled (Archfiend helmet). */
	private static int archfiend = 1;

	private DemonDyeLive() {}

	@Init
	public static void init() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay && Utils.isOnSkyblock()) chat(ChatFormatting.stripFormatting(message.getString()).trim());
		});
		// once when you're in SkyBlock: your stats from the worker (at most hourly - no polling, see the API policy)
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (joinedChecked || client.player == null || !Utils.isOnSkyblock()) return;
			joinedChecked = true;
			double at = DemonDyes.player().values.getOrDefault("apiAt", 0d);
			if (System.currentTimeMillis() - at < 60 * 60_000L) return;
			DemonDyes.grab(DemonDyeLive::fromProfile, _ -> { });
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> joinedChecked = false);
		ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container) || !Utils.isOnSkyblock()) return;
			String title = ChatFormatting.stripFormatting(screen.getTitle().getString());
			if (title.startsWith("Stats & Equipment")) {
				// your Tracking and Magic Find totals for the calculator (where SBO reads them too)
				int[] t = {0};
				ScreenEvents.afterTick(screen).register(_ -> {
					if (t[0]++ > 40 || t[0] % 5 != 0) return;
					readStats(container);
				});
				return;
			}
			String extra = title.contains("Visitor's Logbook") ? "visitors" : title.contains("Commission Milestones") ? "commissions"
					: title.startsWith("Bingo") ? "bingo" : title.contains("Accessory Bag") ? "accessories" : null;
			if (extra != null) {
				int[] t = {0};
				ScreenEvents.afterTick(screen).register(_ -> {
					if (t[0]++ > 40 || t[0] % 5 != 0) return;
					readExtra(container, extra);
				});
				return;
			}
			boolean guide = title.contains("Dye Guide");
			boolean rotation = !guide && title.contains("Dyes");
			if (!guide && !rotation) return;
			// the items arrive a moment after the menu opens: read them each tick for a second
			int[] ticks = {0};
			ScreenEvents.afterTick(screen).register(_ -> {
				if (ticks[0]++ > 40) return;
				if (ticks[0] % 5 == 0) readMenu(container, guide);
				if (!guide && ticks[0] == 20) rotationMessage();
			});
		});
	}

	/** New data from the worker or a profile viewer: dyes, then networth. */
	static void fromProfile(DemonDyes.Api api) {
		DemonDyes.applyAll(api);
		networth(api);
	}

	// ---- chat ----------------------------------------------------------------------------------------------

	private static final String PALETTE = "You mix the 7 colors present on the palette into each other and behold the result.";

	private static void chat(String text) {
		if (text.startsWith(PALETTE)) {
			DemonDyes.player().values.put("Paint Palette", 1d);
			DemonDyes.save();
			return;
		}
		Matcher a = ARCHFIEND.matcher(text);
		if (a.matches()) {
			archfiend = a.group(1).equals("DOUBLED") ? 2 : 0;
			return;
		}
		Matcher m = DROP.matcher(text);
		String dyeName = null;
		boolean mine = false;
		if (m.matches()) {
			dyeName = m.group(2);
			Minecraft mc = Minecraft.getInstance();
			mine = mc.player != null && m.group(1).equals(mc.player.getName().getString());
			if (!mine) {
				// someone else found a dye: a short sound (switch in /demon → Dyes)
				if (VoidSettings.get().dyesSound && mc.player != null) mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1f, 1.6f);
				return;
			}
		} else {
			Matcher b = BOUGHT.matcher(text);
			if (b.matches()) {
				dyeName = b.group(1);
				mine = true;
			}
		}
		if (!mine || dyeName == null) return;
		DemonDyes.Dye dye = DemonDyes.byName(dyeName);
		if (dye == null) return;
		int count = archfiend;
		archfiend = 1;
		if (count == 0) return;
		DemonDyes.Saved s = DemonDyes.saved(dye);
		s.dropped += count;
		s.dropProgress.add(s.progress);
		s.lastDrop = System.currentTimeMillis();
		s.dropTimes.add(s.lastDrop);
		DemonDyes.save();
		// the real odds: how far your progress was when it dropped (Demon's drop card shows the animation)
		if (dye.tracked() && !DemonDyes.shopDye(dye) && VoidSettings.get().dyesOdds) {
			Minecraft mc = Minecraft.getInstance();
			boolean lucky = s.progress < 1;
			long before = s.dropTimes.size() >= 2 ? s.dropTimes.get(s.dropTimes.size() - 2) : 0;
			String since = before > 0 ? " · last one " + DemonDyes.ago(System.currentTimeMillis() - before) : "";
			mc.execute(() -> {
				if (mc.player == null) return;
				mc.player.sendSystemMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get()
						.append(Component.literal(dye.name() + " Dye").withColor(dye.color()))
						.append(Component.literal(" at ").withStyle(ChatFormatting.GRAY))
						.append(Component.literal(DemonDyes.percent(s.progress)).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(" progress · ").withStyle(ChatFormatting.GRAY))
						.append(Component.literal(lucky ? "lucky - before the average" : "unlucky - after the average").withStyle(lucky ? ChatFormatting.GREEN : ChatFormatting.RED))
						.append(Component.literal(" · " + DemonDyes.ordinal(s.dropped) + " " + dye.name() + since).withStyle(ChatFormatting.GRAY)));
			});
		}
	}

	// ---- /stats ---------------------------------------------------------------------------------------------

	private static final Pattern TRACKING = Pattern.compile("Tracking ([0-9][0-9.,]*)$");
	private static final Pattern MAGIC_FIND = Pattern.compile("Magic Find ([0-9][0-9.,]*)$");

	private static void readStats(AbstractContainerScreen<?> screen) {
		DemonDyes.Saved me = DemonDyes.player();
		boolean any = false;
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			for (Component line : ItemUtils.getLore(stack)) {
				String text = ChatFormatting.stripFormatting(line.getString()).trim();
				Matcher t = TRACKING.matcher(text);
				if (t.find()) {
					me.values.put("Tracking", DemonDyes.parse(t.group(1)));
					any = true;
				}
				Matcher m = MAGIC_FIND.matcher(text);
				if (m.find()) {
					me.values.put("Magic Find", DemonDyes.parse(m.group(1)));
					any = true;
				}
			}
		}
		if (any) {
			me.lastDrop = System.currentTimeMillis();
			DemonDyes.save();
		}
	}

	// ---- other menus: visitor logbook, commissions, bingo, accessories ---------------------------------------

	private static final Pattern VISITS = Pattern.compile("Times Visited:.*?(\\d[\\d,]*)");
	private static final Pattern VISITOR_RARITY = Pattern.compile("(UNCOMMON|RARE|LEGENDARY|MYTHIC|SPECIAL)");
	private static final Pattern COMMISSIONS = Pattern.compile("(\\d[\\d,]*)/[\\d,]+");
	private static final Pattern BINGO_POINTS = Pattern.compile("Bingo Points:.*?(\\d[\\d,]*)");

	private static String lore(ItemStack stack) {
		StringBuilder b = new StringBuilder();
		for (Component line : ItemUtils.getLore(stack)) b.append(ChatFormatting.stripFormatting(line.getString())).append(' ');
		return b.toString();
	}

	private static void readExtra(AbstractContainerScreen<?> screen, String what) {
		Map<String, Double> me = DemonDyes.player().values;
		boolean any = false;
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty() || slot.container instanceof net.minecraft.world.entity.player.Inventory) continue;
			String name = ChatFormatting.stripFormatting(stack.getHoverName().getString()).trim();
			String lore = lore(stack);
			switch (what) {
				case "visitors" -> {
					Matcher v = VISITS.matcher(lore);
					Matcher r = VISITOR_RARITY.matcher(lore);
					if (v.find() && r.find()) {
						me.put("visit|" + r.group(1) + "|" + name, DemonDyes.parse(v.group(1)));
						any = true;
					}
				}
				case "commissions" -> {
					Matcher c = COMMISSIONS.matcher(lore);
					if (name.contains("Milestone I Rewards") && c.find()) {
						DemonDyes.setStat("NYANZA", "Mining Commissions Completed", DemonDyes.parse(c.group(1)));
					}
				}
				case "bingo" -> {
					Matcher b = BINGO_POINTS.matcher(lore);
					if (name.equals("Bingo Shop") && b.find()) DemonDyes.setStat("BINGO_BLUE", "Bingo Points", DemonDyes.parse(b.group(1)));
				}
				default -> {
					if ((name.contains("Bucket of Dye") || name.contains("Four-leaf Clover")) && stack.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)) {
						me.put(name.contains("Bucket") ? "Bucket of Dye" : "Four-leaf Clover", 1d);
						any = true;
					}
				}
			}
		}
		if (!any) return;
		if (what.equals("visitors")) {
			// all logbook pages you opened so far, summed per rarity
			double[] sums = new double[5];
			String[] rar = {"UNCOMMON", "RARE", "LEGENDARY", "MYTHIC", "SPECIAL"};
			double vincent = 0;
			for (Map.Entry<String, Double> e : me.entrySet()) {
				if (!e.getKey().startsWith("visit|")) continue;
				String[] parts = e.getKey().split("\\|", 3);
				int i = java.util.Arrays.asList(rar).indexOf(parts[1]);
				if (i >= 0) sums[i] += e.getValue();
				if (parts[2].equals("Vincent")) vincent = e.getValue();
			}
			String[] fields = {"Uncommon Visitor Visits", "Rare Visitor Visits", "Legendary Visitor Visits", "Mythic Visitor Visits", "Special Visitor Visits"};
			for (int i = 0; i < 5; i++) DemonDyes.setStat("BRASS", fields[i], sums[i]);
			DemonDyes.setStat("WILD_STRAWBERRY", "Vincent Visitor Visits", vincent);
		}
		DemonDyes.save();
	}

	// ---- Vincent's menus -----------------------------------------------------------------------------------

	/** "Vincent's rotation loaded: Cyclamen 2x, Midnight 2x, Celadon 3x" - after his Dyes menu was read. */
	private static void rotationMessage() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		net.minecraft.network.chat.MutableComponent text = de.hysky.skyblocker.utils.Constants.PREFIX.get()
				.append(Component.literal("Vincent's rotation loaded: ").withStyle(ChatFormatting.GRAY));
		boolean any = false;
		for (DemonDyes.Dye d : DemonDyes.all()) {
			int rot = DemonDyes.activeRotation(DemonDyes.saved(d));
			if (rot < 2) continue;
			if (any) text.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
			text.append(Component.literal(d.name()).withColor(d.color())).append(Component.literal(" " + rot + "x").withStyle(ChatFormatting.GOLD));
			any = true;
		}
		if (any) mc.player.sendSystemMessage(text);
	}

	private static void readMenu(AbstractContainerScreen<?> screen, boolean guide) {
		boolean any = false;
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			DemonDyes.Dye dye = DemonDyes.byName(ChatFormatting.stripFormatting(stack.getHoverName().getString()));
			if (dye == null) continue;
			StringBuilder lore = new StringBuilder();
			for (Component line : ItemUtils.getLore(stack)) lore.append(line.getString()).append(' ');
			String text = ChatFormatting.stripFormatting(lore.toString());
			DemonDyes.Saved s = DemonDyes.saved(dye);
			if (guide) {
				Matcher m = DROPPED.matcher(text);
				if (m.find()) {
					s.dropped = Integer.parseInt(m.group(1));
					any = true;
				}
			} else {
				Matcher m = ROTATION.matcher(text);
				if (m.find()) {
					s.rotation = Integer.parseInt(m.group(1));
					s.rotationYear = Integer.parseInt(m.group(2));
					any = true;
				}
			}
		}
		if (any) DemonDyes.save();
	}

	// ---- SkyBlock Profile Viewer / BetterPV --------------------------------------------------------------

	/**
	 * Called by SkyBlock Profile Viewer and BetterPV when they load a profile (their "pv-profile" message to other
	 * mods, see fabric.mod.json). Only your own profile is used.
	 */
	public static void onPvLoad(JsonObject profile) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || !profile.has("members")) return;
			String uuid = mc.player.getUUID().toString().replace("-", "");
			JsonObject members = profile.getAsJsonObject("members");
			if (!members.has(uuid)) return;
			JsonObject m = members.getAsJsonObject(uuid);
			// the same shape as the worker's /profile answer
			JsonObject p = new JsonObject();
			for (String key : List.of("player_stats", "bestiary", "slayer", "dungeons", "collection", "glacite_player_data", "mining_core", "attributes",
					"experimentation", "nether_island_player_data", "events", "foraging", "inventory", "loadout", "shared_inventory", "garden_player_data")) {
				if (m.has(key)) p.add(key, m.get(key));
			}
			if (m.has("player_data") && m.getAsJsonObject("player_data").has("perks")) p.add("perks", m.getAsJsonObject("player_data").get("perks"));
			if (m.has("pets_data") && m.getAsJsonObject("pets_data").has("pets")) p.add("pets", m.getAsJsonObject("pets_data").get("pets"));
			if (m.has("currencies")) p.add("purse", m.getAsJsonObject("currencies").get("coin_purse"));
			if (profile.has("banking") && profile.getAsJsonObject("banking").has("balance")) p.add("bank", profile.getAsJsonObject("banking").get("balance"));
			if (m.has("profile") && m.getAsJsonObject("profile").has("bank_account")) p.add("personalBank", m.getAsJsonObject("profile").get("bank_account"));
			mc.execute(() -> fromProfile(DemonDyes.api(p)));
		} catch (RuntimeException _) {
			// a profile we can't read: nothing changes
		}
	}

	// ---- networth ------------------------------------------------------------------------------------------

	/** Items from the API's base64 NBT, pets kept as pets (the profile viewer turns them into icons without a price). */
	private static List<ItemStack> decode(JsonObject blob) {
		List<ItemStack> out = new ArrayList<>();
		try {
			net.minecraft.nbt.ListTag list = net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(blob.get("data").getAsString())),
					net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getListOrEmpty("i");
			for (int i = 0; i < list.size(); i++) {
				net.minecraft.nbt.CompoundTag nbt = list.getCompoundOrEmpty(i);
				if (nbt.getIntOr("id", 0) == 0) continue;
				// one item that can't be read only skips that item, not the whole container
				try {
					ItemStack st = de.hysky.skyblocker.utils.datafixer.LegacyItemStackFixer.fixLegacyStack(nbt, ItemStack.CODEC, ItemStack.EMPTY, ItemStack::set);
					if (!st.isEmpty()) out.add(st);
				} catch (Exception _) {
					// skipped
				}
			}
		} catch (Exception _) {
			// unreadable data: skipped
		}
		return out;
	}

	/**
	 * Your networth: every item in your inventories, storage, wardrobe, bags and sacks with Demon's prices, your pets,
	 * plus purse and both banks. Needs the game's item data, so it runs while you're in a world; the title screen shows the last value.
	 */
	private static volatile boolean counting;

	private static void networth(DemonDyes.Api api) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || counting) return;
		// hundreds of items to read and price: done in the background like Skyblocker's profile viewer, so the game never stutters
		counting = true;
		java.util.concurrent.CompletableFuture.runAsync(() -> {
			try {
				countNetworth(api);
			} finally {
				counting = false;
			}
		}, de.hysky.skyblocker.SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}

	private static void countNetworth(DemonDyes.Api api) {
		try {
			Map<String, Double> parts = new java.util.LinkedHashMap<>();
			parts.put("Coins (purse + banks)", api.num("purse") + api.num("bank") + api.num("personalBank"));
			JsonObject inv = api.object("inventory");
			if (inv != null) {
				addBlobs(parts, "Inventory", inv, "inv_contents");
				addBlobs(parts, "Armor", inv, "inv_armor");
				addBlobs(parts, "Equipment", inv, "equipment_contents");
				addBlobs(parts, "Ender Chest", inv, "ender_chest_contents");
				addBlobs(parts, "Personal Vault", inv, "personal_vault_contents");
				addGroup(parts, "Storage (backpacks)", inv, "backpack_contents");
				addGroup(parts, "Backpacks themselves", inv, "backpack_icons");
				if (inv.has("bag_contents") && inv.get("bag_contents").isJsonObject()) {
					JsonObject bags = inv.getAsJsonObject("bag_contents");
					addBlobs(parts, "Accessories", bags, "talisman_bag");
					addBlobs(parts, "Other bags", bags, "fishing_bag", "potion_bag", "quiver", "sacks_bag");
				}
				double sacks = 0;
				if (inv.has("sacks_counts") && inv.get("sacks_counts").isJsonObject()) {
					for (Map.Entry<String, JsonElement> e : inv.getAsJsonObject("sacks_counts").entrySet()) {
						double count = e.getValue().getAsDouble();
						if (count <= 0) continue;
						var price = ItemUtils.getItemPrice(e.getKey());
						if (price.isPresent()) sacks += price.getAsDouble() * count;
					}
				}
				parts.put("Sacks", sacks);
			}
			// wardrobe and equipment sets: Hypixel keeps them under "loadout" now (one entry per slot), like SkyHelper reads them
			JsonObject loadout = api.object("loadout");
			if (loadout != null) {
				addLoadout(parts, "Wardrobe", loadout, "armor", "HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS");
				addLoadout(parts, "Equipment", loadout, "equipment", "EQUIPMENT_SLOT_1", "EQUIPMENT_SLOT_2", "EQUIPMENT_SLOT_3", "EQUIPMENT_SLOT_4");
			}
			// candy and carnival masks (shared between profiles)
			JsonObject shared = api.object("shared_inventory");
			if (shared != null) addBlobs(parts, "Other bags", shared, "candy_inventory_contents", "carnival_mask_inventory_contents");
			// hunting and farming toolkit
			parts.merge("Other bags", toolkit(api.object("foraging"), "hunting_toolkit") + toolkit(api.object("garden_player_data"), "farming_toolkit"), Double::sum);
			// rift inventory and ender chest
			JsonObject rift = api.object("rift");
			if (rift != null) addBlobs(parts, "Rift", rift, "inv_contents", "inv_armor", "equipment_contents", "ender_chest_contents");
			// pets: an item like Hypixel makes it (id PET + its info), so the networth library prices level, held item and skin
			double pets = 0;
			JsonElement petList = api.element("pets");
			if (petList != null && petList.isJsonArray()) {
				for (JsonElement p : petList.getAsJsonArray()) {
					if (!p.isJsonObject()) continue;
					net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
					data.putString("id", "PET");
					data.putString("petInfo", p.toString());
					ItemStack pet = new ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
					pet.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data));
					pets += price(pet);
				}
			}
			parts.put("Pets", pets);
			// essence: ESSENCE_WITHER etc. on the Bazaar
			double essence = 0;
			JsonObject ess = api.object("essence");
			if (ess != null) {
				for (Map.Entry<String, JsonElement> e : ess.entrySet()) {
					if (!e.getValue().isJsonObject() || !e.getValue().getAsJsonObject().has("current")) continue;
					var price = ItemUtils.getItemPrice("ESSENCE_" + e.getKey().toUpperCase(java.util.Locale.ROOT));
					if (price.isPresent()) essence += price.getAsDouble() * e.getValue().getAsJsonObject().get("current").getAsDouble();
				}
			}
			parts.put("Essence", essence);
			// museum: donated items and the special items
			double museum = 0;
			JsonObject mus = api.object("museum");
			if (mus != null) {
				if (mus.has("items") && mus.get("items").isJsonObject()) {
					for (Map.Entry<String, JsonElement> e : mus.getAsJsonObject("items").entrySet()) {
						if (!e.getValue().isJsonObject()) continue;
						JsonObject entry = e.getValue().getAsJsonObject();
						if (entry.has("borrowing") && entry.get("borrowing").getAsBoolean()) continue;
						if (entry.has("items") && entry.get("items").isJsonObject()) museum += sum(decode(entry.getAsJsonObject("items")));
					}
				}
				if (mus.has("special") && mus.get("special").isJsonArray()) {
					for (JsonElement e : mus.getAsJsonArray("special")) {
						if (e.isJsonObject() && e.getAsJsonObject().has("items")) museum += sum(decode(e.getAsJsonObject().getAsJsonObject("items")));
					}
				}
			}
			parts.put("Museum", museum);
			double total = 0;
			for (double v : parts.values()) total += v;
			double t = total;
			Minecraft.getInstance().execute(() -> DemonStats.setNetworth(t, parts));
		} catch (RuntimeException _) {
			// networth stays at the last value
		}
	}

	private static double price(ItemStack st) {
		try {
			return Math.max(0, de.hysky.skyblocker.utils.networth.NetworthCalculator.getItemNetworth(st, st.getCount()).price());
		} catch (RuntimeException _) {
			return 0;
		}
	}

	private static double sum(List<ItemStack> items) {
		double s = 0;
		for (ItemStack st : items) s += price(st);
		return s;
	}

	/** Adds the items of some single containers ({"type", "data"}) to a part. */
	private static void addBlobs(Map<String, Double> parts, String part, JsonObject from, String... keys) {
		double s = 0;
		for (String k : keys) {
			if (from.has(k) && from.get(k).isJsonObject() && from.getAsJsonObject(k).has("data")) s += sum(decode(from.getAsJsonObject(k)));
		}
		parts.merge(part, s, Double::sum);
	}

	/** Wardrobe / equipment loadouts: {"1": {"HELMET": {"type", "data"}, ...}, ...}. */
	private static void addLoadout(Map<String, Double> parts, String part, JsonObject loadout, String key, String... slots) {
		if (!loadout.has(key) || !loadout.get(key).isJsonObject()) return;
		double s = 0;
		for (Map.Entry<String, JsonElement> e : loadout.getAsJsonObject(key).entrySet()) {
			if (!e.getValue().isJsonObject()) continue;
			JsonObject layout = e.getValue().getAsJsonObject();
			for (String slot : slots) {
				if (layout.has(slot) && layout.get(slot).isJsonObject() && layout.getAsJsonObject(slot).has("data")) s += sum(decode(layout.getAsJsonObject(slot)));
			}
		}
		parts.merge(part, s, Double::sum);
	}

	/** A toolkit: each stored item is its own NBT with the item's attributes (id, enchants, ...); items in use are already in your inventory. */
	private static double toolkit(@org.jspecify.annotations.Nullable JsonObject from, String key) {
		if (from == null || !from.has(key) || !from.get(key).isJsonObject()) return 0;
		JsonObject kit = from.getAsJsonObject(key);
		if (!kit.has("IS_UNLOCKED") || !kit.get("IS_UNLOCKED").getAsBoolean()) return 0;
		JsonObject inUse = kit.has("IN_USE") && kit.get("IN_USE").isJsonObject() ? kit.getAsJsonObject("IN_USE") : new JsonObject();
		double s = 0;
		for (Map.Entry<String, JsonElement> cat : kit.entrySet()) {
			if (cat.getKey().equals("IN_USE") || cat.getKey().equals("IS_UNLOCKED") || !cat.getValue().isJsonObject()) continue;
			JsonObject used = inUse.has(cat.getKey()) && inUse.get(cat.getKey()).isJsonObject() ? inUse.getAsJsonObject(cat.getKey()) : new JsonObject();
			for (Map.Entry<String, JsonElement> it : cat.getValue().getAsJsonObject().entrySet()) {
				if (!it.getValue().isJsonObject() || !it.getValue().getAsJsonObject().has("data")) continue;
				if (used.has(it.getKey()) && used.get(it.getKey()).isJsonPrimitive() && used.get(it.getKey()).getAsBoolean()) continue;
				try {
					net.minecraft.nbt.CompoundTag attrs = net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(it.getValue().getAsJsonObject().get("data").getAsString())),
							net.minecraft.nbt.NbtAccounter.unlimitedHeap());
					if (attrs.getStringOr("id", "").isEmpty()) continue;
					ItemStack st = new ItemStack(net.minecraft.world.item.Items.STONE);
					st.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(attrs));
					s += price(st);
				} catch (Exception _) {
					// skipped
				}
			}
		}
		return s;
	}

	/** Adds a numbered group of containers ("0": {...}, "1": {...}) to a part. */
	private static void addGroup(Map<String, Double> parts, String part, JsonObject from, String key) {
		double s = 0;
		if (from.has(key) && from.get(key).isJsonObject()) {
			for (Map.Entry<String, JsonElement> e : from.getAsJsonObject(key).entrySet()) {
				if (e.getValue().isJsonObject() && e.getValue().getAsJsonObject().has("data")) s += sum(decode(e.getValue().getAsJsonObject()));
			}
		}
		parts.merge(part, s, Double::sum);
	}
}
