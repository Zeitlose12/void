package de.hysky.skyblocker.voidmod;

import java.util.List;

/**
 * Where every piece of an aura is at a moment in time. Pure maths without any Minecraft class: the same time gives the same
 * picture for everyone. Units are player pixels (a player is 32 high), feet at 0, y up, the player looks towards +z.
 */
public final class DemonAuraMotion {
	/** The models in demon/auras.bin, in that order. */
	public enum Model {
		BLOSSOM, PETAL, FEATHER, ARROW, CRESCENT, CRYSTAL, SHARD, CLUSTER, LEAF, WREATH, SKULL, FLAME(true), CUBE(true), STAR(true),
		KOI, KOITAIL, KOI2, KOITAIL2, BUBBLE(true), FIN, DROP(true), PUFF, RAVEN, WING_R, WING_L, PLUME, HALO;

		/** Always at full brightness (fire, sparks, drops). */
		public final boolean bright;

		Model() {
			this(false);
		}

		Model(boolean bright) {
			this.bright = bright;
		}
	}

	/** Flat pictures on the ground, about a player pixel above it (closer and they flicker with the block below). */
	public enum Flat { LIGHT, SEAL, WATER }

	/** One aura: its key (saved and sent), its name and line in the menu, and the ready-made colours. */
	public record Aura(String id, String name, String text, boolean simple, int[] colors) {}

	public static final List<Aura> AURAS = List.of(
			new Aura("KOI", "Koi", "Two koi swim calmly around you.", true, new int[]{0xFF6A2C, 0xFF6AD5, 0xF2B632, 0x4F8DFF}),
			new Aura("SHARK", "Shark Fin", "Something is circling you.", true, new int[]{0x6F87A3, 0x2B2E39, 0xF58BB8, 0xE8EDF5}),
			new Aura("SHADOW", "Shadow", "Black smoke rises from the ground.", true, new int[]{0x1D1A26, 0x3D0F1A, 0x24134A, 0x0F2F33}),
			new Aura("RAVENS", "Ravens", "Two black ravens keep watch over you.", true, new int[]{0x1D1B25, 0xE9E6EF, 0x3A1020, 0x1A2140}),
			new Aura("HALO", "Black Halo", "A broken black halo over your head.", true, new int[]{0x9B6BFF, 0xFF3B4E, 0xF2F4F8, 0xFFB02E}),
			new Aura("SAKURA", "Sakura", "Cherry blossoms climb around you in two spirals.", false, new int[]{0xF58BB8, 0xFFF0F4, 0xC78BFF, 0xFF5F7A}),
			new Aura("HUNTRESS", "Moon Huntress", "A crescent moon at your back, arrows and griffin feathers around you.", false, new int[]{0xC9D8F5, 0xF6D27A, 0xF59AC8, 0x8FB0FF}),
			new Aura("GEODE", "Geode", "Amethyst crystals circle you on two tilted rings.", false, new int[]{0xA678FF, 0x5FC8FF, 0x5FE0A0, 0xFF6F8F}),
			new Aura("GROVE", "World Tree", "Roots, leaves and fireflies - you brought the forest with you.", false, new int[]{0x6FBF3F, 0xE0A030, 0xD9583A, 0x4FC0A0}),
			new Aura("HELLGATE", "Hellgate", "Two horned skulls circle a glowing seal.", false, new int[]{0xFF5A2C, 0xFF4F9A, 0x8F5CFF, 0x4FB4FF}));

	/** Receives the pieces. Rotations in radians, applied as Y, then X, then Z. */
	public interface Out {
		void piece(Model model, int color, double x, double y, double z, double rx, double ry, double rz, double scale);

		void glow(double x, double y, double z, double size, double alpha, int color);

		void flat(Flat kind, double y, double size, double turn, double alpha, int color);
	}

	private static final double T = Math.PI * 2;

	private DemonAuraMotion() {}

	public static Aura byId(String id) {
		for (Aura a : AURAS) if (a.id().equals(id)) return a;
		return null;
	}

	/** Fixed "random" numbers from 0 to 1. */
	private static double rnd(double a, double b) {
		double h = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
		return h - Math.floor(h);
	}

	private static double rnd(double a) {
		return rnd(a, 0);
	}

	/** Grows at the start and shrinks at the end of a piece's way. */
	private static double ease(double u) {
		return Math.min(1, Math.min(u / 0.12, (1 - u) / 0.14));
	}

