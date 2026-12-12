package de.hysky.skyblocker.utils.discord;


import java.text.DecimalFormat;
import java.util.concurrent.CompletableFuture;

import meteordevelopment.discordipc.DiscordIPC;
import meteordevelopment.discordipc.RichPresence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.config.configs.MiscConfig;
import de.hysky.skyblocker.events.SkyblockEvents;
import de.hysky.skyblocker.utils.SkyBlockIcons;
import de.hysky.skyblocker.utils.Utils;

/**
 * Manages the discord rich presence. Automatically connects to discord and displays a customizable activity when playing Skyblock.
 */
public class DiscordRPCManager {
	public static final DecimalFormat DECIMAL_FORMAT = new DecimalFormat("###,###.##");
	public static final Logger LOGGER = LoggerFactory.getLogger("Skyblocker Discord RPC");
	/**
	 * The update task used to avoid multiple update tasks running simultaneously.
	 */
	public static CompletableFuture<Void> updateTask;
	public static long startTimeStamp;
	public static int cycleCount;
	/** Demon: the Discord app the connection was opened for (Skyblocker's or Demon's own). */
	private static long connectedAppId;
	private static long lastFailLog;
	private static boolean pipesLogged;
	private static boolean startLogged;

	@Init
	public static void init() {
		SkyblockEvents.LEAVE.register(DiscordRPCManager::initAndUpdatePresence);
		SkyblockEvents.JOIN.register(() -> {
			startTimeStamp = System.currentTimeMillis();
			initAndUpdatePresence(true);
		});
	}

	/**
	 * Checks the {@link MiscConfig.RichPresence#customMessage custom message}, updates {@link #cycleCount} if enabled, and updates rich presence.
	 */
	public static void updateDataAndPresence() {
		// If the custom message is empty, discord will keep the last message, this is can serve as a default if the user doesn't want a custom message
		if (SkyblockerConfigManager.get().misc.richPresence.customMessage.isEmpty()) {
			SkyblockerConfigManager.update(config -> config.misc.richPresence.customMessage = "Playing Skyblock");
		}
		if (SkyblockerConfigManager.get().misc.richPresence.cycleMode) cycleCount = (cycleCount + 1) % 3;
		initAndUpdatePresence();
	}

	/**
	 * @see #initAndUpdatePresence(boolean)
	 */
	private static void initAndUpdatePresence() {
		initAndUpdatePresence(false);
	}

