package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * A custom name look: colours, effect and style for the three parts of a name tag - the SkyBlock level "[545]", the rank
 * "[MVP+]" and the name - plus an optional symbol in front. Only colours and style, never own text, so nobody can fake a
 * rank or write something else over their name. The server (worker) checks the same rules as {@link #clean}.
 */
public final class DemonNameLook {
	/** Symbols that can stand in front of the name (fixed list, the worker accepts only these). */
	public static final List<String> SYMBOLS = List.of("", "✦", "◆", "★", "☆", "♥", "❤", "✿", "❀", "☾", "♪", "♫", "⚡", "☀", "❄", "✧", "♦", "⚔", "✪", "☠");
	public static final List<String> EFFECTS = List.of("NONE", "WAVE", "SHIMMER", "PULSE");
	public static final String[] PART_NAMES = {"level", "rank", "name"};
	private static final Gson GSON = new Gson();

	private DemonNameLook() {}

	/** One part of the name tag. */
	public static final class Part {
		public List<String> colors = new ArrayList<>();
		/** true = the colours run as a gradient over the letters; false = only the first colour. */
		public boolean gradient = true;
		public String effect = "NONE";
		/** 1 (slow) to 5 (fast). */
		public int speed = 2;
		public boolean bold;
		public boolean italic;
		public boolean underline;
		public boolean strike;
		/** The sign behind the letters (see {@link DemonNameBox#BOXES}). */
		public String box = DemonNameBox.NONE;
		/** Small capitals. */
		public boolean small;
		public boolean head = true;
		public boolean tab = true;
		public boolean chat = true;

		/** False when Demon should leave this part as Hypixel sends it (no colours chosen). */
		public boolean active() {
			return !colors.isEmpty();
		}

		public Part copy() {
			Part p = new Part();
			p.colors = new ArrayList<>(colors);
			p.gradient = gradient;
			p.effect = effect;
			p.speed = speed;
			p.bold = bold;
			p.italic = italic;
			p.underline = underline;
			p.strike = strike;
			p.box = box;
			p.small = small;
			p.head = head;
			p.tab = tab;
			p.chat = chat;
			return p;
		}
	}

	/** A saved look ("Demon pink", "Sunset", ...). */
	public static final class Look {
		public String title = "Look";
		public String symbol = "";
		public Part level = new Part();
		public Part rank = new Part();
		public Part name = new Part();
		/** Set by the owner of the look: other Demon players see it even where SBO colours this name too. */
		public boolean overSbo;

		public Part part(int i) {
			return i == 0 ? level : i == 1 ? rank : name;
		}

		public Look copy() {
			Look l = GSON.fromJson(GSON.toJson(this), Look.class);
			return clean(l) == null ? new Look() : l;
		}
	}

	/** Where a name is shown. */
	public enum Where { HEAD, TAB, CHAT }

	/** The four looks every player starts with; the first takes the title screen colours you already had. */
	public static List<Look> defaults(List<String> titleColors, boolean bold, boolean wave) {
		List<Look> looks = new ArrayList<>();
		looks.add(look("Demon pink", titleColors.isEmpty() ? List.of("#FF6AD5", "#C77DFF", "#9B6BFF") : titleColors, bold, wave ? "WAVE" : "NONE"));
		looks.add(look("Sunset", List.of("#FFAA00", "#FF5555"), true, "NONE"));
		looks.add(look("Ocean", List.of("#55FFFF", "#5555FF"), true, "WAVE"));
		looks.add(look("Toxic", List.of("#55FF55", "#FFFF55"), true, "SHIMMER"));
		return looks;
	}

	private static Look look(String title, List<String> colors, boolean bold, String effect) {
		Look l = new Look();
		l.title = title;
		l.name.colors = new ArrayList<>(colors);
		l.name.bold = bold;
		l.name.effect = effect;
		fillLevelAndRank(l);
		return l;
	}

	/** The ready-made looks colour level and rank like the name, bold too. */
	static void fillLevelAndRank(Look l) {
		for (Part p : new Part[]{l.level, l.rank}) {
			p.colors = new ArrayList<>(l.name.colors);
			p.gradient = l.name.gradient;
			p.effect = l.name.effect;
			p.speed = l.name.speed;
			p.bold = l.name.bold;
		}
	}

	/** Once: ready-made looks filled before level and rank got bold too (same colours as the name, still not bold). */
	static boolean boldPresets(List<Look> looks) {
		boolean changed = false;
		for (Look l : looks) {
			if (l == null || !PRESET_TITLES.contains(l.title) || !l.name.bold) continue;
			for (Part p : new Part[]{l.level, l.rank}) {
				if (!p.bold && p.colors.equals(l.name.colors)) {
					p.bold = true;
					changed = true;
				}
			}
		}
		return changed;
	}

	/** Titles of the ready-made looks; old saved copies of them only coloured the name. */
	static final java.util.Set<String> PRESET_TITLES = java.util.Set.of("Demon pink", "Sunset", "Ocean", "Toxic");

	/** Once: the ready-made looks saved before level and rank were coloured too get them now (only if both are still empty). */
	static boolean upgradePresets(List<Look> looks) {
		boolean changed = false;
		for (Look l : looks) {
			if (l != null && PRESET_TITLES.contains(l.title) && !l.level.active() && !l.rank.active() && l.name.active()) {
				fillLevelAndRank(l);
				changed = true;
			}
		}
		return changed;
	}

	/** Checks and fixes a look (from a share code, the settings file or the server); null if it can't be used at all. */
	public static @Nullable Look clean(@Nullable Look l) {
		if (l == null) return null;
		if (l.title == null || l.title.isBlank()) l.title = "Look";
		if (l.title.length() > 24) l.title = l.title.substring(0, 24);
		if (l.symbol == null || !SYMBOLS.contains(l.symbol)) l.symbol = "";
		if (l.level == null) l.level = new Part();
		if (l.rank == null) l.rank = new Part();
		if (l.name == null) l.name = new Part();
		for (Part p : new Part[]{l.level, l.rank, l.name}) {
			List<String> ok = new ArrayList<>();
			if (p.colors != null) {
				for (String c : p.colors) {
					Integer rgb = VoidNameStyle.color(c);
					if (rgb != null && ok.size() < 5) ok.add(String.format(Locale.ROOT, "#%06X", rgb));
				}
			}
			p.colors = ok;
			if (p.effect == null || !EFFECTS.contains(p.effect)) p.effect = "NONE";
			if (p.box == null || !DemonNameBox.BOXES.contains(p.box)) p.box = DemonNameBox.NONE;
			p.speed = Math.max(1, Math.min(5, p.speed));
		}
		return l;
	}

	// ---- share codes: "DEMON:" + base64 of the look ----

	public static String shareCode(Look l) {
		return "DEMON:" + Base64.getEncoder().encodeToString(GSON.toJson(l).getBytes(StandardCharsets.UTF_8));
	}

	public static @Nullable Look fromShareCode(String code) {
		try {
			String c = code.strip();
			if (!c.startsWith("DEMON:")) return null;
			String json = new String(Base64.getDecoder().decode(c.substring(6)), StandardCharsets.UTF_8);
			if (json.length() > 4000) return null;
			return clean(GSON.fromJson(json, Look.class));
		} catch (RuntimeException _) {
			return null;
		}
	}

	/** The look as the server stores it (no title - that is only for your own list). */
	public static JsonObject toServer(Look l) {
		JsonObject o = GSON.toJsonTree(l).getAsJsonObject();
		o.remove("title");
		// "Show my Demon name instead of my SBO name" is one setting for all your looks
		o.addProperty("overSbo", VoidSettings.get().nameOverSbo);
		return o;
	}

	public static @Nullable Look fromServer(@Nullable JsonElement e) {
		if (e == null || !e.isJsonObject()) return null;
		try {
			return clean(GSON.fromJson(e, Look.class));
		} catch (RuntimeException _) {
			return null;
		}
	}

	public static @Nullable Look fromJson(String json) {
		try {
			return fromServer(JsonParser.parseString(json));
		} catch (RuntimeException _) {
			return null;
		}
	}

	// ---- drawing the colours ----

	/**
	 * The part's text in its colours and style at this moment. {@code now} = 0 gives the still version (chat): no
	 * movement, the gradient as it is.
	 */
	public static MutableComponent paint(String text, Part p, long now, Style base) {
		return paint(text, p, now, base, false);
	}

	/** {@code world}: drawn over a player's head instead of on the screen. */
	public static MutableComponent paint(String text, Part p, long now, Style base, boolean world) {
		if (DemonNameBox.boxed(p)) return DemonNameBox.paint(text, p, now, base, world);
		if (p.small) base = DemonNameBox.small(base);
		MutableComponent out = Component.empty();
		int n = text.length();
		int[] cols = colors(p);
		for (int i = 0; i < n; i++) {
			int rgb = color(cols, p, i, n, now);
			Style st = base.withColor(rgb).withBold(p.bold ? Boolean.TRUE : base.isBold()).withItalic(p.italic ? Boolean.TRUE : base.isItalic())
					.withUnderlined(p.underline ? Boolean.TRUE : base.isUnderlined()).withStrikethrough(p.strike ? Boolean.TRUE : base.isStrikethrough());
			out.append(Component.literal(text.substring(i, i + 1)).withStyle(st));
		}
		return out;
	}

	public static int[] colors(Part p) {
		int[] c = new int[Math.max(1, p.colors.size())];
		for (int i = 0; i < p.colors.size(); i++) {
			Integer v = VoidNameStyle.color(p.colors.get(i));
			c[i] = v == null ? 0xFFFFFF : v;
		}
		if (p.colors.isEmpty()) c[0] = 0xFFFFFF;
		return c;
	}

	/** Colour of letter i of n. */
	public static int color(int[] cols, Part p, int i, int n, long now) {
		float base = n <= 1 ? 0f : i / (float) (n - 1);
		float speed = 0.4f + p.speed * 0.35f;
		boolean still = now == 0;
		String effect = still && !"NONE".equals(p.effect) ? "NONE" : p.effect;
		if (!p.gradient || cols.length == 1) {
			int c = cols[0];
			return switch (effect) {
				case "SHIMMER" -> mix(c, 0xFFFFFF, shimmer(base, now, speed));
				case "PULSE" -> mix(c, 0xFFFFFF, pulse(now, speed));
				default -> c;
			};
		}
		return switch (effect) {
			case "WAVE" -> at(cols, (float) ((Math.sin(now / 1000.0 * speed * 2.2 - base * Math.PI * 2) + 1) / 2));
			case "SHIMMER" -> mix(at(cols, base), 0xFFFFFF, shimmer(base, now, speed));
			case "PULSE" -> mix(at(cols, base), 0xFFFFFF, pulse(now, speed));
			default -> at(cols, base);
		};
	}

	private static float shimmer(float base, long now, float speed) {
		// a bright stripe runs over the letters, then a short break
		float pos = (float) ((now / 1000.0 * speed * 0.8) % 1.6) - 0.3f;
		float d = Math.abs(base - pos);
		return d > 0.18f ? 0f : (1f - d / 0.18f) * 0.75f;
	}

	private static float pulse(long now, float speed) {
		return (float) ((Math.sin(now / 1000.0 * speed * 2.5) + 1) / 2) * 0.35f;
	}

	public static int at(int[] cols, float t) {
		float x = Math.max(0f, Math.min(1f, t)) * (cols.length - 1);
		int i = Math.min(cols.length - 2, (int) x);
		return mix(cols[i], cols[i + 1], x - i);
	}

	public static int mix(int a, int b, float f) {
		int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
		int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
		int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
		return (r << 16) | (g << 8) | bl;
	}

	/** Grey text like Hypixel's plain parts, for parts without own colours in the previews. */
	public static Style plain(int rgb) {
		return Style.EMPTY.withColor(rgb);
	}
}
