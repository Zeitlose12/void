package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import net.fabricmc.loader.api.FabricLoader;

/**
 * The colours of your name on Demon's title screen: your own 2 to 5 colours, bold and wave, set in
 * Demon's settings. The very first time, the colours of your SBO customizer preset are taken over once
 * ({@code config/sbo/sbocustomizer.json}, only read, never changed) so nothing changes for you.
 */
public final class VoidNameStyle {
	private static final Path SBO = FabricLoader.getInstance().getConfigDir().resolve("sbo").resolve("sbocustomizer.json");
	private static @Nullable VoidNameStyle cache;
	private static long cacheAt;

	public final int[] colors;
	public final boolean bold;
	public final boolean wave;
	public final boolean fromSbo;

	private VoidNameStyle(int[] colors, boolean bold, boolean wave, boolean fromSbo) {
		this.colors = colors;
		this.bold = bold;
		this.wave = wave;
		this.fromSbo = fromSbo;
	}

	/** The style to use now (re-read at most every 5 seconds). */
	public static VoidNameStyle current() {
		long now = System.currentTimeMillis();
		if (cache != null && now - cacheAt < 5000) return cache;
		VoidSettings.Data d = VoidSettings.get();
		takeOverSbo(d);
		// the title screen uses the name part of your custom name look (/demon → Settings → Customize name)
		DemonNameLook.Look look = DemonNames.mine();
		VoidNameStyle style = look != null && look.name.active()
				? new VoidNameStyle(parse(look.name.colors.size() >= 2 ? look.name.colors : List.of(look.name.colors.get(0), look.name.colors.get(0))), look.name.bold, !"NONE".equals(look.name.effect), false)
				: new VoidNameStyle(parse(d.nameColors), d.nameBold, d.nameWave, false);
		cache = style;
		cacheAt = now;
		return style;
	}

	/** Once: takes over the colours you had in SBO as your own Demon colours, then never reads SBO again. */
	static void takeOverSbo(VoidSettings.Data d) {
		if (!d.nameFromSbo) return;
		{
			// once: take over the colours you had in SBO as your own Demon colours, then never read SBO again
			VoidNameStyle sbo = readSbo();
			if (sbo != null) {
				d.nameColors = new ArrayList<>();
				for (int c : sbo.colors) d.nameColors.add(String.format(java.util.Locale.ROOT, "#%06X", c & 0xFFFFFF));
				while (d.nameColors.size() > 5) d.nameColors.remove(d.nameColors.size() - 1);
				d.nameBold = sbo.bold;
				d.nameWave = sbo.wave;
			}
			d.nameFromSbo = false;
			VoidSettings.save();
		}
	}

	public static void invalidate() {
		cache = null;
	}

	private static @Nullable VoidNameStyle readSbo() {
		try {
			if (!Files.isRegularFile(SBO)) return null;
			JsonObject root = JsonParser.parseString(Files.readString(SBO, StandardCharsets.UTF_8)).getAsJsonObject();
			int selected = root.has("selectedPreset") ? root.get("selectedPreset").getAsInt() : 0;
			JsonArray presets = root.getAsJsonArray("presets");
			if (presets == null || presets.isEmpty()) return null;
			JsonObject preset = presets.get(Math.max(0, Math.min(selected, presets.size() - 1))).getAsJsonObject();
			JsonObject settings = preset.getAsJsonObject("settings");
			if (settings == null || (settings.has("enabled") && !settings.get("enabled").getAsBoolean())) return null;
			JsonObject name = settings.has("colors") ? settings.getAsJsonObject("colors").getAsJsonObject("name") : null;
			List<String> hex = new ArrayList<>();
			if (name != null) {
				if (name.has("color")) hex.add(name.get("color").getAsString());
				if (name.has("mid") && name.get("mid").isJsonArray()) {
					for (JsonElement e : name.getAsJsonArray("mid")) hex.add(e.getAsString());
				}
				if (name.has("to")) hex.add(name.get("to").getAsString());
			} else {
				if (settings.has("color")) hex.add(settings.get("color").getAsString());
				if (settings.has("colorTo")) hex.add(settings.get("colorTo").getAsString());
			}
			if (hex.isEmpty()) return null;
			boolean bold = name == null || !name.has("bold") || name.get("bold").getAsBoolean();
			boolean wave = name != null && name.has("effect") && "wave".equalsIgnoreCase(name.get("effect").getAsString());
			return new VoidNameStyle(parse(hex), bold, wave, true);
		} catch (Exception _) {
			return null;
		}
	}

	static int[] parse(List<String> hex) {
		List<Integer> out = new ArrayList<>();
		for (String h : hex) {
			Integer c = color(h);
			if (c != null) out.add(c);
		}
		if (out.isEmpty()) out.add(0xFFFFFF);
		if (out.size() == 1) out.add(out.get(0));
		int[] arr = new int[out.size()];
		for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
		return arr;
	}

	/** "#RRGGBB" or "RRGGBB" → colour, or null if it isn't one. */
	public static @Nullable Integer color(String hex) {
		String h = hex.trim();
		if (h.startsWith("#")) h = h.substring(1);
		if (!h.matches("[0-9a-fA-F]{6}")) return null;
		return Integer.parseInt(h, 16);
	}

	/** Colour at position t (0..1) along the gradient. */
	public int at(float t) {
		float x = Math.max(0f, Math.min(1f, t)) * (colors.length - 1);
		int i = Math.min(colors.length - 2, (int) x);
		float f = x - i;
		int a = colors[i];
		int b = colors[i + 1];
		int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
		int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
		int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
		return (r << 16) | (g << 8) | bl;
	}

	/** Colour of letter i of n at this moment; the wave moves the gradient back and forth. */
	public int letter(int i, int n, long now) {
		float base = n <= 1 ? 0f : i / (float) (n - 1);
		if (!wave) return at(base);
		float t = (float) ((Math.sin(now / 600.0 - base * Math.PI * 2) + 1) / 2);
		return at(t);
	}
}
