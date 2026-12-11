package de.hysky.skyblocker.voidmod;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mojang.authlib.GameProfile;
import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Utils;

/**
 * Void's title screen: your name big in your own colour gradient instead of the Minecraft logo,
 * your SkyBlock level and purse from your last time in SkyBlock, your skin (drag to turn it) and a
 * button that joins Hypixel directly.
 */
public final class VoidTitle {
	private static final Pattern LEVEL = Pattern.compile("^\\[(\\d+)]");
	private static final Pattern SB_LEVEL = Pattern.compile("SB Level: \\[(\\d+)]");
	private static int tick;

	private VoidTitle() {}

	public static boolean active() {
		return VoidSettings.get().titleScreen;
	}

	@Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof TitleScreen) || !active()) return;
			addWidgets(client, screen, width, height);
			ScreenEvents.afterExtract(screen).register((s, g, _, _, _) -> draw(s, g));
		});
		ClientTickEvents.END_CLIENT_TICK.register(VoidTitle::remember);
	}

	private static void addWidgets(Minecraft client, Screen screen, int width, int height) {
		int top = Integer.MAX_VALUE;
		for (AbstractWidget w : Screens.getWidgets(screen)) {
			if (w instanceof Button) top = Math.min(top, w.getY());
		}
		if (top == Integer.MAX_VALUE) top = height / 4 + 48;
		Button join = Button.builder(Component.literal("▶ Hypixel beitreten").withStyle(ChatFormatting.GREEN), _ -> {
			ServerData data = new ServerData("Hypixel", "mc.hypixel.net", ServerData.Type.OTHER);
			ConnectScreen.startConnecting(screen, client, ServerAddress.parseString("mc.hypixel.net"), data, false, null);
		}).bounds(width / 2 - 100, top - 24, 200, 20).build();
		Screens.getWidgets(screen).add(join);
		joinButton = join;
		measureMenu(screen);

		skinScreen = null;
		tryAddSkin(client, screen);
	}

	/** The title screen that already shows the skin. */
	private static @Nullable Screen skinScreen;
	private static @Nullable PlayerSkinWidget skin;
	private static @Nullable Button joinButton;
	private static int joinY = 100;
	private static int menuCenter = 200;
	private static int menuRight = 300;
	private static int skinRetry;

	/**
	 * Finds the menu column where it is right now - some clients (NoRisk) move the buttons after the screen opened,
	 * so this runs every frame instead of once.
	 */
	private static void measureMenu(Screen screen) {
		// anchor on our own "Join Hypixel" button: it sits in the menu column even when a client moves the menu,
		// while other wide widgets of the client (cards, banners) would throw a whole-screen measurement off
		if (joinButton != null) {
			menuCenter = joinButton.getX() + joinButton.getWidth() / 2;
			menuRight = joinButton.getX() + joinButton.getWidth();
			joinY = joinButton.getY();
		} else {
			menuCenter = screen.width / 2;
			menuRight = screen.width / 2 + 100;
		}
	}

	/** Skin in the middle of the free space right of the menu, fully on screen. */
	private static void placeSkin(Screen screen) {
		if (skin == null) return;
		int x = menuRight + (screen.width - menuRight) / 2 - skin.getWidth() / 2;
		x = Math.max(menuRight + 8, Math.min(x, screen.width - skin.getWidth() - 8));
		int y = Math.max(8, Math.min(screen.height / 2 - skin.getHeight() / 2, screen.height - skin.getHeight() - 8));
		skin.setPosition(x, y);
	}

	/**
	 * Adds the 3D skin. At game start the title screen opens before the player models are loaded,
	 * then this fails quietly and is tried again on a later frame (it used to crash the game).
	 */
	private static void tryAddSkin(Minecraft client, Screen screen) {
		if (skinScreen == screen) return;
		try {
			GameProfile profile = client.getGameProfile();
			int skinW = 110;
			int skinH = 190;
			PlayerSkinWidget widget = new PlayerSkinWidget(skinW, skinH, client.getEntityModels(), client.getSkinManager().createLookup(profile, false));
			// in the middle of the free space right of the menu - clear of corner ads and toasts
			skin = widget;
			placeSkin(screen);
			Screens.getWidgets(screen).add(widget);
			skinScreen = screen;
		} catch (RuntimeException _) {
			// models not loaded yet - next frame
		}
	}

	private static void draw(Screen screen, GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		measureMenu(screen);
		if (skinScreen != screen && ++skinRetry % 20 == 0) tryAddSkin(mc, screen);
		if (skin != null && skinScreen == screen) placeSkin(screen);
		Font font = mc.font;
		VoidSettings.Data d = VoidSettings.get();
		String name = mc.getUser().getName();
		long now = System.currentTimeMillis();
		// pill a little above "Join Hypixel", the big name above the pill
		int py = Math.max(4 + 36 + 8, joinY - 24);
		float scale = 4f;
		int y = Math.max(4, py - 8 - Math.round(font.lineHeight * scale));

		// name in your gradient (SBO's or your own), drawn letter by letter
		drawName(g, font, name, menuCenter, y, scale, now);

		// level and purse pills
		StringBuilder info = new StringBuilder();
		if (d.lastLevel > 0) info.append("SkyBlock Level ").append(d.lastLevel);
		if (!d.lastNetworth.isEmpty()) info.append(info.isEmpty() ? "" : "   ·   ").append("Purse ").append(d.lastNetworth);
		if (info.isEmpty()) info.append("◆ Demon");
		String line = info.toString();
		int w = font.width(line) + 16;
		int px = menuCenter - w / 2;
		Glass.panel(g, px, py, px + w, py + 14, 1f);
		g.centeredText(font, Component.literal(line), menuCenter, py + 3, Glass.TEXT);
	}

	/** Draws a name centred at (cx, y) in the current name style. Also used by the preview. */
	public static void drawName(GuiGraphicsExtractor g, Font font, String name, float cx, float y, float scale, long now) {
		VoidNameStyle style = VoidNameStyle.current();
		int total = 0;
		for (int i = 0; i < name.length(); i++) total += font.width(letter(name.charAt(i), style.bold));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - total * scale / 2f, y);
		pose.scale(scale, scale);
		int x = 0;
		for (int i = 0; i < name.length(); i++) {
			Component ch = letter(name.charAt(i), style.bold);
			g.text(font, ch, x, 0, 0xFF000000 | style.letter(i, name.length(), now), true);
			x += font.width(ch);
		}
		pose.popMatrix();
	}

	private static Component letter(char c, boolean bold) {
		Component ch = Component.literal(String.valueOf(c));
		return bold ? ch.copy().withStyle(ChatFormatting.BOLD) : ch;
	}

	/** While in SkyBlock: remember your level (from your tab name) and purse for the title screen. */
	private static void remember(Minecraft mc) {
		if (++tick % 200 != 0 || mc.player == null || mc.getConnection() == null || !Utils.isOnSkyblock()) return;
		VoidSettings.Data d = VoidSettings.get();
		boolean changed = false;
		// Hypixel's tab entries are not the real players, so look through every line: either the
		// "SB Level: [544]" line of the Profile widget or your own name with the level in front.
		String me = mc.getUser().getName();
		int level = -1;
		for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
			if (info.getTabListDisplayName() == null) continue;
			String line = info.getTabListDisplayName().getString().trim();
			Matcher sb = SB_LEVEL.matcher(line);
			if (sb.find()) {
				level = Integer.parseInt(sb.group(1));
				break;
			}
			Matcher m = LEVEL.matcher(line);
			if (m.find() && line.contains(me)) level = Integer.parseInt(m.group(1));
		}
		if (level > 0 && level != d.lastLevel) {
			d.lastLevel = level;
			changed = true;
		}
		double purse = Utils.getPurse();
		if (purse > 0) {
			String p = DropCard.coins(purse);
			if (!p.equals(d.lastNetworth)) {
				d.lastNetworth = p;
				changed = true;
			}
		}
		if (changed) {
			d.lastSeen = System.currentTimeMillis();
			VoidSettings.save();
		}
	}
}
