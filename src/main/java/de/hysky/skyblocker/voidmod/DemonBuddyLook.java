package de.hysky.skyblocker.voidmod;

import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

/** What a buddy looks like - everything other players get to know about it. Hat, face and neck: "" = nothing. */
public record DemonBuddyLook(boolean mini, int color, String skin, String hat, String face, String neck, int size, boolean left) {
	/** Something to wear: its key and its name in the menu. */
	public record Wear(String id, String name) {}

	public static final List<Wear> HATS = List.of(new Wear("santa", "Santa hat"), new Wear("antlers", "Antlers"), new Wear("pumpkin", "Pumpkin"), new Wear("witch", "Witch hat"),
			new Wear("party", "Party hat"), new Wear("crown", "Crown"), new Wear("flowers", "Flower crown"), new Wear("straw", "Straw hat"), new Wear("miner", "Miner helmet"),
			new Wear("bunny", "Bunny ears"), new Wear("beanie", "Beanie"), new Wear("laurel", "Diana laurel"));
	public static final List<Wear> FACES = List.of(new Wear("shades", "Sunglasses"), new Wear("hearts", "Heart glasses"), new Wear("monocle", "Monocle"), new Wear("patch", "Eye patch"));
	public static final List<Wear> NECKS = List.of(new Wear("scarf", "Striped scarf"), new Wear("bow", "Bow tie"), new Wear("medal", "Coin necklace"), new Wear("bell", "Little bell"));

	public DemonBuddyLook {
		color &= 0xFFFFFF;
		skin = DemonBuddySkins.valid(skin) ? skin : "";
		hat = known(HATS, hat);
		face = known(FACES, face);
		neck = known(NECKS, neck);
		size = Math.max(60, Math.min(150, size));
	}

	private static String known(List<Wear> all, @Nullable String id) {
		for (Wear w : all) if (w.id().equals(id)) return id;
		return "";
	}

	public DemonBuddyLook wearing(String newHat, String newFace, String newNeck) {
		return new DemonBuddyLook(mini, color, skin, newHat, newFace, newNeck, size, left);
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("mini", mini);
		o.addProperty("color", DemonAuras.hex(color));
		o.addProperty("skin", mini ? skin : "");
		o.addProperty("hat", hat);
		o.addProperty("face", face);
		o.addProperty("neck", neck);
		o.addProperty("size", size);
		o.addProperty("left", left);
		return o;
	}

	/** From the server; unknown clothes are left out, anything broken gives null. */
	public static @Nullable DemonBuddyLook fromJson(@Nullable JsonElement e) {
		try {
			if (e == null || !e.isJsonObject()) return null;
			JsonObject o = e.getAsJsonObject();
			Integer c = VoidNameStyle.color(o.get("color").getAsString());
			return new DemonBuddyLook(o.get("mini").getAsBoolean(), c == null ? 0xFFFFFF : c, o.get("skin").getAsString(), o.get("hat").getAsString(),
					o.get("face").getAsString(), o.get("neck").getAsString(), o.get("size").getAsInt(), o.get("left").getAsBoolean());
		} catch (RuntimeException _) {
			return null;
		}
	}
}
