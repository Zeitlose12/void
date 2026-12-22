package de.hysky.skyblocker.voidmod;

import org.joml.Matrix3x2fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;


import de.hysky.skyblocker.voidmod.LookKit.Mesh;

import static de.hysky.skyblocker.voidmod.LookKit.PI;
import static de.hysky.skyblocker.voidmod.LookKit.WHITE;
import static de.hysky.skyblocker.voidmod.LookKit.back;
import static de.hysky.skyblocker.voidmod.LookKit.cos;
import static de.hysky.skyblocker.voidmod.LookKit.lerp;
import static de.hysky.skyblocker.voidmod.LookKit.mix;
import static de.hysky.skyblocker.voidmod.LookKit.out;
import static de.hysky.skyblocker.voidmod.LookKit.place;
import static de.hysky.skyblocker.voidmod.LookKit.readable;
import static de.hysky.skyblocker.voidmod.LookKit.rnd;
import static de.hysky.skyblocker.voidmod.LookKit.sin;
import static de.hysky.skyblocker.voidmod.LookKit.step;
import static de.hysky.skyblocker.voidmod.LookKit.triangles;

/**
 * The dye drop animation "Shatter": a tilted pane of glass in the dye's color hovers in, turns white and bursts into shards, the dye
 * comes out, "YOU FOUND" and its name pop up between two lightning bolts and the name drifts by huge behind it.
 * Pure drawing on your own screen. All positions are for a 1080 pixel high screen, x from the middle; every layer is
 * one mesh, so it costs a handful of draw calls and only while it plays.
 */
final class DyeShatter {
	/** The whole animation needs this long (ms), even if cards are set to be shorter. */
	static final long LIFE = 7400;
	/** A bit smaller than in the clip it is modelled on; it shrinks around the dye, which stays where it is. */
	private static final float SIZE = 0.85f;

	private static final float CY = 243;
	/** The pane bursts at this second. */
	private static final float BURST = 1f;
	private static final int SHARDS = 110;
	private static final float[][] RING = {{0, 150}, {0.027f, 185}, {0.06f, 235}, {0.093f, 410}, {0.127f, 555}, {0.16f, 600}, {0.193f, 640},
			{0.26f, 740}, {0.36f, 830}};
	/** How solid the ring is from its middle line (0) outwards. */
	private static final float[][] RING_SOFT = {{0, 0.97f}, {0.55f, 0.94f}, {0.76f, 0.75f}, {0.94f, 0.45f}, {1.12f, 0.2f}, {1.35f, 0}};
	private static final float[] BOLT = {-520, 334, -366, 334, -380, 360, -462, 360, -374, 538, -404, 538, -490, 366};
	private static final float[] SMALL_BOLT = {-514, 384, -490, 390, -450, 464, -464, 464, -434, 516, -486, 456, -468, 455};
	private static final int[] BOLT_TRIANGLES = triangles(BOLT);
	private static final int[] SMALL_BOLT_TRIANGLES = triangles(SMALL_BOLT);

	private static final ItemStackRenderState ITEM = new ItemStackRenderState();

	private DyeShatter() {}

	static void draw(GuiGraphicsExtractor g, Font font, ItemStack stack, int dyeColor, long ms, float alpha) {
		if (alpha <= 0.01f) return;
		float t = ms / 1000f;
		int color = readable(dyeColor);
		int light = mix(color, WHITE, 0.62f);
		int dark = mix(color, 0, 0.55f);
		float full = Math.min(g.guiHeight() / 1080f, g.guiWidth() / 1760f);
		float s = full * SIZE;
		float top = CY * (full - s);
		String name = DropCard.displayName(stack).toUpperCase(java.util.Locale.ROOT);
		Component bold = Component.literal(name).withStyle(ChatFormatting.BOLD);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(g.guiWidth() / 2f, top);
		pose.scale(s, s);
		float px = 1f / (s * Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()));

