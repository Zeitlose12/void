package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/** Skins for the Mini-Me by Minecraft name. Minecraft itself asks Mojang for them (like for player heads) and keeps them. */
final class DemonBuddySkins {
	record Skin(Identifier texture, boolean slim) {}

	private static final Map<String, Skin> READY = new HashMap<>();
	private static final Map<String, Long> ASKED = new HashMap<>();

	private static int version;

	private DemonBuddySkins() {}

	/** Goes up with every loaded skin, so pictures that show one are drawn again. */
	static int version() {
		return version;
	}

	static boolean valid(@Nullable String name) {
		return name != null && name.matches("[A-Za-z0-9_]{1,16}");
	}

	/** The skin, or your own until it is there; null outside a world. */
	static @Nullable Skin get(String name) {
		Minecraft mc = Minecraft.getInstance();
		Skin s = READY.get(name);
		if (s != null) return s;
		long now = System.currentTimeMillis();
		if (valid(name) && now - ASKED.getOrDefault(name, 0L) > 60_000) {
			if (ASKED.size() > 200) ASKED.clear();
			ASKED.put(name, now);
			mc.playerSkinRenderCache().lookup(ResolvableProfile.createUnresolved(name)).thenAccept(found -> mc.execute(() -> found.ifPresent(info -> {
				if (READY.size() > 100) READY.clear();
				READY.put(name, of(info.playerSkin()));
				version++;
			})));
		}
		return mc.player == null ? null : of(mc.player.getSkin());
	}

	private static Skin of(PlayerSkin skin) {
		return new Skin(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM);
	}
}
