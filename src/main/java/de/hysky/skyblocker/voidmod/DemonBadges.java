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

	/** The badge line of a player (moving colours), or null when they have none or SBO shows its own line there. */
	public static @Nullable Component line(@Nullable UUID player, Object renderState) {
		if (player == null) return null;
		String key = DemonNames.badgeOf(player);
		Badge b = key == null ? null : BADGES.get(key);
		if (b == null || sboLine(renderState)) return null;
		DemonNameLook.Part part = new DemonNameLook.Part();
		part.colors = new java.util.ArrayList<>(b.colors());
		part.effect = b.effect();
		part.speed = 2;
		part.bold = true;
		return DemonNameLook.paint(b.text(), part, System.currentTimeMillis(), Style.EMPTY);
	}

	/** Holds the player of a render state, set when the state is filled for an entity. */
	public interface Holder {
		@Nullable UUID demon$badgePlayer();

		void demon$setBadgePlayer(@Nullable UUID player);
	}

	// ---- SBO: when SBO draws its own line over this name, the badge stays away ----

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

	private static boolean sboLine(Object state) {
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
