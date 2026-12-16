package de.hysky.skyblocker.voidmod;

import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Http;
import de.hysky.skyblocker.utils.Utils;

/**
 * "X online" next to the version in /demon. While you play on Hypixel the game says "I'm playing" to the Demon worker
 * every 5 minutes (signed like the stats, see {@link DemonAuth}); the worker keeps only a one-way hash of the UUID and the
 * time, for one hour, and answers with how many Demon players were seen in the last 10 minutes. Switch off in
 * /demon → Settings → About ("Count me as online"): then nothing is sent and only the count is read.
 */
public final class DemonOnline {
	private static final String BASE = "https://demon-stats.grundsteuer.workers.dev";
	private static final long EVERY = 5 * 60_000L;
	private static volatile int online = -1;
	private static volatile boolean busy;
	private static long lastPing;
	private static long lastRead;

	private DemonOnline() {}

	@Init
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || !Utils.isOnHypixel() || !VoidSettings.get().countOnline) return;
			if (System.currentTimeMillis() - lastPing < EVERY || busy) return;
			lastPing = System.currentTimeMillis();
			String uuid = mc.player.getUUID().toString().replace("-", "");
			run(() -> {
				String body = DemonAuth.body(uuid);
				return body == null ? null : Http.sendPostRequest(BASE + "/ping?uuid=" + uuid, body, "application/json");
			});
		});
	}

	/** The last count, or -1 when unknown. Reads it in the background when it is older than 2 minutes. */
	public static int online() {
		if (System.currentTimeMillis() - lastRead > 120_000 && !busy) {
			lastRead = System.currentTimeMillis();
			run(() -> Http.sendGetRequest(BASE + "/online"));
		}
		return online;
	}

	private interface Call {
		String get() throws Exception;
	}

	private static void run(Call call) {
		busy = true;
		CompletableFuture.runAsync(() -> {
			try {
				String answer = call.get();
				if (answer == null) return;
				JsonObject o = JsonParser.parseString(answer).getAsJsonObject();
				if (o.has("online")) {
					online = o.get("online").getAsInt();
					lastRead = System.currentTimeMillis();
				}
			} catch (Exception _) {
				// offline or the worker has no counter yet: show nothing
			} finally {
				busy = false;
			}
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}

	/** Text for the header, e.g. "· 12 online", or "" while unknown. */
	public static String label() {
		int n = online();
		return n > 0 ? "· " + n + " online" : "";
	}
}
