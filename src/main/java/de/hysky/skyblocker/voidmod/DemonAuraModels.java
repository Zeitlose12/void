package de.hysky.skyblocker.voidmod;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;

import de.hysky.skyblocker.SkyblockerMod;

/**
 * Demon's own aura models (demon/auras.bin, made from voxels): flat quads with a direction and a colour rule. A colour is
 * a * picked colour + b, so every model works in every colour. Loaded once, the first time an aura is drawn.
 */
final class DemonAuraModels {
	/** Player pixel positions of the quads; 9 numbers each: corner, first edge, second edge. */
	record Mesh(int quads, byte[] dir, float[] at, int[] mix) {}

	private static Mesh @Nullable [] meshes;
	private static boolean failed;
	/** 1.5 pixels of a 1080p screen as a solid angle. */
	private static final float TINY = 2.5e-6f;
	private static final Map<Long, int[]> COLORS = new HashMap<>();

	private DemonAuraModels() {}

	private static Mesh @Nullable [] load() {
		if (meshes != null || failed) return meshes;
		try (InputStream in = Minecraft.getInstance().getResourceManager().open(SkyblockerMod.id("demon/auras.bin"))) {
			meshes = read(in);
		} catch (IOException | RuntimeException e) {
			failed = true;
			com.mojang.logging.LogUtils.getLogger().warn("[Demon] The aura models could not be loaded, auras stay off", e);
		}
		return meshes;
	}

	static Mesh[] read(InputStream stream) throws IOException {
		DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(stream));
		Mesh[] out = new Mesh[in.readUnsignedByte()];
		for (int m = 0; m < out.length; m++) {
			float s = in.readFloat();
			float[] shift = new float[3];
			for (int i = 0; i < 3; i++) shift[i] = -in.readFloat() * s;
			for (int i = 0; i < 3; i++) shift[i] += in.readFloat();
			int n = in.readUnsignedShort();
			byte[] dir = new byte[n];
			float[] at = new float[n * 9];
			int[] mix = new int[n];
			for (int q = 0; q < n; q++) {
				dir[q] = in.readByte();
				int axis = dir[q] / 2;
				int o = q * 9;
				for (int i = 0; i < 3; i++) at[o + i] = in.readByte() * s + shift[i];
				at[o + 3 + (axis + 1) % 3] = in.readUnsignedByte() * s;
				at[o + 6 + (axis + 2) % 3] = in.readUnsignedByte() * s;
				mix[q] = in.readUnsignedByte() << 24 | in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
			}
			out[m] = new Mesh(n, dir, at, mix);
		}
		return out;
	}

	/** The colours of a model for this picked colour. */
	private static int[] colors(Mesh mesh, int model, int base) {
		if (COLORS.size() > 300) COLORS.clear();
		return COLORS.computeIfAbsent((long) model << 32 | base & 0xFFFFFFL, _ -> {
			int[] c = new int[mesh.quads];
			for (int i = 0; i < c.length; i++) c[i] = color(mesh.mix[i], base);
			return c;
		});
	}

	static int color(int mix, int base) {
		int a = mix >>> 24;
		int r = Math.min(255, (mix >> 16 & 255) + (base >> 16 & 255) * a / 255);
		int g = Math.min(255, (mix >> 8 & 255) + (base >> 8 & 255) * a / 255);
		int b = Math.min(255, (mix & 255) + (base & 255) * a / 255);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/**
	 * Draws one piece. {@code m} takes model pixels to where the camera is at 0,0,0. In the world faces that look away from
	 * the camera are skipped (about half of them); {@code flat}: a menu, where there is no such point.
	 */
	static void draw(DemonAuraMotion.Model model, int color, Matrix4f m, VertexConsumer out, int light, boolean flat) {
		Mesh[] all = load();
		if (all == null || model.ordinal() >= all.length) return;
		Mesh mesh = all[model.ordinal()];
		draw(mesh, colors(mesh, model.ordinal(), color), m, out, light, flat);
	}

	/** One model in ready colours (also used for the buddy). */
	static void draw(Mesh mesh, int[] colors, Matrix4f m, VertexConsumer out, int light, boolean flat) {
		float[] at = mesh.at;
		// the model's axes, and their directions without the size
		float[] ax = {m.m00(), m.m01(), m.m02(), m.m10(), m.m11(), m.m12(), m.m20(), m.m21(), m.m22()};
		float len = (float) Math.sqrt(ax[0] * ax[0] + ax[1] * ax[1] + ax[2] * ax[2]);
		if (len < 1e-7f) return;
		for (int q = 0; q < mesh.quads; q++) {
			int o = q * 9;
			int d = mesh.dir[q];
			int k = d / 2 * 3;
			float sign = (d & 1) == 0 ? 1f / len : -1f / len;
			float nx = ax[k] * sign;
			float ny = ax[k + 1] * sign;
			float nz = ax[k + 2] * sign;
			float px = at[o];
			float py = at[o + 1];
			float pz = at[o + 2];
			float x = ax[0] * px + ax[3] * py + ax[6] * pz + m.m30();
			float y = ax[1] * px + ax[4] * py + ax[7] * pz + m.m31();
			float z = ax[2] * px + ax[5] * py + ax[8] * pz + m.m32();
			float away = nx * x + ny * y + nz * z;
			if (!flat && away > 0) continue;
			// each edge runs along one axis of the model
			int u = (d / 2 + 1) % 3;
			int v = (d / 2 + 2) % 3;
			float ul = at[o + 3 + u];
			float vl = at[o + 6 + v];
			if (!flat) {
				// smaller than about a pixel and a half on the screen: nobody sees it (mostly auras of players further away)
				float far = x * x + y * y + z * z;
				if (-away * ul * vl * len * len < TINY * far * (float) Math.sqrt(far)) continue;
			}
			float ux = ax[u * 3] * ul;
			float uy = ax[u * 3 + 1] * ul;
			float uz = ax[u * 3 + 2] * ul;
			float vx = ax[v * 3] * vl;
			float vy = ax[v * 3 + 1] * vl;
			float vz = ax[v * 3 + 2] * vl;
			// always counter-clockwise when seen from outside
			if ((d & 1) == 0) {
				vertex(out, x, y, z, colors[q], light, nx, ny, nz);
				vertex(out, x + ux, y + uy, z + uz, colors[q], light, nx, ny, nz);
				vertex(out, x + ux + vx, y + uy + vy, z + uz + vz, colors[q], light, nx, ny, nz);
				vertex(out, x + vx, y + vy, z + vz, colors[q], light, nx, ny, nz);
			} else {
				vertex(out, x, y, z, colors[q], light, nx, ny, nz);
				vertex(out, x + vx, y + vy, z + vz, colors[q], light, nx, ny, nz);
				vertex(out, x + ux + vx, y + uy + vy, z + uz + vz, colors[q], light, nx, ny, nz);
				vertex(out, x + ux, y + uy, z + uz, colors[q], light, nx, ny, nz);
			}
		}
	}

	private static void vertex(VertexConsumer out, float x, float y, float z, int color, int light, float nx, float ny, float nz) {
		out.addVertex(x, y, z, color, 0.5f, 0.5f, OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
	}
}
