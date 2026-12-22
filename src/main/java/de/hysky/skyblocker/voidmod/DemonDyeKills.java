package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.events.PlaySoundEvents;
import de.hysky.skyblocker.events.ServerTickCallback;
import de.hysky.skyblocker.events.SkyblockEvents;
import de.hysky.skyblocker.skyblock.slayers.SlayerManager;
import de.hysky.skyblocker.utils.Location;
import de.hysky.skyblocker.utils.Utils;

/**
 * Demon: counts dye kills while you play, so the progress on the HUD goes up with every kill instead of once an hour.
 * How a kill is recognised comes from DyeAddons by Anlg (Apache-2.0): the kill sound plus the name tag that reached 0
 * health or vanished. Slayer bosses count with "SLAYER QUEST COMPLETE!", minibosses and dragons with their "DOWN!" line.
 * Only reads name tags, sounds and chat - it never clicks or sends anything.
 */
public final class DemonDyeKills {
	/** "[Lv240] ✿ Exalted Minos Champion 1.5M/1.5M❤" - the name and the health left */
	static final Pattern NAME_TAG = Pattern.compile("([A-Za-z][A-Za-z' -]*?) ([\\d.,]+)([KMBkmb]?)(?:/|❤)");
	static final Pattern MAGIC_FIND = Pattern.compile("\\(\\+([\\d.,]+)%? ?\\S? ?Magic Find\\)$");
	static final Pattern DOWN = Pattern.compile("[A-Z' ]+ DOWN!");
	static final Pattern DUG = Pattern.compile("[A-Za-z ]+! You dug out(?: a| an)? ([A-Za-z ]+)!");
	static final Pattern COCOON = Pattern.compile("CAUGHT! You cocooned an? ([A-Za-z ]+)!");
	private static final List<String> MYTHO_PREFIXES = List.of("Blessed ", "Stalwart ", "Venerable ", "Exalted ", "Empyrean ");
	private static final float KILL_PITCH = 1.4920635f;
	private static final int WINDOW = 3;
	private static final double RADIUS_SQR = 20 * 20;

	private static final String MYTHO = " Mythological Creatures";
	/** area -> mob name -> the stat it counts for */
	private static final Map<Location, Map<String, String>> MOBS = Map.of(
			Location.HUB, mobs(
					"Common" + MYTHO, List.of("Minos Hunter", "Bagheera", "Azrael"),
					"Uncommon" + MYTHO, List.of("Stranded Nymph", "Cretan Bull"),
					"Rare" + MYTHO, List.of("Harpy", "Gaia Construct"),
					"Epic" + MYTHO, List.of("Minotaur", "Minos Champion"),
					"Legendary" + MYTHO, List.of("Sphinx", "Minos Inquisitor"),
					"Mythic" + MYTHO, List.of("Manticore", "King Minos")),
			Location.CRIMSON_ISLE, mobs(
					"T1 Mob Kills", List.of("Blaze", "Bezal", "Mutated Blaze", "Magma Cube", "Pack Magma Cube", "Flaming Spider", "Kada Knight",
							"Magma Cube Rider", "Mushroom Bull", "Wither Skeleton", "Wither Spectre", "Flare"),
					// since 0.27.3 without the barbarians and mages, with Wither Guards and Ashfang's blazes
					"T2 Mob Kills", List.of("Ghast", "Dive Ghast", "Unstable Magma", "Magma Glare", "Millennia-Aged Blaze", "Smoldering Blaze",
							"Wither Guard", "Ashfang Acolyte", "Ashfang Follower", "Ashfang Underling"),
					"T3 Mob Kills", List.of("Matcho", "Hellwisp", "Vanquisher", "Cinderbat")),
			Location.THE_END, mobs(
					"T1 Mob Kills", List.of("Enderman", "Endermite", "Obsidian Defender", "Seer", "Zealot", "Zealot Bruiser"),
					"T2 Mob Kills", List.of("Nest Endermite", "Voidling Extremist", "Voidling Fanatic"),
					"T3 Mob Kills", List.of("Special Zealot")));
	private static final Map<Location, String> AREA_DYE = Map.of(Location.HUB, "MYTHOLOGICAL", Location.CRIMSON_ISLE, "CYCLAMEN", Location.THE_END, "PEARLESCENT");

	/** A name tag of a mob that counts for a dye. */
	private static final class Tag {
		final ArmorStand stand;
		final String mob;
		/** dug out by you (someone else's Diana mob counts as lootshare) */
		final boolean own;

		Tag(ArmorStand stand, String mob, boolean own) {
			this.stand = stand;
			this.mob = mob;
			this.own = own;
		}
	}

