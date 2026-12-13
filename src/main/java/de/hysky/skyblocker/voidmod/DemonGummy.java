package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.skyblock.tabhud.util.PlayerListManager;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.Utils;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

/**
 * Re-heated Gummy Polar Bear reminder for every slayer, on every island: a warning when a quest starts without the effect,
 * a warning 10 s before it runs out and when it ran out, and the time left for the timer widget.
 * The time comes from the "You ate ..." chat message (+1 h each, they stack) and, if you show the Active Effects
 * in your tab list, from there. Like Hypixel's effects, it only counts down while you are on SkyBlock.
 * Pure display on your own screen: nothing is sent, nothing is clicked for you.
 */
public final class DemonGummy {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Gson GSON = new Gson();
	private static final Path FILE = SkyblockerMod.CONFIG_DIR.resolve("demon_gummy.json");
	private static final long HOUR = 3_600_000L;
	private static final String ATE = "You ate a Re-heated Gummy Polar Bear!";
	/** "Smoldering Polarization I 59:12" / "... 1:00:00" in the tab list. */
	private static final Pattern TAB = Pattern.compile("Smoldering Polarization.*?(?:(\\d+):)?(\\d{1,2}):(\\d{2})");

	private enum Kind { NONE, MISSING, EXPIRING, EXPIRED }

	private static final class Data {
		long remaining;
		/** Whose gummy it is: a shared config doesn't hand your time to someone else. */
		String account = "";
	}

	private static Data data = new Data();
	private static long lastTick = System.currentTimeMillis();
	private static long lastSave;
	private static boolean warned10;
	private static Kind toast = Kind.NONE;
	private static long toastStart;
	private static @Nullable ItemStack icon;
	private static int tabTicks;

	private DemonGummy() {}

