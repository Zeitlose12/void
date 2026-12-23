package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.player.Player;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.Http;
import de.hysky.skyblocker.utils.Utils;

/**
 * Cosmetics: free auras around players, only for looks. Your own is chosen in /demon → Settings → Cosmetics and shows in
 * third person (F5) only; other Demon players see it on you. Theirs come with the names from the Demon worker (one request
 * for both). Never on invisible players, so an aura gives nobody away.
 */
public final class DemonAuras {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** At most this many other players with an aura at once: the nearest ones. */
	private static final int MOST = 8;
	public static final String NONE = "NONE";

	/** Set while Minecraft draws a player inside a menu (GuiEntityRendererMixin). */
	public static boolean inMenu;

	private static Set<UUID> near = Set.of();
	private static int ticks;

	/** An aura as it is drawn and sent; amount, speed and size in percent. */
	public record Look(String id, int color, int amount, int speed, int size) {
		public Look {
			amount = Math.max(50, Math.min(150, amount));
			speed = Math.max(30, Math.min(200, speed));
			size = Math.max(80, Math.min(125, size));
			color &= 0xFFFFFF;
		}

		public JsonObject toJson() {
			JsonObject o = new JsonObject();
			o.addProperty("id", id);
			o.addProperty("color", hex(color));
			o.addProperty("amount", amount);
			o.addProperty("speed", speed);
			o.addProperty("size", size);
			return o;
		}

		/** From the server; null for anything this version doesn't know. */
		public static @Nullable Look fromJson(@Nullable JsonElement e) {
			try {
				if (e == null || !e.isJsonObject()) return null;
				JsonObject o = e.getAsJsonObject();
				DemonAuraMotion.Aura a = DemonAuraMotion.byId(o.get("id").getAsString());
				if (a == null) return null;
				Integer c = o.has("color") ? VoidNameStyle.color(o.get("color").getAsString()) : null;
				return new Look(a.id(), c == null ? a.colors()[0] : c, number(o, "amount"), number(o, "speed"), number(o, "size"));
			} catch (RuntimeException _) {
				return null;
			}
		}

		private static int number(JsonObject o, String key) {
			return o.has(key) ? o.get(key).getAsInt() : 100;
		}
	}

	private DemonAuras() {}

	public static String hex(int color) {
		return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
	}

	@Init
	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((_, renderer, helper, _) -> {
			if (renderer instanceof AvatarRenderer<?> players) helper.register(new DemonAuraLayer(players));
		});
		ClientTickEvents.END_CLIENT_TICK.register(DemonAuras::tick);
	}

	/** The colour you picked for an aura (or its first ready-made one). */
	public static int colorOf(DemonAuraMotion.Aura aura) {
		VoidSettings.Data d = VoidSettings.get();
		String own = d.auraColors == null ? null : d.auraColors.get(aura.id());
		Integer c = own == null ? null : VoidNameStyle.color(own);
		return c == null ? aura.colors()[0] : c;
	}

	/** The aura you wear, or null. */
	public static @Nullable Look mine() {
		VoidSettings.Data d = VoidSettings.get();
		if (!d.auraOn) return null;
		DemonAuraMotion.Aura a = DemonAuraMotion.byId(String.valueOf(d.aura));
		return a == null ? null : new Look(a.id(), colorOf(a), d.auraAmount, d.auraSpeed, d.auraSize);
	}

	/** The aura to draw around this player in the world right now, or null. */
	static @Nullable Look lookFor(@Nullable UUID player) {
		Minecraft mc = Minecraft.getInstance();
		if (player == null || mc.player == null) return null;
		VoidSettings.Data d = VoidSettings.get();
		if (d.aurasHideDungeons && Utils.isInDungeons()) return null;
		if (player.equals(mc.player.getUUID())) return mc.options.getCameraType().isFirstPerson() ? null : mine();
		return d.aurasOthers && near.contains(player) ? DemonNames.auraOf(player) : null;
	}

	/** Twice a second: the nearest players who wear an aura. */
	private static void tick(Minecraft mc) {
		if (++ticks % 10 != 0) return;
		if (mc.level == null || mc.player == null || !VoidSettings.get().aurasOthers) {
			near = Set.of();
			return;
		}
		List<Player> wearing = new ArrayList<>();
		for (Player p : mc.level.players()) {
			if (p != mc.player && DemonNames.auraOf(p.getUUID()) != null) wearing.add(p);
		}
		if (wearing.isEmpty()) {
			near = Set.of();
			return;
		}
		wearing.sort(Comparator.comparingDouble(p -> p.distanceToSqr(mc.player)));
		Set<UUID> now = new HashSet<>();
		for (Player p : wearing.subList(0, Math.min(MOST, wearing.size()))) now.add(p.getUUID());
		near = now;
	}

	private static String wire() {
		Look l = mine();
		return l == null ? "" : l.toJson().toString();
	}

	/** Once per start: sends your aura again if the server doesn't have this one yet. */
	static void sendIfChanged() {
		if (!wire().equals(VoidSettings.get().auraSent)) upload(_ -> { });
	}

	/** Sends your aura to the Demon server (or takes it off there); {@code done} gets null or a short reason. */
	public static void upload(java.util.function.Consumer<@Nullable String> done) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			done.accept("Join a server first");
			return;
		}
		String uuid = mc.player.getUUID().toString().replace("-", "");
		String wire = wire();
		JsonElement aura = wire.isEmpty() ? JsonNull.INSTANCE : JsonParser.parseString(wire);
		CompletableFuture.runAsync(() -> {
			String error = null;
			try {
				String auth = DemonAuth.body(uuid);
				if (auth == null) {
					error = "Your account has no Mojang key (offline?)";
				} else {
					JsonObject body = JsonParser.parseString(auth).getAsJsonObject();
					body.add("aura", aura);
					JsonObject o = JsonParser.parseString(Http.sendPostRequest(DemonNames.BASE + "/aura?uuid=" + uuid, body.toString(), "application/json")).getAsJsonObject();
					if (o.has("error")) error = "Demon server: " + o.get("error").getAsString();
				}
			} catch (Exception e) {
				LOGGER.warn("[Demon] Could not send your aura", e);
				error = "No connection to the Demon server";
			}
			String err = error;
			mc.execute(() -> {
				if (err == null) {
					VoidSettings.get().auraSent = wire;
					VoidSettings.save();
				}
				done.accept(err);
			});
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}
}
