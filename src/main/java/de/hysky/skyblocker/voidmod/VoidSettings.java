package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;

import de.hysky.skyblocker.SkyblockerMod;

/**
 * Void's own small settings, saved in {@code config/void/void_settings.json}.
 */
public final class VoidSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("void_settings.json");
	private static @Nullable Data data;

	public static final class Data {
		/** Look of the /demon menu: "GLASS" (one window with a sidebar) or "FLOATING" (separate floating panels). */
		public String menuStyle = "FLOATING";
		/** Look of Bazaar, Auction House and Supercraft: "MENU" (like the menu), "GLASS" or "FLOATING". */
		public String shopStyle = "MENU";
		/** Accent colour: TEAL, VIOLET, RED, GOLD or SILVER. */
		public String accent = "TEAL";
		/** How solid the glass is: 0 = very see-through, 1 = solid (0.36 = the old look). */
		public float glassStrength = 0.36f;
		/** Auction House and Bazaar: true = Void's own layout, false = Skyblocker's layout (in glass). */
		public boolean voidLayout = false;
		/** Since Demon 104 the Bazaar / AH look starts off (switched off once for everyone, then it is your choice). */
		public boolean shopLookReset104 = false;
		/** Size of Demon's Bazaar / AH window in percent (100 = Minecraft's GUI size). */
		public int shopSize = 60;
		/** Title screen: your name, level, networth, skin and a Hypixel button. */
		public boolean titleScreen = true;
		/** Where the name colours come from: true = SBO's customizer (your selected preset), false = your own colours below. */
		public boolean nameFromSbo = true;
		/** From your tab name: colour of the level number and of its brackets, and your emblem (e.g. Σ). */
		public int lastLevelColor = 0xFFAA00;
		public int lastBracketColor = 0x555555;
		public String lastEmblem = "";
		public int lastEmblemColor = 0xFFFFFF;
		/** Your own gradient: 2 to 5 colours as "#RRGGBB". */
		public java.util.List<String> nameColors = new java.util.ArrayList<>(java.util.List.of("#C77DFF", "#5DCAA5"));
		public boolean nameBold = true;
		public boolean nameWave = true;
		/** Custom names: your saved looks (made from the colours above on first use) and the one you use. */
		public java.util.List<DemonNameLook.Look> nameLooks = null;
		public int nameLook = 0;
		/** Use your custom name (chat, tab, over your head - for you and for other Demon players). */
		public boolean nameCustom = true;
		/** The ready-made looks colour level and rank too (old saved copies only coloured the name). */
		public boolean namePresetsFilled = false;
		/** Sack value HUD (idea from Light): on/off, sell offer or insta-sell, 1,04B or the full number, bait sack counted. */
		public boolean sackValue = true;
		public boolean sackOffer = true;
		public boolean sackShort = true;
		public boolean sackBait = false;
		/** Inferno minion calculator (Helpers): your setup and Chili Pepper goal. */
		public int infernoMinions = 31;
		public int infernoTier = 11;
		/** 0 = none, 1 = Rare (10x), 2 = Epic (15x), 3 = Legendary / Hypergolic (20x). */
		public int infernoFuel = 3;
		/** 0 Magma Cream, 1 Blaze Rod, 2 Nether Wart, 3 Glowstone Dust, 4 Crude Gabagool. */
		public int infernoDistillate = 4;
		public int infernoFlycatchers = 2;
		public int infernoBeacon = 5;
		public double infernoExtraSpeed = 0;
		public int infernoExpanders = 0;
		public boolean infernoPostcard = false;
		public boolean infernoScorched = false;
		public boolean infernoInfusion = false;
		public boolean infernoEyedrops = false;
		public boolean infernoDerpy = false;
		public boolean infernoOffer = true;
		public long infernoChili = 0;
		public int infernoGoal = 7;
		public long infernoReadMs = 0;
		/** The ready-made looks have level and rank in bold too. */
		public boolean namePresetsBold = false;
		/** Other Demon players see your Demon name even where SBO colours it too (off: they see your SBO name). */
		public boolean nameOverSbo = false;
		/** Show other Demon players' custom names in chat, the tab list and over their heads. */
		public boolean namesOthersChat = true;
		public boolean namesOthersTab = true;
		public boolean namesOthersHead = true;
		/** The look last sent to the Demon server (so it is only sent again when it changed). */
		public String nameSent = "";
		/** Cosmetics: the aura you wear ("NONE" = none), whether it is on, your colour per aura, and percent values. */
		public String aura = "NONE";
		public boolean auraOn = true;
		public java.util.Map<String, String> auraColors = new java.util.HashMap<>();
		public int auraAmount = 100;
		public int auraSpeed = 100;
		public int auraSize = 100;
		/** Show other Demon players' auras; hide all auras in dungeons. */
		public boolean aurasOthers = true;
		public boolean aurasHideDungeons = false;
		/** The aura last sent to the Demon server. */
		public String auraSent = "";
		/** The buddy: everything about it. */
		public DemonBuddySettings buddy = new DemonBuddySettings();
		/** How dark the glass behind HUD widgets is, 0 = clear, 1 = black. */
		public float hudBackground = 0.55f;
		/** HUD editor: compact mode puts every widget into tidy columns. */
		public boolean hudCompact = false;
		/** Widgets that keep their own place on each island. */
		public java.util.Set<String> hudIslandOnly = new java.util.HashSet<>();
		/** Discord status ("Playing Demon") with your own Discord app. */
		public boolean discordEnabled = true;
		public String discordAppId = "1581265149648441426";
		public boolean discordIsland = true;
		public boolean discordLevel = true;
		public String discordText = "";
		public boolean discordPurse = false;
		public boolean discordCycle = true;
		/** Font of Demon's windows: "inter", "nunito" or "minecraft". */
		public String font = "minecraft";
		/** Set once Demon switched to the Light-style Minecraft font. */
		public boolean fontLight = false;
		/** Widgets with "Move freely" off: they stay put and can't be dragged by accident. */
		public java.util.Set<String> hudLocked = new java.util.HashSet<>();
		/** Re-heated Gummy Polar Bear reminder (Slayers page in /demon). */
		public boolean gummyStart = true;
		public boolean gummyExpiry = true;
		public boolean gummySound = true;
		public boolean gummyBlazeOnly = false;
		/** Red flash at the screen edges with the warning. */
		public boolean gummyEdge = true;
		/** Slayer boss bar: centre (fraction of the screen width), top (fraction of the height) and size. */
		public float bossX = 0.5f;
		public float bossY = 0.01f;
		public float bossScale = 1f;
		/** Demon 57: the features that came back got their default once. */
		public boolean featuresBack57 = false;
		/** Demon 67: the storage overlay was switched on once. */
		public boolean storageBack67 = false;
		/** Value panel next to a backpack / Ender Chest: place as a fraction of the screen (-1 = next to it). */
		public float valueX = -1;
		public float valueY = -1;
		/** The same panel in the storage overlay. */
		public float storageValueX = -1;
		public float storageValueY = -1;
		/** Storage overlay: "SKYBLOCKER" (Skyblocker's look, default) or "DEMON" (frosted glass). */
		public String storageStyle = "SKYBLOCKER";
		/** Title screen stats card (data from the demon-stats worker). */
		public boolean statsCard = true;
		/** Say "I'm playing" to the Demon worker for the "X online" count (only a hash of the UUID is kept, 1 hour). */
		public boolean countOnline = true;
		/** Ask GitHub once per start whether a newer Demon is out. */
		public boolean updateCheck = true;
		/** The Demon version whose "What's new" was shown (-1 = not set yet). */
		public int seenVersion = -1;
		/** Slayer profit tracker shows the saved total instead of this session. */
		public boolean slayerProfitTotal = false;
		/** Show the slayer profit tracker (it also has to be placed in Edit HUD). */
		public boolean slayerProfit = true;
		/** Count coins from normal mob kills as profit (like SkyHanni). */
		public boolean slayerProfitMobCoins = true;
		/** A short slayer summary in chat when you leave the area or stop. */
		public boolean slayerSummary = true;
		/** Card look: A list, B tiles, C progress, D highlight. */
		public String statsStyle = "A";
		/** The lines on the card, in order (keys from DemonStats.OPTIONS; "none" = empty). */
		public java.util.List<String> statsRows = new java.util.ArrayList<>(java.util.List.of("mythos", "slayer", "catacombs", "class", "bank_total"));
		/** Size of the stats card on the title screen (1.0 = 100 %). */
		public float statsScale = 1.5f;
		/** Dyes: a short sound when another player finds a dye. */
		public boolean dyesSound = true;
		/** Dyes: after your drop, a chat line with your progress at the drop. */
		public boolean dyesOdds = true;
		/** Demon 74: networth was put on the stats card once. */
		public boolean statsNetworth74;
		/** Dungeon map and party finder: "DEMON" (glass) or "SKYBLOCKER". */
		public String mapStyle = "DEMON";
		public String partyFinderStyle = "DEMON";
		/** Status bars: "DEMON" (glass) or "SKYBLOCKER" (Skyblocker's own sprites). */
		public String barStyle = "DEMON";
		/** Slayer RNG Meter on the HUD (the widget still has to be placed once in Edit HUD). */
		public boolean rngMeter = true;
		/** Always show it (last slayer when no quest), or only while slaying. */
		public boolean rngAlways = false;
		/** How long it stays after a boss, waiting for the next quest (seconds). */
		public int rngLinger = 120;
		/** Catacombs RNG Meter: on/off, always (last floor) or only in the dungeon, and for which floors. */
		public boolean rngDungeon = true;
		public boolean rngDungeonAlways = false;
		public java.util.List<String> rngFloors = new java.util.ArrayList<>(java.util.List.of(DemonRngMeter.FLOORS));
		/** Crystal Nucleus meter (only in the Crystal Hollows) and Frozen Corpse meter (only in a Glacite Mineshaft). */
		public boolean rngNucleus = true;
		public boolean rngCorpse = true;
		/** How long the warning stays (seconds) and how big it is (1 = normal). */
		public float gummySeconds = 6f;
		public float gummyScale = 1f;
		/** Where the warning sits: centre x and top y as a part of the screen (0..1). */
		public float gummyX = 0.5f;
		public float gummyY = 0.06f;
		/** Whose account the "last values" below belong to (a shared config shows nothing of someone else). */
		public String lastAccount = "";
		/** Accounts (UUIDs) that already got their item protection / slot locks from Skyblocker - once each. */
		public java.util.List<String> importedAccounts = new java.util.ArrayList<>();
		/** Shown once in chat after the import, then cleared. */
		public String importMessage = "";
		/** Set after the first account check (an old config without an account keeps its Discord text once). */
		public String lastAccountSeen = "";
		/** Last values seen in SkyBlock, shown on the title screen. */
		public int lastLevel = -1;
		/** Your Hypixel rank as it last showed in front of your name in chat ("[MVP+]"), one colour per letter. */
		public String lastRank = "";
		public java.util.List<Integer> lastRankColors = new java.util.ArrayList<>();
		public String lastNetworth = "";
		public long lastSeen;
	}

	private VoidSettings() {}

	/**
	 * The level, purse, emblem and level colours belong to one account: if someone else plays with this config
	 * (a shared modpack), they are cleared and filled again from his own tab list once he is in SkyBlock.
	 */
	public static void checkAccount() {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (mc == null || mc.getUser() == null || mc.getUser().getProfileId() == null) return;
		String me = mc.getUser().getProfileId().toString();
		Data d = get();
		if (d.importedAccounts == null) d.importedAccounts = new java.util.ArrayList<>();
		if (!d.importedAccounts.contains(me)) {
			// someone new on this config (a shared modpack): bring his own protected items and slot locks over, once.
			// The owner (first account on this config) keeps what he has.
			boolean owner = d.lastAccount == null || d.lastAccount.isEmpty() || me.equals(d.lastAccount);
			d.importedAccounts.add(me);
			if (!owner) DemonConfigImport.run();
			save();
		}
		if (me.equals(d.lastAccount)) return;
		Data fresh = new Data();
		d.lastAccount = me;
		d.lastLevel = fresh.lastLevel;
		d.lastNetworth = fresh.lastNetworth;
		d.lastEmblem = fresh.lastEmblem;
		d.lastEmblemColor = fresh.lastEmblemColor;
		d.lastLevelColor = fresh.lastLevelColor;
		d.lastBracketColor = fresh.lastBracketColor;
		d.lastRank = fresh.lastRank;
		d.lastRankColors = fresh.lastRankColors;
		d.lastSeen = 0;
		// your own Discord text ("Diana Leaderboard #299") is about you, not about him
		if (!d.lastAccountSeen.isEmpty()) d.discordText = fresh.discordText;
		d.lastAccountSeen = me;
		save();
	}

	private static boolean existed;

	/** True when void_settings.json was there when the game started (Demon was used before). */
	public static boolean existedBefore() {
		get();
		return existed;
	}

	public static Data get() {
		if (data != null) return data;
		Data d = null;
		existed = Files.exists(FILE);
		try {
			if (Files.exists(FILE)) d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Demon] Could not read void_settings.json", e);
		}
		data = d == null ? new Data() : d;
		if (data.buddy == null) data.buddy = new DemonBuddySettings();
		data.buddy.clean();
		if (!data.shopLookReset104) {
			data.shopLookReset104 = true;
			data.voidLayout = false;
			if (existed) save();
		}
		return data;
	}

	public static void save() {
		if (data == null) return;
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Demon] Could not save void_settings.json", e);
		}
	}
}