	/**
	 * Updates discord presence asynchronously.
	 * <p>
	 * When the {@link #updateTask previous update} does not exist or {@link CompletableFuture#isDone() has completed}:
	 * <p>
	 * Connects to discord if {@link MiscConfig.RichPresence#enableRichPresence rich presence is enabled},
	 * the player {@link Utils#isOnSkyblock() is on Skyblock}, and {@link DiscordIPC#isConnected() discord is not already connected}.
	 * Updates the presence if {@link MiscConfig.RichPresence#enableRichPresence rich presence is enabled}
	 * and the player {@link Utils#isOnSkyblock() is on Skyblock}.
	 * Stops the connection if {@link MiscConfig.RichPresence#enableRichPresence rich presence is disabled}
	 * or the player {@link Utils#isOnSkyblock() is not on Skyblock} and {@link DiscordIPC#isConnected() discord is connected}.
	 * Saves the update task in {@link #updateTask}
	 *
	 * @param initialization whether this is the first time the presence is being updates. If {@code true}, a message will be logged
	 *                       if {@link MiscConfig.RichPresence#enableRichPresence rich presence is disabled}.
	 */
	private static void initAndUpdatePresence(boolean initialization) {
		if (updateTask == null || updateTask.isDone()) {
			updateTask = CompletableFuture.runAsync(() -> {
				// Demon: own Discord app ("Spielt Demon") when switched on in /demon → Discord
				boolean demon = de.hysky.skyblocker.voidmod.DemonDiscord.enabled();
				// Demon on Windows: own connection that talks to Discord strictly in turn (see DemonIpc)
				if (demon && de.hysky.skyblocker.voidmod.DemonIpc.supported()) {
					if (DiscordIPC.isConnected()) DiscordIPC.stop();
					if (Utils.isOnSkyblock()) {
						if (!de.hysky.skyblocker.voidmod.DemonIpc.isConnected() && !de.hysky.skyblocker.voidmod.DemonIpc.connect(de.hysky.skyblocker.voidmod.DemonDiscord.appId())) return;
						de.hysky.skyblocker.voidmod.DemonIpc.setActivity(de.hysky.skyblocker.voidmod.DemonDiscord.build(startTimeStamp).toJson());
					} else if (de.hysky.skyblocker.voidmod.DemonIpc.isConnected()) {
						de.hysky.skyblocker.voidmod.DemonIpc.close();
					}
					return;
				}
				if (de.hysky.skyblocker.voidmod.DemonIpc.isConnected()) de.hysky.skyblocker.voidmod.DemonIpc.close();
				long appId = demon ? de.hysky.skyblocker.voidmod.DemonDiscord.appId() : 934607927837356052L;
				if (DiscordIPC.isConnected() && connectedAppId != appId) DiscordIPC.stop();
				if ((SkyblockerConfigManager.get().misc.richPresence.enableRichPresence || demon) && Utils.isOnSkyblock()) {
					if (!DiscordIPC.isConnected()) {
						connectedAppId = appId;
						if (startWithTimeout(appId)) {
							LOGGER.info("[Skyblocker] Discord RPC connected successfully ({})", demon ? "Demon app " + appId : "Skyblocker app");
						} else {
							// logged at most once a minute, so a busy Discord doesn't flood the log
							long now = System.currentTimeMillis();
							if (initialization || now - lastFailLog > 60_000) {
								lastFailLog = now;
								LOGGER.error("[Skyblocker] Discord RPC failed to connect ({}) - is another mod's Discord status on (SkyHanni, NoRisk)?",
										demon ? "Demon app " + appId : "Skyblocker app");
								if (!pipesLogged) {
									pipesLogged = true;
									logPipes();
								}
							}
							return;
						}
					}
					DiscordIPC.setActivity(demon ? de.hysky.skyblocker.voidmod.DemonDiscord.build(startTimeStamp) : buildPresence());
				} else if (DiscordIPC.isConnected()) {
					DiscordIPC.stop();
					LOGGER.info("[Skyblocker] Discord RPC disconnected");
				} else if (initialization) {
					LOGGER.info("[Skyblocker] Discord RPC is currently disabled, will not connect (Demon status on: {}, app id set: {})",
							de.hysky.skyblocker.voidmod.VoidSettings.get().discordEnabled, de.hysky.skyblocker.voidmod.DemonDiscord.appId() > 0);
				}
			}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
		}
	}

	/**
	 * Demon: connecting can hang forever when Discord doesn't answer (e.g. another mod holds the status), which
	 * blocked every later try until a restart. Give it 5 seconds, then give up and try again on the next update.
	 */
	private static boolean startWithTimeout(long appId) {
		CompletableFuture<Boolean> attempt = CompletableFuture.supplyAsync(() -> DiscordIPC.start(appId, null), SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
		try {
			boolean ok = attempt.get(5, java.util.concurrent.TimeUnit.SECONDS);
			if (!ok && !startLogged) {
				startLogged = true;
				LOGGER.warn("[Demon] Discord: no connection point could be opened at that moment");
			}
			return ok;
		} catch (java.util.concurrent.TimeoutException _) {
			if (!startLogged) {
				startLogged = true;
				LOGGER.warn("[Demon] Discord: connecting took longer than 5 seconds");
			}
			attempt.cancel(true);
			try {
				DiscordIPC.stop();
			} catch (RuntimeException _) {
				// nothing open
			}
			return false;
		} catch (InterruptedException _) {
			Thread.currentThread().interrupt();
			return false;
		} catch (java.util.concurrent.ExecutionException e) {
			if (!startLogged) {
				startLogged = true;
				LOGGER.warn("[Demon] Discord: connecting failed", e.getCause());
			}
			return false;
		}
	}

	/** Demon: once per game, what Windows says about Discord's connection points (busy, missing, access denied …). */
	private static void logPipes() {
		if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) return;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < 10; i++) {
			String name = "\\\\.\\pipe\\discord-ipc-" + i;
			try (var _ = new java.io.RandomAccessFile(name, "rw")) {
				b.append(" ").append(i).append("=ok");
			} catch (java.io.IOException e) {
				b.append(" ").append(i).append("=").append(e.getMessage());
			}
		}
		LOGGER.warn("[Demon] Discord pipes:{}", b);
	}

	public static RichPresence buildPresence() {
		RichPresence presence = new RichPresence();
		presence.setLargeImage("skyblocker-default", null);
		presence.setStart(startTimeStamp);
		presence.setDetails(SkyblockerConfigManager.get().misc.richPresence.customMessage);
		presence.setState(getInfo());
		return presence;
	}

	@SuppressWarnings("deprecation")
	private static String islandArea() {
		return Utils.getIslandArea().replace(SkyBlockIcons.AREA, '⏣').replace(SkyBlockIcons.RIFT_AREA, 'ф');
	}

	public static String getInfo() {
		String info = null;
		if (!SkyblockerConfigManager.get().misc.richPresence.cycleMode) {
			switch (SkyblockerConfigManager.get().misc.richPresence.info) {
				case BITS -> info = "Bits: " + DECIMAL_FORMAT.format(Utils.getBits());
				case PURSE -> info = "Purse: " + DECIMAL_FORMAT.format(Utils.getPurse());
				case LOCATION -> info = islandArea();
			}
		} else if (SkyblockerConfigManager.get().misc.richPresence.cycleMode) {
			switch (cycleCount) {
				case 0 -> info = "Bits: " + DECIMAL_FORMAT.format(Utils.getBits());
				case 1 -> info = "Purse: " + DECIMAL_FORMAT.format(Utils.getPurse());
				case 2 -> info = islandArea();
			}
		}
		return info;
	}
}
