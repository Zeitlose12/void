package de.hysky.skyblocker.voidmod;

import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.ProfileKeyPair;

import de.hysky.skyblocker.mixins.accessors.MinecraftAccessor;
import de.hysky.skyblocker.utils.Http;

/**
 * Proves to the Demon stats worker that the request really comes from the player whose stats are asked for - the same
 * way Skyblocker signs in to its own API.
 *
 * <p>Minecraft already holds a key pair that Mojang hands out to every player (it is used to sign chat). Demon signs a
 * short text ("demon|uuid|time") with it and sends the public half plus Mojang's signature of that public half. The
 * worker checks both against Mojang's public keys. <b>No password, no login token and no session ID ever leave the
 * game</b> - only your UUID, the public key and two signatures, which are worthless to anyone else after 5 minutes.
 */
public final class DemonAuth {
	private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

	private DemonAuth() {}

	/** Body for a worker request (called off the game thread), or null when the game has no Mojang key pair (offline account). */
	public static @Nullable String body(String uuid) {
		try {
			Optional<ProfileKeyPair> pair = ((MinecraftAccessor) Minecraft.getInstance()).getProfileKeyPairManagerField()
					.prepareKeyPair().get(10, TimeUnit.SECONDS);
			if (pair.isEmpty() || pair.get().publicKey().data().hasExpired()) return null;
			ProfileKeyPair keys = pair.get();
			String data = "demon|" + uuid.toLowerCase(Locale.ROOT).replace("-", "") + "|" + System.currentTimeMillis();
			Signature sig = Signature.getInstance("SHA256withRSA");
			sig.initSign(keys.privateKey());
			sig.update(data.getBytes(StandardCharsets.UTF_8));

			JsonObject o = new JsonObject();
			o.addProperty("publicKey", Base64.getEncoder().encodeToString(keys.publicKey().data().key().getEncoded()));
			o.addProperty("keySignature", Base64.getEncoder().encodeToString(keys.publicKey().data().keySignature()));
			o.addProperty("expiresAt", keys.publicKey().data().expiresAt().toEpochMilli());
			o.addProperty("data", data);
			o.addProperty("signature", Base64.getEncoder().encodeToString(sig.sign()));
			return o.toString();
		} catch (Exception _) {
			return null;
		}
	}

	/** Asks the worker: signed when possible (works for everyone), else the plain request (only for UUIDs on the worker's list). */
	public static String request(String url, String uuid) throws Exception {
		String body = body(uuid);
		String answer = body != null ? Http.sendPostRequest(url, body, "application/json") : Http.sendGetRequest(url);
		// the worker says how the Mojang check went: written to latest.log when it didn't pass
		try {
			com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(answer).getAsJsonObject();
			String check = o.has("check") ? o.get("check").getAsString() : o.has("error") ? o.get("error").getAsString() : "ok";
			if (!"ok".equals(check)) LOGGER.warn("[Demon] Stats worker sign-in check: {} (key pair: {})", check, body != null ? "yes" : "none");
		} catch (RuntimeException _) {
			// not JSON: nothing to log
		}
		return answer;
	}
}
