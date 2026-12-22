package de.hysky.skyblocker.voidmod;

import java.util.function.IntUnaryOperator;

import org.joml.Matrix3f;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.voidmod.LookKit.Mesh;

import static de.hysky.skyblocker.voidmod.LookKit.PI;
import static de.hysky.skyblocker.voidmod.LookKit.TAU;
import static de.hysky.skyblocker.voidmod.LookKit.WHITE;
import static de.hysky.skyblocker.voidmod.LookKit.back;
import static de.hysky.skyblocker.voidmod.LookKit.cos;
import static de.hysky.skyblocker.voidmod.LookKit.hue;
import static de.hysky.skyblocker.voidmod.LookKit.in;
import static de.hysky.skyblocker.voidmod.LookKit.inOut;
import static de.hysky.skyblocker.voidmod.LookKit.lerp;
import static de.hysky.skyblocker.voidmod.LookKit.mix;
import static de.hysky.skyblocker.voidmod.LookKit.out;
import static de.hysky.skyblocker.voidmod.LookKit.place;
import static de.hysky.skyblocker.voidmod.LookKit.rnd;
import static de.hysky.skyblocker.voidmod.LookKit.sin;
import static de.hysky.skyblocker.voidmod.LookKit.step;
import static de.hysky.skyblocker.voidmod.LookStage.CY;

/**
 * The big drop animations: RNG = Rift, Slayer = Split, Rainbow = Aurora, Crimson = Meteor, trophy fish = The Catch,
 * Crystal Nucleus = Fusion, Frozen Corpse = Blizzard. The real items (and the real corpse) are drawn in 3D. How long
 * they stay is the "Time" of the drop settings; with a short time the build-up runs faster, so there is always time
 * left to read the drop. Pure drawing on your own screen, nothing is sent anywhere.
 */
