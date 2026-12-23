package de.hysky.skyblocker.voidmod;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;

import de.hysky.skyblocker.SkyblockerMod;

/** The buddy's small voxel models (demon/buddy.bin, made by Demon - no Minecraft or Hypixel models), loaded once by name. */
final class DemonBuddyModels {
	private static @Nullable Map<String, DemonAuraModels.Mesh> meshes;
	/** Ready colours: model name + picked colour. */
	private static final Map<String, int[]> COLORS = new HashMap<>();

	private DemonBuddyModels() {}

	private static Map<String, DemonAuraModels.Mesh> load() {
		if (meshes != null) return meshes;
		try (InputStream in = Minecraft.getInstance().getResourceManager().open(SkyblockerMod.id("demon/buddy.bin"))) {
			meshes = read(in);
		} catch (IOException | RuntimeException e) {
			meshes = Map.of();
			com.mojang.logging.LogUtils.getLogger().warn("[Demon] The buddy models could not be loaded, the buddy stays off", e);
		}
		return meshes;
	}

	static Map<String, DemonAuraModels.Mesh> read(InputStream stream) throws IOException {
		BufferedInputStream in = new BufferedInputStream(stream);
		String[] names = new String[in.read()];
		for (int i = 0; i < names.length; i++) names[i] = new String(in.readNBytes(in.read()), StandardCharsets.UTF_8);
		DemonAuraModels.Mesh[] all = DemonAuraModels.read(in);
		Map<String, DemonAuraModels.Mesh> map = new HashMap<>();
		for (int i = 0; i < names.length; i++) map.put(names[i], all[i]);
		return map;
	}

	static void draw(String name, int color, Matrix4f m, VertexConsumer out, int light, boolean flat) {
		DemonAuraModels.Mesh mesh = load().get(name);
		if (mesh == null) return;
		if (COLORS.size() > 600) COLORS.clear();
		int[] colors = COLORS.computeIfAbsent(name + color, _ -> {
			int[] c = new int[mesh.quads()];
			for (int i = 0; i < c.length; i++) c[i] = DemonAuraModels.color(mesh.mix()[i], color);
			return c;
		});
		DemonAuraModels.draw(mesh, colors, m, out, light, flat);
	}

	/** Which set of the dye's parts fits the colour: L bright, D dark (light eyes), K nearly black. */
	static String kind(int color) {
		float lum = ((color >> 16 & 255) * 0.3f + (color >> 8 & 255) * 0.59f + (color & 255) * 0.11f) / 255f;
		return lum < 0.12f ? "_K" : lum < 0.3f ? "_D" : "_L";
	}
}
