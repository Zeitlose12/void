package de.hysky.skyblocker.voidmod;

import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;

import de.hysky.skyblocker.utils.render.state.gui.GuiCustomShapeRenderState;

/**
 * What the drop animations are drawn with: a {@link Mesh} collects soft-edged shapes, light and simple 3D solids for one
 * draw call, plus the easing curves.
 */
final class LookKit {
	static final int WHITE = 0xFFFFFF;
	static final float PI = (float) Math.PI;
	static final float TAU = PI * 2;
	/** How solid a shock wave ring is from its middle line (0) outwards. */
	private static final float[][] SOFT = {{0, 0.97f}, {0.55f, 0.94f}, {0.76f, 0.75f}, {0.94f, 0.45f}, {1.12f, 0.2f}, {1.35f, 0}};

	private LookKit() {}

	static float[] place(float[] points, float off, int side) {
		float[] p = new float[points.length];
		for (int i = 0; i < p.length; i += 2) {
			p[i] = side * (points[i] + off);
			p[i + 1] = points[i + 1];
		}
		return p;
	}

	static float area(float[] p) {
		float a = 0;
		for (int i = 0, n = p.length; i < n; i += 2) a += p[i] * p[(i + 3) % n] - p[(i + 2) % n] * p[i + 1];
		return a;
	}

	/** Splits a simple outline into triangles (ear clipping). */
	static int[] triangles(float[] p) {
		java.util.List<Integer> left = new java.util.ArrayList<>();
		for (int i = 0; i < p.length / 2; i++) left.add(i);
		int[] out = new int[(p.length / 2 - 2) * 3];
		float sign = Math.signum(area(p));
		int n = 0;
		while (left.size() > 3) {
			int ear = -1;
			for (int i = 0; i < left.size() && ear < 0; i++) {
				int a = left.get((i + left.size() - 1) % left.size());
				int b = left.get(i);
				int c = left.get((i + 1) % left.size());
				if (cross(p, a, b, c) * sign <= 0) continue;
				boolean empty = true;
				for (int q : left) {
					if (q == a || q == b || q == c) continue;
					if (cross(p, a, b, q) * sign >= 0 && cross(p, b, c, q) * sign >= 0 && cross(p, c, a, q) * sign >= 0) empty = false;
				}
				if (empty) ear = i;
			}
			if (ear < 0) ear = 0;
			out[n++] = left.get((ear + left.size() - 1) % left.size());
			out[n++] = left.get(ear);
			out[n++] = left.get((ear + 1) % left.size());
			left.remove(ear);
		}
		for (int i : left) out[n++] = i;
		return out;
	}

	static float cross(float[] p, int a, int b, int c) {
		return (p[b * 2] - p[a * 2]) * (p[c * 2 + 1] - p[a * 2 + 1]) - (p[c * 2] - p[a * 2]) * (p[b * 2 + 1] - p[a * 2 + 1]);
	}

	/** Collects coloured quads for one draw call; outlines get an edge that fades over one screen pixel, so nothing looks jagged. */
	static final class Mesh {
		private final float px;
		private final float alpha;
		float[] points = new float[1024];
		int[] colors = new int[512];
		int corners;

		Mesh(float px, float alpha) {
			this.px = px;
			this.alpha = alpha;
		}

		int color(float a, int rgb) {
			return Glass.argb(clamp(a) * clamp(alpha), rgb);
		}

		void corner(float x, float y, int c) {
			if (corners == colors.length) {
				points = java.util.Arrays.copyOf(points, points.length * 2);
				colors = java.util.Arrays.copyOf(colors, colors.length * 2);
			}
			points[corners * 2] = x;
			points[corners * 2 + 1] = y;
			colors[corners++] = c;
		}

		/** Corners in order around the quad, either direction (the game only draws one of them, so it is turned if needed). */
		void quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
			if ((c0 | c1 | c2 | c3) >>> 24 == 0) return;
			float a = (x2 - x0) * (y3 - y1) - (x3 - x1) * (y2 - y0);
			corner(x0, y0, c0);
			if (a < 0) {
				corner(x1, y1, c1);
				corner(x2, y2, c2);
				corner(x3, y3, c3);
			} else {
				corner(x3, y3, c3);
				corner(x2, y2, c2);
				corner(x1, y1, c1);
			}
		}

