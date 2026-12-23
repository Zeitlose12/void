package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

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
			ScreenEvents.afterExtract(screen).register((s, g, _, _, _) -> safeDraw(s, g));
		});
		ClientTickEvents.END_CLIENT_TICK.register(VoidTitle::remember);
	}

	private static void addWidgets(Minecraft client, Screen screen, int width, int height) {
		int top = Integer.MAX_VALUE;
		for (AbstractWidget w : Screens.getWidgets(screen)) {
			if (w instanceof Button) top = Math.min(top, w.getY());
		}
		if (top == Integer.MAX_VALUE) top = height / 4 + 48;
		// bigger and with a gap above the menu, so you don't hit Singleplayer by mistake
		JoinButton join = new JoinButton(width / 2 - 100, top - 28 - 14, _ -> {
			ServerData data = hypixelEntry(client);
			ConnectScreen.startConnecting(screen, client, ServerAddress.parseString(data.ip), data, false, null);
		});
		Screens.getWidgets(screen).add(join);
		joinButton = join;
		measureMenu(screen);

		skinScreen = null;
		tryAddSkin(client, screen);
	}

	/**
	 * Hypixel from your server list (also a hidden entry, like Minecraft keeps one for direct connect), so the
	 * resource pack answer and rules you accepted once are remembered and you aren't asked on every join. If you
	 * don't have Hypixel yet, a hidden entry is made once: Minecraft asks the first time, then never again.
	 */
	private static ServerData hypixelEntry(Minecraft client) {
		try {
			ServerList list = new ServerList(client);
			list.load();
			for (int i = 0; i < list.size(); i++) {
				ServerData d = list.get(i);
				String ip = d.ip.toLowerCase(java.util.Locale.ROOT).trim();
				if (ip.equals("hypixel.net") || ip.endsWith(".hypixel.net") || ip.startsWith("hypixel.net:") || ip.contains(".hypixel.net:")) return d;
			}
			ServerData hidden = list.get("mc.hypixel.net");
			if (hidden != null) return hidden;
			ServerData d = new ServerData("Hypixel", "mc.hypixel.net", ServerData.Type.OTHER);
			list.add(d, true);
			list.save();
			return d;
		} catch (RuntimeException _) {
			return new ServerData("Hypixel", "mc.hypixel.net", ServerData.Type.OTHER);
		}
	}

	/** The title screen that already shows the skin. */
	private static @Nullable Screen skinScreen;
	private static @Nullable PlayerSkinWidget skin;
	private static @Nullable JoinButton joinButton;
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
			// where the button is really drawn: NoRisk moves the whole menu with a transform, not by moving the buttons
			menuCenter = Math.round(joinButton.drawnX + joinButton.drawnW / 2f);
			menuRight = Math.round(joinButton.drawnX + joinButton.drawnW);
			joinY = Math.round(joinButton.drawnY);
		} else {
			menuCenter = screen.width / 2;
			menuRight = screen.width / 2 + 100;
		}
	}

	/** Our "Join Hypixel" button; it remembers where it was really drawn on screen. */
	private static final class JoinButton extends Button.Plain {
		float drawnX;
		float drawnY;
		float drawnW = 200;
		/** The transform the screen's widgets are drawn with (scale, shift). */
		float sx = 1;
		float tx;
		float ty;

		JoinButton(int x, int y, Button.OnPress onPress) {
			super(x, y, 200, 28, Component.literal("▶ Join Hypixel").withStyle(ChatFormatting.GREEN), onPress, DEFAULT_NARRATION);
			drawnX = x;
			drawnY = y;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			Matrix3x2fStack pose = g.pose();
			sx = pose.m00() == 0 ? 1 : pose.m00();
			tx = pose.m20();
			ty = pose.m21();
			drawnX = pose.m00() * getX() + pose.m20();
			drawnY = pose.m11() * getY() + pose.m21();
			drawnW = pose.m00() * getWidth();
			super.extractContents(g, mouseX, mouseY, delta);
		}
	}

	/**
	 * Skin in the middle of the free space right of the menu, fully on screen. Worked out in real screen
	 * pixels, then turned back into widget coordinates because the widgets get the same transform as the menu.
	 */
	private static void placeSkin(Screen screen) {
		if (skin == null) return;
		float sx = joinButton != null ? joinButton.sx : 1;
		float tx = joinButton != null ? joinButton.tx : 0;
		float ty = joinButton != null ? joinButton.ty : 0;
		float w = skin.getWidth() * sx;
		float h = skin.getHeight() * sx;
		float x = menuRight + (screen.width - menuRight) / 2f - w / 2f;
		x = Math.max(menuRight + 8, Math.min(x, screen.width - w - 8));
		float y = Math.max(8, Math.min(screen.height / 2f - h / 2f, screen.height - h - 8));
		skin.setPosition(Math.round((x - tx) / sx), Math.round((y - ty) / sx));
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

	private static long pausedUntil;
	private static boolean logged;

	/**
	 * The title screen must never take the game down: if drawing fails (e.g. while Minecraft is still loading),
	 * Demon's extras are skipped for 2 seconds and then tried again.
	 */
	private static void safeDraw(Screen screen, GuiGraphicsExtractor g) {
		if (System.currentTimeMillis() < pausedUntil) return;
		try {
			draw(screen, g);
		} catch (RuntimeException e) {
			pausedUntil = System.currentTimeMillis() + 2000;
			if (!logged) com.mojang.logging.LogUtils.getLogger().warn("[Demon] Title screen extras paused after an error", e);
			logged = true;
		}
	}

	private static void draw(Screen screen, GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		measureMenu(screen);
		if (skinScreen != screen && ++skinRetry % 20 == 0) tryAddSkin(mc, screen);
		if (skin != null && skinScreen == screen) placeSkin(screen);
		Font font = mc.font;
		VoidSettings.checkAccount();
		VoidSettings.Data d = VoidSettings.get();
		String name = mc.getUser().getName();
		long now = System.currentTimeMillis();
		// pill a little above "Join Hypixel", the big name above the pill
		int py = Math.max(4 + 36 + 8, joinY - 24);
		float scale = 4f;
		int y = Math.max(4, py - 8 - Math.round(font.lineHeight * scale));

		drawHeader(g, font, name, menuCenter, y, scale, now);

		// level and purse in a glass pill
		String levelPart = d.lastLevel > 0 ? "SkyBlock Level " + d.lastLevel : "";
		String pursePart = d.lastNetworth.isEmpty() ? "" : "Purse " + d.lastNetworth;
		String sep = !levelPart.isEmpty() && !pursePart.isEmpty() ? "   ·   " : "";
		if (levelPart.isEmpty() && pursePart.isEmpty()) levelPart = "◆ Demon";
		int w = font.width(levelPart + sep) + font.width(pursePart) + 16;
		int px = menuCenter - w / 2;
		Glass.panel(g, px, py, px + w, py + 14, 1f);
		int tx = px + 8;
		g.text(font, Component.literal(levelPart + sep), tx, py + 3, Glass.TEXT, false);
		tx += font.width(levelPart + sep);
		if (!pursePart.isEmpty()) g.text(font, Component.literal(pursePart), tx, py + 3, Glass.GOLD, false);

		// stats card left of the menu (your skin stands on the right)
		if (d.statsCard) {
			DemonStats.refresh(false);
			java.util.List<DemonStats.Stat> lines = DemonStats.lines();
			int menuLeft = 2 * menuCenter - menuRight;
			float sc = Math.max(1f, Math.min(2f, d.statsScale));
			int ch = DemonStats.height(d.statsStyle, lines.size());
			// shrink if the space left of the menu is too small for the chosen size
			sc = Math.min(sc, (menuLeft - 16) / (float) DemonStats.W);
			sc = Math.min(sc, (screen.height - 8) / (float) ch);
			if (sc >= 0.75f) {
				float cw = DemonStats.W * sc;
				float h = ch * sc;
				float cx = menuLeft / 2f - cw / 2f;
				// below the big name line (it is wider than the menu and would run into the card)
				float cy = Math.max(py + 2, Math.min(screen.height - h - 4, joinY + 20 - h / 2f));
				var pose = g.pose();
				pose.pushMatrix();
				pose.translate(cx, cy);
				pose.scale(sc, sc);
				DemonStats.draw(g, font, 0, 0, d.statsStyle, name, lines);
				pose.popMatrix();
			}
		}
	}

	/** "[544] Name Σ" centred at (cx, y): level in your level colour, name in your gradient, then your emblem. */
	public static void drawHeader(GuiGraphicsExtractor g, Font font, String name, float cx, float y, float scale, long now) {
		VoidSettings.Data d = VoidSettings.get();
		// [544] in your level colour, the name in your gradient, then your emblem - all the same size
		float small = scale;
		String lvl = d.lastLevel > 0 ? String.valueOf(d.lastLevel) : "";
		// a level on a box or in small capitals looks like in your custom name, a plain one keeps Hypixel's colour
		DemonNameLook.Look look = DemonNames.mine();
		Component levelLook = !lvl.isEmpty() && look != null && look.level.active() && (DemonNameBox.boxed(look.level) || look.level.small)
				? DemonNameLook.paint("[" + lvl + "]", look.level, now, Style.EMPTY) : null;
		float lvlW = lvl.isEmpty() ? 0 : ((levelLook != null ? font.width(levelLook) : font.width("[" + lvl + "]")) + 4) * small;
		float nameW = nameWidth(font, name) * scale;
		float embW = d.lastEmblem.isEmpty() ? 0 : (font.width(d.lastEmblem) + 4) * small;
		float left = cx - (lvlW + nameW + embW) / 2f;
		float smallY = y + (font.lineHeight * scale - font.lineHeight * small) / 2f;
		if (levelLook != null) {
			drawAt(g, font, levelLook, left, smallY, small);
		} else if (!lvl.isEmpty()) {
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(left, smallY);
			pose.scale(small, small);
			int bx = 0;
			g.text(font, Component.literal("["), bx, 0, 0xFF000000 | d.lastBracketColor, true);
			bx += font.width("[");
			g.text(font, Component.literal(lvl), bx, 0, 0xFF000000 | levelColor(d.lastLevel), true);
			bx += font.width(lvl);
			g.text(font, Component.literal("]"), bx, 0, 0xFF000000 | d.lastBracketColor, true);
			pose.popMatrix();
		}
		drawName(g, font, name, left + lvlW + nameW / 2f, y, scale, now);
		if (!d.lastEmblem.isEmpty()) {
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(left + lvlW + nameW + 4 * small, smallY);
			pose.scale(small, small);
			g.text(font, Component.literal(d.lastEmblem), 0, 0, 0xFF000000 | d.lastEmblemColor, true);
			pose.popMatrix();
		}
	}


	/** Hypixel's SkyBlock level colours: a new colour every 40 levels, dark red from 480 on. */
	public static int levelColor(int level) {
		int[] colors = {
				0xAAAAAA, // 0+ grey
				0xFFFFFF, // 40+ white
				0xFFFF55, // 80+ yellow
				0x55FF55, // 120+ green
				0x00AA00, // 160+ dark green
				0x55FFFF, // 200+ aqua
				0x00AAAA, // 240+ dark aqua
				0x5555FF, // 280+ blue
				0xFF55FF, // 320+ pink
				0xAA00AA, // 360+ purple
				0xFFAA00, // 400+ gold
				0xFF5555, // 440+ red
				0xAA0000 // 480+ dark red
		};
		return colors[Math.max(0, Math.min(colors.length - 1, level / 40))];
	}

	private static void drawAt(GuiGraphicsExtractor g, Font font, Component text, float x, float y, float scale) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		g.text(font, text, 0, 0, 0xFFFFFFFF, true);
		pose.popMatrix();
	}

	/** Your name on its box or in small capitals, or null when your look has neither. */
	private static @Nullable Component nameLook(String name, long now) {
		DemonNameLook.Look look = DemonNames.mine();
		return look != null && look.name.active() && (DemonNameBox.boxed(look.name) || look.name.small) ? DemonNameLook.paint(name, look.name, now, Style.EMPTY) : null;
	}

	private static int nameWidth(Font font, String name) {
		Component own = nameLook(name, 0);
		if (own != null) return font.width(own);
		boolean bold = VoidNameStyle.current().bold;
		int total = 0;
		for (int i = 0; i < name.length(); i++) total += font.width(letter(name.charAt(i), bold));
		return total;
	}

	/** Draws a name centred at (cx, y) in the current name style. Also used by the preview. */
	public static void drawName(GuiGraphicsExtractor g, Font font, String name, float cx, float y, float scale, long now) {
		Component own = nameLook(name, now);
		if (own != null) {
			drawAt(g, font, own, cx - font.width(own) * scale / 2f, y, scale);
			return;
		}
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

	/** Reads the colours of "[544]" and the emblem after it from your own tab line. */
	private static boolean rememberLook(Component tabLine, VoidSettings.Data d) {
		StringBuilder text = new StringBuilder();
		List<Integer> colors = new ArrayList<>();
		tabLine.visit((style, part) -> {
			int c = style.getColor() != null ? style.getColor().getValue() : 0xFFFFFF;
			for (int i = 0; i < part.length(); i++) colors.add(c);
			text.append(part);
			return Optional.empty();
		}, Style.EMPTY);
		String s = text.toString();
		int open = s.indexOf('[');
		int close = s.indexOf(']');
		if (open < 0 || close <= open + 1) return false;
		int levelColor = colors.get(open + 1);
		int bracketColor = colors.get(open);
		String emblem = "";
		int emblemColor = 0xFFFFFF;
		int i = close + 1;
		while (i < s.length() && s.charAt(i) == ' ') i++;
		int end = s.indexOf(' ', i);
		if (i < s.length() && end > i && end - i <= 2 && s.charAt(i) != '[') {
			emblem = s.substring(i, end);
			emblemColor = colors.get(i);
		}
		boolean changed = levelColor != d.lastLevelColor || bracketColor != d.lastBracketColor
				|| !emblem.equals(d.lastEmblem) || emblemColor != d.lastEmblemColor;
		d.lastLevelColor = levelColor;
		d.lastBracketColor = bracketColor;
		d.lastEmblem = emblem;
		d.lastEmblemColor = emblemColor;
		return changed;
	}

	/** While in SkyBlock: remember your level (from your tab name) and purse for the title screen. */
	private static void remember(Minecraft mc) {
		if (++tick % 200 != 0 || mc.player == null || mc.getConnection() == null || !Utils.isOnSkyblock()) return;
		VoidSettings.checkAccount();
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
			if (m.find() && line.contains(me)) {
				level = Integer.parseInt(m.group(1));
				changed |= rememberLook(info.getTabListDisplayName(), d);
			}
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
