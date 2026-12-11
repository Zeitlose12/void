package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;

import de.hysky.skyblocker.SkyblockerMod;

/**
 * Void's own small settings, saved in {@code config/void/void_settings.json}.
 */
public final class VoidSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("void_settings.json");
	private static @Nullable Data data;

	public static final class Data {
		/** Auction House and Bazaar: true = Void's own layout, false = Skyblocker's layout (in glass). */
		public boolean voidLayout = true;
		/** Title screen: your name, level, networth, skin and a Hypixel button. */
		public boolean titleScreen = true;
		/** Gradient colours for your name on the title screen. */
		public int nameFrom = 0xC77DFF;
		public int nameTo = 0x5DCAA5;
		/** Last values seen in SkyBlock, shown on the title screen. */
		public int lastLevel = -1;
		public String lastNetworth = "";
		public long lastSeen;
	}

	private VoidSettings() {}

	public static Data get() {
		if (data != null) return data;
		Data d = null;
		try {
			if (Files.exists(FILE)) d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Void] Could not read void_settings.json", e);
		}
		data = d == null ? new Data() : d;
		return data;
	}

	public static void save() {
		if (data == null) return;
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Void] Could not save void_settings.json", e);
		}
	}
}
