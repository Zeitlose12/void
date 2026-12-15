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
 * <li>your stats come from the worker only when you ask (Grab from API) or once per game start for the title card -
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
	/** 1 normal, 0 next dye deleted, 2 next dye doubled (Archfiend helmet). */
	private static int archfiend = 1;

	private DemonDyeLive() {}

	@Init
	public static void init() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay && Utils.isOnSkyblock()) chat(ChatFormatting.stripFormatting(message.getString()).trim());
		});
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
				mc.player.sendSystemMessage(Component.literal("◆ Demon » ").withColor(Glass.accentRgb())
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
					"experimentation", "nether_island_player_data", "events", "foraging", "inventory")) {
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

	private static final String[] SINGLE = {"inv_contents", "inv_armor", "equipment_contents", "wardrobe_contents", "ender_chest_contents", "personal_vault_contents"};
	/** Items from the API's base64 NBT, pets kept as pets (the profile viewer turns them into icons without a price). */
	private static List<ItemStack> decode(JsonObject blob) {
		List<ItemStack> out = new ArrayList<>();
		try {
			net.minecraft.nbt.ListTag list = net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(blob.get("data").getAsString())),
					net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getListOrEmpty("i");
			for (int i = 0; i < list.size(); i++) {
				net.minecraft.nbt.CompoundTag nbt = list.getCompoundOrEmpty(i);
				if (nbt.getIntOr("id", 0) == 0) continue;
				ItemStack st = de.hysky.skyblocker.utils.datafixer.LegacyItemStackFixer.fixLegacyStack(nbt, ItemStack.CODEC, ItemStack.EMPTY, ItemStack::set);
				if (!st.isEmpty()) out.add(st);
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
	private static void networth(DemonDyes.Api api) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		try {
			JsonObject inv = api.object("inventory");
			double total = api.num("purse") + api.num("bank") + api.num("personalBank");
			if (inv != null) {
				List<JsonObject> blobs = new ArrayList<>();
				for (String k : SINGLE) if (inv.has(k) && inv.get(k).isJsonObject()) blobs.add(inv.getAsJsonObject(k));
				for (String group : List.of("backpack_contents", "bag_contents")) {
					if (!inv.has(group) || !inv.get(group).isJsonObject()) continue;
					for (Map.Entry<String, JsonElement> e : inv.getAsJsonObject(group).entrySet()) {
						if (e.getValue().isJsonObject() && e.getValue().getAsJsonObject().has("data")) blobs.add(e.getValue().getAsJsonObject());
					}
				}
				for (JsonObject blob : blobs) {
					if (!blob.has("data")) continue;
					for (ItemStack st : decode(blob)) {
						if (st.isEmpty()) continue;
						try {
							total += Math.max(0, de.hysky.skyblocker.utils.networth.NetworthCalculator.getItemNetworth(st, st.getCount()).price());
						} catch (RuntimeException _) {
							// an item without a price
						}
					}
				}
				if (inv.has("sacks_counts") && inv.get("sacks_counts").isJsonObject()) {
					for (Map.Entry<String, JsonElement> e : inv.getAsJsonObject("sacks_counts").entrySet()) {
						double count = e.getValue().getAsDouble();
						if (count <= 0) continue;
						var price = ItemUtils.getItemPrice(e.getKey());
						if (price.isPresent()) total += price.getAsDouble() * count;
					}
				}
			}
			JsonElement pets = api.element("pets");
			if (pets != null && pets.isJsonArray()) {
				for (JsonElement p : pets.getAsJsonArray()) {
					if (!p.isJsonObject()) continue;
					// a pet item like Hypixel makes it: id PET and its info as JSON, so the networth library prices level, held item and skin
					net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
					data.putString("id", "PET");
					data.putString("petInfo", p.toString());
					ItemStack pet = new ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
					pet.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data));
					try {
						total += Math.max(0, de.hysky.skyblocker.utils.networth.NetworthCalculator.getItemNetworth(pet, 1).price());
					} catch (RuntimeException _) {
						// a pet without a price
					}
				}
			}
			DemonStats.setNetworth(total);
		} catch (RuntimeException _) {
			// networth stays at the last value
		}
	}
}