	@Init
	public static void init() {
		load();
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay && Utils.isOnSkyblock()) onChat(message.getString().strip());
			return true;
		});
		ClientTickEvents.END_CLIENT_TICK.register(_ -> tick());
		HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, SkyblockerMod.id("demon_gummy"), DemonGummy::render);
	}

	/** Time left on the effect in ms (0 = not active). */
	public static long remaining() {
		return Math.max(0, data.remaining);
	}

	public static String format(long ms) {
		long s = ms / 1000;
		return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
	}

	private static void onChat(String msg) {
		if (msg.equals(ATE)) {
			checkAccount();
			data.remaining = remaining() + HOUR;
			warned10 = false;
			if (toast == Kind.MISSING || toast == Kind.EXPIRING || toast == Kind.EXPIRED) toast = Kind.NONE;
			save();
		} else if (msg.equals("SLAYER QUEST STARTED!")) {
			// any slayer, anywhere (Sven in the Hub too)
			Scheduler.INSTANCE.schedule(DemonGummy::checkQuest, VoidSettings.get().gummyBlazeOnly ? 40 : 10);
		}
	}

	private static void checkQuest() {
		VoidSettings.Data d = VoidSettings.get();
		if (!d.gummyStart || d.gummyBlazeOnly && !blaze()) return;
		if (remaining() <= 0) show(Kind.MISSING, true);
	}

	/** A Blaze quest (for "Only for Blaze slayer"). */
	private static boolean blaze() {
		de.hysky.skyblocker.skyblock.slayers.SlayerManager.SlayerQuest q = de.hysky.skyblocker.skyblock.slayers.SlayerManager.getSlayerQuest();
		return q != null ? q.slayerType == de.hysky.skyblocker.skyblock.slayers.SlayerType.DEMONLORD
				: Utils.getLocation() == de.hysky.skyblocker.utils.Location.CRIMSON_ISLE;
	}

	private static boolean accountChecked;

	private static void checkAccount() {
		Minecraft mc = Minecraft.getInstance();
		if (accountChecked || mc.getUser() == null || mc.getUser().getProfileId() == null) return;
		accountChecked = true;
		String me = mc.getUser().getProfileId().toString();
		if (me.equals(data.account)) return;
		if (!data.account.isEmpty()) data.remaining = 0;
		data.account = me;
		save();
	}

	private static void tick() {
		checkAccount();
		long now = System.currentTimeMillis();
		long dt = now - lastTick;
		lastTick = now;
		if (!Utils.isOnSkyblock() || dt <= 0 || dt > 5000) return;
		if (data.remaining > 0) {
			long before = data.remaining;
			data.remaining -= dt;
			if (!warned10 && data.remaining <= 10_000 && before > 10_000) {
				warned10 = true;
				if (VoidSettings.get().gummyExpiry) show(Kind.EXPIRING, true);
			}
			if (data.remaining <= 0) {
				data.remaining = 0;
				if (VoidSettings.get().gummyExpiry) show(Kind.EXPIRED, true);
				save();
			}
			if (now - lastSave > 30_000) save();
		}
		// the tab list knows the exact time if you show your effects there
		if (++tabTicks % 20 == 0) syncFromTab();
	}

	private static void syncFromTab() {
		try {
			List<String> lines = new java.util.ArrayList<>();
			List<String> tab = PlayerListManager.getPlayerStringList();
			if (tab != null) lines.addAll(tab);
			String footer = PlayerListManager.getFooter();
			if (footer != null) lines.addAll(List.of(footer.split("\n")));
			for (String line : lines) {
				if (!line.contains("Smoldering Polarization")) continue;
				Matcher m = TAB.matcher(line);
				if (!m.find()) return;
				long h = m.group(1) == null ? 0 : Long.parseLong(m.group(1));
				long ms = (h * 3600 + Long.parseLong(m.group(2)) * 60 + Long.parseLong(m.group(3))) * 1000;
				if (Math.abs(ms - data.remaining) > 3000) {
					data.remaining = ms;
					warned10 = ms <= 10_000;
				}
				return;
			}
		} catch (Exception e) {
			LOGGER.debug("[Demon] Gummy: could not read the tab list", e);
		}
	}

	private static void show(Kind kind, boolean sound) {
		toast = kind;
		toastStart = System.currentTimeMillis();
		Minecraft mc = Minecraft.getInstance();
		if (sound && VoidSettings.get().gummySound && mc.player != null) {
			mc.player.playSound(kind == Kind.EXPIRING ? SoundEvents.NOTE_BLOCK_PLING.value() : SoundEvents.NOTE_BLOCK_BASS.value(), 1f,
					kind == Kind.EXPIRING ? 1.4f : 0.7f);
		}
	}

	private static ItemStack icon() {
		if (icon != null && !icon.isEmpty()) return icon;
		FlexibleItemStack f = ItemRepository.filesImported() ? ItemRepository.getItemStack("REHEATED_GUMMY_POLAR_BEAR") : null;
		ItemStack s = f == null ? ItemStack.EMPTY : f.getStackOrEmpty();
		if (!s.isEmpty()) icon = s;
		return s.isEmpty() ? new ItemStack(Items.HONEY_BOTTLE) : s;
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (toast == Kind.NONE) return;
		long t = System.currentTimeMillis() - toastStart;
		long life = switch (toast) {
			case MISSING -> 5000;
			case EXPIRING -> Math.max(0, remaining()) + 400;
			default -> 3000;
		};
		if (t > life) {
			toast = Kind.NONE;
			return;
		}
		float alpha = Math.min(1f, Math.min(t / 150f, (life - t) / 250f));
		if (alpha <= 0.02f) return;
		Font font = Minecraft.getInstance().font;
		String title;
		String line;
		int accent;
		switch (toast) {
			case MISSING -> {
				title = "No Gummy active!";
				line = "Eat a Re-heated Gummy Polar Bear";
				accent = 0xFF5A5A;
			}
			case EXPIRING -> {
				title = "Gummy expires in " + Math.max(0, (remaining() + 999) / 1000) + " s";
				line = "Re-heated Gummy Polar Bear";
				accent = 0xFAC775;
			}
			default -> {
				title = "Gummy expired!";
				line = "Eat a new Re-heated Gummy Polar Bear";
				accent = 0xFF5A5A;
			}
		}
		Component tc = Component.literal(title).withStyle(ChatFormatting.BOLD);
		int w = Math.max(font.width(tc), font.width(line)) + 44;
		int x0 = (g.guiWidth() - w) / 2;
		int y0 = 34 - (int) ((1f - alpha) * 8);
		int x1 = x0 + w;
		int y1 = y0 + 34;
		Glass.panel(g, x0, y0, x1, y1, alpha);
		g.fill(x0 + 1, y0 + 2, x0 + 3, y1 - 2, Glass.argb(alpha, accent));
		g.item(icon(), x0 + 9, y0 + 9);
		g.text(font, tc, x0 + 32, y0 + 7, Glass.argb(alpha, accent), true);
		g.text(font, Component.literal(line), x0 + 32, y0 + 19, Glass.argb(alpha * 0.85f, 0xF2F4F8), true);
		if (toast == Kind.EXPIRING) {
			float p = Math.max(0f, Math.min(1f, remaining() / 10_000f));
			g.fill(x0 + 32, y1 - 4, x1 - 8, y1 - 3, Glass.argb(alpha * 0.15f, 0xFFFFFF));
			g.fill(x0 + 32, y1 - 4, x0 + 32 + (int) ((x1 - 40 - x0) * p), y1 - 3, Glass.argb(alpha, accent));
		}
	}

	private static void load() {
		try {
			if (Files.exists(FILE)) {
				Data d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
				if (d != null) data = d;
				if (data.account == null) data.account = "";
			}
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not read demon_gummy.json", e);
		}
		warned10 = data.remaining > 0 && data.remaining <= 10_000;
	}

	private static void save() {
		lastSave = System.currentTimeMillis();
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			LOGGER.warn("[Demon] Could not save demon_gummy.json", e);
		}
	}
}
