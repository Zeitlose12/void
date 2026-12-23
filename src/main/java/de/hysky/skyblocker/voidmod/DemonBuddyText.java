package de.hysky.skyblocker.voidmod;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import de.hysky.skyblocker.skyblock.PetCache;
import de.hysky.skyblocker.utils.Utils;

/** The buddy's lines of text: your own words with live values from Demon's trackers. The values are worked out once a second. */
final class DemonBuddyText {
	private static final String NOTHING = "-";
	private static final Pattern TOKEN = Pattern.compile("\\{([a-z_]+)}");
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	/** All values you can use, in the order of the menu. */
	static final Map<String, Supplier<String>> VALUES = values();
	private static final Map<String, String> KNOWN = new LinkedHashMap<>();
	private static long knownAt;

	/** A finished line; {@code dark}: draw a dark background behind it. */
	record Shown(Component text, boolean dark) {}

	private DemonBuddyText() {}

	private static Map<String, Supplier<String>> values() {
		Map<String, Supplier<String>> m = new LinkedHashMap<>();
		m.put("coins_per_hour", () -> session(s -> s.activeMs < 60_000 ? NOTHING : DemonSacks.format(DemonSlayerProfit.total(s) / (s.activeMs / 3_600_000.0))));
		m.put("session_profit", () -> session(s -> DemonSacks.format(DemonSlayerProfit.total(s))));
		m.put("session_time", () -> session(s -> SlayerProfitWidget.time(s.activeMs)));
		m.put("bosses", () -> session(s -> Integer.toString(s.bosses)));
		m.put("rng_meter", () -> {
			DemonRngMeter.Shown s = DemonRngMeter.shown();
			return s == null ? NOTHING : Math.round(s.percent()) + "%";
		});
		m.put("rng_item", () -> {
			DemonRngMeter.Shown s = DemonRngMeter.shown();
			return s == null ? NOTHING : s.item();
		});
		m.put("dye", () -> dye(DemonDyes.Dye::name));
		m.put("dye_progress", () -> dye(d -> DemonDyes.percentFine(DemonDyes.saved(d).progress).replace(" ", "")));
		m.put("dye_drops", () -> dye(d -> Integer.toString(DemonDyes.saved(d).dropped)));
		m.put("dyes_total", () -> {
			int have = 0;
			for (DemonDyes.Dye d : DemonDyes.all()) if (DemonDyes.saved(d).dropped > 0) have++;
			return have + "/" + DemonDyes.all().size();
		});
		m.put("purse", () -> DemonSacks.format(Utils.getPurse()));
		m.put("sack_value", () -> DemonSacks.format(DemonSacks.total()));
		m.put("pet", () -> {
			de.hysky.skyblocker.skyblock.item.PetInfo pet = PetCache.getCurrentPet();
			if (pet == null) return NOTHING;
			String type = pet.type().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
			return pet.name().orElse(type.isEmpty() ? NOTHING : Character.toUpperCase(type.charAt(0)) + type.substring(1)).replaceAll("§.", "");
		});
		m.put("time", () -> LocalTime.now().format(CLOCK));
		return m;
	}

	private static String session(java.util.function.Function<DemonSlayerProfit.Session, String> f) {
		DemonSlayerProfit.Session s = DemonSlayerProfit.shown();
		return s == null ? NOTHING : f.apply(s);
	}

	private static String dye(java.util.function.Function<DemonDyes.Dye, String> f) {
		DemonDyes.Dye d = hunted();
		return d == null ? NOTHING : f.apply(d);
	}

	/** The dye you hunt: pinned to the HUD, first one you are farming right now. */
	static DemonDyes.@Nullable Dye hunted() {
		DemonDyes.Dye first = null;
		for (DemonDyes.Dye d : DemonDyes.all()) {
			if (!DemonDyes.saved(d).pinned) continue;
			DemonDyeSession s = DemonDyeSession.of(d);
			if (s != null && s.farming()) return d;
			if (first == null) first = d;
		}
		return first;
	}

	static String fill(String text) {
		long now = System.currentTimeMillis();
		if (now - knownAt > 1000) {
			knownAt = now;
			KNOWN.clear();
		}
		Matcher m = TOKEN.matcher(text);
		StringBuilder b = new StringBuilder();
		while (m.find()) {
			Supplier<String> v = VALUES.get(m.group(1));
			String value = v == null ? m.group() : KNOWN.computeIfAbsent(m.group(1), _ -> {
				try {
					return v.get();
				} catch (RuntimeException _) {
					return NOTHING;
				}
			});
			m.appendReplacement(b, Matcher.quoteReplacement(value));
		}
		return m.appendTail(b).toString();
	}

	/** The lines for the inventory or the world; {@code world}: drawn in 3D over the buddy. */
	static List<Shown> lines(DemonBuddySettings s, boolean world) {
		List<Shown> out = new ArrayList<>(s.lines.size());
		for (DemonBuddySettings.Line l : s.lines) {
			if (l.text.isBlank() || (world ? "INV" : "F5").equals(l.where)) continue;
			out.add(paint(l, world));
		}
		return out;
	}

	static Shown paint(DemonBuddySettings.Line l, boolean world) {
		DemonNameLook.Part p = new DemonNameLook.Part();
		boolean dark = "DARK".equals(l.box);
		p.box = DemonNameBox.BOXES.contains(l.box) ? l.box : DemonNameBox.NONE;
		switch (l.style) {
			case "RAINBOW" -> {
				p.colors.addAll(List.of("#FF6B7A", "#FFB14F", "#FFE45C", "#7BE07A", "#5CC3FF", "#B98CFF"));
				p.effect = "WAVE";
			}
			case "GRADIENT" -> p.colors.addAll(List.of(l.c1, l.c2));
			default -> p.colors.add(l.c1);
		}
		return new Shown(DemonNameLook.paint(fill(l.text), p, System.currentTimeMillis(), Style.EMPTY, world), dark);
	}
}
