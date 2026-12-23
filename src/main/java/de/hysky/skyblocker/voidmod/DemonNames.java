package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Http;
import de.hysky.skyblocker.utils.Utils;

/**
 * Custom names: your own look from /demon → Settings → Customize name, and the looks of other Demon players, drawn in
 * chat, the tab list and over heads. Only colours and style are changed, the text stays exactly as Hypixel sends it (a
 * symbol in front is only added where it is drawn, never in the data other features read).
 *
 * <p>Looks of other players come from the Demon worker: the UUIDs of real players in your lobby are sent in one request
 * when new players show up, answers are kept for 10 minutes. Your own look is sent once when you press Save (signed with
 * Minecraft's Mojang key, like the stats). If a name already has several colours (another mod such as SBO paints it),
 * Demon leaves it alone.
 */
public final class DemonNames {
	private static final Logger LOGGER = LogUtils.getLogger();
	static final String BASE = "https://demon-stats.grundsteuer.workers.dev";
	private static final long KEEP_MS = 10 * 60_000L;
	private static final Pattern RANK = Pattern.compile("\\[[A-Z]{2,10}\\+{0,3}\\] ?$");
	private static final Pattern LEVEL = Pattern.compile("\\[\\d{1,3}\\]");

	/** uuid → look (null = this player has no Demon look) and when it was asked. */
	private static final Map<UUID, Entry> LOOKS = new HashMap<>();
	/** player name → uuid, for chat lines (rebuilt every 2 seconds from the tab list). */
	private static Map<String, UUID> byName = Map.of();
	private static volatile boolean busy;
	private static long lastAsk;
	private static int ticks;
	private static boolean sentThisStart;

	private record Entry(DemonNameLook.@Nullable Look look, @Nullable String badge, @Nullable String badgeText, @Nullable String badgeLook, DemonAuras.@Nullable Look aura, @Nullable DemonBuddyLook buddy, long at) {}

	/** Where the parts are in a line of text, worked out once per line (the same line is drawn every frame). */
	record Spots(int levelFrom, int levelTo, int rankFrom, int rankTo, int nameFrom, int nameTo) {}

