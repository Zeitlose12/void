package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import de.hysky.skyblocker.UpdateNotifications;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.events.SkyblockEvents;
import de.hysky.skyblocker.skyblock.item.tooltip.info.TooltipInfoType;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.NEURepoManager;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

/**
 * Two things in chat: Skyblocker's "please update" message is switched off (Demon updates itself from
 * Skyblocker), and the first time you join SkyBlock after starting the game a single line tells you
 * whether everything loaded - item database, prices, your settings and item locks.
 * Only a local chat message, nothing is sent to the server.
 */
public final class DemonStatus {
	private static boolean shown;

	private DemonStatus() {}

	@Init
	public static void init() {
		SkyblockEvents.JOIN.register(() -> {
			muteSkyblockerUpdates();
			if (shown) return;
			shown = true;
			// a few seconds later, after Hypixel's own join messages
			Scheduler.INSTANCE.schedule(DemonStatus::report, 5 * 20);
		});
	}

	private static void muteSkyblockerUpdates() {
		try {
			if (UpdateNotifications.getConfig().enabled()) UpdateNotifications.setConfig(c -> c.withEnabled(false));
		} catch (Exception _) {
			// the update config is not loaded yet - next join
		}
	}

	private static void report() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		List<String> missing = new ArrayList<>();
		if (NEURepoManager.isLoading() || !ItemRepository.filesImported()) missing.add("Item-Datenbank");
		if (TooltipInfoType.BAZAAR.getData() == null) missing.add("Bazaar-Preise");
		if (TooltipInfoType.LOWEST_BINS.getData() == null) missing.add("AH-Preise");
		MutableComponent line = Component.literal("◆ Demon ").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD);
		if (missing.isEmpty()) {
			line.append(Component.literal("✔ Alles geladen – Einstellungen, Item-Locks, Item-Datenbank und Preise sind bereit.").withStyle(ChatFormatting.GREEN));
		} else {
			line.append(Component.literal("⚠ Noch nicht geladen: " + String.join(", ", missing) + ". Der Rest läuft – kommt meist von allein nach.").withStyle(ChatFormatting.GOLD));
		}
		mc.player.sendSystemMessage(line);
	}
}