		float swing = t * 2.1f;
		float yaw = 0.4f + 0.12f * sin(swing);
		float pitch = -0.17f + 0.1f * sin(swing * 1.4f + 1);
		float roll = 0.05f * sin(swing * 1.1f + 0.4f);
		if (t < BURST) {
			Mesh m = new Mesh(px, alpha);
			pane(m, t, color, light, yaw, pitch, roll);
			m.submit(g);
		} else {
			float after = t - BURST;
			// behind the dye: light rays, the huge name drifting by and the pane's frame
			Mesh back = new Mesh(px, alpha);
			rays(back, t, light);
			back.submit(g);
			if (t > 2.2f) {
				float x = -105 + 340 * (1 - (float) Math.exp(-(t - 2.2f) / 3.1f));
				text(g, font, bold, x, 262, 18.6f, 1560, Glass.argb(alpha * 0.62f * step(t, 2.2f, 2.95f), mix(color, WHITE, 0.25f)), false);
			}
			Mesh frame = new Mesh(px, alpha * step(after, 0.1f, 0.2f));
			float[] outline = square(CY, 100, yaw, pitch, roll);
			frame.stroke(outline, 9, frame.color(0.3f, mix(color, WHITE, 0.3f)));
			frame.stroke(outline, 3.5f, frame.color(0.9f, light));
			frame.submit(g);
			dye(g, stack, t, after, s, top, alpha);
			// in front of it: ring, shards, sparkles and a soft shadow for the words
			Mesh front = new Mesh(px, alpha);
			if (after < 0.09f) front.rect(-300, CY - 6, 300, CY + 6, front.color(0.45f * (1 - after / 0.09f), 0x101614));
			if (after < 0.34f) ring(front, after, color);
			shards(front, after - 0.17f, color);
			if (after > 0.6f) sparkles(front, after);
			float found = step(t, 1.62f, 1.76f);
			if (found > 0) shadow(front, found);
			front.submit(g);
			if (found > 0) {
				float rise = 20 * (1 - out(found));
				float size = 6 + 1.6f * (1 - out(step(t, 1.62f, 1.9f)));
				text(g, font, Component.literal("YOU FOUND"), 0, 402 - rise, size, 900, Glass.argb(alpha * found, WHITE), true);
			}
			float named = step(t, 1.76f, 1.95f);
			if (named > 0) {
				float y = 467 + 16 * (1 - out(named));
				float size = 7 * (1 + 0.42f * sin(named * PI) * (1 - named));
				text(g, font, bold, 5, y + 5, size, 640, Glass.argb(alpha * named, dark), false);
				text(g, font, bold, 0, y, size, 640, Glass.argb(alpha * named, mix(color, WHITE, 0.08f)), false);
			}
			if (t > 1.93f) {
				Mesh sides = new Mesh(px, alpha);
				for (int side = -1; side <= 1; side += 2) {
					beams(sides, t, color, side);
					bolts(sides, t, color, light, side);
				}
				sides.submit(g);
			}
		}
		pose.popMatrix();
	}

	// ---- the parts ----

	private static void pane(Mesh m, float t, int color, int light, float yaw, float pitch, float roll) {
		float in = step(t, 0, 0.14f);
		float hot = step(t, 0.78f, 0.96f);
		float grow = (1 + 0.17f * out(step(t, 0.76f, 0.98f))) * (0.86f + 0.14f * in);
		float y = in < 1 ? CY + 34 * (1 - back(in)) : CY;
		float[] outer = square(y, 104 * grow, yaw, pitch, roll);
		float[] glass = square(y + 3, 84 * grow, yaw * 0.92f, pitch, roll * 0.6f);
		m.stroke(outer, 11 + 5 * hot, m.color(0.35f, mix(color, WHITE, 0.3f)));
		m.stroke(outer, 4 + 5 * hot, m.color(1, mix(light, WHITE, hot)));
		int middle = m.color(0.97f, mix(mix(color, WHITE, 0.12f), WHITE, hot * 0.85f));
		m.poly(glass, m.color(0.97f, mix(mix(color, WHITE, 0.65f), WHITE, hot)), middle, m.color(0.97f, mix(mix(color, WHITE, 0.35f), WHITE, hot)), middle);
		if (hot < 1) {
			// a thin inner edge and two glints, gone once it glows
			float cool = 1 - hot;
			m.stroke(square(y + 3, 74 * grow, yaw * 0.92f, pitch, roll * 0.6f), 2.5f, m.color(0.35f * cool, WHITE));
			int glint = m.color(0.55f * cool, WHITE);
			float dx = glass[0] - glass[4];
			float dy = glass[1] - glass[5];
			m.poly(new float[]{glass[4] + dx * 0.05f, glass[5] + dy * 0.05f, glass[4] + dx * 0.2f - 5, glass[5] + dy * 0.2f,
					glass[4] + dx * 0.22f + 6, glass[5] + dy * 0.22f}, glint, glint, glint);
			m.poly(new float[]{glass[0] - dx * 0.06f, glass[1] - dy * 0.06f, glass[0] - dx * 0.17f - 5, glass[1] - dy * 0.17f,
					glass[0] - dx * 0.17f + 7, glass[1] - dy * 0.17f}, glint, glint, glint);
		}
		float flare = step(t, 0.88f, 1);
		if (flare > 0) {
			int bright = m.color(0.95f * flare, WHITE);
			float w = 370 * out(flare);
			float h = 14 * flare;
			m.tri(0, CY - h, bright, -w, CY, 0xFFFFFF, 0, CY + h, bright);
			m.tri(0, CY - h, bright, w, CY, 0xFFFFFF, 0, CY + h, bright);
			for (int i = 0; i < 24; i++) {
				float a = i * PI / 12;
				float b = (i + 1) * PI / 12;
				m.tri(0, CY, bright, 95 * cos(a), CY + 95 * sin(a), 0xFFFFFF, 95 * cos(b), CY + 95 * sin(b), 0xFFFFFF);
			}
		}
	}

	private static void rays(Mesh m, float t, int light) {
		float k = step(t, 1.27f, 1.6f) * (1 - step(t, 2.9f, 3.4f));
		if (k <= 0) return;
		for (int i = 0; i < 9; i++) {
			float a = -PI / 2 + (i - 4) * 0.125f + 0.03f * sin(t * 1.3f + i);
			float length = 250 + 60 * sin(t * 1.7f + i * 2.1f);
			float w = 0.03f + 0.02f * rnd(i, 3);
			m.tri(0, CY, m.color(k * 0.7f * (0.55f + 0.45f * sin(t * 2 + i * 1.9f)), light), cos(a - w) * length, CY + sin(a - w) * length, light,
					cos(a + w) * length, CY + sin(a + w) * length, light);
		}
	}

	private static void dye(GuiGraphicsExtractor g, ItemStack stack, float t, float after, float s, float top, float alpha) {
		Minecraft mc = Minecraft.getInstance();
		mc.getItemModelResolver().updateForTopItem(ITEM, stack, ItemDisplayContext.FIXED, mc.level, null, 0);
		float p = step(after, 0, 0.32f);
		// a head is half a block big, other items a whole one; at the end it shrinks away (it can't fade)
		float size = (stack.is(Items.PLAYER_HEAD) ? 280 : 180) * (0.62f + 0.38f * back(p)) * (1 + 0.1f * sin(p * PI)) * back(Math.min(1, alpha));
		if (size * s < 2) return;
		float yaw = 0.65f - 3.2f * (1 - out(step(after, 0, 0.45f))) + 0.14f * sin(t * 1.5f);
		float cx = g.guiWidth() / 2f;
		float cy = top + (CY + 4 * sin(t * 2.2f)) * s;
		int half = (int) Math.ceil(165 * s);
		int x0 = Math.round(cx) - half;
		int y0 = Math.round(cy) - half;
		int x1 = x0 + half * 2;
		int y1 = y0 + half * 2;
		ScreenRectangle scissor = g.scissorStack.peek();
		g.guiRenderState.addPicturesInPictureState(new DyeHeadRenderer.State(ITEM, 0.52f, yaw, 0, size * s, cx - x0 - half, cy - y0 - half, x0, y0, x1, y1,
				scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
	}

	private static void ring(Mesh m, float after, int color) {
		float r = 830;
		for (int i = 1; i < RING.length; i++) {
			if (after > RING[i][0]) continue;
			r = lerp(RING[i - 1][1], RING[i][1], step(after, RING[i - 1][0], RING[i][0]));
			break;
		}
		float half = lerp(46, 29, after / 0.34f);
		float a = after < 0.21f ? 1 : 0.62f * (1 - step(after, 0.21f, 0.34f));
		int body = mix(color, WHITE, 0.92f);
		int edge = mix(color, WHITE, 0.8f);
		int n = 96;
		for (int i = 0; i < n; i++) {
			float ax = cos(i * 2 * PI / n);
			float ay = sin(i * 2 * PI / n);
			float bx = cos((i + 1) * 2 * PI / n);
			float by = sin((i + 1) * 2 * PI / n);
			for (int k = 1; k < RING_SOFT.length; k++) {
				int near = m.color(a * RING_SOFT[k - 1][1], k < 3 ? body : edge);
				int far = m.color(a * RING_SOFT[k][1], k < 2 ? body : edge);
				for (int side = -1; side <= 1; side += 2) {
					float r0 = r + side * half * RING_SOFT[k - 1][0];
					float r1 = r + side * half * RING_SOFT[k][0];
					m.quad(ax * r0, CY + ay * r0, near, bx * r0, CY + by * r0, near, bx * r1, CY + by * r1, far, ax * r1, CY + ay * r1, far);
				}
			}
		}
	}

	private static void shards(Mesh m, float q, int color) {
		if (q <= 0 || q > 1.5f) return;
		float spread = 1 - (float) Math.exp(-13 * q) + 0.12f * q;
		for (int i = 0; i < SHARDS; i++) {
			float life = 0.75f + rnd(i, 1) * 0.75f;
			if (q > life) continue;
			float a = rnd(i, 2) * 2 * PI;
			float way = (130 + rnd(i, 3) * 760) * spread;
			float x = cos(a) * way * 1.25f;
			float y = CY + sin(a) * way + 150 * q * q * (0.5f + rnd(i, 6));
			float z = (12 + rnd(i, 4) * 14) * Math.min(1, q * 14);
			float turn = rnd(i, 5) * 6.3f + q * (rnd(i, 7) - 0.5f) * 9;
			// they tumble: the back corners come closer and go away again
			float e = z * (0.45f + 0.55f * Math.abs(cos(q * 5 + i)));
			int c = m.color(0.95f * (1 - step(q, life * 0.55f, life)), mix(color, WHITE, 0.55f + 0.45f * rnd(i, 8)));
			m.poly(new float[]{x + cos(turn) * z, y + sin(turn) * z, x + cos(turn + 2.3f) * e, y + sin(turn + 2.3f) * e,
					x + cos(turn - 2.3f) * e, y + sin(turn - 2.3f) * e}, c, c, c);
		}
	}

	private static void sparkles(Mesh m, float after) {
		for (int i = 0; i < 9; i++) {
			float run = (after * 0.8f + i * 0.37f) / 1.1f;
			int round = (int) run;
			float q = run - round;
			float shine = sin(q * PI);
			float x = (rnd(i + round * 9, 11) - 0.5f) * 330;
			float y = CY + (rnd(i + round * 9, 12) - 0.5f) * 270 - q * 18;
			float z = 7 * shine;
			int c = m.color(0.9f * shine, WHITE);
			m.rect(x - z, y - 1, x + z, y + 1, c);
			m.rect(x - 1, y - z, x + 1, y + z, c);
		}
	}

	/** A dark band behind the words that fades out on every side. */
	private static void shadow(Mesh m, float k) {
		float[] xs = {-470, -188, 188, 470};
		float[] xa = {0, 1, 1, 0};
		float[] ys = {350, 378, 407, 467, 496, 524};
		float[] ya = {0, 0.32f, 0.61f, 0.61f, 0.32f, 0};
		for (int i = 0; i < xs.length - 1; i++) {
			for (int j = 0; j < ys.length - 1; j++) {
				m.quad(xs[i], ys[j], m.color(k * xa[i] * ya[j], 0x060808), xs[i], ys[j + 1], m.color(k * xa[i] * ya[j + 1], 0x060808),
						xs[i + 1], ys[j + 1], m.color(k * xa[i + 1] * ya[j + 1], 0x060808), xs[i + 1], ys[j], m.color(k * xa[i + 1] * ya[j], 0x060808));
			}
		}
	}

	private static void bolts(Mesh m, float t, int color, int light, int side) {
		float in = step(t, 1.93f, 2);
		float off = 150 * (1 - back(step(t, 1.93f, 2.12f))) + (t < 2.2f ? 0 : 2 * sin(t * 2.4f));
		int edge = m.color(in, mix(color, 0, 0.42f));
		int fill = m.color(in, light);
		int white = m.color(in, WHITE);
		float[] small = place(SMALL_BOLT, off, side);
		m.stroke(small, 11, edge);
		m.shape(small, SMALL_BOLT_TRIANGLES, fill);
		float[] big = place(BOLT, off, side);
		m.stroke(big, 11, edge);
		m.shape(big, BOLT_TRIANGLES, fill);
		// the little spikes at its top
		int spike = m.color(in, mix(color, 0, 0.15f));
		m.poly(place(new float[]{-388, 350, -352, 298, -362, 340}, off, side), spike, spike, spike);
		m.poly(place(new float[]{-388, 350, -362, 340, -346, 356}, off, side), spike, spike, spike);
		m.poly(place(new float[]{-392, 350, -370, 330, -372, 356}, off, side), white, white, white);
		m.poly(place(new float[]{-530, 322, -496, 330, -520, 346}, off, side), spike, spike, spike);
		int arrow = m.color(in * out(step(t, 2.05f, 2.25f)), WHITE);
		m.poly(place(new float[]{-410, 422, -390, 440, -405, 458}, off, side), arrow, arrow, arrow);
	}

	private static void beams(Mesh m, float t, int color, int side) {
		float k = step(t, 2.03f, 2.3f);
		if (k <= 0) return;
		float e = out(k);
		float x = -538 + 60 * (1 - e);
		int c0 = m.color(0.95f * k, mix(color, WHITE, 0.15f));
		int c1 = m.color(0.8f * k, mix(color, 0, 0.1f));
		m.quad(side * (x - 28), 405, c0, side * x, 500, c0, side * (x - 55), 500, c1, side * (x - 55), 405, c1);
		m.quad(side * (x - 55), 405, c1, side * (x - 55), 500, c1, side * (x - 125), 500, color, side * (x - 125), 405, color);
		float w = 300 * e;
		if (w < 60) return;
		float mid = x - w * 0.55f;
		float top = lerp(421, 440, (w * 0.55f - 24) / (w - 24));
		float bottom = lerp(494, 447, (w * 0.55f - 2) / (w - 2));
		int white = m.color(k, WHITE);
		int soft = m.color(0.95f * k, mix(color, WHITE, 0.85f));
		int far = m.color(0.15f * k, WHITE);
		m.quad(side * (x - 24), 421, white, side * (x - 2), 494, white, side * mid, bottom, soft, side * mid, top, soft);
		m.quad(side * mid, top, soft, side * mid, bottom, soft, side * (x - w), 447, far, side * (x - w), 440, far);
	}

	/** Text centred on x, y; {@code size} = one font pixel, smaller if it would get wider than {@code maxWidth}. */
	private static void text(GuiGraphicsExtractor g, Font font, Component text, float x, float y, float size, float maxWidth, int argb, boolean shadow) {
		if (argb >>> 24 < 8) return;
		float w = Math.max(1, font.width(text) - 1);
		float scale = size * Math.min(1, maxWidth / (w * size));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x - w * scale / 2, y - 3.5f * scale);
		pose.scale(scale, scale);
		g.text(font, text, 0, 0, argb, shadow);
		pose.popMatrix();
	}

	// ---- shapes ----

	/** A square around (0, y), turned in space and seen in perspective. */
	private static float[] square(float y, float h, float yaw, float pitch, float roll) {
		Quaternionf turn = new Quaternionf().rotationX(-pitch).rotateY(-yaw).rotateZ(roll);
		float[] p = new float[8];
		Vector3f v = new Vector3f();
		for (int i = 0; i < 4; i++) {
			turn.transform(v.set(i == 0 || i == 3 ? -h : h, (i < 2 ? -h : h) * 0.9f, 0));
			float near = 330 / (330 + v.z);
			p[i * 2] = v.x * near;
			p[i * 2 + 1] = y + v.y * near;
		}
		return p;
	}
}
