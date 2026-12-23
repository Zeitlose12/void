package de.hysky.skyblocker.voidmod;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * Badges: a small line over a player's name tag ("◆ Demon Owner"). Only given out by Grundsteuer on the Demon server (a
 * table there, by UUID) - the mod can't set one, so nobody can give themselves a badge. Only Demon players see them, and
 * never over a name SBO already shows its own line for (SBO goes first).
 */
public final class DemonBadges {
	/** Line height and text height of a name tag in world units (9 px font, 0.025 scale). */
	public static final float LINE = 9.0f * 1.15f * 0.025f;

	private record Badge(String text, List<String> colors, String effect) {}

	/** The badges that exist. The server only hands out these keys. */
	private static final Map<String, Badge> BADGES = Map.of(
			"owner", new Badge("◆ Demon Owner", List.of("#FF6AD5", "#C77DFF", "#9B6BFF"), "SHIMMER"),
			"homie", new Badge("♥ Homie", List.of("#FF9A3C", "#FF5577"), "WAVE"),
			"tester", new Badge("✦ Hellhound", List.of("#FF5555", "#FFAA00"), "WAVE"));

	private DemonBadges() {}

	public static boolean known(@Nullable String key) {
		return key != null && BADGES.containsKey(key);
	}

	/** The badge line of a player (moving colours), or null when they have none. */
	public static @Nullable Component line(@Nullable UUID player) {
		if (player == null) return null;
		String key = DemonNames.badgeOf(player);
		Badge b = key == null ? null : BADGES.get(key);
		if (b == null) return null;
		// Grundsteuer can give a badge other colours (another badge's), the player can give it their own text
		String lookKey = DemonNames.badgeLookOf(player);
		Badge look = lookKey != null && BADGES.containsKey(lookKey) ? BADGES.get(lookKey) : b;
		String own = DemonNames.badgeTextOf(player);
		return paint(own != null ? symbol(look) + own : b.text(), look);
	}

	/** The badge line as it would look with this text (for the Customize name menu). */
	public static @Nullable Component preview(UUID player, @Nullable String text) {
		String key = DemonNames.badgeOf(player);
		Badge b = key == null ? null : BADGES.get(key);
		if (b == null) return null;
		String lookKey = DemonNames.badgeLookOf(player);
		Badge look = lookKey != null && BADGES.containsKey(lookKey) ? BADGES.get(lookKey) : b;
		return paint(text != null && !text.isBlank() ? symbol(look) + text.strip() : b.text(), look);
	}

	/** The badge's normal text ("◆ Demon Owner"), or null without a badge. */
	public static @Nullable String normalText(UUID player) {
		String key = DemonNames.badgeOf(player);
		Badge b = key == null ? null : BADGES.get(key);
		return b == null ? null : b.text();
	}

	private static String symbol(Badge b) {
		int space = b.text().indexOf(' ');
		return space > 0 ? b.text().substring(0, space + 1) : "";
	}

	private static Component paint(String text, Badge look) {
		DemonNameLook.Part part = new DemonNameLook.Part();
		part.colors = new java.util.ArrayList<>(look.colors());
		part.effect = look.effect();
		part.speed = 2;
		part.bold = true;
		return DemonNameLook.paint(text, part, System.currentTimeMillis(), Style.EMPTY);
	}

	/** A badge text as the mod accepts it: at most 20 letters, numbers and a few signs (the server checks words). */
	public static @Nullable String cleanText(@Nullable String text) {
		if (text == null) return null;
		String t = text.strip();
		if (t.isEmpty() || t.length() > 20) return null;
		for (int i = 0; i < t.length(); i++) if (!allowed(t.charAt(i))) return null;
		return t;
	}

	/** A-Z, äöüß, 0-9 and . ' ! & _ + - and space (no look-alike letters from other alphabets). */
	public static boolean allowed(char c) {
		return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "äöüÄÖÜß .'!&_+-".indexOf(c) >= 0;
	}

	/** Holds the player of a render state, set when the state is filled for an entity. */
	public interface Holder {
		@Nullable UUID demon$badgePlayer();

		void demon$setBadgePlayer(@Nullable UUID player);

		/** The aura the Cosmetics menu tries on (only on its own figure). */
		DemonAuras.@Nullable Look demon$auraPreview();

		void demon$setAuraPreview(DemonAuras.@Nullable Look look);
	}

	// ---- SBO: when SBO draws its own line over this name (e.g. a Diana leaderboard), the badge goes one line higher ----

	private static final Map<Class<?>, Method> SBO_LINE = new ConcurrentHashMap<>();
	private static final Method NONE;

	static {
		Method none = null;
		try {
			none = Object.class.getMethod("hashCode");
		} catch (NoSuchMethodException _) {
			// never happens
		}
		NONE = none;
	}

	public static boolean sboLine(Object state) {
		Method m = SBO_LINE.computeIfAbsent(state.getClass(), c -> {
			try {
				return c.getMethod("sbo$getCustomizerLine");
			} catch (NoSuchMethodException | RuntimeException _) {
				return NONE;
			}
		});
		if (m == NONE) return false;
		try {
			return m.invoke(state) != null;
		} catch (ReflectiveOperationException | RuntimeException _) {
			return false;
		}
	}
}
