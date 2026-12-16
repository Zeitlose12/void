package de.hysky.skyblocker.voidmod;

import java.io.Reader;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.events.SkyblockEvents;
import de.hysky.skyblocker.utils.Http;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

/**
 * "Demon 98 is out": once per game start, a minute after you join SkyBlock, Demon asks GitHub for the newest release of
 * Zeitlose12/void (no data about you is sent; switch off in /demon → Settings → About). If it is newer, a line in chat
 * with a link and a small glass panel top right for 8 s. Also the "What's new" list for this version, shown once in
 * /demon after an update (from assets/skyblocker/demon/whats_new.json in the jar - nothing is downloaded for it).
 */
public final class DemonUpdate {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String LATEST = "https://api.github.com/repos/Zeitlose12/void/releases/latest";
	private static final long SHOW_MS = 8000;
	private static boolean checked;
	private static int newer = -1;
	private static String newerName = "";
	private static long shownAt;

	private DemonUpdate() {}

	@Init
	public static void init() {
		SkyblockEvents.JOIN.register(() -> {
			if (checked || !VoidSettings.get().updateCheck) return;
			checked = true;
			Scheduler.INSTANCE.schedule(DemonUpdate::check, 60 * 20, true);
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.DEMO_TIMER, SkyblockerMod.id("demon_update"), (g, _) -> draw(g));
	}

	/**
	 * This Demon's version as one number to compare: 100 -> 100000, 100.1 -> 100001, 101 -> 101000 (-1 if unknown).
	 * Small updates are 100.1, 100.2, ...; big ones 101.
	 */
	public static int current() {
		return number(SkyblockerMod.VERSION);
	}

	/** "100.1" from the mod version, for showing it. */
	public static String currentName() {
		return name(SkyblockerMod.VERSION);
	}

	/** "100.1" from "...demon.100.1+26.3" or a tag "v...demon.100.1", or "" if there is none. */
	static String name(String v) {
		int i = v.lastIndexOf("demon.");
		if (i < 0) return "";
		StringBuilder n = new StringBuilder();
		for (int k = i + 6; k < v.length() && (Character.isDigit(v.charAt(k)) || v.charAt(k) == '.'); k++) n.append(v.charAt(k));
		while (!n.isEmpty() && n.charAt(n.length() - 1) == '.') n.setLength(n.length() - 1);
		return n.toString();
	}

	static int number(String v) {
		String n = name(v);
		if (n.isEmpty()) return -1;
		String[] parts = n.split("\\.");
		try {
			int major = Integer.parseInt(parts[0]);
			int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
			return major * 1000 + Math.min(999, minor);
		} catch (NumberFormatException _) {
			return -1;
		}
	}

	private static void check() {
		try {
			JsonObject release = JsonParser.parseString(Http.sendGetRequest(LATEST)).getAsJsonObject();
			String tag = release.get("tag_name").getAsString();
			int latest = number(tag);
			String latestName = name(tag);
			String url = release.get("html_url").getAsString();
			int mine = current();
			if (latest <= 0 || mine <= 0 || latest <= mine || !url.startsWith("https://github.com/Zeitlose12/void/")) return;
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (mc.player == null) return;
				newer = latest;
				newerName = latestName;
				shownAt = System.currentTimeMillis();
				Component link = Component.literal("[Get it]").withStyle(s -> s.withColor(ChatFormatting.LIGHT_PURPLE).withUnderlined(true)
						.withClickEvent(new ClickEvent.OpenUrl(URI.create(url))));
				mc.player.sendSystemMessage(de.hysky.skyblocker.utils.Constants.PREFIX.get().append(Component.literal("Demon " + latestName + " is out - you have " + currentName() + ". ").withStyle(ChatFormatting.WHITE)).append(link));
			});
		} catch (Exception e) {
			LOGGER.warn("[Demon] Update check failed (no internet or GitHub busy) - trying again next start", e);
		}
	}

	private static void draw(GuiGraphicsExtractor g) {
		if (newer < 0) return;
		long t = System.currentTimeMillis() - shownAt;
		if (t > SHOW_MS) {
			newer = -1;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		float a = t < 300 ? t / 300f : t > SHOW_MS - 500 ? (SHOW_MS - t) / 500f : 1f;
		String title = "Demon " + newerName + " is out";
		String sub = "You have " + currentName() + " · link in chat";
		int w = Math.max(font.width(title), font.width(sub)) + 30;
		int x1 = g.guiWidth() - 6;
		int x0 = x1 - w;
		int y0 = 6;
		Glass.floating(g, x0, y0, x1, y0 + 28, a);
		g.text(font, Component.literal("◆"), x0 + 8, y0 + 5, Glass.argb(a, Glass.accentRgb()), true);
		g.text(font, Component.literal(title).withStyle(ChatFormatting.BOLD), x0 + 20, y0 + 5, Glass.argb(a, 0xF2F4F8), true);
		g.text(font, Component.literal(sub), x0 + 20, y0 + 16, Glass.argb(0.65f * a, 0xF2F4F8), false);
	}

	/** The "What's new" lines when this version's list wasn't shown yet, else an empty list. */
	public static List<String> whatsNew() {
		VoidSettings.Data d = VoidSettings.get();
		int mine = current();
		if (mine <= 0) return List.of();
		// saved by 98-100 as the plain number (100): now 100 -> 100000
		if (d.seenVersion > 0 && d.seenVersion < 1000) {
			d.seenVersion *= 1000;
			VoidSettings.save();
		}
		if (d.seenVersion < 0) {
			// first start with this setting: an update when Demon's settings were there before, else a new install
			d.seenVersion = VoidSettings.existedBefore() ? mine - 1 : mine;
			VoidSettings.save();
		}
		if (d.seenVersion >= mine) return List.of();
		return lines();
	}

	/** This version's "What's new" lines from the jar (also for the button in Settings → About). */
	public static List<String> lines() {
		int mine = current();
		List<String> lines = new ArrayList<>();
		try (Reader r = Minecraft.getInstance().getResourceManager().openAsReader(SkyblockerMod.id("demon/whats_new.json"))) {
			JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
			if (number("demon." + o.get("version").getAsString()) != mine) return List.of();
			for (JsonElement e : o.getAsJsonArray("lines")) lines.add(e.getAsString());
		} catch (Exception _) {
			return List.of();
		}
		return lines;
	}

	public static void markSeen() {
		VoidSettings.get().seenVersion = current();
		VoidSettings.save();
	}
}