	private static final Map<String, Spots> SPOTS = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Spots> eldest) {
			return size() > 400;
		}
	};

	private DemonNames() {}

	@Init
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DemonNames::tick);
	}

	// ---- your own look ----

	/** Your saved looks (made on first use from the title screen colours you had). */
	public static List<DemonNameLook.Look> looks() {
		VoidSettings.Data d = VoidSettings.get();
		if (d.nameLooks == null || d.nameLooks.isEmpty()) {
			VoidNameStyle.takeOverSbo(d);
			d.nameLooks = DemonNameLook.defaults(d.nameColors, d.nameBold, d.nameWave);
			d.nameLook = 0;
			d.namePresetsFilled = true;
			d.namePresetsBold = true;
			VoidSettings.save();
		}
		if (!d.namePresetsBold) {
			d.namePresetsBold = true;
			if (d.namePresetsFilled) DemonNameLook.boldPresets(d.nameLooks);
			VoidSettings.save();
		}
		if (!d.namePresetsFilled) {
			d.namePresetsFilled = true;
			DemonNameLook.upgradePresets(d.nameLooks);
			VoidSettings.save();
		}
		return d.nameLooks;
	}

	/** The look you have chosen, or null when custom names are off for you. */
	public static DemonNameLook.@Nullable Look mine() {
		VoidSettings.Data d = VoidSettings.get();
		if (!d.nameCustom) return null;
		List<DemonNameLook.Look> l = looks();
		return l.get(Math.max(0, Math.min(l.size() - 1, d.nameLook)));
	}

	/**
	 * Sends your look to the worker so other Demon players see it (or removes it when custom names are off). Runs in the
	 * background; {@code done} gets null on success or a short reason.
	 */
	public static void upload(java.util.function.Consumer<@Nullable String> done) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			done.accept("Join a server first");
			return;
		}
		String uuid = mc.player.getUUID().toString().replace("-", "");
		DemonNameLook.Look look = mine();
		JsonElement style = look == null ? com.google.gson.JsonNull.INSTANCE : DemonNameLook.toServer(look);
		CompletableFuture.runAsync(() -> {
			String error = null;
			String sent = null;
			try {
				String auth = DemonAuth.body(uuid);
				if (auth == null) {
					error = "Your account has no Mojang key (offline?) - saved only for you";
				} else {
					JsonObject body = JsonParser.parseString(auth).getAsJsonObject();
					sent = style.isJsonNull() ? "off" : style.toString();
					body.add("style", style);
					String answer = Http.sendPostRequest(BASE + "/name?uuid=" + uuid, body.toString(), "application/json");
					JsonObject o = JsonParser.parseString(answer).getAsJsonObject();
					if (o.has("error")) error = o.get("error").getAsString();
				}
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not send your custom name", e);
				error = "No connection to the Demon server";
			}
			String err = error;
			String ok = error == null ? sent : null;
			mc.execute(() -> {
				if (ok != null) {
					VoidSettings.get().nameSent = ok;
					VoidSettings.save();
				}
				done.accept(err);
			});
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}

	// ---- looks of the players around you ----

	/** A player's own badge text (null: the badge's normal text). */
	public static @Nullable String badgeTextOf(UUID uuid) {
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.badgeText;
	}

	/** The colours a badge is drawn in when Grundsteuer chose others (a badge key), or null for the badge's own. */
	public static @Nullable String badgeLookOf(UUID uuid) {
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.badgeLook;
	}

	/**
	 * Sends your own badge text (signed like your look). Empty: back to the badge's normal text. The server checks it
	 * (only players with a badge, no bad words, no fake titles) and answers with an error you can show.
	 */
	public static void uploadBadgeText(String text, java.util.function.Consumer<@Nullable String> done) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			done.accept("Join a server first");
			return;
		}
		UUID me = mc.player.getUUID();
		String uuid = me.toString().replace("-", "");
		String clean = text == null ? "" : text.strip();
		CompletableFuture.runAsync(() -> {
			String error = null;
			try {
				String auth = DemonAuth.body(uuid);
				if (auth == null) {
					error = "Your account has no Mojang key (offline?)";
				} else {
					JsonObject body = JsonParser.parseString(auth).getAsJsonObject();
					if (clean.isEmpty()) body.add("text", com.google.gson.JsonNull.INSTANCE);
					else body.addProperty("text", clean);
					String answer = Http.sendPostRequest(BASE + "/badge?uuid=" + uuid, body.toString(), "application/json");
					JsonObject o = JsonParser.parseString(answer).getAsJsonObject();
					if (o.has("error")) error = o.get("error").getAsString();
				}
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not send your badge text", e);
				error = "No connection to the Demon server";
			}
			String err = error;
			mc.execute(() -> {
				if (err == null) {
					// show it right away instead of waiting for the next lookup
					Entry old = LOOKS.get(me);
					if (old != null) LOOKS.put(me, new Entry(old.look, old.badge, clean.isEmpty() ? null : clean, old.badgeLook, old.aura, old.buddy, old.at));
				}
				done.accept(err);
			});
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}

	/** The badge key of a player ("owner", "homie", "tester") as the Demon server gave it out, or null. */
	public static @Nullable String badgeOf(UUID uuid) {
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.badge;
	}

	/** The aura of another Demon player, or null. */
	static DemonAuras.@Nullable Look auraOf(UUID uuid) {
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.aura;
	}

	/** What this player's buddy looks like (from the server), or null. */
	static @Nullable DemonBuddyLook buddyOf(UUID uuid) {
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.buddy;
	}

	/** The look for this player (your own from the settings), or null. */
	public static DemonNameLook.@Nullable Look lookFor(@Nullable UUID uuid) {
		if (uuid == null) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && uuid.equals(mc.player.getUUID())) return mine();
		Entry e = LOOKS.get(uuid);
		return e == null ? null : e.look;
	}

	private static void tick(Minecraft mc) {
		if (++ticks % 40 != 0) return;
		ClientPacketListener net = mc.getConnection();
		if (net == null || mc.player == null || !Utils.isOnHypixel()) return;
		VoidSettings.Data d = VoidSettings.get();
		Map<String, UUID> names = new HashMap<>();
		List<UUID> ask = new ArrayList<>();
		long now = System.currentTimeMillis();
		for (PlayerInfo info : net.getOnlinePlayers()) {
			UUID id = info.getProfile().id();
			// real players only (Hypixel's tab list lines are fake players with other UUID versions)
			if (id == null || id.version() != 4) continue;
			names.put(info.getProfile().name(), id);
			Entry e = LOOKS.get(id);
			// your own uuid too: your look is local, but your badge comes from the server
			if ((e == null || now - e.at > KEEP_MS) && ask.size() < 100) ask.add(id);
		}
		byName = names;
		// once per start: send your look if it changed since the last time (or was never sent)
		if (!sentThisStart && ticks > 600) {
			sentThisStart = true;
			DemonNameLook.Look mine = mine();
			String json = mine == null ? "off" : DemonNameLook.toServer(mine).toString();
			if (!json.equals(d.nameSent)) upload(_ -> { });
			DemonAuras.sendIfChanged();
			DemonBuddies.sendIfChanged();
		}
		boolean wanted = d.namesOthersChat || d.namesOthersTab || d.namesOthersHead || d.aurasOthers || d.buddy.others;
		if (!wanted) ask.removeIf(id -> !id.equals(mc.player.getUUID()));
		if (ask.isEmpty() || busy || now - lastAsk < 5000) return;
		lastAsk = now;
		busy = true;
		JsonObject body = new JsonObject();
		JsonArray arr = new JsonArray();
		for (UUID id : ask) arr.add(id.toString().replace("-", ""));
		body.add("uuids", arr);
		CompletableFuture.runAsync(() -> {
			Map<UUID, Entry> got = new HashMap<>();
			try {
				String answer = Http.sendPostRequest(BASE + "/names", body.toString(), "application/json");
				JsonObject json = JsonParser.parseString(answer).getAsJsonObject();
				JsonObject styles = json.has("styles") && json.get("styles").isJsonObject() ? json.getAsJsonObject("styles") : null;
				JsonObject badges = json.has("badges") && json.get("badges").isJsonObject() ? json.getAsJsonObject("badges") : null;
				JsonObject extra = json.has("badgeLooks") && json.get("badgeLooks").isJsonObject() ? json.getAsJsonObject("badgeLooks") : null;
				JsonObject auras = json.has("auras") && json.get("auras").isJsonObject() ? json.getAsJsonObject("auras") : null;
				JsonObject buddies = json.has("buddies") && json.get("buddies").isJsonObject() ? json.getAsJsonObject("buddies") : null;
				long at = System.currentTimeMillis();
				for (UUID id : ask) {
					String key = id.toString().replace("-", "");
					String badge = badges != null && badges.has(key) && badges.get(key).isJsonPrimitive() ? badges.get(key).getAsString() : null;
					String text = null;
					String look = null;
					if (extra != null && extra.has(key) && extra.get(key).isJsonObject()) {
						JsonObject x = extra.getAsJsonObject(key);
						if (x.has("text") && x.get("text").isJsonPrimitive()) text = DemonBadges.cleanText(x.get("text").getAsString());
						if (x.has("look") && x.get("look").isJsonPrimitive()) look = x.get("look").getAsString();
					}
					got.put(id, new Entry(styles != null && styles.has(key) ? DemonNameLook.fromServer(styles.get(key)) : null,
							DemonBadges.known(badge) ? badge : null, text, DemonBadges.known(look) ? look : null, auras != null ? DemonAuras.Look.fromJson(auras.get(key)) : null,
							buddies != null ? DemonBuddyLook.fromJson(buddies.get(key)) : null, at));
				}
			} catch (Exception _) {
				// no connection or the server has no names yet: ask again later
				long at = System.currentTimeMillis() - KEEP_MS + 60_000;
				for (UUID id : ask) got.put(id, new Entry(null, null, null, null, null, null, at));
			} finally {
				Minecraft.getInstance().execute(() -> {
					LOOKS.putAll(got);
					busy = false;
				});
			}
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}

	// ---- drawing ----

	/** Name over a player's head (called every frame, so effects move smoothly). */
	public static @Nullable Component head(Entity entity, @Nullable Component original) {
		if (original == null || !(entity instanceof Player p)) return original;
		if (!showOthers(p.getUUID(), VoidSettings.get().namesOthersHead)) return original;
		DemonNameLook.Look look = lookFor(p.getUUID());
		if (look == null) return original;
		// over the head Demon runs before SBO colours the name tag, so it asks SBO first: SBO has a look here -> SBO's turn
		if (!overSbo(look) && sboHeadWants(p.getUUID(), original)) return original;
		return restyle(original, p.getGameProfile().name(), look, DemonNameLook.Where.HEAD, System.currentTimeMillis());
	}

	/** "Show my Demon name instead of my SBO name": from the look's owner (your own: your setting). */
	private static boolean overSbo(DemonNameLook.Look look) {
		return look.overSbo || look == mine() && VoidSettings.get().nameOverSbo;
	}

	private static java.lang.invoke.@Nullable MethodHandle sboHead;
	private static boolean sboHeadChecked;

	/** Whether SBO would colour this name tag (it changes it), so Demon leaves it to SBO. False without SBO. */
	private static boolean sboHeadWants(UUID player, Component tag) {
		if (!sboHeadChecked) {
			sboHeadChecked = true;
			try {
				Class<?> c = Class.forName("net.sbo.mod.customizer.SboCustomizer");
				Object instance = c.getField("INSTANCE").get(null);
				sboHead = java.lang.invoke.MethodHandles.publicLookup()
						.findVirtual(c, "colorNameTag", java.lang.invoke.MethodType.methodType(Component.class, UUID.class, Component.class))
						.bindTo(instance);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError _) {
				sboHead = null;
			}
		}
		if (sboHead == null) return false;
		try {
			return (Component) sboHead.invoke(player, tag) != tag;
		} catch (Throwable _) {
			return false;
		}
	}

	/** A player's line in the tab list (vanilla and Demon's tab). */
	public static Component tab(PlayerInfo info, Component original) {
		UUID id = info.getProfile().id();
		String name = info.getProfile().name();
		// Hypixel's tab list lines are fake entries ("!B-a" with their own uuid): the player is found by the name in the line
		String text = net.minecraft.ChatFormatting.stripFormatting(original.getString());
		if (text == null || name == null || !text.contains(name)) {
			Map.Entry<String, UUID> who = whoIn(text);
			if (who == null) return original;
			name = who.getKey();
			id = who.getValue();
		}
		if (!showOthers(id, VoidSettings.get().namesOthersTab)) return original;
		DemonNameLook.Look look = lookFor(id);
		return look == null ? original : made(restyle(original, name, look, DemonNameLook.Where.TAB, System.currentTimeMillis()));
	}

	/** Tab lines Demon just made (by identity), so the draw step below doesn't paint them twice. */
	private static final java.util.Set<Component> MADE = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

	private static Component made(Component line) {
		if (MADE.size() > 512) MADE.clear();
		MADE.add(line);
		return line;
	}

	/**
	 * The vanilla tab list, right when a name is drawn - after every other mod changed it. Some mods hand the tab list
	 * their own line instead of the one Demon made; this puts the look on that line too. Render thread only.
	 */
	public static Component tabDraw(Component line) {
		try {
			if (MADE.contains(line)) return line;
			String text = net.minecraft.ChatFormatting.stripFormatting(line.getString());
			Map.Entry<String, UUID> who = whoIn(text);
			if (who == null || !showOthers(who.getValue(), VoidSettings.get().namesOthersTab)) return line;
			DemonNameLook.Look look = lookFor(who.getValue());
			return look == null ? line : made(restyle(line, who.getKey(), look, DemonNameLook.Where.TAB, System.currentTimeMillis()));
		} catch (RuntimeException _) {
			return line;
		}
	}

	/** The player whose name stands in this line as a whole word: you first, then the players of the lobby. */
	private static final Map<String, Optional<Map.Entry<String, UUID>>> WHO = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Optional<Map.Entry<String, UUID>>> eldest) {
			return size() > 400;
		}
	};
	/** The lobby list WHO was filled for (a new list empties it). */
	private static Map<String, UUID> whoFor = Map.of();

	private static Map.@Nullable Entry<String, UUID> whoIn(@Nullable String text) {
		if (text == null || text.isEmpty()) return null;
		// the tab list asks every frame: one answer per line until the lobby changes
		synchronized (WHO) {
			if (whoFor != byName) {
				WHO.clear();
				whoFor = byName;
			}
			return WHO.computeIfAbsent(text, t -> Optional.ofNullable(searchWho(t))).orElse(null);
		}
	}

	private static Map.@Nullable Entry<String, UUID> searchWho(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			String me = mc.player.getGameProfile().name();
			if (find(text, me).nameFrom() >= 0) return Map.entry(me, mc.player.getUUID());
		}
		for (Map.Entry<String, UUID> e : byName.entrySet()) {
			if (text.contains(e.getKey()) && find(text, e.getKey()).nameFrom() >= 0) return e;
		}
		return null;
	}

	private static boolean showOthers(@Nullable UUID id, boolean setting) {
		Minecraft mc = Minecraft.getInstance();
		return setting || mc.player != null && mc.player.getUUID().equals(id);
	}

	/** A chat line (called by DemonChatNameMixin after SBO); never throws, the line is never lost. */
	public static Component chatLine(Component message) {
		try {
			rememberRank(message);
			return chat(message);
		} catch (RuntimeException e) {
			LOGGER.warn("[Demon] Custom name in chat failed", e);
			return message;
		}
	}

	/**
	 * Your own chat lines show your Hypixel rank ("[MVP+]") with its colours; Skyblock's name tag doesn't. Kept so the
	 * Customize name menu can show your name like chat does. Only the rank in front of your own name before the ": ".
	 */
	private static void rememberRank(Component message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		String name = mc.player.getGameProfile().name();
		List<Style> styles = new ArrayList<>();
		String text = flatten(message, styles);
		int colon = text.indexOf(": ");
		int at = text.indexOf(name);
		if (at < 0) return;
		Spots spots = find(text, name);
		if (spots.rankFrom() < 0 || spots.nameFrom() < 0) return;
		// your own chat line ("[545] [MVP+] You: ...") or a line that starts with you ("[MVP+] You slid into the lobby!")
		boolean ownLine = colon > 0 && colon <= 80 && spots.nameTo() <= colon;
		if (!ownLine && spots.rankFrom() != 0) return;
		List<Integer> colors = new ArrayList<>();
		for (int i = spots.rankFrom(); i < spots.rankTo() && i < styles.size(); i++) {
			colors.add(styles.get(i).getColor() == null ? 0xFFFFFF : styles.get(i).getColor().getValue());
		}
		String rank = text.substring(spots.rankFrom(), spots.rankTo()).trim();
		while (colors.size() > rank.length()) colors.remove(colors.size() - 1);
		VoidSettings.Data d = VoidSettings.get();
		if (rank.equals(d.lastRank) && colors.equals(d.lastRankColors)) return;
		d.lastRank = rank;
		d.lastRankColors = colors;
		VoidSettings.save();
	}

	/** Your rank as last seen in your own chat line, with its colours, or null when not seen yet. */
	public static @Nullable Component myRank() {
		VoidSettings.Data d = VoidSettings.get();
		if (d.lastRank == null || d.lastRank.isEmpty()) return null;
		MutableComponent out = Component.empty();
		for (int i = 0; i < d.lastRank.length(); i++) {
			int c = d.lastRankColors != null && i < d.lastRankColors.size() ? d.lastRankColors.get(i) : 0x55FFFF;
			out.append(Component.literal(d.lastRank.substring(i, i + 1)).withColor(c));
		}
		return out;
	}

	private static Component chat(Component message) {
		if (byName.isEmpty()) return message;
		String text = net.minecraft.ChatFormatting.stripFormatting(message.getString());
		int colon = text.indexOf(": ");
		if (colon < 0 || colon > 80) return message;
		VoidSettings.Data d = VoidSettings.get();
		Minecraft mc = Minecraft.getInstance();
		for (Map.Entry<String, UUID> e : byName.entrySet()) {
			int at = text.indexOf(e.getKey());
			if (at < 0 || at > colon) continue;
			boolean me = mc.player != null && e.getValue().equals(mc.player.getUUID());
			if (!me && !d.namesOthersChat) return message;
			DemonNameLook.Look look = lookFor(e.getValue());
			// chat lines stay as they are once written, so the still version of the colours
			return look == null ? message : restyle(message, e.getKey(), look, DemonNameLook.Where.CHAT, 0);
		}
		return message;
	}

	/**
	 * The line with level, rank and name in the look's colours. Everything else (and every letter of the text) stays as it
	 * was; if the name already has several colours, another mod paints it and the line is returned unchanged.
	 */
	public static Component restyle(Component original, String name, DemonNameLook.Look look, DemonNameLook.Where where, long now) {
		return restyle(original, name, look, where, now, false);
	}

	/** {@code preview}: the Customize menu - always shows the Demon look, even over a name SBO paints in the game. */
	public static Component restyle(Component original, String name, DemonNameLook.Look look, DemonNameLook.Where where, long now, boolean preview) {
		return restyle(original, name, look, where, now, preview, null);
	}

	/**
	 * {@code places} (4 x 2, or null): filled with where level, rank, name and symbol ended up in the returned text (boxes add
	 * characters), -1 for a part that isn't there.
	 */
	static Component restyle(Component original, String name, DemonNameLook.Look look, DemonNameLook.Where where, long now, boolean preview, int @Nullable [][] places) {
		List<Style> styles = new ArrayList<>();
		String s = flatten(original, styles);
		Spots spots;
		synchronized (SPOTS) {
			spots = SPOTS.computeIfAbsent(name + "|" + s, _ -> find(s, name));
		}
		if (places != null) for (int[] p : places) java.util.Arrays.fill(p, -1);
		if (spots.nameFrom < 0) return original;
		// another mod (SBO) already paints this name, level or rank: leave the whole line exactly as that mod made it
		// the owner of the look decides: "Show my Demon name instead of my SBO name" (your own: the setting)
		if (!preview && !overSbo(look) && (painted(styles, spots.nameFrom, spots.nameTo, true) || painted(styles, spots.levelFrom, spots.levelTo, false)
				|| painted(styles, spots.rankFrom, spots.rankTo, false))) return original;

		DemonNameLook.Part[] parts = {look.level, look.rank, look.name};
		int[][] ranges = {{spots.levelFrom, spots.levelTo}, {spots.rankFrom, spots.rankTo}, {spots.nameFrom, spots.nameTo}};
		MutableComponent out = Component.empty();
		int start = firstStart(ranges);
		int i = 0;
		int done = 0;
		while (i < s.length()) {
			if (i == start && !look.symbol.isEmpty() && shown(look.name, where)) {
				int col = DemonNameLook.colors(look.name)[0];
				out.append(Component.literal(look.symbol + " ").withStyle(Style.EMPTY.withColor(col)));
				if (places != null) places[3] = new int[]{done, done + look.symbol.length()};
				done += look.symbol.length() + 1;
			}
			int part = -1;
			for (int k = 0; k < 3; k++) {
				if (ranges[k][0] == i && ranges[k][1] > i && parts[k].active() && shown(parts[k], where)) part = k;
			}
			if (part >= 0) {
				int to = ranges[part][1];
				MutableComponent painted = DemonNameLook.paint(s.substring(i, to), parts[part], now, styles.get(i), where == DemonNameLook.Where.HEAD && !preview);
				out.append(painted);
				if (places != null) {
					int length = painted.getString().length();
					places[part] = new int[]{done, done + length};
					done += length;
				}
				i = to;
				continue;
			}
			// copy the next run of unchanged letters with their own style
			int j = i + 1;
			while (j < s.length() && styles.get(j).equals(styles.get(i)) && !startsAny(j, ranges) && j != start) j++;
			out.append(Component.literal(s.substring(i, j)).withStyle(styles.get(i)));
			if (places != null) for (int k = 0; k < 3; k++) {
				if (ranges[k][0] >= i && ranges[k][0] < j) places[k][0] = done + ranges[k][0] - i;
				if (ranges[k][1] > i && ranges[k][1] <= j) places[k][1] = done + ranges[k][1] - i;
			}
			done += j - i;
			i = j;
		}
		return out;
	}

	/** The 16 colours Hypixel uses; any other colour (a hex one, or several) means another mod painted these letters. */
	private static final java.util.Set<Integer> HYPIXEL_COLORS = java.util.Set.of(0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000,
			0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF);

	/**
	 * Whether another mod painted these letters: a colour Hypixel never uses, or - for the name, which Hypixel shows in one
	 * colour - several colours. Level and rank have several colours from Hypixel itself ("[" grey, "545" red; "[MVP" aqua, "+" red).
	 */
	private static boolean painted(List<Style> styles, int from, int to, boolean single) {
		if (from < 0) return false;
		Integer first = null;
		for (int i = from; i < to && i < styles.size(); i++) {
			Integer c = styles.get(i).getColor() == null ? null : styles.get(i).getColor().getValue();
			if (c == null) continue;
			if (!HYPIXEL_COLORS.contains(c)) return true;
			if (first == null) first = c;
			else if (single && !c.equals(first)) return true;
		}
		return false;
	}

	/**
	 * The letters of a line, each with its own style in {@code styles}. Hypixel sends some lines with old "§" colour codes
	 * inside the text; they become styles here, so the codes are never cut apart or shown as letters.
	 */
	static String flatten(Component line, List<Style> styles) {
		StringBuilder text = new StringBuilder();
		line.visit((style, part) -> {
			Style now = style;
			for (int i = 0; i < part.length(); i++) {
				char ch = part.charAt(i);
				if (ch == '\u00a7' && i + 1 < part.length()) {
					net.minecraft.ChatFormatting f = net.minecraft.ChatFormatting.getByCode(Character.toLowerCase(part.charAt(i + 1)));
					if (f != null) {
						now = f == net.minecraft.ChatFormatting.RESET ? style : now.applyLegacyFormat(f);
						i++;
						continue;
					}
				}
				styles.add(now);
				text.append(ch);
			}
			return Optional.empty();
		}, Style.EMPTY);
		return text.toString();
	}

	// ---- SBO's tab look, read every frame so it moves as smoothly as above the head ----

	private static java.lang.invoke.@Nullable MethodHandle sboTab;
	private static boolean sboChecked;

	/** Whether the tab list may read its line every frame: SBO is not there, or its tab look can be asked for. */
	public static boolean tabLive() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sbo")) return true;
		return sbo() != null;
	}

	private static java.lang.invoke.@Nullable MethodHandle sbo() {
		if (sboChecked) return sboTab;
		sboChecked = true;
		try {
			Class<?> c = Class.forName("net.sbo.mod.customizer.SboCustomizer");
			Object instance = c.getField("INSTANCE").get(null);
			sboTab = java.lang.invoke.MethodHandles.publicLookup()
					.findVirtual(c, "decorateTab", java.lang.invoke.MethodType.methodType(Component.class, PlayerInfo.class, Component.class))
					.bindTo(instance);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError _) {
			sboTab = null;
		}
		return sboTab;
	}

	/** The tab line with SBO's look on it (when SBO is there), then Demon's look (which leaves SBO-painted names alone). */
	public static Component tabLine(PlayerInfo info, Component raw) {
		Component line = raw;
		java.lang.invoke.MethodHandle h = sbo();
		if (h != null) {
			try {
				line = (Component) h.invoke(info, raw);
			} catch (Throwable _) {
				line = raw;
			}
		}
		return tab(info, line);
	}

	private static boolean shown(DemonNameLook.Part p, DemonNameLook.Where where) {
		return switch (where) {
			case HEAD -> p.head;
			case TAB -> p.tab;
			case CHAT -> p.chat;
		};
	}

	private static int firstStart(int[][] ranges) {
		for (int k = 0; k < 3; k++) if (ranges[k][0] >= 0) return ranges[k][0];
		return -1;
	}

	private static boolean startsAny(int j, int[][] ranges) {
		for (int[] r : ranges) if (r[0] == j) return true;
		return false;
	}

	/** Finds "[545]", "[MVP+]" and the name in a line like "[545] [MVP+] Grundsteuer: hi". */
	static Spots find(String s, String name) {
		int at = -1;
		int from = 0;
		while ((from = s.indexOf(name, from)) >= 0) {
			boolean before = from == 0 || !Character.isLetterOrDigit(s.charAt(from - 1)) && s.charAt(from - 1) != '_';
			int end = from + name.length();
			boolean after = end >= s.length() || !Character.isLetterOrDigit(s.charAt(end)) && s.charAt(end) != '_';
			if (before && after) {
				at = from;
				break;
			}
			from++;
		}
		if (at < 0) return new Spots(-1, -1, -1, -1, -1, -1);
		int rankFrom = -1;
		int rankTo = -1;
		String head = s.substring(Math.max(0, at - 16), at);
		Matcher m = RANK.matcher(head);
		if (m.find()) {
			rankFrom = at - head.length() + m.start();
			rankTo = rankFrom + m.group().stripTrailing().length();
		}
		int levelFrom = -1;
		int levelTo = -1;
		int searchEnd = rankFrom >= 0 ? rankFrom : at;
		String before = s.substring(Math.max(0, searchEnd - 12), searchEnd);
		Matcher lm = LEVEL.matcher(before);
		while (lm.find()) {
			levelFrom = searchEnd - before.length() + lm.start();
			levelTo = levelFrom + lm.group().length();
		}
		return new Spots(levelFrom, levelTo, rankFrom, rankTo, at, at + name.length());
	}

	/** Forget cached lines and looks (e.g. after changing your own look). */
	public static void refresh() {
		synchronized (SPOTS) {
			SPOTS.clear();
		}
	}
}
