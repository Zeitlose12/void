package de.hysky.skyblocker.voidmod;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import meteordevelopment.discordipc.RichPresence;

import de.hysky.skyblocker.utils.Location;
import de.hysky.skyblocker.utils.Utils;

/**
 * Demon's Discord status ("Playing Demon"): your own Discord app with the Demon logo, the island you're on (with its
 * icon), your SkyBlock level, your own text (e.g. your Diana rank) and optionally your purse. Settings are in
 * /demon → Einstellungen → Discord. It only talks to the Discord app on your PC - nothing goes to Hypixel.
 */
public final class DemonDiscord {
	private static final Pattern FLOOR = Pattern.compile("The Catacombs \\(([EFM]\\d*)\\)");
	private static final DecimalFormat COINS = new DecimalFormat("###,###");
	private static int cycle;

	private DemonDiscord() {}

	/** Is Demon's Discord status switched on and has an app id? */
	public static boolean enabled() {
		VoidSettings.Data d = VoidSettings.get();
		return d.discordEnabled && appId() > 0;
	}

	/** The Discord application id you pasted in the settings (0 if none or not a number). */
	public static long appId() {
		String id = VoidSettings.get().discordAppId;
		if (id == null) return 0;
		try {
			return Long.parseLong(id.trim());
		} catch (NumberFormatException _) {
			return 0;
		}
	}

	/** The status Discord shows. */
	public static RichPresence build(long start) {
		VoidSettings.Data d = VoidSettings.get();
		RichPresence p = new RichPresence();
		p.setLargeImage("demon", "Demon");
		p.setStart(start);
		Location loc = Utils.getLocation();
		String place = place(loc);
		if (d.discordIsland) {
			p.setSmallImage(icon(loc), place);
		}

		// line 1: island and level; line 2: your text / purse (they take turns if both are on)
		List<String> top = new ArrayList<>();
		if (d.discordIsland) top.add(place);
		VoidSettings.checkAccount();
		if (d.discordLevel && d.lastLevel > 0) top.add("SkyBlock Level " + d.lastLevel);
		List<String> bottom = new ArrayList<>();
		if (d.discordText != null && !d.discordText.isBlank()) bottom.add(d.discordText.trim());
		if (d.discordPurse) bottom.add("Purse: " + COINS.format(Utils.getPurse()));
		p.setDetails(top.isEmpty() ? "Hypixel SkyBlock" : String.join(" · ", top));
		if (!bottom.isEmpty()) {
			cycle++;
			p.setState(d.discordCycle ? bottom.get(cycle % bottom.size()) : String.join(" · ", bottom));
		}
		return p;
	}

	/** "Dungeon · Master 7", "Crimson Isle" … */
	private static String place(Location loc) {
		if (loc == Location.DUNGEON) {
			for (String line : Utils.STRING_SCOREBOARD) {
				Matcher m = FLOOR.matcher(line);
				if (m.find()) {
					String f = m.group(1);
					if (f.startsWith("M")) return "Dungeon · Master " + f.substring(1);
					if (f.equals("E")) return "Dungeon · Entrance";
					return "Dungeon · Floor " + f.substring(1);
				}
			}
			return "Dungeon";
		}
		return loc == Location.UNKNOWN ? "Hypixel SkyBlock" : loc.toString();
	}

	/** The name of the island's picture in the Discord app (as uploaded). */
	private static String icon(Location loc) {
		return switch (loc) {
			case HUB, DARK_AUCTION -> "hub";
			case PRIVATE_ISLAND -> "private_island";
			case CRIMSON_ISLE -> "crimson_isle";
			case DUNGEON -> "dungeon";
			case DUNGEON_HUB -> "dungeon_hub";
			case KUUDRAS_HOLLOW -> "kuudra";
			case DWARVEN_MINES, GOLEMFORGE, DEEP_CAVERNS -> "dwarven_mines";
			case GLACITE_MINESHAFTS -> "glacite_mines";
			case CRYSTAL_HOLLOWS -> "crystal_hollows";
			case GARDEN -> "garden";
			case THE_FARMING_ISLAND -> "farming_islands";
			case THE_END -> "the_end";
			case THE_PARK -> "the_park";
			case GALATEA -> "galatea";
			case TORRHUS_CANYON -> "torrhus_canyon";
			case SPIDERS_DEN -> "spiders_den";
			case BACKWATER_BAYOU -> "backwater_bayou";
			case SAFARI -> "safari";
			case LOTUS_ATOLL -> "lotus_atoll";
			case THE_RIFT -> "rift";
			case WINTER_ISLAND -> "jerry";
			default -> "default";
		};
	}
}