		void tri(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
			quad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x2, y2, c2);
		}

		void rect(float x0, float y0, float x1, float y1, int c) {
			quad(x0, y0, c, x0, y1, c, x1, y1, c, x1, y0, c);
		}

		/** A triangle or quad without dents, one color per corner. */
		void poly(float[] p, int... c) {
			if (c.length == 3) tri(p[0], p[1], c[0], p[2], p[3], c[1], p[4], p[5], c[2]);
			else quad(p[0], p[1], c[0], p[2], p[3], c[1], p[4], p[5], c[2], p[6], p[7], c[3]);
			float[] far = moved(p, px);
			for (int i = 0; i < c.length; i++) {
				int j = (i + 1) % c.length;
				edge(p, c[i], c[j], far, i, j);
			}
		}

		void shape(float[] p, int[] triangles, int c) {
			for (int i = 0; i < triangles.length; i += 3) {
				int a = triangles[i] * 2;
				int b = triangles[i + 1] * 2;
				int d = triangles[i + 2] * 2;
				tri(p[a], p[a + 1], c, p[b], p[b + 1], c, p[d], p[d + 1], c);
			}
			float[] far = moved(p, px);
			for (int i = 0; i < p.length / 2; i++) edge(p, c, c, far, i, (i + 1) % (p.length / 2));
		}

		/** The outline of a shape, {@code w} thick. */
		void stroke(float[] p, float w, int c) {
			float[] out = moved(p, w / 2);
			float[] in = moved(p, -w / 2);
			float[] outer = moved(p, w / 2 + px);
			float[] inner = moved(p, -w / 2 - px);
			int n = p.length / 2;
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				quad(out[i * 2], out[i * 2 + 1], c, out[j * 2], out[j * 2 + 1], c, in[j * 2], in[j * 2 + 1], c, in[i * 2], in[i * 2 + 1], c);
				edge(out, c, c, outer, i, j);
				edge(in, c, c, inner, i, j);
			}
		}

		void edge(float[] p, int ci, int cj, float[] far, int i, int j) {
			quad(p[i * 2], p[i * 2 + 1], ci, p[j * 2], p[j * 2 + 1], cj, far[j * 2], far[j * 2 + 1], cj & 0xFFFFFF, far[i * 2], far[i * 2 + 1], ci & 0xFFFFFF);
		}

		/** Every side moved outwards by {@code d}; very sharp corners are not drawn out further than 4 times that. */
		static float[] moved(float[] p, float d) {
			int n = p.length;
			float s = Math.signum(area(p)) * d;
			float[] out = new float[n];
			for (int i = 0; i < n; i += 2) {
				float ax = p[i] - p[(i + n - 2) % n];
				float ay = p[i + 1] - p[(i + n - 1) % n];
				float bx = p[(i + 2) % n] - p[i];
				float by = p[(i + 3) % n] - p[i + 1];
				float al = Math.max(0.001f, (float) Math.hypot(ax, ay));
				float bl = Math.max(0.001f, (float) Math.hypot(bx, by));
				float mx = ay / al + by / bl;
				float my = -ax / al - bx / bl;
				float k = 1 / Math.max(0.12f, (mx * mx + my * my) / 2);
				out[i] = p[i] + mx * k * s;
				out[i + 1] = p[i + 1] + my * k * s;
			}
			return out;
		}

		/** A soft light: full in the middle, gone at {@code r}. */
		void glow(float x, float y, float r, int rgb, float a) {
			if (a <= 0 || r <= 1) return;
			int c = color(a, rgb);
			int mid = color(a * 0.42f, rgb);
			int none = rgb & 0xFFFFFF;
			int n = 28;
			for (int i = 0; i < n; i++) {
				float ax = cos(i * TAU / n);
				float ay = sin(i * TAU / n);
				float bx = cos((i + 1) * TAU / n);
				float by = sin((i + 1) * TAU / n);
				float m = r * 0.45f;
				tri(x, y, c, x + ax * m, y + ay * m, mid, x + bx * m, y + by * m, mid);
				quad(x + ax * m, y + ay * m, mid, x + bx * m, y + by * m, mid, x + bx * r, y + by * r, none, x + ax * r, y + ay * r, none);
			}
		}

		/** An ellipse, its colour running from the middle to the edge. */
		void disc(float x, float y, float rx, float ry, int middle, int edge) {
			if (rx <= 0 || ry <= 0) return;
			int n = rx < 14 ? 12 : 40;
			for (int i = 0; i < n; i++) {
				float ax = cos(i * TAU / n);
				float ay = sin(i * TAU / n);
				float bx = cos((i + 1) * TAU / n);
				float by = sin((i + 1) * TAU / n);
				tri(x, y, middle, x + ax * rx, y + ay * ry, edge, x + bx * rx, y + by * ry, edge);
				quad(x + ax * rx, y + ay * ry, edge, x + bx * rx, y + by * ry, edge, x + bx * (rx + px), y + by * (ry + px), edge & 0xFFFFFF,
						x + ax * (rx + px), y + ay * (ry + px), edge & 0xFFFFFF);
			}
		}

		void disc(float x, float y, float r, int c) {
			disc(x, y, r, r, c, c);
		}

		/** A line along an ellipse from angle {@code a0} to {@code a1}, the ellipse turned by {@code tilt}. */
		void arc(float x, float y, float rx, float ry, float tilt, float a0, float a1, float w, int c) {
			int n = Math.max(3, Math.round(64 * Math.abs(a1 - a0) / TAU));
			float ct = cos(tilt);
			float st = sin(tilt);
			for (int i = 0; i < n; i++) {
				float a = lerp(a0, a1, i / (float) n);
				float b = lerp(a0, a1, (i + 1) / (float) n);
				line(x + cos(a) * rx * ct - sin(a) * ry * st, y + cos(a) * rx * st + sin(a) * ry * ct,
						x + cos(b) * rx * ct - sin(b) * ry * st, y + cos(b) * rx * st + sin(b) * ry * ct, w, w, c, c);
			}
		}

		/** A straight line whose width and colour may change along the way. */
		void line(float x0, float y0, float x1, float y1, float w0, float w1, int c0, int c1) {
			float l = Math.max(0.001f, (float) Math.hypot(x1 - x0, y1 - y0));
			float nx = -(y1 - y0) / l;
			float ny = (x1 - x0) / l;
			float a = w0 / 2;
			float b = w1 / 2;
			quad(x0 + nx * a, y0 + ny * a, c0, x1 + nx * b, y1 + ny * b, c1, x1 - nx * b, y1 - ny * b, c1, x0 - nx * a, y0 - ny * a, c0);
			for (int s = -1; s <= 1; s += 2) {
				quad(x0 + nx * a * s, y0 + ny * a * s, c0, x1 + nx * b * s, y1 + ny * b * s, c1,
						x1 + nx * (b + px) * s, y1 + ny * (b + px) * s, c1 & 0xFFFFFF, x0 + nx * (a + px) * s, y0 + ny * (a + px) * s, c0 & 0xFFFFFF);
			}
		}

		void path(float[] p, float w, int c) {
			for (int i = 0; i + 3 < p.length; i += 2) line(p[i], p[i + 1], p[i + 2], p[i + 3], w, w, c, c);
		}

		/** The soft shock wave ring. */
		void ring(float x, float y, float r, float ry, float w, int rgb, float a) {
			if (a <= 0 || r <= 0) return;
			int n = 80;
			float half = w / 2;
			for (int i = 0; i < n; i++) {
				float ax = cos(i * TAU / n);
				float ay = sin(i * TAU / n) * ry;
				float bx = cos((i + 1) * TAU / n);
				float by = sin((i + 1) * TAU / n) * ry;
				for (int k = 1; k < SOFT.length; k++) {
					int near = color(a * SOFT[k - 1][1], mix(rgb, WHITE, k < 3 ? 0.8f : 0.35f));
					int far = color(a * SOFT[k][1], mix(rgb, WHITE, k < 2 ? 0.8f : 0.35f));
					for (int side = -1; side <= 1; side += 2) {
						float r0 = Math.max(0, r + side * half * SOFT[k - 1][0]);
						float r1 = Math.max(0, r + side * half * SOFT[k][0]);
						quad(x + ax * r0, y + ay * r0, near, x + bx * r0, y + by * r0, near, x + bx * r1, y + by * r1, far, x + ax * r1, y + ay * r1, far);
					}
				}
			}
		}

		/** A ring that runs outwards for {@code last} seconds after {@code q} = 0. */
		void wave(float x, float y, float q, float last, float from, float to, float w, int rgb, float ry) {
			if (q < 0 || q > last) return;
			float k = q / last;
			ring(x, y, lerp(from, to, out(k)), ry, lerp(w, w * 0.35f, k), rgb, 1 - k * k * k);
		}

		/** A light ray that fades out. */
		void ray(float x, float y, float angle, float length, float w, int rgb, float a) {
			tri(x, y, color(a, rgb), x + cos(angle - w) * length, y + sin(angle - w) * length, rgb & 0xFFFFFF,
					x + cos(angle + w) * length, y + sin(angle + w) * length, rgb & 0xFFFFFF);
		}

		/** Splinters that burst out at once, hang in the air, tumble and fall. */
		void shards(float x, float y, float q, int n, int seed, float reach, float size, float gravity, java.util.function.IntUnaryOperator rgb) {
			if (q <= 0) return;
			float spread = 1 - (float) Math.exp(-11 * q) + 0.12f * q;
			for (int i = 0; i < n; i++) {
				float life = 0.66f + rnd(i, seed + 1) * 0.77f;
				if (q > life) continue;
				float a = rnd(i, seed + 2) * TAU;
				float way = (130 + rnd(i, seed + 3) * reach) * spread;
				float sx = x + cos(a) * way * 1.2f;
				float sy = y + sin(a) * way + gravity * q * q * (0.5f + rnd(i, seed + 6));
				float z = size * (0.7f + rnd(i, seed + 4) * 0.8f) * Math.min(1, q * 14);
				float turn = rnd(i, seed + 5) * 6 + q * (rnd(i, seed + 7) - 0.5f) * 10;
				float e = z * (0.4f + 0.6f * Math.abs(cos(q * 5 + i)));
				int c = color(0.95f * (1 - step(q, life * 0.5f, life)), rgb.applyAsInt(i));
				poly(new float[]{sx + cos(turn) * z, sy + sin(turn) * z, sx + cos(turn + 2.3f) * e, sy + sin(turn + 2.3f) * e,
						sx + cos(turn - 2.3f) * e, sy + sin(turn - 2.3f) * e}, c, c, c);
			}
		}

		void sparkles(float x, float y, float t, int n, float w, float h, int rgb) {
			for (int i = 0; i < n; i++) {
				float run = t * 0.75f + i * 0.37f;
				int round = (int) run;
				float q = run - round;
				float shine = sin(q * PI);
				float sx = x + (rnd(i + round * 9, 11) - 0.5f) * w;
				float sy = y + (rnd(i + round * 9, 12) - 0.5f) * h - q * 18;
				float z = 7 * shine;
				int c = color(0.9f * shine, rgb);
				rect(sx - z, sy - 1, sx + z, sy + 1, c);
				rect(sx - 1, sy - z, sx + 1, sy + z, c);
			}
		}

		/** Lightning: a jagged line with a glow. */
		void lightning(float x0, float y0, float x1, float y1, int seed, float w, int rgb, float a) {
			if (a <= 0.03f) return;
			int n = 9;
			float d = (float) Math.hypot(x1 - x0, y1 - y0) * 0.13f;
			float[] p = new float[(n + 1) * 2];
			for (int i = 0; i <= n; i++) {
				float m = i == 0 || i == n ? 0 : d;
				p[i * 2] = lerp(x0, x1, i / (float) n) + (rnd(i, seed) - 0.5f) * m;
				p[i * 2 + 1] = lerp(y0, y1, i / (float) n) + (rnd(i, seed + 5) - 0.5f) * m;
			}
			path(p, w * 3.4f, color(a * 0.3f, rgb));
			path(p, w * 1.7f, color(a * 0.7f, mix(rgb, WHITE, 0.4f)));
			path(p, w * 0.7f, color(a, WHITE));
		}

		/** A blade's cut: thin at both ends, white in the middle. */
		void slash(float x0, float y0, float x1, float y1, float w, int rgb, float k, float a) {
			if (k <= 0 || a <= 0) return;
			float ex = lerp(x0, x1, k);
			float ey = lerp(y0, y1, k);
			float l = Math.max(1, (float) Math.hypot(ex - x0, ey - y0));
			float nx = -(ey - y0) / l;
			float ny = (ex - x0) / l;
			float mx = lerp(x0, ex, 0.6f);
			float my = lerp(y0, ey, 0.6f);
			float[] wide = {2.1f, 1.2f, 0.5f};
			float[] solid = {0.35f, 0.8f, 1};
			for (int i = 0; i < 3; i++) {
				int c = color(a * solid[i], i == 0 ? rgb : i == 1 ? mix(rgb, WHITE, 0.25f) : WHITE);
				poly(new float[]{x0, y0, mx + nx * w * wide[i], my + ny * w * wide[i], ex, ey, mx - nx * w * wide[i] * 0.55f, my - ny * w * wide[i] * 0.55f}, c, c, c, c);
			}
		}

		/** Dark filling with a border around it (the ornaments beside the words). */
		void badge(float[] p, int fill, int border, float w, float a) {
			stroke(p, w, color(a, border));
			shape(p, triangles(p), color(a, fill));
		}

		/** A solid without dents seen in 3D: only the sides you can see, lit from the top left. {@code points}: x, y, z per corner. */
		void solid(float x, float y, org.joml.Matrix3f turn, float[] points, int[][] faces, java.util.function.IntUnaryOperator rgb, float a, int outline) {
			int n = points.length / 3;
			float[] v = new float[points.length];
			org.joml.Vector3f p = new org.joml.Vector3f();
			float mx = 0;
			float my = 0;
			float mz = 0;
			for (int i = 0; i < n; i++) {
				turn.transform(p.set(points[i * 3], points[i * 3 + 1], points[i * 3 + 2]));
				v[i * 3] = p.x;
				v[i * 3 + 1] = p.y;
				v[i * 3 + 2] = p.z;
				mx += p.x / n;
				my += p.y / n;
				mz += p.z / n;
			}
			for (int f = 0; f < faces.length; f++) {
				int[] face = faces[f];
				int i0 = face[0] * 3;
				int i1 = face[1] * 3;
				int i2 = face[2] * 3;
				float ux = v[i1] - v[i0];
				float uy = v[i1 + 1] - v[i0 + 1];
				float uz = v[i1 + 2] - v[i0 + 2];
				float wx = v[i2] - v[i0];
				float wy = v[i2 + 1] - v[i0 + 1];
				float wz = v[i2 + 2] - v[i0 + 2];
				p.set(uy * wz - uz * wy, uz * wx - ux * wz, ux * wy - uy * wx);
				if (p.lengthSquared() < 1e-6f) continue;
				p.normalize();
				if (p.x * (v[i0] - mx) + p.y * (v[i0 + 1] - my) + p.z * (v[i0 + 2] - mz) < 0) p.negate();
				if (p.z > 0) continue;
				float light = -0.42f * p.x - 0.72f * p.y - 0.55f * p.z;
				int base = rgb.applyAsInt(f);
				int c = color(a, light > 0 ? mix(mix(base, 0, 0.42f), mix(base, WHITE, 0.18f), Math.min(1, light)) : mix(base, 0, 0.42f - 0.2f * light));
				float[] flat = new float[face.length * 2];
				for (int k = 0; k < face.length; k++) {
					float near = 900 / (900 + v[face[k] * 3 + 2]);
					flat[k * 2] = x + v[face[k] * 3] * near;
					flat[k * 2 + 1] = y + v[face[k] * 3 + 1] * near;
				}
				for (int k = 1; k + 1 < face.length; k++) tri(flat[0], flat[1], c, flat[k * 2], flat[k * 2 + 1], c, flat[k * 2 + 2], flat[k * 2 + 3], c);
				float[] far = moved(flat, px);
				for (int k = 0; k < face.length; k++) edge(flat, c, c, far, k, (k + 1) % face.length);
				if (outline >= 0) {
					int oc = color(a, outline);
					for (int k = 0; k < face.length; k++) {
						int m = (k + 1) % face.length;
						line(flat[k * 2], flat[k * 2 + 1], flat[m * 2], flat[m * 2 + 1], 1.8f, 1.8f, oc, oc);
					}
				}
			}
		}

		void submit(GuiGraphicsExtractor g) {
			if (corners == 0) return;
			float x0 = Float.MAX_VALUE;
			float y0 = Float.MAX_VALUE;
			float x1 = -Float.MAX_VALUE;
			float y1 = -Float.MAX_VALUE;
			for (int i = 0; i < corners; i++) {
				x0 = Math.min(x0, points[i * 2]);
				x1 = Math.max(x1, points[i * 2]);
				y0 = Math.min(y0, points[i * 2 + 1]);
				y1 = Math.max(y1, points[i * 2 + 1]);
			}
			int left = (int) Math.floor(x0);
			int top = (int) Math.floor(y0);
			Matrix3x2f pose = new Matrix3x2f(g.pose());
			ScreenRectangle scissor = g.scissorStack.peek();
			ScreenRectangle area = new ScreenRectangle(left, top, (int) Math.ceil(x1) - left, (int) Math.ceil(y1) - top).transformMaxBounds(pose);
			@Nullable ScreenRectangle bounds = scissor == null ? area : scissor.intersection(area);
			if (bounds == null) return;
			g.guiRenderState.addGuiElement(new GuiCustomShapeRenderState.Mesh(RenderPipelines.GUI, TextureSetup.noTexture(), pose, points, colors, corners,
					scissor, bounds));
		}
	}

	// ---- numbers ----

	/** Dark dyes (Midnight, Mythological …) lighter, so their name can be read. */
	static int readable(int rgb) {
		int c = rgb & 0xFFFFFF;
		for (int i = 0; i < 9 && ((c >> 16) & 255) * 0.3f + ((c >> 8) & 255) * 0.59f + (c & 255) * 0.11f < 118; i++) c = mix(c, WHITE, 0.1f);
		return c;
	}

	static int mix(int a, int b, float f) {
		int r = Math.round(lerp((a >> 16) & 255, (b >> 16) & 255, f));
		int gg = Math.round(lerp((a >> 8) & 255, (b >> 8) & 255, f));
		int bl = Math.round(lerp(a & 255, b & 255, f));
		return (r << 16) | (gg << 8) | bl;
	}

	/** The same "random" number for the same shard every frame. */
	static float rnd(int i, int salt) {
		int h = i * 0x9E3779B1 + salt * 0x85EBCA77;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return (h & 0xFFFF) / 65535f;
	}

	static float lerp(float a, float b, float f) {
		return a + (b - a) * f;
	}

	/** 0 before {@code from}, 1 after {@code to}. */
	static float step(float t, float from, float to) {
		return clamp((t - from) / (to - from));
	}

	static float clamp(float v) {
		return Math.max(0, Math.min(1, v));
	}

	static float out(float x) {
		return 1 - (1 - x) * (1 - x) * (1 - x);
	}

	static float back(float x) {
		float y = x - 1;
		return Math.max(0, 1 + 2.7f * y * y * y + 1.7f * y * y);
	}

	static float sin(float a) {
		return (float) Math.sin(a);
	}

	static float cos(float a) {
		return (float) Math.cos(a);
	}

	static float in(float x) {
		return x * x * x;
	}

	static float inOut(float x) {
		return x < 0.5f ? 4 * x * x * x : 1 - (2 - 2 * x) * (2 - 2 * x) * (2 - 2 * x) / 2;
	}

	/** A colour of the rainbow, {@code hue} 0..1 once around. */
	static int hue(float hue, float saturation, float light) {
		float h = ((hue % 1) + 1) % 1 * 12;
		float a = saturation * Math.min(light, 1 - light);
		int c = 0;
		for (int n : new int[]{0, 8, 4}) {
			float k = (n + h) % 12;
			c = c << 8 | Math.round(255 * (light - a * Math.max(-1, Math.min(Math.min(k - 3, 9 - k), 1))));
		}
		return c;
	}
}