final class DropLooks {
	private static final int LILAC = 0xC77DFF;
	private static final int RED = 0xFF4640;
	private static final int CRIMSON = 0xFF3030;
	private static final int AQUA = 0x6ECDFF;
	private static final int GOLD = 0xFFCD5A;
	private static final int PURPLE = 0xBA5AFF;
	private static final int ICE = 0x78C8FA;
	/** The five Crystal Nucleus crystals: Jade, Amber, Amethyst, Sapphire, Topaz. */
	private static final int[] CRYSTALS = {0x40DC60, 0xFFAA32, 0xBA5AFF, 0x46BEFF, 0xFFE046};
	private static final float[] BOX = {-1, -1, -1, 1, -1, -1, 1, 1, -1, -1, 1, -1, -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1};
	private static final int[][] BOX_FACES = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {4, 5, 1, 0}, {3, 2, 6, 7}};
	private static final float[] CRYSTAL = crystal();
	private static final int[][] CRYSTAL_FACES = crystalFaces();
	private static final float[] SPIKE = spike();
	private static final int[][] SPIKE_FACES = {{0, 1, 2}, {0, 2, 3}, {0, 3, 4}, {0, 4, 5}, {0, 5, 1}};
	private static final float[] ROCK = rock();
	private static final int[][] ROCK_FACES = rockFaces();

	private DropLooks() {}

	/** Seconds until the words are there. */
	private static float buildUp(DropDesign design, int items) {
		return switch (design) {
			case SLAYER -> 2.1f;
			case CRIMSON -> 1.9f;
			case TROPHY -> 2.4f;
			case NUCLEUS -> 2.6f + items * 0.12f;
			case CORPSE -> 2.8f + items * 0.08f;
			default -> 2.25f;
		};
	}

	/** The animation's clock: normal speed, faster only if the words would come later than half of the time. */
	private static float clock(DropDesign design, int items, long ms, long life) {
		return ms / 1000f * Math.max(1, buildUp(design, items) / (life / 1000f * 0.55f));
	}

	static void draw(GuiGraphicsExtractor g, Font font, ItemStack stack, DropDesign design, String price, String tier, int tierColor, long ms, long life, float alpha) {
		if (alpha <= 0.01f) return;
		LookStage s = new LookStage(g, font, alpha);
		float t = clock(design, 1, ms, life);
		String name = LookStage.upper(DropCard.displayName(stack));
		switch (design) {
			case SLAYER -> split(s, t, stack, name, price, design.title);
			case RAINBOW -> aurora(s, t, stack, name, price, design.title);
			case CRIMSON -> meteor(s, t, stack, name, price, design.title);
			case TROPHY -> theCatch(s, t, stack, name, price, tier, tierColor, design.title);
			default -> rift(s, t, stack, name, price, design.title);
		}
		s.flush();
	}

	static void drawGroup(GuiGraphicsExtractor g, Font font, DropAnimations.Group group, long ms, long life, float alpha) {
		if (alpha <= 0.01f) return;
		LookStage s = new LookStage(g, font, alpha);
		float t = clock(group.design(), group.items().size(), ms, life);
		if (group.design() == DropDesign.CORPSE) blizzard(s, t, group);
		else fusion(s, t, group);
		s.flush();
	}

	// ---- RNG: rune circles pull splinters into a rift, it collapses and throws out the drop with lightning ----

	private static void rift(LookStage s, float t, ItemStack stack, String name, String price, String title) {
		float burst = 1.3f;
		if (t < burst) {
			Mesh m = s.mesh;
			float k = out(step(t, 0, 0.45f));
			float c = in(step(t, 0.98f, burst));
			m.glow(0, CY, 420 * k * (1 - c * 0.6f), LILAC, 0.55f);
			for (int i = 0; i < 120; i++) {
				float ph = (t * (0.8f + rnd(i, 1) * 0.6f) + rnd(i, 2)) % 1;
				float r = 560 * (float) Math.pow(1 - ph, 1.5) * (1 - c) + 10;
				float a = rnd(i, 3) * TAU + ph * 5.2f;
				float b = a - 0.1f - 0.13f * ph;
				float r2 = r * 1.16f + 8;
				int col = m.color(k * Math.min(1, ph * 4) * 0.85f, i % 5 == 0 ? 0x78DCFF : mix(LILAC, WHITE, rnd(i, 4) * 0.7f));
				m.line(cos(a) * r, CY + sin(a) * r * 0.8f, cos(b) * r2, CY + sin(b) * r2 * 0.8f, 1, 6, col, col);
			}
			runes(m, 285 * k * (1 - c), k * 0.8f, t * 0.9f, 18, LILAC);
			runes(m, 195 * k * (1 - c), k * 0.95f, -t * 1.5f, 12, mix(LILAC, WHITE, 0.3f));
			float r = 105 * back(step(t, 0.15f, 0.55f)) * (1 - c);
			if (r > 1) {
				m.glow(0, CY, r * 2, mix(LILAC, WHITE, 0.3f), 0.8f);
				m.disc(0, CY, r * 1.12f, m.color(1, mix(LILAC, WHITE, 0.65f)));
				m.disc(0, CY, r, r, m.color(1, 0x050110), m.color(1, 0x5C1E96));
				for (int i = 0; i < 3; i++) {
					float a = t * (5 - i) + i * 2;
					m.arc(0, CY, r * (0.35f + i * 0.2f), r * (0.35f + i * 0.2f), 0, a, a + 2.4f, 3, m.color(0.7f, LILAC));
				}
			}
			if (t > 0.6f) {
				for (int i = 0; i < 4; i++) {
					int seed = (int) (t * 14) + i * 31;
					float a = rnd(seed, 1) * TAU;
					float far = 230 + rnd(seed, 2) * 130;
					m.lightning(cos(a) * r, CY + sin(a) * r, cos(a) * far, CY + sin(a) * far * 0.8f, seed, 4, LILAC, rnd(seed, 3) * 0.9f);
				}
			}
			if (c > 0) {
				int bright = m.color(c, WHITE);
				m.tri(0, CY - 12, bright, -520 * c, CY, WHITE, 0, CY + 12, bright);
				m.tri(0, CY - 12, bright, 520 * c, CY, WHITE, 0, CY + 12, bright);
			}
			return;
		}
		float q = t - burst;
		s.mesh.glow(0, CY, 340, LILAC, 0.75f * (1 - step(q, 0, 0.8f)) + 0.25f);
		s.drift(t, burst + 0.95f, name, LILAC, null);
		s.mesh.wave(0, CY, q, 0.4f, 20, 860, 90, LILAC, 1);
		s.mesh.wave(0, CY, q - 0.12f, 0.45f, 20, 600, 40, 0x78DCFF, 1);
		orbits(s.mesh, t, q, false);
		s.hero(stack, t, q, 168, 0);
		Mesh m = s.mesh;
		orbits(m, t, q, true);
		m.shards(0, CY, q - 0.05f, 80, 3, 800, 14, 150, i -> i % 4 == 0 ? 0x82E1FF : mix(LILAC, WHITE, 0.3f + rnd(i, 8) * 0.7f));
		if (q < 1.2f) {
			for (int i = 0; i < 5; i++) {
				int seed = (int) (t * 16) + i * 17;
				float a = rnd(seed, 1) * TAU;
				float far = 260 + rnd(seed, 2) * 260;
				m.lightning(cos(a) * 80, CY + sin(a) * 80, cos(a) * far, CY + sin(a) * far * 0.75f, seed, 5, LILAC, (1 - step(q, 0.5f, 1.2f)) * rnd(seed, 4));
			}
		}
		m.sparkles(0, CY, t, 9, 360, 270, WHITE);
		s.words(t, burst + 0.5f, title, name, price, LILAC, null);
		float k = back(step(t, burst + 0.8f, burst + 1.05f));
		for (int side = -1; side <= 1 && k > 0; side += 2) {
			float x = side * (478 + 60 * (1 - k));
			float a = step(t, burst + 0.8f, burst + 0.9f);
			for (int i = 0; i < 2; i++) {
				float r = i == 0 ? 54 : 30;
				float turn = side * t * (i == 0 ? 0.8f : -0.8f);
				float[] p = new float[8];
				for (int j = 0; j < 4; j++) {
					p[j * 2] = x + cos(turn + j * PI / 2) * r;
					p[j * 2 + 1] = 440 + sin(turn + j * PI / 2) * r;
				}
				s.mesh.stroke(p, 12, s.mesh.color(a, mix(LILAC, 0, 0.4f)));
				s.mesh.stroke(p, 6, s.mesh.color(a, mix(LILAC, WHITE, i == 0 ? 0.45f : 0.75f)));
			}
			s.mesh.disc(x, 440, 8, s.mesh.color(a, WHITE));
		}
	}

	private static void runes(Mesh m, float r, float a, float turn, int n, int color) {
		if (r < 4) return;
		int c = m.color(a, color);
		int light = m.color(a, mix(color, WHITE, 0.35f));
		m.arc(0, CY, r, r * 0.8f, 0, 0, TAU, 4, c);
		m.arc(0, CY, r * 0.84f, r * 0.84f * 0.8f, 0, 0, TAU, 4, c);
		for (int i = 0; i < n; i++) {
			float h = i * TAU / n + turn;
			float[][] shape = switch (i % 3) {
				case 0 -> new float[][]{{0.99f, 0}, {0.87f, -0.07f}, {0.87f, 0.07f}};
				case 1 -> new float[][]{{0.97f, -0.05f}, {0.97f, 0.05f}, {0.87f, 0.05f}, {0.87f, -0.05f}};
				default -> new float[][]{{0.98f, -0.012f}, {0.98f, 0.012f}, {0.86f, 0.09f}, {0.86f, 0.06f}};
			};
			float[] p = new float[shape.length * 2];
			int[] colors = new int[shape.length];
			for (int j = 0; j < shape.length; j++) {
				p[j * 2] = cos(h + shape[j][1]) * r * shape[j][0];
				p[j * 2 + 1] = CY + sin(h + shape[j][1]) * r * shape[j][0] * 0.8f;
				colors[j] = light;
			}
			m.poly(p, colors);
		}
	}

	/** Two tilted rings with sparks running along them; half of each is behind the item, half in front. */
	private static void orbits(Mesh m, float t, float q, boolean front) {
		float a = step(q, 0.15f, 0.4f);
		if (a <= 0) return;
		float r = 165 * back(step(q, 0.15f, 0.6f));
		for (int i = 0; i < 2; i++) {
			float tilt = i == 0 ? 0.42f : -0.5f;
			m.arc(0, CY, r, r * 0.3f, tilt, front ? 0 : PI, front ? PI : TAU, 6, m.color(0.9f * a, mix(LILAC, WHITE, i == 0 ? 0.55f : 0.2f)));
			for (int j = 0; j < 3; j++) {
				float h = t * (i == 0 ? 2 : -2.4f) + j * TAU / 3;
				if (sin(h) > 0 != front) continue;
				float x = cos(h) * r;
				float y = sin(h) * r * 0.3f;
				float sx = x * cos(tilt) - y * sin(tilt);
				float sy = CY + x * sin(tilt) + y * cos(tilt);
				m.glow(sx, sy, 30, LILAC, 0.8f * a);
				m.disc(sx, sy, 9, m.color(a, WHITE));
			}
		}
	}

	// ---- Slayer: a blade cuts the screen, both halves slide apart, the drop comes out of the gap ----

	private static void split(LookStage s, float t, ItemStack stack, String name, String price, String title) {
		float cut = 0.38f;
		float dx = cos(-0.36f);
		float dy = sin(-0.36f);
		Mesh m = s.mesh;
		if (t < cut + 0.35f) m.rect(-1700, -500, 1700, 1700, m.color(0.4f * step(t, 0, 0.12f) * (1 - step(t, cut, cut + 0.35f)), 0x0A0304));
		float q = t - cut;
		if (q >= 0 && q < 1.35f) {
			float k = out(step(q, 0, 0.5f));
			float f = 1 - step(q, 0.9f, 1.3f);
			float gap = 34 * k;
			m.glow(0, CY, 420, RED, 0.3f * f);
			// the glow in the gap: only a soft red with a thin bright line, the drop is what counts
			int edge = m.color(0.42f * f, RED);
			int line = m.color(0.5f * f, 0xFFB4AA);
			strip(m, dx, dy, -gap, -3, edge, line);
			strip(m, dx, dy, -3, 3, line, line);
			strip(m, dx, dy, 3, gap, line, edge);
			for (int side = -1; side <= 1; side += 2) {
				int dark = m.color(0.9f * f, 0x5C0A0E);
				int mid = m.color(0.84f * f, 0x280609);
				strip(m, dx, dy, side * gap, side * (gap + 100), dark, mid);
				strip(m, dx, dy, side * (gap + 100), side * (gap + 200), mid, 0x140406);
				strip(m, dx, dy, side * (gap - 8), side * (gap + 8), m.color(0.3f * f, RED), m.color(0.3f * f, RED));
				strip(m, dx, dy, side * (gap - 2), side * (gap + 2), m.color(f, 0xFFA8A0), m.color(f, 0xFFA8A0));
			}
			s.flush();
			String[] halves = title.split(" ", 2);
			slanted(s, halves[0], -(gap + 70), -245 * k, dx, dy, mix(RED, WHITE, 0.08f), f * step(q, 0.08f, 0.25f));
			if (halves.length > 1) slanted(s, halves[1], gap + 70, 245 * k, dx, dy, mix(RED, WHITE, 0.75f), f * step(q, 0.08f, 0.25f));
		}
		m = s.mesh;
		if (t < cut + 0.3f) {
			m.slash(-1000 * dx, CY - 1000 * dy, 1250 * dx, CY + 1250 * dy, 9 + 14 * step(t, cut - 0.1f, cut), RED, out(step(t, 0.06f, 0.2f)), 1 - step(t, cut + 0.03f, cut + 0.3f));
		}
		if (q < 0) return;
		s.drift(t, 1.95f, name, RED, null);
		m = s.mesh;
		m.wave(0, CY, q - 0.05f, 0.45f, 40, 760, 50, RED, 1);
		m.shards(0, CY, q, 70, 5, 900, 12, 420, i -> rnd(i, 8) > 0.7f ? WHITE : mix(RED, 0x5A0008, rnd(i, 8)));
		s.hero(stack, t, q - 0.1f, 190, 0);
		s.mesh.sparkles(0, CY, t, 7, 330, 270, 0xFFBEB4);
		s.words(t, 1.5f, title, name, price, RED, null);
		m = s.mesh;
		if (t > 1.88f && t < 2.6f) {
			m.slash(-560, 585, 560, 330, 13, RED, out(step(t, 1.88f, 2.04f)), 1 - step(t, 2.08f, 2.52f));
			m.slash(560, 585, -560, 330, 13, RED, out(step(t, 1.96f, 2.12f)), 1 - step(t, 2.16f, 2.6f));
		}
		for (int i = 0; i < 3; i++) {
			float e = out(step(t, 1.78f + i * 0.07f, 1.96f + i * 0.07f));
			if (e <= 0) continue;
			float x = -392 - i * 46;
			float y0 = 352 + i * 10;
			float y1 = lerp(y0, 540 - i * 14, e);
			float[] claw = {x - 13, y0, x + 15, y0 + 14, x + 34, lerp(y0, y1, 0.6f), x + 30, y1, x + 2, lerp(y0, y1, 0.62f)};
			for (int side = -1; side <= 1; side += 2) m.badge(place(claw, 0, side), mix(RED, WHITE, 0.62f - i * 0.17f), mix(RED, 0, 0.62f), 9, 1);
		}
	}

	/** A band along the cut, from {@code v0} to {@code v1} beside it. */
	private static void strip(Mesh m, float dx, float dy, float v0, float v1, int c0, int c1) {
		float u = 1700;
		m.quad(-u * dx - v0 * dy, CY - u * dy + v0 * dx, c0, u * dx - v0 * dy, CY + u * dy + v0 * dx, c0,
				u * dx - v1 * dy, CY + u * dy + v1 * dx, c1, -u * dx - v1 * dy, CY - u * dy + v1 * dx, c1);
	}

	private static void slanted(LookStage s, String word, float v, float u, float dx, float dy, int rgb, float a) {
		if (a <= 0.03f) return;
		var pose = s.g.pose();
		pose.pushMatrix();
		float x = s.guiX(u * dx - v * dy);
		float y = s.guiY(CY + u * dy + v * dx);
		pose.translate(x, y);
		pose.rotate(-0.36f);
		pose.translate(-x, -y);
		s.text(LookStage.bold(word), u * dx - v * dy + 6, CY + u * dy + v * dx + 7, 12, 900, a, 0x140002, false);
		s.text(LookStage.bold(word), u * dx - v * dy, CY + u * dy + v * dx, 12, 900, a, rgb, false);
		pose.popMatrix();
	}

	// ---- Rainbow: northern lights, a shooting star strikes and becomes the drop ----

	private static void aurora(LookStage s, float t, ItemStack stack, String name, String price, String title) {
		float burst = 1.25f;
		float up = out(step(t, 0, 0.8f));
		float dim = up * (1 - 0.38f * step(t, 2.8f, 3.8f));
		Mesh m = s.mesh;
		int night = m.color(0.5f * dim, 0x06081A);
		m.quad(-1700, -300, night, -1700, 180, night, 1700, 180, night, 1700, -300, night);
		m.quad(-1700, 180, night, -1700, 420, 0x06081A, 1700, 420, 0x06081A, 1700, 180, night);
		for (int i = 0; i < 46; i++) {
			float x = (rnd(i, 1) - 0.5f) * 1700;
			float y = -40 + rnd(i, 2) * 330;
			float z = 2 + rnd(i, 3) * 3;
			int c = m.color(dim * (0.35f + 0.65f * Math.abs(sin(t * 2 + i))), WHITE);
			m.rect(x - z * 2, y - 0.8f, x + z * 2, y + 0.8f, c);
			m.rect(x - 0.8f, y - z * 2, x + 0.8f, y + z * 2, c);
		}
		int n = 80;
		for (int b = 0; b < 4; b++) {
			float[] foot = new float[n + 1];
			float[] height = new float[n + 1];
			int[][] col = new int[n + 1][3];
			for (int i = 0; i <= n; i++) {
				float u = i / (float) n * 2 - 1;
				foot[i] = 70 + b * 48 + sin(u * 3.1f + t * 0.8f + b * 1.7f) * 56 + sin(u * 7.3f - t * 1.1f + b) * 17;
				height[i] = (190 + 70 * sin(i * 0.37f + t * 2.2f + b * 2) + b * 14) * up;
				int c = hue(i / (float) n * 0.85f + b * 0.17f + t * 0.06f, 0.9f, 0.62f);
				float a = (0.46f + 0.2f * sin(i * 0.6f - t * 3 + b * 3)) * (1 - u * u * u * u) * dim;
				col[i][0] = m.color(a, mix(c, WHITE, 0.35f));
				col[i][1] = m.color(a * 0.75f, c);
				col[i][2] = c;
			}
			for (int i = 0; i < n; i++) {
				float x0 = (i / (float) n * 2 - 1) * 1120;
				float x1 = ((i + 1) / (float) n * 2 - 1) * 1120;
				float m0 = foot[i] - height[i] * 0.18f;
				float m1 = foot[i + 1] - height[i + 1] * 0.18f;
				m.quad(x0, foot[i], col[i][0], x1, foot[i + 1], col[i + 1][0], x1, m1, col[i + 1][1], x0, m0, col[i][1]);
				m.quad(x0, m0, col[i][1], x1, m1, col[i + 1][1], x1, foot[i + 1] - height[i + 1], col[i + 1][2], x0, foot[i] - height[i], col[i][2]);
			}
		}
		if (t > 0.75f && t < burst + 0.04f) {
			float k = in(step(t, 0.75f, burst));
			float x = lerp(900, 0, k);
			float y = lerp(-260, CY, k);
			for (int i = 0; i < 7; i++) {
				float o = (i - 3) * 9;
				int c = hue(i / 7f, 0.75f, 0.62f);
				m.line(x, y, x + 430 * (1 - k * 0.3f) + o, y - 250 * (1 - k * 0.3f) + o * 1.6f, 3, 13, m.color(0.85f, c), c);
			}
			m.glow(x, y, 90, WHITE, 1);
			m.disc(x, y, 13, m.color(1, WHITE));
		}
		float q = t - burst;
		if (q < 0) return;
		IntUnaryOperator letters = i -> hue(i * 0.055f - t * 0.35f, 0.85f, 0.72f);
		s.drift(t, burst + 0.95f, name, WHITE, letters);
		m = s.mesh;
		if (q < 0.7f) {
			float k = out(step(q, 0, 0.7f));
			for (int r = 0; r < 7; r++) {
				float R = 40 + 780 * k - r * 26 * k;
				if (R > 8) m.arc(0, CY, R, R, 0, 0, TAU, 22 * (1 - k * 0.4f), m.color(0.85f * (1 - in(step(q, 0.1f, 0.7f))), hue(r / 7f, 0.95f, 0.62f)));
			}
		}
		m.glow(0, CY, 300, WHITE, 0.9f * (1 - step(q, 0, 0.5f)) + 0.2f);
		for (int i = 0; i < 14; i++) m.ray(0, CY, i * TAU / 14 + t * 0.22f, 250 + 45 * sin(t * 2 + i * 2), 0.075f, hue(i / 14f + t * 0.1f, 0.9f, 0.68f), 0.42f * step(q, 0.1f, 0.5f));
		m.shards(0, CY, q, 100, 7, 820, 14, 150, i -> hue(i / 22f, 0.9f, 0.72f));
		s.hero(stack, t, q, 185, 0);
		s.mesh.sparkles(0, CY, t, 12, 380, 280, WHITE);
		s.words(t, burst + 0.52f, title, name, price, WHITE, letters);
		m = s.mesh;
		for (int i = 0; i < 6; i++) {
			float e = out(step(t, burst + 0.8f + i * 0.035f, burst + 1.2f + i * 0.035f));
			if (e <= 0) continue;
			float y = 404 + i * 15;
			float x0 = 392 + Math.abs(i - 2.5f) * 8;
			float x1 = x0 + 250 * e;
			float w = 18 * sin(t * 3 + i) * e;
			int c = hue(i / 6.5f, 0.9f, 0.66f);
			int full = m.color(0.95f, c);
			for (int side = -1; side <= 1; side += 2) m.quad(side * x0, y, full, side * (x0 + 10), y + 13, full, side * x1, y + 13 + w, c, side * (x1 - 14), y + w, c);
		}
	}

	// ---- Crimson: a burning meteor strikes, the ground cracks open, the drop rises out of the crater ----

	private static void meteor(LookStage s, float t, ItemStack stack, String name, String price, String title) {
		float hit = 0.7f;
		float ground = 345;
		s.shake(t, hit, 0.4f, 46);
		Mesh m = s.mesh;
		int sky = m.color(0.4f * step(t, 0, 0.3f) * (1 - step(t, 1.7f, 2.4f)), 0x300204);
		m.quad(-1700, -300, sky, -1700, 650, 0x300204, 1700, 650, 0x300204, 1700, -300, sky);
		if (t < hit) {
			float k = (float) Math.pow(step(t, 0, hit), 1.45);
			float x = lerp(800, 0, k);
			float y = lerp(-250, ground - 30, k);
			for (int i = 26; i >= 0; i--) {
				float w = (26 - i) / 26f;
				float j = sin(t * 30 + i * 1.3f) * i * 0.9f;
				m.disc(x + 15.2f * i + j, y - 13.2f * i - j, 62 * w + 12, m.color(0.62f * w + 0.08f, mix(0x780808, 0xFFBE50, w * w)));
			}
			m.glow(x, y, 190, 0xFF7828, 0.9f);
			m.solid(x, y, turn(t * 5, t * 3.4f, 0), ROCK, ROCK_FACES, f -> f % 4 == 0 ? 0xFF9632 : 0x54221E, 1, -1);
			for (int i = 0; i < 20; i++) {
				float h = (t * 2 + rnd(i, 1)) % 1;
				float sx = x + 365 * h + (rnd(i, 2) - 0.5f) * 150;
				float sy = y - 317 * h + (rnd(i, 3) - 0.5f) * 150;
				m.rect(sx, sy, sx + 5, sy + 5, m.color(1 - h, 0xFFCF70));
			}
			return;
		}
		float q = t - hit;
		float f = 1 - step(q, 0.75f, 1.4f);
		float open = out(step(q, 0, 0.3f));
		if (f > 0) {
			m.disc(0, ground, 250 * open, 74 * open, m.color(0.75f * f, 0x1E0404), m.color(0.75f * f, 0x1E0404));
			float[] wide = {17, 8, 3};
			int[] glow = {0xFF3214, 0xFF6E24, 0xFFE9A8};
			for (int l = 0; l < 3; l++) {
				for (int i = 0; i < 13; i++) {
					float a = i * TAU / 13 + rnd(i, 1) * 0.35f;
					float r = (330 + rnd(i, 2) * 330) * open;
					float[] p = new float[12];
					p[1] = ground;
					for (int j = 1; j < 6; j++) {
						float b = a + (rnd(i * 7 + j, 3) - 0.5f) * 0.4f;
						p[j * 2] = cos(b) * r * j / 5;
						p[j * 2 + 1] = ground + sin(b) * r * j / 5 * 0.29f;
					}
					m.path(p, wide[l], m.color(f * (l == 0 ? 0.4f : 1) * (0.75f + 0.25f * sin(t * 8 + i)), glow[l]));
				}
			}
		}
		s.drift(t, hit + 1.15f, name, CRIMSON, null);
		m = s.mesh;
		m.glow(0, ground - 40, 480, 0xFF5A1E, (1 - step(q, 0, 0.7f)) + 0.2f);
		m.wave(0, ground, q, 0.5f, 40, 1050, 90, 0xFF6E32, 0.3f);
		m.wave(0, CY + 30, q, 0.35f, 40, 640, 56, CRIMSON, 1);
		for (int i = 0; i < 26 && q < 1.3f; i++) {
			float a = -PI * (0.12f + 0.76f * rnd(i, 1));
			float v = 420 + rnd(i, 2) * 560;
			float size = 5 + rnd(i, 3) * 10;
			cube(m, cos(a) * v * q, ground + sin(a) * v * q + 720 * q * q, size, turn(q * 7 * rnd(i, 4), q * 6, i), i % 3 == 0 ? 0xFF8C32 : 0x4E201E, 1 - step(q, 0.8f, 1.3f));
		}
		float fire = step(q, 0.08f, 0.35f) * (1 - 0.35f * step(q, 1.1f, 1.8f));
		for (int i = 0; i < 9; i++) flame(m, (i - 4) * 48, ground + 8 - Math.abs(i - 4) * 3, 62, (150 - Math.abs(i - 4) * 22) * fire, t, i, 0.8f * fire * (q > 0.8f ? 0.62f : 1));
		s.hero(stack, t, q - 0.12f, 205, 150);
		m = s.mesh;
		for (int i = 0; i < 24; i++) {
			float h = (t * 0.45f + rnd(i, 1)) % 1;
			float z = 3 + rnd(i, 3) * 4;
			float x = (rnd(i, 2) - 0.5f) * 620 + sin(t * 2 + i) * 22;
			float y = ground + 60 - h * 430;
			m.rect(x, y, x + z, y + z, m.color(0.95f * (1 - h) * step(q, 0.2f, 0.6f), i % 3 == 0 ? 0xFFE08A : 0xFF8A3A));
		}
		s.words(t, hit + 0.75f, title, name, price, CRIMSON, null);
		float k = out(step(t, hit + 1, hit + 1.25f));
		for (int i = 0; i < 4 && k > 0; i++) {
			for (int side = -1; side <= 1; side += 2) flame(s.mesh, side * (402 + i * 42), 536, 66 - i * 6, (178 - i * 36) * k, t, i + 20, 1);
		}
	}

	private static void flame(Mesh m, float x, float y, float w, float h, float t, int seed, float a) {
		if (h < 4 || a <= 0) return;
		float[] scale = {1, 0.7f, 0.42f};
		int[] color = {0xBE100E, 0xFF5C18, 0xFFD66E};
		for (int l = 0; l < 3; l++) {
			float W = w * scale[l];
			float H = h * (scale[l] * 0.85f + 0.15f) * (1 + 0.13f * sin(t * 11 + seed));
			float[] j = new float[6];
			for (int i = 1; i < 6; i++) j[i] = sin(t * 9 + seed * 3 + i * 1.7f) * W * 0.22f;
			int c = m.color(a * 0.92f, color[l]);
			// from the bottom up in slices, so it has no dents to fill wrongly
			m.poly(new float[]{x - W * 0.5f, y, x - W * 0.62f + j[1] * 0.4f, y - H * 0.3f, x + W * 0.6f + j[5] * 0.4f, y - H * 0.26f, x + W * 0.5f, y}, c, c, c, c);
			m.poly(new float[]{x - W * 0.62f + j[1] * 0.4f, y - H * 0.3f, x - W * 0.3f + j[2], y - H * 0.62f, x + W * 0.34f + j[4], y - H * 0.55f, x + W * 0.6f + j[5] * 0.4f, y - H * 0.26f}, c, c, c, c);
			m.poly(new float[]{x - W * 0.3f + j[2], y - H * 0.62f, x + j[3] * 1.4f, y - H, x + W * 0.34f + j[4], y - H * 0.55f}, c, c, c);
		}
	}

	// ---- Trophy fish: the bobber lands, it bites, the fish shoots out of the water ----

	private static void theCatch(LookStage s, float t, ItemStack stack, String name, String price, String tier, int tierColor, String title) {
		float bite = 0.72f;
		float jump = 0.98f;
		float q = t - jump;
		float w = out(step(t, 0, 0.25f)) * (1 - step(t, jump + 0.95f, jump + 1.5f));
		Mesh m = s.mesh;
		water(m, w * 0.75f, t, q, 300, 0x3C96D7, 0x0E3878);
		float bob = t < 0.32f ? lerp(-150, 352, in(step(t, 0, 0.32f))) : 352 + sin(t * 5) * 5 + (t > bite ? 46 * back(step(t, bite, bite + 0.12f)) + sin(t * 40) * 4 : 0);
		if (t < jump + 0.1f) {
			float sag = t > bite ? 40 : 200;
			float[] p = new float[26];
			for (int i = 0; i <= 12; i++) {
				float u = i / 12f;
				p[i * 2] = (1 - u) * (1 - u) * 420 + 2 * u * (1 - u) * (t > bite ? 210 : 120);
				p[i * 2 + 1] = (1 - u) * (1 - u) * -260 + 2 * u * (1 - u) * sag + u * u * (bob - 22);
			}
			m.path(p, 2.5f, m.color(0.9f, 0xEBF5FF));
			m.disc(0, bob - 6, 17, m.color(1, 0xF4F4F4));
			int red = m.color(1, 0xE5342E);
			for (int i = 0; i < 12; i++) m.tri(0, bob - 6, red, cos(PI + i * PI / 12) * 17, bob - 6 + sin(PI + i * PI / 12) * 17, red, cos(PI + (i + 1) * PI / 12) * 17, bob - 6 + sin(PI + (i + 1) * PI / 12) * 17, red);
			m.rect(-2.5f, bob - 32, 2.5f, bob - 21, m.color(1, 0x2B2B2B));
			for (float h : new float[]{0.32f, 0.52f, bite, bite + 0.1f, bite + 0.2f}) {
				if (t <= h || t >= h + 0.7f) continue;
				float r = 230 * out(step(t, h, h + 0.7f));
				m.arc(0, 356, r, r * 0.16f, 0, 0, TAU, 3.5f, m.color((1 - step(t, h, h + 0.7f)) * 0.8f, 0xDFF5FF));
			}
			drops(m, 0, 352, t - 0.32f, 12, 3, 260);
			if (t > bite) s.text(LookStage.bold("!"), 0, bob - 108, 15 * back(step(t, bite, bite + 0.14f)), 900, 1, 0xFFD23E, true);
			// its shadow comes closer under water
			float e = step(t, 0.4f, bite + 0.08f);
			if (e > 0 && q < 0) s.item(stack, lerp(-420, -20, inOut(e)), 440, lerp(70, 150, e), 160, 0.3f + 0.4f * sin(t * 9), 0, 0.15f);
		}
		if (q >= 0) {
			s.drift(t, jump + 1.25f, name, GOLD, null);
			m = s.mesh;
			m.glow(0, CY, 310, AQUA, 0.6f * (1 - step(q, 0.3f, 1.1f)) + 0.22f);
			for (int i = 0; i < 11 && q < 1; i++) {
				float x = (i - 5) * 20;
				float h = (330 - Math.abs(i - 5) * 48) * sin(Math.min(1, q / 0.9f) * PI);
				float a = 0.8f * (1 - step(q, 0.55f, 1));
				m.poly(new float[]{x - 15, 360, x - 5 + (i - 5) * 5, 360 - h * 0.8f, x + (i - 5) * 8, 360 - h, x + 15, 360}, m.color(a, 0xA0DCFF), m.color(a, 0xE0F4FF), m.color(a * 0.8f, WHITE), m.color(a, 0xA0DCFF));
			}
			float k = step(q, 0, 0.7f);
			float y = q < 0.7f ? lerp(400, CY, 1 - (float) Math.pow(1 - k, 2.2)) - 96 * sin(k * PI) : CY + 5 * sin(t * 2.2f);
			m.wave(0, CY, q - 0.67f, 0.4f, 60, 640, 56, AQUA, 1);
			s.item(stack, 0, y, lerp(110, 200, out(k)) * back(Math.min(1, s.alpha)), 215, -6.6f * (1 - out(step(q, 0, 0.9f))) + 0.3f + 0.42f * sin(t * 1.6f) * step(q, 0.7f, 1.2f),
					0.12f + 0.07f * sin(t * 2), lerp(-1.3f, 0, out(step(q, 0.1f, 0.8f))));
			drops(s.mesh, 0, 356, q, 54, 11, 900);
			drops(s.mesh, 0, CY, q - 0.67f, 26, 31, 480);
		}
		m = s.mesh;
		water(m, w * 0.9f, t, q, 0, 0x60C4F5, 0x1454A0);
		if (w > 0) {
			int foam = m.color(w * 0.9f, 0xE1F8FF);
			for (int x = -1300; x < 1300; x += 40) m.line(x, surface(x, t, q), x + 40, surface(x + 40, t, q), 5, 5, foam, foam);
			for (int i = 0; i < 9; i++) {
				float x = (rnd(i, 4) - 0.5f) * 1500 + sin(t + i) * 20;
				float y = 385 + rnd(i, 5) * 80;
				m.rect(x, y, x + 60 + rnd(i, 6) * 70, y + 4, m.color(w * 0.35f, 0xD5F3FF));
			}
		}
		if (q > 0.7f) m.sparkles(0, CY, t, 9, 340, 270, WHITE);
		s.words(t, jump + 0.85f, title, name, "", GOLD, null);
		plate(s, t, jump + 1.2f, tier, tierColor, price);
		float k = back(step(t, jump + 1.1f, jump + 1.35f));
		for (int i = 0; i < 3 && k > 0; i++) {
			float x = -400 - i * 50 - 60 * (1 - k);
			float h = (92 - i * 16) * (1 + 0.07f * sin(t * 4 + i));
			float[] wave = {x + 26, 532, x - 40, 532, x - 54, 492, x - 44, 532 - h, x - 12, 506 - h, x + 20, 532 - h, x + 4, 540 - h, x - 12, 558 - h, x - 14, 500};
			for (int side = -1; side <= 1; side += 2) s.mesh.badge(place(wave, 0, side), mix(AQUA, WHITE, Math.max(0.2f, 0.62f - i * 0.2f)), mix(AQUA, 0, 0.6f), 9, step(t, jump + 1.1f, jump + 1.2f));
		}
	}

	private static float surface(float x, float t, float q) {
		float y = 352 + sin(x * 0.012f + t * 2.4f) * 7 + sin(x * 0.03f - t * 3.4f) * 4;
		if (q > 0) {
			float d = (Math.abs(x) - q * 620) / 90;
			y -= (float) Math.exp(-d * d) * 55 * (float) Math.exp(-q * 1.8f);
		}
		return y;
	}

	private static void water(Mesh m, float a, float t, float q, float shift, int top, int deep) {
		if (a <= 0) return;
		int c0 = m.color(a * 0.95f, top);
		int c1 = m.color(a * 0.75f, deep);
		for (int x = -1300; x < 1300; x += 40) {
			float y0 = surface(x + shift, t, q) + shift * 0.02f;
			float y1 = surface(x + 40 + shift, t, q) + shift * 0.02f;
			m.quad(x, y0, c0, x + 40, y1, c0, x + 40, 435, c1, x, 435, c1);
			m.quad(x, 435, c1, x + 40, 435, c1, x + 40, 560, deep, x, 560, deep);
		}
	}

	private static void drops(Mesh m, float x, float y, float q, int n, int seed, float up) {
		if (q < 0 || q > 1.4f) return;
		for (int i = 0; i < n; i++) {
			float a = -PI * (0.1f + 0.8f * rnd(i, seed));
			float v = up * (0.35f + 0.65f * rnd(i, seed + 1));
			float r = (3 + rnd(i, seed + 2) * 8) * (1 - 0.5f * q);
			int c = m.color(1 - step(q, 0.8f, 1.4f), mix(0xBEEBFF, WHITE, rnd(i, seed + 3) * 0.6f));
			m.disc(x + cos(a) * v * q * 0.8f, y + sin(a) * v * q + 950 * q * q, r, r * 1.35f, c, c);
		}
	}

	/** The trophy's tier ("DIAMOND") on a little plate, the price below it. */
	private static void plate(LookStage s, float t, float from, String tier, int color, String price) {
		float k = back(step(t, from, from + 0.22f));
		if (k <= 0) return;
		float a = step(t, from, from + 0.1f);
		String word = tier.replace("◆", "").trim();
		if (!word.isEmpty()) {
			float half = (s.font.width(LookStage.bold(word)) * 1.8f + 20) * k;
			float h = 21 * k;
			float[] p = {-half - 20, 513, -half, 513 - h, half, 513 - h, half + 20, 513, half, 513 + h, -half, 513 + h};
			s.mesh.badge(p, mix(color, 0, 0.8f), color, 4, a);
			s.text(LookStage.bold(LookStage.upper(word)), 0, 513, 3.6f * k, 700, a, mix(color, WHITE, 0.6f), false);
		}
		if (!price.isEmpty()) s.text(LookStage.bold(price), 0, word.isEmpty() ? 510 : 554, 3.4f, 760, step(t, from + 0.2f, from + 0.4f), 0xFFCF6B, true);
	}

	// ---- several drops at once: they fly out into a row, each with its name and price ----

	private static float spacing(int n) {
		return Math.min(300, 1560f / Math.max(1, n));
	}

	private static float slot(int i, int n) {
		return (i - (n - 1) / 2f) * spacing(n);
	}

	private static float itemSize(int n) {
		return Math.min(138, spacing(n) * 0.68f);
	}

	private static void label(LookStage s, DropAnimations.Group group, int i, float x, float y, float a) {
		if (a <= 0) return;
		int n = group.items().size();
		float width = spacing(n) - 18;
		s.text(Component.literal(LookStage.upper(DropCard.displayName(group.items().get(i)))), x, y, 3.3f, width, a, WHITE, true);
		String price = group.prices().get(i);
		if (!price.isEmpty()) s.text(Component.literal(price), x, y + 26, 2.9f, width, a, 0xFFCF6B, true);
	}

	private static String total(DropAnimations.Group group) {
		int n = group.items().size();
		return n + (n == 1 ? " drop" : " drops") + (group.total() > 0 ? " · ≈ " + DropCard.coins(group.total()) + " Coins" : "");
	}

	// ---- Crystal Nucleus: the five crystals circle, merge into white light and shoot out the loot ----

	private static void fusion(LookStage s, float t, DropAnimations.Group group) {
		float burst = 1.35f;
		float q = t - burst;
		Mesh m = s.mesh;
		if (q < 0) {
			float turn = t * 1.5f + (float) Math.pow(step(t, 0.5f, burst), 2.2) * 9;
			float pull = in(step(t, 0.85f, burst));
			float there = out(step(t, 0, 0.35f));
			float r = 310 * (1 - pull) * lerp(1.8f, 1, there);
			m.glow(0, CY, 260 + pull * 160, mix(PURPLE, WHITE, pull), 0.3f + 0.7f * pull);
			crystals(m, t, turn, r, there, pull, true, burst);
			float core = (26 + 70 * pull + 8 * sin(t * 16)) * step(t, 0.3f, 0.7f);
			m.glow(0, CY, core * 2.6f, WHITE, 0.5f * step(t, 0.35f, 0.8f) + 0.4f * pull);
			m.disc(0, CY, core, m.color(1, WHITE));
			crystals(m, t, turn, r, there, pull, false, burst);
			return;
		}
		int n = group.items().size();
		float beam = step(q, 0, 0.12f) * (1 - step(q, 0.6f, 1.1f));
		if (beam > 0) {
			float[] wide = {150, 86, 36};
			float[] solid = {0.35f, 0.6f, 1};
			for (int i = 0; i < 3; i++) {
				int c = i == 0 ? PURPLE : i == 1 ? mix(PURPLE, WHITE, 0.4f) : WHITE;
				int full = m.color(beam * solid[i], c);
				for (int side = -1; side <= 1; side += 2) m.quad(0, -300, full, side * wide[i], -300, c, side * wide[i] * 0.55f, CY, c, 0, CY, full);
			}
		}
		m.glow(0, CY, 420, WHITE, 1 - step(q, 0, 0.5f));
		m.glow(0, CY, 480, PURPLE, 0.25f);
		for (int i = 0; i < 5; i++) m.wave(0, CY, q - i * 0.05f, 0.45f, 20, 900 - i * 120, 50, CRYSTALS[i], 1);
		m.shards(0, CY, q, 110, 12, 900, 15, 150, i -> mix(CRYSTALS[i % 5], WHITE, rnd(i, 8) * 0.6f));
		// the crystals keep floating around the loot
		for (int i = 0; i < 5; i++) {
			float k = back(step(q, 0.4f + i * 0.05f, 0.75f + i * 0.05f));
			if (k <= 0) continue;
			float a = t * 0.5f + i * TAU / 5;
			float z = k * (1 - 0.2f * sin(a));
			float x = cos(a) * Math.max(560, spacing(n) * n / 2 + 60);
			float y = CY - 90 - sin(a) * 34;
			m.glow(x, y, 64, CRYSTALS[i], 0.4f * k);
			crystal(m, x, y, 15 * z, 38 * z, turn(t * 1.4f + i, 0.15f, 0), CRYSTALS[i], 0.85f);
		}
		float size = itemSize(n);
		for (int i = 0; i < n; i++) {
			float p = q - 0.1f - i * 0.12f;
			if (p <= 0) continue;
			float k = out(step(p, 0, 0.5f));
			float x = lerp(0, slot(i, n), k);
			float y = lerp(CY, CY - 24, k) - 150 * sin(step(p, 0, 0.5f) * PI);
			s.mesh.glow(x, y, size * 0.87f, PURPLE, 0.42f * step(p, 0.3f, 0.6f));
			s.item(group.items().get(i), x, y + 4 * sin(t * 2.2f + i), size * back(step(p, 0, 0.4f)) * back(Math.min(1, s.alpha)), size * 1.1f,
					-7.1f * (1 - out(step(p, 0, 0.75f))) + 0.35f + 0.4f * sin(t * 1.5f + i) * step(p, 0.6f, 1.1f), 0.14f, 0);
			s.mesh.wave(x, y, p - 0.45f, 0.35f, 20, size * 1.1f, 22, PURPLE, 1);
			label(s, group, i, x, CY + 78, step(p, 0.5f, 0.7f));
		}
		s.mesh.sparkles(0, CY - 50, t, 12, 900, 150, WHITE);
		float from = burst + 0.65f + n * 0.12f;
		s.words(t, from, "CRYSTAL NUCLEUS", "NUCLEUS LOOT", total(group), PURPLE, null);
		m = s.mesh;
		float[][] cluster = {{-364, 60, 13, 0.4f, 4}, {-526, 76, 15, -0.42f, 1}, {-398, 96, 18, 0.2f, 0}, {-486, 112, 20, -0.22f, 3}, {-440, 150, 24, 0, 2}};
		for (int i = 0; i < 5; i++) {
			float h = cluster[i][1] * back(step(t, from + 0.28f + i * 0.04f, from + 0.53f + i * 0.04f));
			if (h < 2) continue;
			float r = cluster[i][2];
			float ca = cos(cluster[i][3]);
			float sa = sin(cluster[i][3]);
			float[] p = {-r, 0, -r, -h * 0.72f, 0, -h, r, -h * 0.72f, r, 0};
			float[] shine = {-r, 0, -r, -h * 0.72f, 0, -h, -r * 0.15f, 0};
			for (float[] f : new float[][]{p, shine}) {
				for (int j = 0; j < f.length; j += 2) {
					float x = f[j] * ca - f[j + 1] * sa + cluster[i][0];
					f[j + 1] = f[j] * sa + f[j + 1] * ca + 540;
					f[j] = x;
				}
			}
			int c = CRYSTALS[(int) cluster[i][4]];
			int light = m.color(1, mix(c, WHITE, 0.55f));
			for (int side = -1; side <= 1; side += 2) {
				m.badge(place(p, 0, side), c, mix(c, 0, 0.55f), 8, 1);
				m.poly(place(shine, 0, side), light, light, light, light);
			}
		}
	}

	/** The circling crystals with their light trails: the ones at the back or at the front of the circle. */
	private static void crystals(Mesh m, float t, float turn, float r, float a, float pull, boolean far, float burst) {
		for (int i = 0; i < 5; i++) {
			float h = i * TAU / 5 + turn;
			float z = sin(h) * r;
			if (z >= 0 != far) continue;
			float k = 900 / (900 + z);
			float x = cos(h) * r * k;
			float y = CY - z * 0.27f;
			for (int j = 1; j < 11; j++) {
				float b = h - j * (0.035f + 0.05f * step(t, 0.5f, burst));
				float bz = sin(b) * r;
				float bk = 900 / (900 + bz);
				m.disc(cos(b) * r * bk, CY - bz * 0.27f, 17 * (1 - j / 12f) * bk, m.color(a * 0.5f * (1 - j / 11f), CRYSTALS[i]));
			}
			m.glow(x, y, 105 * k, CRYSTALS[i], 0.75f * a);
			float link = step(t, 0.4f, 0.85f);
			if (link > 0) {
				int c = m.color(0.5f * link * (0.6f + 0.4f * sin(t * 22 + i)), mix(CRYSTALS[i], WHITE, 0.3f));
				int white = m.color(0.65f * link, WHITE);
				m.line(x, y, 0, CY, 4 + 5 * pull, 4 + 5 * pull, c, c);
				m.line(x, y, 0, CY, 1.6f, 1.6f, white, white);
			}
			crystal(m, x, y, 27 * k, 66 * k, turn(t * 2.4f + i, 0.18f, 0.12f * sin(t * 3 + i)), CRYSTALS[i], 0.95f * a * (1 - 0.7f * step(pull, 0.8f, 1)));
		}
	}

	// ---- Frozen Corpse: a snowstorm, ice bursts out of the ground, the corpse rises, its loot circles it ----

	private static void blizzard(LookStage s, float t, DropAnimations.Group group) {
		float burst = 1.25f;
		float ground = 380;
		int n = group.items().size();
		float q = t - burst;
		float f = 1 - step(q, 0.85f, 1.35f);
		float snow = out(step(t, 0, 0.4f));
		Mesh m = s.mesh;
		int night = m.color(0.45f * snow * (f * 0.7f + 0.3f), 0x0C223E);
		m.quad(-1700, -300, night, -1700, 640, 0x0C223E, 1700, 640, 0x0C223E, 1700, -300, night);
		for (int i = 0; i < 30; i++) {
			float y = -150 + rnd(i, 1) * 640;
			float x = (rnd(i, 2) * 2600 + t * (900 + rnd(i, 3) * 900)) % 2600 - 1300;
			float l = 160 + rnd(i, 4) * 260;
			m.line(x, y, x - l, y - l * 0.07f, 1, 4, m.color(0.4f * snow * (q > 0 ? 0.35f : 1), 0xEBF8FF), 0xEBF8FF);
		}
		for (int i = 0; i < 80; i++) {
			float h = (t * (0.25f + rnd(i, 1) * 0.35f) * 1.4f + rnd(i, 2)) % 1;
			float x = (rnd(i, 3) * 2200 + t * (180 + rnd(i, 4) * 280)) % 2200 - 1100;
			float z = 2.5f + rnd(i, 5) * 5;
			float y = -200 + h * 820;
			m.rect(x, y, x + z, y + z, m.color(0.9f * snow * (0.4f + 0.6f * rnd(i, 6)) * Math.min(1, (1 - h) * 4), 0xF2FAFF));
		}
		if (f > 0) {
			int rim = m.color(f * snow, 0x9FC4DC);
			int white = m.color(f * snow, 0xE9F6FD);
			m.disc(0, ground, 460 * snow, 78 * snow, rim, rim);
			m.disc(0, ground - 9, 430 * snow, 66 * snow, white, white);
			spikes(m, t, q, ground, true);
			float up = out(step(t, 0.55f, 1.05f));
			if (up > 0) {
				m.glow(0, CY + 30, 300, group.color(), 0.55f * up * f);
				s.flush();
				float trembling = t < 1.05f ? sin(t * 60) * 3 : 0;
				DropAnimations.drawCorpse(s, group, trembling, lerp(ground + 230, ground, up) + (q > 0 ? 5 * sin(t * 2) - 8 : 0) + 230 * (1 - f), ground + 4);
				m = s.mesh;
			}
			spikes(m, t, q, ground, false);
		}
		if (q > 0.02f && q < 1.2f) {
			// the ice flies apart
			for (int i = 0; i < 14; i++) {
				float a = i * TAU / 14 + 0.12f;
				float h = 130 + rnd(i, 3) * 120;
				float x = cos(a) * (240 + 60 * rnd(i, 1)) * (1 + q * 1.7f);
				float y = ground + sin(a) * 52 - h * 0.5f - 60 - 190 * q + 620 * q * q;
				m.solid(x, y, turn(i + q * 5, q * 4, q * 7 * (rnd(i, 6) - 0.5f)).scale(22, h * 0.6f, 22), SPIKE, SPIKE_FACES, _ -> mix(ICE, WHITE, 0.35f), 0.92f * (1 - step(q, 0.5f, 1.2f)), 0xD0EEFF);
			}
		}
		if (q < 0) return;
		m.wave(0, CY + 40, q, 0.42f, 60, 900, 80, ICE, 1);
		m.shards(0, CY + 60, q, 80, 22, 860, 13, 150, i -> mix(ICE, WHITE, 0.4f + rnd(i, 8) * 0.6f));
		// the loot circles the corpse, then lines up
		float line = inOut(step(q, 0.7f, 1.15f));
		float size = itemSize(n);
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < n; i++) {
				float k = back(step(q, 0.05f + i * 0.06f, 0.4f + i * 0.06f));
				float a = q * 3.6f + i * TAU / n;
				if (k <= 0 || sin(a) > 0 != (pass == 1)) continue;
				float near = lerp(1 + 0.25f * sin(a), 1, line);
				float x = lerp(cos(a) * 285, slot(i, n), line);
				float y = lerp(CY + 20 + sin(a) * 62, CY - 24, line);
				s.mesh.glow(x, y, size * 0.83f * near, group.color(), 0.45f * k);
				s.item(group.items().get(i), x, y + 4 * sin(t * 2.2f + i), size * k * near * back(Math.min(1, s.alpha)), size * 1.35f,
						0.35f + q * 3 * (1 - line) + 0.4f * sin(t * 1.5f + i) * line, 0.14f, 0);
				label(s, group, i, x, CY + 78, step(q, 1.12f, 1.3f));
			}
		}
		float from = burst + 1.2f;
		s.words(t, from, "CORPSE LOOT!", group.title().replace(" LOOT!", ""), total(group), group.color(), null);
		float k = back(step(t, from + 0.2f, from + 0.45f));
		for (int side = -1; side <= 1 && k > 0; side += 2) {
			float a = step(t, from + 0.2f, from + 0.32f);
			flake(s.mesh, side * 452, 444, 74 * k, side * t * 0.35f, 7, a);
			flake(s.mesh, side * 560, 492, 36 * k, side * -t * 0.5f, 4.5f, a);
		}
	}

	private static void spikes(Mesh m, float t, float q, float ground, boolean far) {
		if (q > 0.05f) return;
		for (int i = 0; i < 14; i++) {
			float a = i * TAU / 14 + 0.12f;
			if (sin(a) < 0 != far) continue;
			float start = 0.2f + rnd(i, 2) * 0.35f;
			float h = (130 + rnd(i, 3) * 120) * back(step(t, start, start + 0.3f));
			if (h < 2) continue;
			float x = cos(a) * (240 + 60 * rnd(i, 1));
			int c = mix(ICE, WHITE, 0.25f + 0.3f * rnd(i, 5));
			// leaning outwards
			Matrix3f turn = new Matrix3f().rotationZ(cos(a) * 0.42f).rotateX(0.12f).rotateY(0.4f + i).scale(30, h, 30);
			m.solid(x, ground + sin(a) * 52, turn, SPIKE, SPIKE_FACES, _ -> c, 0.95f, 0xD0EEFF);
		}
	}

	private static void flake(Mesh m, float x, float y, float r, float angle, float w, float a) {
		int[] colors = {m.color(a, mix(ICE, 0, 0.6f)), m.color(a, mix(ICE, WHITE, 0.65f))};
		for (int l = 0; l < 2; l++) {
			float wide = l == 0 ? w + 7 : w;
			for (int i = 0; i < 6; i++) {
				float ca = cos(angle + i * TAU / 6);
				float sa = sin(angle + i * TAU / 6);
				float[][] arms = {{0, 0, 0, -r}, {-r * 0.3f, -r * 0.86f, 0, -r * 0.56f, r * 0.3f, -r * 0.86f}, {-r * 0.2f, -r * 0.5f, 0, -r * 0.3f, r * 0.2f, -r * 0.5f}};
				for (float[] arm : arms) {
					float[] p = new float[arm.length];
					for (int j = 0; j < p.length; j += 2) {
						p[j] = x + arm[j] * ca - arm[j + 1] * sa;
						p[j + 1] = y + arm[j] * sa + arm[j + 1] * ca;
					}
					m.path(p, arm.length == 4 ? wide : wide * 0.75f, colors[l]);
				}
			}
		}
	}

	// ---- solids ----

	/** Turned around itself, then tilted. */
	private static Matrix3f turn(float yaw, float pitch, float roll) {
		return new Matrix3f().rotationX(pitch).rotateY(yaw).rotateZ(roll);
	}

	private static void cube(Mesh m, float x, float y, float half, Matrix3f turn, int rgb, float a) {
		if (a > 0) m.solid(x, y, turn.scale(half), BOX, BOX_FACES, _ -> rgb, a, -1);
	}

	private static void crystal(Mesh m, float x, float y, float r, float h, Matrix3f turn, int rgb, float a) {
		if (a > 0 && r > 0.5f) m.solid(x, y, turn.scale(r, h, r), CRYSTAL, CRYSTAL_FACES, _ -> rgb, a, mix(rgb, WHITE, 0.55f));
	}

	/** A long six-sided crystal, one unit in every direction. */
	private static float[] crystal() {
		float[] p = new float[14 * 3];
		p[1] = -1;
		p[13 * 3 + 1] = 1;
		for (int i = 0; i < 12; i++) {
			p[(i + 1) * 3] = cos(i % 6 * TAU / 6);
			p[(i + 1) * 3 + 1] = i < 6 ? -0.42f : 0.42f;
			p[(i + 1) * 3 + 2] = sin(i % 6 * TAU / 6);
		}
		return p;
	}

	private static int[][] crystalFaces() {
		int[][] f = new int[18][];
		for (int i = 0; i < 6; i++) {
			int j = (i + 1) % 6;
			f[i * 3] = new int[]{0, 1 + i, 1 + j};
			f[i * 3 + 1] = new int[]{1 + i, 1 + j, 7 + j, 7 + i};
			f[i * 3 + 2] = new int[]{13, 7 + i, 7 + j};
		}
		return f;
	}

	private static float[] spike() {
		float[] p = new float[18];
		p[1] = -1;
		for (int i = 0; i < 5; i++) {
			p[(i + 1) * 3] = cos(i * TAU / 5);
			p[(i + 1) * 3 + 2] = sin(i * TAU / 5);
		}
		return p;
	}

	/** The meteor: a lumpy ball. */
	private static float[] rock() {
		float[] p = new float[40 * 3];
		for (int a = 0; a < 5; a++) {
			for (int b = 0; b < 8; b++) {
				float h = (a + 0.5f) / 5 * PI;
				float r = 58 * (0.85f + 0.25f * rnd(a * 8 + b, 2));
				int i = (a * 8 + b) * 3;
				p[i] = sin(h) * cos(b * TAU / 8) * r;
				p[i + 1] = -cos(h) * r;
				p[i + 2] = sin(h) * sin(b * TAU / 8) * r;
			}
		}
		return p;
	}

	private static int[][] rockFaces() {
		int[][] f = new int[34][];
		for (int a = 0; a < 4; a++) {
			for (int b = 0; b < 8; b++) f[a * 8 + b] = new int[]{a * 8 + b, a * 8 + (b + 1) % 8, a * 8 + 8 + (b + 1) % 8, a * 8 + 8 + b};
		}
		f[32] = new int[]{0, 1, 2, 3, 4, 5, 6, 7};
		f[33] = new int[]{32, 33, 34, 35, 36, 37, 38, 39};
		return f;
	}

	/** Words for the settings: what each look is called. */
	static String label(DropDesign design) {
		return switch (design) {
			case RNG -> "Rift";
			case SLAYER -> "Split";
			case RAINBOW -> "Aurora";
			case CRIMSON -> "Meteor";
			case TROPHY -> "The Catch";
			case NUCLEUS -> "Fusion";
			case CORPSE -> "Blizzard";
			case DYE -> "Shatter";
		};
	}
}