	private static final Map<Integer, Tag> TAGS = new HashMap<>();
	private static final Set<Integer> COUNTED = new HashSet<>();
	/** Diana mobs you dug out whose name tag hasn't shown up yet */
	private static final List<String> DUG_OUT = new ArrayList<>();
	private static int serverTick;
	private static int soundTick = Integer.MIN_VALUE / 2;
	/** name tags of mobs that don't count for a dye: only to know when one of them died */
	private static final Set<Integer> OTHERS = new HashSet<>();
	/** a mob that just died: the dye it counts for, null for every other mob */
	private record Death(int tick, @Nullable String dye) {}
	/** a drop message whose mob isn't known yet (the message can come a moment before the name tag is gone) */
	private record PendingDrop(int tick, double magicFind, boolean slayer) {}
	private static final List<Death> DEATHS = new ArrayList<>();
	private static final List<PendingDrop> DROPS = new ArrayList<>();
	/** How far a mob's death and its drop message may be apart (server ticks). */
	private static final int DROP_WINDOW = 10;
	private static final int BOSS_WINDOW = 60;
	private static int bossTick = Integer.MIN_VALUE / 2;
	private static @Nullable String bossDye;
	private static int clientTicks;

	private DemonDyeKills() {}

	private static Map<String, String> mobs(Object... pairs) {
		Map<String, String> out = new HashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			for (Object mob : (List<?>) pairs[i + 1]) out.put((String) mob, (String) pairs[i]);
		}
		return Map.copyOf(out);
	}

	@Init
	public static void init() {
		PlaySoundEvents.FROM_SERVER.register(DemonDyeKills::onSound);
		ServerTickCallback.EVENT.register(() -> {
			serverTick++;
			if (!DROPS.isEmpty() || !DEATHS.isEmpty()) matchDrops();
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, _) -> onRemoved(entity));
		ClientPlayConnectionEvents.JOIN.register((_, _, _) -> clear());
		SkyblockEvents.LOCATION_CHANGE.register(_ -> clear());
		// the counts are written now and then, not with every kill
		ClientTickEvents.END_CLIENT_TICK.register(_ -> {
			if (++clientTicks % 600 == 0) DemonDyes.saveIfDirty();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> DemonDyes.saveIfDirty());
		ClientLifecycleEvents.CLIENT_STOPPING.register(_ -> DemonDyes.saveIfDirty());
	}

	private static void clear() {
		TAGS.clear();
		COUNTED.clear();
		DUG_OUT.clear();
		OTHERS.clear();
		DEATHS.clear();
		DROPS.clear();
	}

	// ---- kills -------------------------------------------------------------------------------------------

	private static void onSound(ClientboundSoundPacket packet) {
		if (Math.abs(packet.getPitch() - KILL_PITCH) < 1e-4f && packet.getSound().value().location().equals(SoundEvents.EXPERIENCE_ORB_PICKUP.location())) {
			soundTick = serverTick;
		}
	}

	private static boolean killSound() {
		return serverTick >= soundTick && serverTick - soundTick <= WINDOW;
	}

	/** A name tag appeared or changed (called for every armor stand update, so it leaves as early as possible). */
	public static void onNameTag(ArmorStand stand) {
		Map<String, String> mobs = MOBS.get(Utils.getLocation());
		if (mobs == null) return;
		Component name = stand.getCustomName();
		if (name == null) return;
		int id = stand.getId();
		if (COUNTED.contains(id)) return;
		String text = name.getString();
		if (text.indexOf('❤') < 0) return;
		boolean other = OTHERS.contains(id);
		// most updates are mobs that don't count and are still alive
		if (other && !killSound()) return;
		Matcher m = NAME_TAG.matcher(ChatFormatting.stripFormatting(text));
		if (!m.find()) return;
		Tag tag = TAGS.get(id);
		if (tag == null) {
			String mob = plainMob(m.group(1));
			if (!mobs.containsKey(mob)) {
				if (isZero(m.group(2)) && killSound()) {
					OTHERS.remove(id);
					COUNTED.add(id);
					DEATHS.add(new Death(serverTick, null));
				} else {
					OTHERS.add(id);
				}
				return;
			}
			OTHERS.remove(id);
			boolean diana = Utils.getLocation() == Location.HUB;
			tag = new Tag(stand, mob, !diana || DUG_OUT.remove(mob));
			TAGS.put(id, tag);
		}
		if (isZero(m.group(2)) && killSound()) killed(id, tag);
	}

	private static void onRemoved(Entity entity) {
		if (!(entity instanceof ArmorStand)) return;
		COUNTED.remove(entity.getId());
		if (OTHERS.remove(entity.getId())) {
			if (killSound()) DEATHS.add(new Death(serverTick, null));
			return;
		}
		Tag tag = TAGS.get(entity.getId());
		if (tag == null) return;
		if (killSound()) {
			killed(entity.getId(), tag);
			COUNTED.remove(entity.getId());
			return;
		}
		TAGS.remove(entity.getId());
		// out of sight, not dead: it is still yours when it comes back
		if (tag.own && Utils.getLocation() == Location.HUB) DUG_OUT.add(tag.mob);
	}

	private static void killed(int id, Tag tag) {
		TAGS.remove(id);
		COUNTED.add(id);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || tag.stand.distanceToSqr(mc.player) > RADIUS_SQR) return;
		Location area = Utils.getLocation();
		Map<String, String> mobs = MOBS.get(area);
		String stat = mobs == null ? null : mobs.get(tag.mob);
		if (stat == null) return;
		DEATHS.add(new Death(serverTick, AREA_DYE.get(area)));
		DemonDyes.count(AREA_DYE.get(area), tag.own ? stat : stat + " (Lootshare)", 1, true);
	}

	static boolean isZero(String health) {
		for (int i = 0; i < health.length(); i++) {
			char c = health.charAt(i);
			if (c >= '1' && c <= '9') return false;
		}
		return true;
	}

	/** "Exalted Minos Champion" -> "Minos Champion" */
	static String plainMob(String name) {
		for (String p : MYTHO_PREFIXES) if (name.startsWith(p)) return name.substring(p.length());
		return name;
	}

	// ---- chat --------------------------------------------------------------------------------------------

	/** Every server chat line, straight from the packet (DemonChatPacketMixin). */
	public static void onChat(Component message) {
		if (!Utils.isOnSkyblock()) return;
		String raw = ChatFormatting.stripFormatting(message.getString());
		if (raw == null) return;
		String text = raw.trim();
		Location area = Utils.getLocation();
		if (text.equals("SLAYER QUEST COMPLETE!") || text.equals("NICE! SLAYER BOSS SLAIN!")) {
			SlayerManager.SlayerQuest quest = SlayerManager.getSlayerQuest();
			String dye = quest == null ? null : slayerDye(quest.slayerType.bossName);
			bossDye = dye;
			bossTick = serverTick;
			if (!text.equals("SLAYER QUEST COMPLETE!")) return;
			if (dye != null) DemonDyes.count(dye, "T" + (quest.slayerTier.ordinal() + 1) + " " + quest.slayerType.bossName + " Kills", 1, true,
					DemonRngMeter.dyeBoost(quest.slayerType.name(), dye));
			return;
		}
		if (text.endsWith("Magic Find)")) {
			magicFind(text);
			return;
		}
		if (text.endsWith("DOWN!") && DOWN.matcher(text).matches()) {
			if (area == Location.CRIMSON_ISLE) DemonDyes.count("CYCLAMEN", "Miniboss Kills", 1, false);
			// superior dragons count 4x, like in the stats from the API
			else if (area == Location.THE_END) DemonDyes.count("PEARLESCENT", "Boss Kills", text.contains("SUPERIOR") ? 4 : 1, false);
			return;
		}
		if (area != Location.HUB) return;
		Matcher dug = DUG.matcher(text);
		if (dug.matches()) {
			DUG_OUT.add(dug.group(1).equals("Siamese Lynxes") ? "Bagheera" : dug.group(1));
			return;
		}
		Matcher cocoon = COCOON.matcher(text);
		if (cocoon.matches()) DUG_OUT.add(plainMob(cocoon.group(1)));
	}

	/** The Magic Find in a drop message is what really counted for that mob (with bestiary, slayer and weapon bonuses). */
	private static void magicFind(String text) {
		boolean slayer = text.startsWith("VERY RARE DROP!") || text.startsWith("CRAZY RARE DROP!") || text.startsWith("INSANE DROP!");
		if (!slayer && !(text.startsWith("RARE DROP!") && MOBS.containsKey(Utils.getLocation()))) return;
		Matcher m = MAGIC_FIND.matcher(text);
		if (m.find()) DROPS.add(new PendingDrop(serverTick, DemonDyes.parse(m.group(1)), slayer));
	}

	/**
	 * Finds the mob each drop message belongs to and takes its Magic Find only if that mob counts for the dye. A zombie
	 * killed in between doesn't change anything, and when both died in the same moment the message is left out - the next
	 * clear one brings the number.
	 */
	private static void matchDrops() {
		DROPS.removeIf(drop -> {
			if (serverTick - drop.tick() < (drop.slayer() ? BOSS_WINDOW : DROP_WINDOW)) return false;
			String dye = drop.slayer() ? Math.abs(bossTick - drop.tick()) <= BOSS_WINDOW ? bossDye : null : dyeOf(drop.tick());
			if (dye != null) DemonDyes.dropMagicFind(dye, drop.magicFind());
			return true;
		});
		DEATHS.removeIf(death -> serverTick - death.tick() > 3 * DROP_WINDOW);
	}

	/** The dye of the mob that died closest to this tick, null if it was another mob or can't be told. */
	private static @Nullable String dyeOf(int tick) {
		int best = DROP_WINDOW + 1;
		String dye = null;
		for (Death death : DEATHS) {
			int away = Math.abs(death.tick() - tick);
			if (away > best || away > DROP_WINDOW) continue;
			dye = away == best && !java.util.Objects.equals(dye, death.dye()) ? null : death.dye();
			best = away;
		}
		return dye;
	}

	static @Nullable String slayerDye(String boss) {
		return switch (boss) {
			case "Revenant Horror" -> "MATCHA";
			case "Tarantula Broodfather" -> "BRICK_RED";
			case "Sven Packmaster" -> "CELESTE";
			case "Voidgloom Seraph" -> "BYZANTIUM";
			case "Inferno Demonlord" -> "FLAME";
			case "Riftstalker Bloodfiend" -> "SANGRIA";
			default -> null;
		};
	}
}
