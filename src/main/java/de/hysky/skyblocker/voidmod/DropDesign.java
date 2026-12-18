package de.hysky.skyblocker.voidmod;

import java.awt.Color;

/**
 * The looks a drop card can have. Colors are ARGB without alpha (0xRRGGBB).
 */
public enum DropDesign {
	RNG("RNG", "RNG DROP!", 0xC77DFF, 0x2A1640),
	SLAYER("Slayer", "SLAYER DROP!", 0xFF5A5A, 0x2A0C0C),
	DYE("Dye", "DYE DROP!", 0x5DCAA5, 0x0B2A22),
	TROPHY("Trophy", "TROPHY FISH!", 0x85D8FF, 0x0C2030),
	GOLD("Gold", "CRAZY RARE!", 0xFAC775, 0x2B1A05),
	RAINBOW("Rainbow", "RARE DROP!", 0xFFFFFF, 0x120E1C),
	CRIMSON("Crimson", "INSANE DROP!", 0xFF3030, 0x2A0505),
	/** Mining only: an ore shakes, bursts, and every drop pops out. */
	ORE("Ore", "MINING DROP!", 0x7FD8FF, 0x0C1E2A),
	/** Mining only: the real Frozen Corpse shakes and its loot pops out. */
	CORPSE("Corpse", "CORPSE LOOT!", 0x3AA8F0, 0x0B1830);

	public final String label;
	public final String title;
	public final int color;
	public final int background;

	DropDesign(String label, String title, int color, int background) {
		this.label = label;
		this.title = title;
		this.color = color;
		this.background = background;
	}

	public DropDesign next() {
		return values()[(ordinal() + 1) % values().length];
	}

	/** Next design for a drop in your list: dye and trophy are only for dyes and trophy fish / frogs. */
	public DropDesign nextForDrop() {
		return nextForDrop(false);
	}

	/** Same, and Ore / Corpse only for drops in the Mining category. */
	public DropDesign nextForDrop(boolean mining) {
		DropDesign d = next();
		while (d == DYE || d == TROPHY || !mining && d.miningOnly()) d = d.next();
		return d;
	}

	/** Ore and Corpse are only for drops in the Mining category. */
	public boolean miningOnly() {
		return this == ORE || this == CORPSE;
	}

	/** Accent color at a moment in time; only the rainbow design changes over time. */
	public int color(long ms, int index) {
		if (this != RAINBOW) return color;
		float hue = (ms / 1000f * 0.5f + index * 0.07f) % 1f;
		return Color.HSBtoRGB(hue, 0.8f, 1f) & 0xFFFFFF;
	}

	public static DropDesign byName(String name, DropDesign fallback) {
		for (DropDesign d : values()) if (d.name().equalsIgnoreCase(name)) return d;
		return fallback;
	}
}
