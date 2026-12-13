package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.loader.api.FabricLoader;

import de.hysky.skyblocker.config.SkyblockerConfigManager;

/**
 * When someone new starts a shared modpack, his own Skyblocker item protection and hotbar slot locks come over:
 * from his other launcher profiles (the newest skyblocker.json there), or from a skyblocker.json he put into this
 * profile. Protected items are added (protection is never taken away), the slot locks become his.
 * Only reads files, changes nothing in the other profiles.
 */
public final class DemonConfigImport {
	private static final Logger LOGGER = LogUtils.getLogger();

	private DemonConfigImport() {}

	static void run() {
		try {
			Path source = findSource();
			if (source == null) {
				LOGGER.info("[Demon] New account on this config: no Skyblocker config found to take item protection from");
				tell("No Skyblocker config found – item protection and slot locks start empty.");
				return;
			}
			JsonObject root = JsonParser.parseString(Files.readString(source, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonObject general = root.has("general") && root.get("general").isJsonObject() ? root.getAsJsonObject("general") : null;
			if (general == null) return;
			List<String> items = new ArrayList<>();
			if (general.get("protectedItems") instanceof JsonArray arr) for (JsonElement e : arr) items.add(e.getAsString());
			List<Integer> slots = new ArrayList<>();
			if (general.get("lockedSlots") instanceof JsonArray arr) for (JsonElement e : arr) slots.add(e.getAsInt());
			SkyblockerConfigManager.update(config -> {
				config.general.protectedItems.addAll(items);
				config.general.lockedSlots.clear();
				config.general.lockedSlots.addAll(slots);
			});
			LOGGER.info("[Demon] Took {} protected items and {} locked slots from {}", items.size(), slots.size(), source);
			tell("Skyblocker config imported ✔ " + items.size() + " protected items, " + slots.size() + " locked slots.");
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not take item protection from the Skyblocker config", e);
			tell("Could not import your Skyblocker config – item protection starts empty.");
		}
	}

	private static void tell(String msg) {
		VoidSettings.get().importMessage = msg;
		VoidSettings.save();
	}

	/** Once you are in a world: the import message in chat, one time only. */
	@de.hysky.skyblocker.annotations.Init
	public static void init() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null) return;
			VoidSettings.Data d = VoidSettings.get();
			if (d.importMessage == null || d.importMessage.isEmpty()) return;
			String msg = d.importMessage;
			d.importMessage = "";
			VoidSettings.save();
			mc.player.displayClientMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get()
					.append(net.minecraft.network.chat.Component.literal(msg).withStyle(msg.contains("✔")
							? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.YELLOW)), false);
		});
	}

	/** The newest skyblocker.json of the other launcher profiles, else the one in this profile's config. */
	private static @Nullable Path findSource() throws Exception {
		Path game = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
		Path own = FabricLoader.getInstance().getConfigDir().resolve("skyblocker.json").toAbsolutePath().normalize();
		Path best = null;
		long bestTime = Long.MIN_VALUE;
		Path profiles = game.getParent();
		if (profiles != null && Files.isDirectory(profiles)) {
			try (Stream<Path> dirs = Files.list(profiles)) {
				for (Path dir : dirs.toList()) {
					if (!Files.isDirectory(dir) || dir.normalize().equals(game)) continue;
					Path f = dir.resolve("config").resolve("skyblocker.json");
					if (!Files.isRegularFile(f)) continue;
					long t = Files.getLastModifiedTime(f).toMillis();
					if (t > bestTime) {
						bestTime = t;
						best = f;
					}
				}
			}
		}
		if (best != null) return best;
		return Files.isRegularFile(own) ? own : null;
	}
}
