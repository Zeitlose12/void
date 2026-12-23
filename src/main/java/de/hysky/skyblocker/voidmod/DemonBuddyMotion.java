package de.hysky.skyblocker.voidmod;

import java.util.List;

/**
 * How the buddy moves: every animation is a pure function of time (seconds), without any Minecraft class. Units are player
 * pixels, feet at 0, y up, the buddy looks towards +z; angles in radians.
 */
public final class DemonBuddyMotion {
	/** An animation: its key (saved and sent), its name and group in the menu, and how long one round takes (0 = no fixed end). */
	public record Anim(String id, String name, String group, double length) {}

	public static final List<Anim> ANIMS = List.of(
			new Anim("breathe", "Breathe", "Idle", 0), new Anim("look", "Look around", "Idle", 5), new Anim("sit", "Sit and sway", "Idle", 0),
			new Anim("nap", "Nap", "Idle", 0), new Anim("juggle", "Juggle paint", "Idle", 0), new Anim("twirl", "Twirl", "Idle", 2.6),
			new Anim("paint", "Paint the air", "Idle", 3), new Anim("bubble", "Blow a bubble", "Idle", 3.2),
			new Anim("walk", "Walk", "Move", 0), new Anim("run", "Sprint", "Move", 0), new Anim("sneak", "Sneak", "Move", 0), new Anim("float", "Float", "Move", 0),
			new Anim("mine", "Mining", "Work", 0), new Anim("sword", "Combat", "Work", 1.9), new Anim("dig", "Diana digging", "Work", 1.15),
			new Anim("farm", "Farming", "Work", 0), new Anim("fish", "Fishing", "Work", 4.2), new Anim("chop", "Foraging", "Work", 0),
			new Anim("wave", "Say hello", "Events", 2.4), new Anim("dye", "Dye drop", "Events", 5), new Anim("boss", "Boss down", "Events", 1.6),
			new Anim("level", "Level up", "Events", 2.2), new Anim("poke", "Poke", "Events", 1.5), new Anim("dance", "Dance", "Events", 3.4),
			new Anim("flip", "Backflip", "Events", 1.9), new Anim("low", "Low health", "Events", 0), new Anim("faint", "You died", "Events", 3.4));

	/** Where every part of the buddy is. Rotations: x, y, z. */
	public static final class Pose {
		public double x;
		public double y;
		public double z;
		public double rx;
		public double ry;
		public double rz;
		/** Squash and stretch: the height, the width follows. */
		public double sy = 1;
		public double hx;
		public double hy;
		public double hz;
		public double[] armL = {0, 0, 0.18};
		public double[] armR = {0, 0, -0.18};
		public double footL;
		public double footR;
		public String face = "open";
		public String tool;
		public String prop;
		public double px;
		public double pz;
		public double tip;
		/** A thin line (fishing line, balloon string): x, y, z, height; null = none. */
		public double[] line;
	}

	/** Receives the small pieces around the buddy. */
	public interface Out {
		void piece(String shape, double x, double y, double z, double size, int color, double ry, double rz);
	}

	private static final double PI = Math.PI;
	private static final int[] RAINBOW = {0xFF5F6D, 0xFFA63F, 0xFFE04F, 0x74D968, 0x56B8FF, 0xB184FF};

	private DemonBuddyMotion() {}

	public static Anim byId(String id) {
		for (Anim a : ANIMS) if (a.id().equals(id)) return a;
		return null;
	}

	static double rnd(double a, double b, double c) {
		double h = Math.sin(a * 127.1 + b * 311.7 + c * 74.7) * 43758.5453;
		return h - Math.floor(h);
	}

	private static double rnd(double a, double b) {
		return rnd(a, b, 0);
	}

	private static double sin(double v) {
		return Math.sin(v);
	}

	private static double cos(double v) {
		return Math.cos(v);
	}

	private static double fr(double v) {
		return v - Math.floor(v);
	}