	private static double part(double v) {
		return v % 1;
	}

	private static int count(double n) {
		return (int) Math.floor(n + 0.5);
	}

	private static double sin(double v) {
		return Math.sin(v);
	}

	private static double cos(double v) {
		return Math.cos(v);
	}

	/** How many of the big things (fish, ravens, skulls, fins) an amount means: 1 at the lowest, up to four. */
	static int many(double amount, int normal) {
		int more = amount < 0.75 ? -1 : amount < 1.15 ? 0 : amount < 1.35 ? 1 : 2;
		return Math.max(1, normal + more);
	}

	/** {@code t} seconds (already times the speed), {@code amount} and {@code size} 1 = normal. */
	public static void draw(String id, double t, double amount, double size, int color, Out out) {
		draw(id, t, amount, amount, size, color, out);
	}

	/** {@code picked}: the amount the player chose, also when {@code amount} is lower because the player is far away. */
	public static void draw(String id, double t, double amount, double picked, double size, int color, Out out) {
		switch (id) {
			case "KOI" -> koi(t, amount, picked, size, color, out);
			case "SHARK" -> shark(t, amount, picked, size, color, out);
			case "SHADOW" -> shadow(t, amount, size, color, out);
			case "RAVENS" -> ravens(t, amount, picked, size, color, out);
			case "HALO" -> halo(t, amount, picked, size, color, out);
			case "SAKURA" -> sakura(t, amount, size, color, out);
			case "HUNTRESS" -> huntress(t, amount, picked, size, color, out);
			case "GEODE" -> geode(t, amount, size, color, out);
			case "GROVE" -> grove(t, amount, size, color, out);
			case "HELLGATE" -> hellgate(t, amount, picked, size, color, out);
			default -> { }
		}
	}