	private static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}

	private static double ease(double u) {
		return u * u * (3 - 2 * u);
	}

	private static double lerp(double a, double b, double u) {
		return a + (b - a) * u;
	}

	private static double[] v(double x, double y, double z) {
		return new double[]{x, y, z};
	}

	/** One swing: slowly up, fast down. */
	private static double swing(double u) {
		if (u < 0.55) return lerp(-0.75, -2.75, ease(u / 0.55));
		if (u < 0.75) return lerp(-2.75, -0.55, Math.pow((u - 0.55) / 0.2, 2));
		return lerp(-0.55, -0.75, (u - 0.75) / 0.25);
	}

	/** Small pieces that fly off when something is hit; {@code hit}: when in the round (0 to 1). */
	private static void chips(Out o, double t, double round, double hit, double x, double y, double z, int n, int... colors) {
		double a = fr(t / round) - hit;
		double u = a < 0 ? a + 1 : a;
		double k = Math.floor(t / round - hit);
		if (u > 0.7) return;
		double w = u / 0.7;
		for (int i = 0; i < n; i++) {
			double q = rnd(i, k) * 6.283;
			double s = 2 + rnd(i, k, 2) * 5;
			o.piece("cube", x + cos(q) * s * w, y + (5 + rnd(k, i) * 5) * w - 13 * w * w, z + sin(q) * s * w, (1 - w) * 1.15, colors[i % colors.length], q, 0);
		}
	}

	private static void breathe(Pose p, double t) {
		p.sy = 1 + sin(t * 2.4) * 0.022;
		p.armL[2] = 0.18 + sin(t * 2.4) * 0.05;
		p.armR[2] = -p.armL[2];
		p.tip = sin(t * 2.4 - 0.6) * 0.08;
		if (fr(t / 3.7) > 0.955) p.face = "blink";
	}

	/** The pose at {@code t} seconds; the pieces around the buddy go to {@code o}. */
	public static Pose pose(String id, double t, Out o) {
		Pose p = new Pose();
		switch (id) {
			case "look" -> look(p, t);
			case "sit" -> sit(p, t, o);
			case "nap" -> nap(p, t, o);
			case "juggle" -> juggle(p, t, o);
			case "twirl" -> twirl(p, t, o);
			case "paint" -> paint(p, t, o);
			case "bubble" -> bubble(p, t, o);
			case "walk" -> walk(p, t);
			case "run" -> run(p, t, o);
			case "sneak" -> sneak(p, t);
			case "float" -> floating(p, t, o);
			case "mine" -> mine(p, t, o);
			case "sword" -> sword(p, t, o);
			case "dig" -> dig(p, t, o);
			case "farm" -> farm(p, t, o);
			case "fish" -> fish(p, t, o);
			case "chop" -> chop(p, t, o);
			case "wave" -> wave(p, t);
			case "dye" -> dye(p, t, o);
			case "boss" -> boss(p, t, o);
			case "level" -> level(p, t, o);
			case "poke" -> poke(p, t, o);
			case "dance" -> dance(p, t, o);
			case "flip" -> flip(p, t, o);
			case "low" -> low(p, t, o);
			case "faint" -> faint(p, t, o);
			default -> breathe(p, t);
		}
		return p;
	}

	// ---- idle ----

	private static void look(Pose p, double t) {
		breathe(p, t);
		double u = fr(t / 5) * 5;
		p.hy = u < 1.2 ? ease(clamp(u * 2)) * 0.65 : u < 2.6 ? lerp(0.65, -0.65, ease(clamp((u - 1.2) * 2))) : lerp(-0.65, 0, ease(clamp((u - 2.6) * 2)));
		p.hx = u > 3.4 ? -0.22 * ease(clamp((u - 3.4) * 3)) * (u < 4.6 ? 1 : clamp((5 - u) * 2.5)) : 0;
		if (u > 3.6 && u < 4.6) p.face = "happy";
	}

	private static void sit(Pose p, double t, Out o) {
		breathe(p, t);
		p.prop = "stool";
		p.y = 1.7;
		p.z = 0.4;
		p.footL = -1.35 + sin(t * 4) * 0.35;
		p.footR = -1.35 - sin(t * 4) * 0.35;
		p.hz = sin(t * 2) * 0.08;
		for (int i = 0; i < 2; i++) {
			double u = fr(t / 2.6 + i / 2.0);
			o.piece("note", (i == 1 ? 6 : -6) + sin(u * 5), 12 + u * 7, 1, sin(u * PI) * 0.7, i == 1 ? 0xFFD15C : 0xFF9FD0, 0, sin(u * 6) * 0.3);
		}
	}

	private static void nap(Pose p, double t, Out o) {
		p.prop = "pillow";
		p.face = "sleep";
		p.y = 1.3;
		p.sy = 0.9 + sin(t * 1.6) * 0.045;
		p.hz = 0.12;
		p.armL = v(-0.5, 0, 0.5);
		p.armR = v(-0.5, 0, -0.5);
		p.footL = -1.3;
		p.footR = -1.3;
		p.tip = 0.35 + sin(t * 1.6) * 0.05;
		for (int i = 0; i < 3; i++) {
			double u = fr(t / 3.3 + i / 3.0);
			o.piece("z", 5 + u * 5, 10 + u * 9, 2, sin(u * PI) * (0.5 + u * 0.7), 0xFFFFFF, 0, 0.2);
		}
	}

	private static void juggle(Pose p, double t, Out o) {
		p.face = "focus";
		p.hx = -0.12;
		p.armL = v(-1.25 + sin(t * 12) * 0.22, 0, 0.25);
		p.armR = v(-1.25 - sin(t * 12) * 0.22, 0, -0.25);
		int[] c = {0xFF5F8F, 0x4FC3F7, 0xFFD54A};
		for (int i = 0; i < 3; i++) {
			double u = fr(t / 1.05 / 1.5 + i / 3.0) * 2;
			double h = u % 1;
			double d = u < 1 ? 1 : -1;
			o.piece("cube", d * (5.5 - 11 * h), 7 + 34 * h * (1 - h) * 0.55, 5.4, 2, c[i], t * 5 + i, 0);
		}
	}

	private static void twirl(Pose p, double t, Out o) {
		double u = fr(t / 2.6) * 2.6;
		breathe(p, t);
		if (u < 0.25) {
			p.sy = 1 - 0.22 * ease(u / 0.25);
		} else if (u < 1) {
			double k = (u - 0.25) / 0.75;
			p.y = 22 * k * (1 - k) * 1.4;
			p.ry = ease(k) * PI * 2;
			p.sy = 1.08;
			p.armL = v(0, 0, 1.5);
			p.armR = v(0, 0, -1.5);
			p.face = "happy";
		} else if (u < 1.3) {
			p.sy = 1 - 0.2 * sin((u - 1) / 0.3 * PI);
			p.face = "happy";
		}
		chips(o, t, 2.6, 1 / 2.6, 0, 0.5, 0, 8, 0xFFFFFF, 0xD8CFE8);
	}

	private static void paint(Pose p, double t, Out o) {
		p.tool = "brush";
		p.face = "happy";
		double u = fr(t / 3) * 3;
		double a = lerp(2.5, 0.65, ease(clamp(u / 1.6)));
		p.armR = v(-2.2, 0, -0.25 + (a - 1.57) * 0.75);
		p.hy = -(1.57 - a) * 0.3;
		double fade = u > 2.4 ? clamp((3 - u) / 0.6) : 1;
		for (int i = 0; i < 14; i++) {
			double b = lerp(2.5, 0.65, i / 13.0);
			if (b < a - 0.02) continue;
			for (int j = 0; j < 6; j++) o.piece("cube", cos(b) * (13 - j), 6.5 + sin(b) * (13 - j), 6, 1.45 * fade, RAINBOW[j], 0, b);
		}
	}

	private static void bubble(Pose p, double t, Out o) {
		breathe(p, t);
		double u = fr(t / 3.2) * 3.2;
		p.face = u < 2.3 ? "wow" : u < 2.7 ? "blink" : "happy";
		p.hx = u < 2.3 ? -0.06 * u : 0;
		if (u < 2.3) {
			double s = ease(clamp(u / 2.1));
			o.piece("cube", 0, 5.2 + s * 1.5, 5.4 + s * 4, 0.6 + s * 5.6, 0xFFB6E2, 0.5 + t * 0.4, 0.4);
		}
		chips(o, t, 3.2, 2.3 / 3.2, 0, 7, 9, 12, 0xFFB6E2, 0xFFFFFF);
	}

	// ---- moving ----

	private static void walk(Pose p, double t) {
		double s = sin(t * 9);
		p.footL = s * 0.75;
		p.footR = -s * 0.75;
		p.armL = v(-s * 0.6, 0, 0.25);
		p.armR = v(s * 0.6, 0, -0.25);
		p.y = Math.abs(s) * 0.7;
		p.rz = s * 0.06;
		p.tip = -0.15 + s * 0.1;
		if (fr(t / 3) > 0.95) p.face = "blink";
	}

	private static void run(Pose p, double t, Out o) {
		double s = sin(t * 15);
		p.rx = 0.24;
		p.footL = s * 1.15;
		p.footR = -s * 1.15;
		p.armL = v(1.25, 0, 0.35);
		p.armR = v(1.25, 0, -0.35);
		p.y = Math.abs(s) * 1.3;
		p.face = "focus";
		p.tip = -0.55;
		for (int i = 0; i < 4; i++) {
			double u = fr(t * 2 + i / 4.0);
			o.piece("cube", (rnd(i, Math.floor(t * 2 + i / 4.0)) - 0.5) * 7, 0.6 + u * 2.5, -4 - u * 9, (1 - u) * 1.3, 0xE7DFD2, u * 3, 0);
		}
	}

	private static void sneak(Pose p, double t) {
		double s = sin(t * 4.5);
		p.sy = 0.8;
		p.footL = s * 0.5;
		p.footR = -s * 0.5;
		p.armL = v(-0.7, 0, 0.3);
		p.armR = v(-0.7, 0, -0.3);
		p.hy = sin(t * 1.5) * 0.4;
		p.face = "focus";
		p.tip = 0.2;
	}

	private static void floating(Pose p, double t, Out o) {
		double bob = sin(t * 2) * 1.2;
		p.y = 5 + bob;
		p.rz = sin(t * 1.4) * 0.12;
		p.armR = v(-2.95, 0, -0.1);
		p.armL = v(0, 0, 0.7 + sin(t * 3) * 0.2);
		p.footL = 0.3 + sin(t * 2.5) * 0.2;
		p.footR = 0.3 - sin(t * 2.5) * 0.2;
		p.face = "happy";
		p.line = new double[]{-6.3, 16.4 + bob, 0.4, 3.6};
		o.piece("cube", -6.3 + sin(t * 1.4) * 0.4, 23 + bob, 0.4, 7, 0xFF6F9F, 0.5 + sin(t) * 0.2, 0.1);
	}

	// ---- work ----

	private static void mine(Pose p, double t, Out o) {
		double u = fr(t / 0.62);
		p.prop = "ore";
		p.pz = 11.5;
		p.tool = "pickaxe";
		p.armR = v(swing(u), 0, 0.12);
		p.armL = v(-0.5, 0, 0.3);
		p.rx = u > 0.55 && u < 0.85 ? 0.14 : 0;
		p.face = "focus";
		p.hx = 0.05;
		chips(o, t, 0.62, 0.72, 0, 4.5, 9.5, 9, 0x7FF0C0, 0x8B93A3, 0x6D7482);
	}

	/** Three strikes: from the right, from the left, and one from above with a jump. */
	private static void sword(Pose p, double t, Out o) {
		double u = fr(t / 1.9) * 3;
		int k = (int) Math.floor(u);
		double w = u - k;
		double h = w < 0.3 ? 0 : w < 0.52 ? ease((w - 0.3) / 0.22) : 1;
		double back = w > 0.8 ? ease((w - 0.8) / 0.2) : 0;
		double hit = w > 0.42 && w < 0.72 ? sin((w - 0.42) / 0.3 * PI) : 0;
		p.prop = "dummy";
		p.tool = "sword";
		p.face = "focus";
		p.armL = v(0.35, 0, 0.55);
		p.footL = -0.4;
		p.footR = 0.45;
		if (k == 0) {
			p.armR = v(-0.62, lerp(lerp(-1.75, 1.25, h), 1.25, back), -0.1);
			p.ry = lerp(-0.4, 0.4, h);
			p.px = hit * 1.5;
		} else if (k == 1) {
			p.armR = v(-0.62, lerp(1.25, -1.45, h), -0.1);
			p.ry = lerp(0.4, -0.35, h);
			p.px = -hit * 1.5;
		} else {
			p.armR = v(lerp(lerp(-0.62, -3, ease(clamp(w / 0.3))), -0.45, h) * (1 - back) + back * -0.62, lerp(-1.45, 0, clamp(w * 4)) * (1 - back) + back * -1.75, -0.05);
			p.y = w < 0.52 ? 14 * (w / 0.52) * (1 - w / 0.52) : 0;
			p.rx = h * (1 - back) * 0.25;
			p.sy = w > 0.52 && w < 0.68 ? 0.88 : 1;
		}
		p.pz = 13.5 + hit * 1.6;
		p.z = h * (1 - back) * 1.8;
		chips(o, t, 1.9 / 3, 0.45, 0, 9, 11, 9, 0xFF4F6A, 0xE27BFF, 0xFFFFFF);
		if (w > 0.3 && w < 0.62 && k < 2) {
			for (int i = 0; i < 7; i++) {
				double a = lerp(-1.3, 1.2, clamp(h - i * 0.05)) * (k == 1 ? -1 : 1);
				o.piece("cube", sin(a) * 11 - 2, 6.5 + i * 0.12, cos(a) * 10 + 2, (1 - i / 7.0) * 1.1 * (1 - Math.abs(w - 0.45) * 2.5), 0xE9DCFF, a, 0);
			}
		}
	}

	private static void dig(Pose p, double t, Out o) {
		double u = fr(t / 1.15);
		double k = u < 0.4 ? ease(u / 0.4) : u < 0.6 ? 1 : 1 - ease((u - 0.6) / 0.4);
		p.prop = "mound";
		p.pz = 10;
		p.tool = "spade";
		p.armR = v(lerp(-2.1, -0.35, k), 0, 0.3);
		p.armL = v(lerp(-1.6, -0.55, k), 0, -0.3);
		p.rx = k * 0.3;
		p.face = u > 0.6 ? "happy" : "focus";
		chips(o, t, 1.15, 0.58, 0, 2, 10, 10, 0x7A5636, 0x64452B, 0xF5BF3B);
	}

	private static void farm(Pose p, double t, Out o) {
		double u = fr(t / 0.85);
		p.prop = "crop";
		p.pz = 11.5;
		p.tool = "hoe";
		p.armR = v(swing(u) - 0.1, 0, 0.1);
		p.armL = v(-0.6, 0, 0.25);
		p.rx = u > 0.55 && u < 0.85 ? 0.12 : 0;
		p.face = "happy";
		p.footL = -0.2;
		p.footR = 0.2;
		chips(o, t, 0.85, 0.72, 0, 4, 10, 10, 0xE9C44D, 0x9AA53A, 0xFFF0B0);
	}

	private static void fish(Pose p, double t, Out o) {
		double u = fr(t / 4.2) * 4.2;
		boolean bite = u > 2.6 && u < 3.1;
		double pull = u >= 3.1 && u < 3.6 ? sin((u - 3.1) / 0.5 * PI) : 0;
		breathe(p, t);
		p.prop = "water";
		p.pz = 12.5;
		p.tool = "rod";
		p.armR = v(-0.85 - pull * 0.9, 0, 0.1);
		p.armL = v(-0.8, 0, 0.1);
		if (bite) p.face = "wow";
		else if (u > 3.1) p.face = "happy";
		double bob = 1.2 + sin(t * 3) * 0.35 - (bite ? 1.2 * Math.abs(sin(t * 16)) : 0) + pull * 7;
		p.line = new double[]{-5.6, bob, 10.9, Math.max(0.5, 13.2 + pull * 3 - bob)};
		o.piece("cube", -5.6, bob, 10.9, 1.7, 0xE8453C, 0, 0);
		if (u > 3.1 && u < 3.95) {
			double k = (u - 3.1) / 0.85;
			o.piece("cube", -5.4 + k * 3, 3 + 34 * k * (1 - k), 11 - k * 4, 2.3, 0xFF9A3C, t * 6, 0);
			o.piece("cube", -5.4 + k * 3 - 1.6, 3 + 34 * k * (1 - k), 11 - k * 4, 1.3, 0xFFC27A, t * 6, 0);
		}
		chips(o, t, 4.2, 2.75 / 4.2, -5.6, 1, 11, 9, 0xD9F4FF, 0x74BDF0);
	}

	private static void chop(Pose p, double t, Out o) {
		double u = fr(t / 0.95);
		double k = u < 0.5 ? -ease(u / 0.5) : u < 0.66 ? lerp(-1, 0.32, Math.pow((u - 0.5) / 0.16, 2)) : lerp(0.32, 0, ease((u - 0.66) / 0.34));
		p.prop = "log";
		p.pz = 11.5;
		p.tool = "axe";
		p.armR = v(-0.5, k * 1.6, -0.12);
		p.armL = v(-0.75, 0, -0.05 + k * 0.3);
		p.ry = k * 0.45;
		p.face = "focus";
		p.px = u > 0.64 && u < 0.8 ? sin((u - 0.64) / 0.16 * PI) * 0.6 : 0;
		chips(o, t, 0.95, 0.65, -2, 6, 9, 10, 0xC9A066, 0x6D5039, 0x6FAE4E);
	}

	// ---- moments ----

	private static void wave(Pose p, double t) {
		breathe(p, t);
		p.armR = v(-0.2, 0, -2.5 + sin(t * 9) * 0.35);
		p.hz = sin(t * 2) * 0.08;
		p.face = fr(t / 2.4) > 0.55 ? "happy" : "wink";
	}

	private static void dye(Pose p, double t, Out o) {
		double u = fr(t / 0.62);
		p.y = 20 * u * (1 - u);
		p.sy = u < 0.12 || u > 0.9 ? 0.86 : 1.06;
		p.armL = v(-2.8, 0, 0.5 + sin(t * 14) * 0.2);
		p.armR = v(-2.8, 0, -0.5 - sin(t * 14) * 0.2);
		p.face = "star";
		p.ry = sin(t * 2.5) * 0.35;
		for (int i = 0; i < 26; i++) {
			double k = fr(t * 0.45 + rnd(i, 4));
			double a = rnd(i, 5) * 6.283;
			double r = 6 + rnd(i, 6) * 9;
			o.piece("cube", cos(a) * r, 24 - k * 24, sin(a) * r, ease(clamp(k * 6)) * (k > 0.9 ? (1 - k) * 10 : 1) * 1.2, RAINBOW[i % 6], t * 4 + i, t * 3 + i);
		}
		o.piece("star", 0, 20 + sin(t * 4) * 0.8, 0, 1.3, 0xFFD95E, t * 2.4, 0);
	}

	private static void boss(Pose p, double t, Out o) {
		double u = fr(t / 1.6) * 1.6;
		double k = ease(clamp(u * 4)) * clamp((1.6 - u) * 4);
		p.tool = "sword";
		p.armR = v(-lerp(0.6, 3, k), 0, -0.15);
		p.armL = v(0, 0, 0.18 + k * 0.7);
		p.y = u < 0.5 ? 14 * (u / 0.5) * (1 - u / 0.5) : 0;
		p.face = "happy";
		p.hx = -0.15 * k;
		for (int i = 0; i < 5; i++) {
			double a = i * 1.257 + t;
			o.piece("star", -5 + cos(a) * 5 * k, 19 + sin(a) * 5 * k, 1, k * 0.6, i % 2 == 1 ? 0xFFD95E : 0xFFFFFF, 0, a);
		}
	}

	private static void level(Pose p, double t, Out o) {
		double u = fr(t / 2.2);
		double k = sin(clamp(u * 1.4) * PI);
		p.sy = 1 + k * 0.2;
		p.y = k * 3;
		p.armL = v(0, 0, 0.2 + k * 1.1);
		p.armR = v(0, 0, -0.2 - k * 1.1);
		p.face = k > 0.3 ? "star" : "happy";
		for (int i = 0; i < 18; i++) {
			double w = fr(t * 0.7 + i / 18.0);
			double a = i * 2.4 + t;
			o.piece("cube", cos(a) * 9, w * 20, sin(a) * 9, sin(w * PI) * 1.1, i % 3 == 0 ? 0xFFF6CF : 0xFFD95E, a, 0);
		}
	}

	private static void poke(Pose p, double t, Out o) {
		double u = fr(t / 1.5) * 1.5;
		p.sy = 1 - 0.3 * Math.exp(-u * 4) * cos(u * 18);
		p.face = u < 0.9 ? "happy" : "open";
		p.armL[2] = 0.3 + 0.4 * Math.exp(-u * 3);
		p.armR[2] = -p.armL[2];
		for (int i = 0; i < 4; i++) {
			double k = clamp((u - i * 0.09) / 1.1);
			o.piece("heart", (i - 1.5) * 4 + sin(k * 6 + i) * 1.2, 9 + k * 11, 4, sin(k * PI) * 0.75, i % 2 == 1 ? 0xFF5F8F : 0xFF9CC0, 0, 0);
		}
	}

	private static void dance(Pose p, double t, Out o) {
		double b = t * 7.5;
		double s = sin(b / 2);
		p.x = s * 1.6;
		p.rz = -s * 0.16;
		p.y = Math.abs(s) * 1.1;
		p.sy = 1 - Math.abs(cos(b / 2)) * 0.08;
		p.ry = sin(b / 4) * 0.55;
		p.armL = v(-1.2 - s * 1.1, 0, 0.5);
		p.armR = v(-1.2 + s * 1.1, 0, -0.5);
		p.footL = Math.max(0, s) * -0.7;
		p.footR = Math.max(0, -s) * -0.7;
		p.face = fr(t / 1.7) > 0.5 ? "happy" : "wink";
		int[] c = {0xFFD15C, 0xFF9FD0, 0x8FD0FF, 0xB6F08A};
		for (int i = 0; i < 4; i++) {
			double u = fr(t / 2 + i / 4.0);
			o.piece("note", (i % 2 == 1 ? 7 : -7) + sin(u * 6 + i) * 1.5, 6 + u * 13, 1, sin(u * PI) * 0.75, c[i], 0, sin(u * 7) * 0.3);
		}
	}

	private static void flip(Pose p, double t, Out o) {
		double u = fr(t / 1.9) * 1.9;
		if (u < 0.3) {
			p.sy = 1 - 0.26 * ease(u / 0.3);
		} else if (u < 1.05) {
			double k = (u - 0.3) / 0.75;
			double turn = ease(k) * PI * 2;
			p.y = 36 * k * (1 - k) + 5 * sin(k * PI) + (1 - cos(turn)) * 5;
			p.rx = -turn;
			p.z = sin(turn) * -5;
			p.armL = v(-2.6, 0, 0.4);
			p.armR = v(-2.6, 0, -0.4);
			p.footL = -0.9;
			p.footR = -0.9;
			p.face = "happy";
		} else {
			double k = clamp((u - 1.05) / 0.35);
			p.sy = 1 - 0.24 * sin(k * PI);
			p.armL = v(-2.9 * k, 0, 0.4);
			p.armR = v(-2.9 * k, 0, -0.4);
			p.face = "star";
		}
		chips(o, t, 1.9, 1.05 / 1.9, 0, 0.5, 0, 10, 0xFFFFFF, 0xE7DFD2);
	}

	private static void low(Pose p, double t, Out o) {
		p.x = sin(t * 34) * 0.22;
		p.face = "sad";
		p.sy = 0.95;
		p.armL = v(-1.9, 0, -0.35);
		p.armR = v(-1.9, 0, 0.35);
		for (int i = 0; i < 3; i++) {
			double u = fr(t * 1.1 + i / 3.0);
			o.piece("cube", (i - 1) * 7, 13 + u * 4 - u * u * 9, 3, (1 - u) * 1.3, 0x8FD6FF, 0, 0);
		}
	}

	private static void faint(Pose p, double t, Out o) {
		double u = fr(t / 3.4) * 3.4;
		double k = u < 0.45 ? Math.pow(u / 0.45, 2) : u < 2.8 ? 1 : 1 - ease((u - 2.8) / 0.6);
		p.rz = k * 1.5;
		p.x = k * 4;
		p.y = k * 4.4;
		p.face = u < 0.3 || u > 3 ? "wow" : "sad";
		p.footL = k * -0.4;
		p.footR = k * 0.3;
		p.armL = v(0, 0, 0.2 + k * 0.8);
		if (k <= 0.9) return;
		for (int i = 0; i < 3; i++) {
			double a = t * 3 + i * 2.1;
			o.piece("star", -9 + cos(a) * 4.5, 11 + sin(a), sin(a) * 4.5, 0.42, 0xFFE27A, 0, 0);
		}
	}
}