	private static void sakura(double t, double amount, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 52, 0, 0.34, c);
		int n = count(20 * amount);
		for (int k = 0; k < 2; k++) {
			for (int i = 0; i < n; i++) {
				double u = part((double) i / n + t * 0.075);
				double a = k * Math.PI + u * T * 1.75 + t * 0.35;
				double r = (12.5 + 2.6 * sin(u * Math.PI) - 3.4 * u * u) * size;
				double y = 1 + u * 37;
				double s = ease(u);
				if (i % 3 == 0) {
					o.piece(Model.BLOSSOM, c, cos(a) * r, y, sin(a) * r, 0.5 + sin(t * 1.3 + i) * 0.5, -a + t * 0.8, 0.45, s * 0.92);
				} else {
					double j = rnd(i, k) * 2.4 - 1.2;
					o.piece(Model.PETAL, c, cos(a + j * 0.08) * (r + j), y + j, sin(a + j * 0.08) * (r + j), t * 1.7 + i * 2.1, i + t, t * 1.1 + i, s * 0.86);
				}
				if (i % 6 == 0 && k == 0) o.glow(cos(a) * r, y, sin(a) * r, 9, 0.2 * s, c);
			}
		}
		int f = count(12 * amount);
		for (int i = 0; i < f; i++) {
			double u = part(rnd(i, 7) + t * 0.1);
			double a = rnd(i, 8) * T + t * 0.25 + sin(t + i) * 0.3;
			double r = (15 + rnd(i, 9) * 5) * size;
			o.piece(Model.PETAL, c, cos(a) * r, 38 * (1 - u), sin(a) * r, t * 2 + i, t + i * 3, sin(t * 2 + i), ease(u) * 0.7);
		}
		int g = count(16 * amount);
		for (int i = 0; i < g; i++) {
			double a = i * 2.4 + rnd(i);
			double r = (7 + rnd(i, 3) * 8) * size;
			o.piece(Model.PETAL, c, cos(a) * r, 1.3, sin(a) * r, 1.57, i, 0, 0.62);
		}
	}

	private static void huntress(double t, double amount, double picked, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 50, 0, 0.24, c);
		double y = 27.5 + sin(t * 1.2) * 0.7;
		o.piece(Model.CRESCENT, c, 1.5, y + 1, -9 * size, 0, sin(t * 0.6) * 0.14, 0.2 + sin(t * 0.8) * 0.05, 1.85 * size);
		o.glow(0, y + 1, -10.5 * size, 62 * size, 0.46, c);
		int arrows = many(picked, 3);
		for (int i = 0; i < arrows; i++) {
			double a = t * 1.9 + i * T / arrows;
			double r = 15 * size;
			o.piece(Model.ARROW, c, cos(a) * r, 16 + sin(a + 0.6) * 5.5, -sin(a) * r, -Math.PI / 2 + cos(a + 0.6) * 0.34, a + Math.PI, 0, 0.98);
			for (int j = 1; j <= 2; j++) o.glow(cos(a - j * 0.3) * r, 16 + sin(a - j * 0.3 + 0.6) * 5.5, -sin(a - j * 0.3) * r, 7 - j * 2, 0.3, c);
		}
		int n = count(9 * amount);
		for (int i = 0; i < n; i++) {
			double u = part((double) i / n + t * 0.045);
			double a = i * 2.4 + t * 0.4;
			double r = (12.5 + rnd(i) * 4) * size;
			o.piece(Model.FEATHER, c, cos(a) * r, 36 * (1 - u) + 1, sin(a) * r, 0.7 + sin(t * 1.6 + i) * 0.45, -a, sin(t * 1.1 + i * 2) * 0.6, ease(u) * 0.95);
		}
		int s = count(22 * amount);
		for (int i = 0; i < s; i++) {
			double a = rnd(i, 1) * T + t * 0.08;
			double r = (9 + rnd(i, 2) * 10) * size;
			double w = Math.pow(Math.max(0, sin(t * 1.7 + i * 1.9)), 3);
			o.piece(Model.STAR, c, cos(a) * r, 2 + rnd(i, 3) * 38, sin(a) * r, 0, t * 0.4, 0, w);
		}
	}

	private static void geode(double t, double amount, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 56, 0, 0.36, c);
		int big = count(6 * amount);
		for (int i = 0; i < big; i++) {
			double a = 0.7 * t + i * T / big;
			double x = cos(a) * 15 * size;
			double z = sin(a) * 15 * size;
			double y = 19 + x * 0.34 + sin(t * 1.8 + i * 1.7) * 0.8;
			o.piece(Model.CRYSTAL, c, x, y, z, 0.12, t * 1.1 + i, -0.3, 1.05);
			o.glow(x, y, z, 11, 0.2 + 0.14 * sin(t * 2 + i), c);
		}
		int small = count(13 * amount);
		for (int i = 0; i < small; i++) {
			double a = -1.05 * t + i * T / small + 0.4;
			double x = cos(a) * 12 * size;
			o.piece(Model.SHARD, c, x, 14 - x * 0.42 + sin(t * 1.8 + i * 1.7) * 0.8, sin(a) * 12 * size, t + i, a, 0.5 + i, 0.62 + 0.28 * rnd(i));
		}
		int ground = Math.max(4, count(8 * amount));
		for (int i = 0; i < ground; i++) {
			double a = i * T / ground + 0.2 + rnd(i) * 0.3;
			double r = (12 + rnd(i, 2) * 4) * size;
			double s = 0.72 + 0.38 * Math.max(0, sin(t * 0.9 + i * 2.1));
			o.piece(Model.CLUSTER, c, cos(a) * r, 2.3 * s, sin(a) * r, 0, i * 1.7, 0, s);
		}
		int dust = count(24 * amount);
		for (int i = 0; i < dust; i++) {
			double u = part(rnd(i, 4) + t * 0.09);
			double a = rnd(i, 5) * T + t * 0.3;
			double r = (8 + rnd(i, 6) * 9) * size;
			o.piece(Model.CUBE, c, cos(a) * r, u * 36, sin(a) * r, t + i, t, 0, ease(u) * 0.8);
		}
	}

	private static void grove(double t, double amount, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 54, 0, 0.2, 0xFFD95E);
		o.piece(Model.WREATH, c, 0, 1.6, 0, 0, t * 0.12, 0, size);
		int n = count(28 * amount);
		for (int i = 0; i < n; i++) {
			double u = part((double) i / n + t * 0.06);
			double a = u * T * 1.4 + i * 2.6 + t * 0.2;
			double r = (10.5 + u * 5) * size;
			o.piece(Model.LEAF, c, cos(a) * r, 3 + u * 33, sin(a) * r, 0.9 + sin(t * 1.5 + i) * 0.7, -a + t * 0.4, sin(t + i * 1.3) * 0.9, ease(u) * 0.9);
		}
		int f = Math.min(34, count(16 * amount));
		for (int i = 0; i < f; i++) {
			double k = i * 1.37;
			double x = sin(t * 0.5 + k * 3) * 11 + sin(t * 0.9 + k) * 5;
			double z = cos(t * 0.43 + k * 2) * 11 + cos(t * 0.8 + k * 4) * 5;
			// never through the player
			double d = Math.max(1, 7 / Math.max(0.1, Math.hypot(x, z)));
			double y = 17 + sin(t * 0.6 + k * 5) * 15;
			double b = 0.45 + 0.55 * Math.max(0, sin(t * 2.2 + k * 7));
			o.piece(Model.CUBE, 0xFFE27A, x * d * size, y, z * d * size, 0, t, 0, 0.9);
			o.glow(x * d * size, y, z * d * size, 8 * b + 2, 0.8 * b, 0xFFD95E);
		}
	}

	private static void hellgate(double t, double amount, double picked, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 62, 0, 0.22, c);
		o.flat(Flat.SEAL, 1.2, 46 * size * (1 + 0.02 * sin(t * 3)), t * 0.35, 0.42 + 0.1 * sin(t * 1.6), c);
		int skulls = many(picked, 2);
		for (int i = 0; i < skulls; i++) {
			double a = -t * 0.8 - i * T / skulls;
			double r = 15.5 * size;
			double y = 17 + sin(t * 1.5 + i * 2.1) * 4.5;
			o.piece(Model.SKULL, c, cos(a) * r, y, sin(a) * r, 0.05, -a + Math.PI - 0.95, sin(t * 2 + i) * 0.08, 1.2);
			o.glow(cos(a) * r, y, sin(a) * r, 17, 0.4, c);
			int n = count(3 * amount);
			for (int j = 0; j < n; j++) {
				double k = 0.24 + j * 0.13;
				double f = sin(t * 9 + j * 2 + i) * 0.12;
				o.piece(Model.FLAME, c, cos(a + k) * r, y + 0.6 + sin(t * 7 + j) * 0.5, sin(a + k) * r, 0, -a - k, 1.1, Math.max(0.05, (1 - (double) j / n) * 0.95 + f));
			}
			o.glow(cos(a + 0.4) * r, y, sin(a + 0.4) * r, 12, 0.28, c);
		}
		int e = count(12 * amount);
		for (int i = 0; i < e; i++) {
			double u = part(rnd(i, 1) + t * (0.12 + 0.1 * rnd(i, 2)));
			double a = rnd(i, 3) * T + u * 1.6;
			double r = (8 + rnd(i, 4) * 11) * size;
			o.piece(Model.CUBE, c, cos(a) * r, u * 38, sin(a) * r, t * 2 + i, t + i, 0, (1 - u) * 1.15);
		}
	}

	private static void koi(double t, double amount, double picked, double size, int c, Out o) {
		int fish = many(picked, 2);
		for (int i = 0; i < fish; i++) {
			double a = t * 0.85 + i * T / fish;
			double r = 15.5 * size;
			double y = 17 + sin(t * 0.9 + i * 2.4) * 7;
			double s = 1.12 * size;
			double w = sin(t * 5 + i) * 0.16;
			double turn = -a + w * 0.5;
			double x = cos(a) * r;
			double z = sin(a) * r;
			double k = -4.5 * s;
			double lean = -cos(t * 0.9 + i * 2.4) * 0.32;
			o.piece(i % 2 == 0 ? Model.KOI : Model.KOI2, c, x, y, z, lean, turn, 0, s);
			o.piece(i % 2 == 0 ? Model.KOITAIL : Model.KOITAIL2, c, x + sin(turn) * k, y, z + cos(turn) * k, lean, turn - w * 3.4, 0, s);
		}
		int n = count(6 * amount);
		for (int i = 0; i < n; i++) {
			double u = part(rnd(i, 1) + t * 0.12);
			double a = rnd(i, 2) * T + sin(t + i) * 0.2;
			double r = (12 + rnd(i, 3) * 5) * size;
			o.piece(Model.BUBBLE, c, cos(a) * r, u * 36, sin(a) * r, 0, 0.4, 0, ease(u) * (0.7 + rnd(i) * 0.6));
		}
	}

	private static void shark(double t, double amount, double picked, double size, int c, Out o) {
		o.flat(Flat.WATER, 1.1, 46 * size, t * 0.12, 0.9, 0xFFFFFF);
		double r = 17.2 * size;
		int fins = many(picked, 1);
		int n = count(9 * amount);
		for (int f = 0; f < fins; f++) {
			double a = t * 1.15 + f * T / fins;
			o.piece(Model.FIN, c, cos(a) * r, 5.6 + sin(t * 1.7 + f * 2) * 1.1, sin(a) * r, 0, -a, sin(t * 2 + f) * 0.1 - 0.12, 1.75 * size);
			for (int i = 0; i < n; i++) {
				double u = part((double) i / n + t * 1.1);
				double b = a - 0.16 - u * 0.75;
				double off = (i % 2 == 1 ? 1 : -1) * (1.2 + u * 3);
				o.piece(Model.DROP, c, cos(b) * (r + off), 0.6 + sin(u * Math.PI) * 4.2, sin(b) * (r + off), 0, t, 0, 1 - u * 0.8);
			}
		}
	}

	private static void shadow(double t, double amount, double size, int c, Out o) {
		o.flat(Flat.LIGHT, 0.9, 54, 0, 0.8, 0x000000);
		int n = count(26 * amount);
		for (int i = 0; i < n; i++) {
			double u = part((double) i / n + t * 0.11);
			double a = i * 2.4 + u * 1.5 + t * 0.15;
			double r = (9 + rnd(i, 2) * 6.5 + u * 1.5) * size;
			o.piece(Model.PUFF, c, cos(a) * r, 0.8 + u * 22, sin(a) * r, t * 0.5 + i, i, t * 0.4, Math.min(1, u / 0.08) * (1 - u) * 1.35 * (0.6 + rnd(i, 4) * 0.6));
		}
		int h = Math.min(16, count(12 * amount));
		for (int i = 0; i < h; i++) {
			double u = part((double) i / h + t * 0.09);
			double a = i * 2.4 + 0.8 - u * 1.2 + t * 0.12;
			double r = (9 + rnd(i, 6) * 5) * size;
			o.glow(cos(a) * r, 2 + u * 20, sin(a) * r, 17 + u * 8, Math.min(1, u / 0.12) * (1 - u) * 0.85, c);
		}
	}

	private static void ravens(double t, double amount, double picked, double size, int c, Out o) {
		int birds = many(picked, 2);
		for (int i = 0; i < birds; i++) {
			double a = t * 1.05 + i * T / birds;
			double r = 16.5 * size;
			double y = 25 + sin(t * 0.8 + i * 2) * 4;
			double x = cos(a) * r;
			double z = sin(a) * r;
			double flap = sin(t * (7 + i) + i * 2) * 0.62 + 0.1;
			double s = 1.05 * size;
			double lean = 0.22;
			o.piece(Model.RAVEN, c, x, y, z, 0, -a, lean, s);
			o.piece(Model.WING_R, c, x, y + 0.5, z, 0, -a, flap + lean, s);
			o.piece(Model.WING_L, c, x, y + 0.5, z, 0, -a, -flap + lean, s);
		}
		int n = count(4 * amount);
		for (int i = 0; i < n; i++) {
			double u = part((double) i / n + t * 0.06);
			double a = i * 2.4 + t * 0.3;
			double r = (11 + rnd(i) * 4) * size;
			o.piece(Model.PLUME, c, cos(a) * r, 27 * (1 - u) + 1, sin(a) * r, 0.9 + sin(t * 1.7 + i) * 0.5, -a, sin(t * 1.2 + i) * 0.7, ease(u));
		}
	}

	private static void halo(double t, double amount, double picked, double size, int c, Out o) {
		double y = 36.6 + sin(t * 1.3) * 0.6;
		o.piece(Model.HALO, c, 0, y, -0.6, -0.2 + sin(t * 0.9) * 0.03, t * 0.45, 0, 1.08 * size);
		o.glow(0, y, -0.6, 21 * size, 0.22, c);
		int n = count(4 * amount * picked * picked);
		for (int i = 0; i < n; i++) {
			double u = part((double) i / n + t * 0.16);
			double a = i * 2.4 + t * 0.45;
			o.piece(Model.CUBE, 0x1B1822, cos(a) * 6.6 * size, y - u * 8, sin(a) * 6.6 * size, t + i, t, 0, ease(u) * 0.9);
		}
	}
}
