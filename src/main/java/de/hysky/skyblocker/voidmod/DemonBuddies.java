package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.events.SkyblockEvents;
import de.hysky.skyblocker.skyblock.StatusBarTracker;
import de.hysky.skyblocker.utils.Constants;
import de.hysky.skyblocker.utils.Http;
import de.hysky.skyblocker.utils.Utils;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

/**
 * The buddy: a small dye (or a small you) that walks next to you in third person and stands next to your inventory. Only for
 * looks: it reads what your player is doing and plays the matching animation, it never does anything in the game itself.
 * In first person there can be a small one on the HUD (DemonBuddyHud). Never next to an invisible player.
 */
public final class DemonBuddies {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int MOST = 6;
	private static final double FAR = 32;
	private static final long SWING_MS = 900;
	/** Burrows are dug with single clicks: it keeps digging between two of them instead of starting over each time. */
	private static final long DIG_MS = 2500;
	private static final String[] PLAYFUL = {"poke", "dance", "flip"};

	/** What one player's buddy is doing. */
	static final class Mind {
		String doing = "still";
		long since = System.currentTimeMillis();
		private long swungAt;
		/** What the last swing was, worked out once per swing. */
		private String work = "combat";
		private long workAt;
		private int air;
		// where it is in the world
		double x;
		double y;
		double z;
		float yaw;
		long seen;
	}

	private static final Map<UUID, Mind> MINDS = new HashMap<>();
	private static Set<UUID> near = Set.of();
	private static int ticks;
	/** A short reaction of your own buddy: the animation and its time. */
	private static @Nullable String special;
	private static long specialFrom;
	private static long specialTill;
	private static int clicks;
	private static long bossAt;
	/** What you are hitting right now, for the small buddy of first person: the middle of a block, or a mob. */
	private static @Nullable Vec3 target;
	private static @Nullable Entity targetMob;
	private static long targetAt;

	private DemonBuddies() {}

	@Init
	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((_, renderer, helper, _) -> {
			if (renderer instanceof AvatarRenderer<?> players) helper.register(new DemonBuddyLayer(players));
		});
		ClientTickEvents.END_CLIENT_TICK.register(DemonBuddies::tick);
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay && settings().on) onChat(message.getString());
			return true;
		});
		SkyblockEvents.JOIN.register(() -> trigger("join"));
		// /demon buddy (and /demon buddy on, /demon buddy off)
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, _) -> dispatcher.register(ClientCommands.literal(SkyblockerMod.NAMESPACE)
				.then(ClientCommands.literal("buddy")
						.executes(Scheduler.queueOpenScreenCommand(() -> new DemonBuddyScreen(null)))
						.then(ClientCommands.literal("on").executes(_ -> switchTo(true)))
						.then(ClientCommands.literal("off").executes(_ -> switchTo(false))))));
	}

	static DemonBuddySettings settings() {
		return VoidSettings.get().buddy;
	}

	private static int switchTo(boolean on) {
		settings().on = on;
		changed();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Constants.PREFIX.get().append(Component.literal(on ? "Your buddy is here. Open your inventory or press F5." : "Your buddy is gone. /demon buddy on brings it back.")
					.withStyle(ChatFormatting.GRAY)));
		}
		if (on) trigger("join");
		return 1;
	}

	/** Saves, and tells the server if others would see a difference. */
	static void changed() {
		VoidSettings.save();
		sendIfChanged();
	}

	// ---- what it does ----

	/** Your own buddy reacts to something ("dyedrop", "click", ...). */
	static void trigger(String what) {
		DemonBuddySettings s = settings();
		if (!s.on) return;
		String anim = s.animation(what);
		if ("none".equals(anim)) return;
		if ("playful".equals(anim)) anim = PLAYFUL[clicks++ % PLAYFUL.length];
		if ("random".equals(anim)) anim = idle(s.idle, System.currentTimeMillis());
		play(anim);
	}

	static void play(String anim) {
		DemonBuddyMotion.Anim a = DemonBuddyMotion.byId(anim);
		if (a == null) return;
		special = anim;
		specialFrom = System.currentTimeMillis();
		specialTill = specialFrom + (long) ((a.length() > 0 ? a.length() : 3.4) * 1000);
	}

	static boolean reacting() {
		if (special != null && System.currentTimeMillis() >= specialTill) special = null;
		return special != null;
	}

	private static String idle(List<String> pool, long now) {
		long slot = now / 5200;
		// quiet breathing in between
		if (pool.isEmpty() || slot % 2 == 0) return "breathe";
		return pool.get((int) (DemonBuddyMotion.rnd(slot % 100_000, 3, 0) * pool.size()) % pool.size());
	}

	/** An animation and how long it has been running (seconds). */
	record Now(String anim, double t) {}

	/** Your own buddy; {@code menu}: next to the inventory it is always standing around. */
	static Now mine(boolean menu) {
		long now = System.currentTimeMillis();
		if (reacting() && special != null) return new Now(special, (now - specialFrom) / 1000.0);
		Minecraft mc = Minecraft.getInstance();
		Mind m = menu || mc.player == null ? null : MINDS.get(mc.player.getUUID());
		DemonBuddySettings s = settings();
		return at(m == null ? "still" : m.doing, m == null ? 0 : m.since, s, now);
	}

	private static Now at(String doing, long since, @Nullable DemonBuddySettings s, long now) {
		String anim = s == null ? DemonBuddySettings.WHEN.get(doing)[1] : s.animation(doing);
		if ("random".equals(anim)) {
			anim = idle(s == null ? DemonBuddySettings.IDLE : s.idle, now);
			// each idle animation starts at its beginning, breathing just goes on
			return new Now(anim, "breathe".equals(anim) ? now % 3_600_000 / 1000.0 : now % 5200 / 1000.0);
		}
		if ("playful".equals(anim)) anim = "dance";
		if (DemonBuddyMotion.byId(anim) == null) anim = "breathe";
		return new Now(anim, (now - since) % 3_600_000 / 1000.0);
	}

	/** The look of this player's buddy in the world, or null. */
	static @Nullable DemonBuddyLook lookFor(@Nullable UUID player) {
		Minecraft mc = Minecraft.getInstance();
		if (player == null || mc.player == null) return null;
		DemonBuddySettings s = settings();
		if (s.hideDungeons && Utils.isInDungeons()) return null;
		if (player.equals(mc.player.getUUID())) return s.on && s.showWorld && !mc.options.getCameraType().isFirstPerson() ? s.look() : null;
		return s.others && near.contains(player) ? DemonNames.buddyOf(player) : null;
	}

	static Mind mind(UUID player) {
		return MINDS.computeIfAbsent(player, _ -> new Mind());
	}

	static Now now(UUID player, boolean own) {
		if (own) return mine(false);
		Mind m = mind(player);
		return at(m.doing, m.since, null, System.currentTimeMillis());
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			if (!MINDS.isEmpty()) MINDS.clear();
			target = null;
			targetMob = null;
			near = Set.of();
			return;
		}
		DemonBuddySettings s = settings();
		if (++ticks % 10 == 0) findNear(mc, s);
		boolean own = s.on && (mc.options.getCameraType().isFirstPerson() ? s.showHud : s.showWorld);
		if (!own && near.isEmpty()) return;
		if (own) {
			watch(mc, mc.player, true);
			aim(mc, mc.player);
		}
		for (Player p : mc.level.players()) if (near.contains(p.getUUID())) watch(mc, p, false);
	}

	/** The nearest players who have a buddy. */
	private static void findNear(Minecraft mc, DemonBuddySettings s) {
		if (!s.others || mc.player == null || mc.level == null) {
			near = Set.of();
			return;
		}
		List<Player> with = new java.util.ArrayList<>();
		for (Player p : mc.level.players()) {
			if (p != mc.player && DemonNames.buddyOf(p.getUUID()) != null && p.distanceToSqr(mc.player) < FAR * FAR) with.add(p);
		}
		if (with.isEmpty()) {
			near = Set.of();
		} else {
			with.sort(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(mc.player)));
			Set<UUID> now = new HashSet<>();
			for (Player p : with.subList(0, Math.min(MOST, with.size()))) now.add(p.getUUID());
			near = now;
		}
		UUID me = mc.player.getUUID();
		MINDS.keySet().removeIf(id -> !id.equals(me) && !near.contains(id));
	}

	private static void watch(Minecraft mc, Player p, boolean own) {
		Mind m = mind(p.getUUID());
		String doing = doing(mc, p, m, own);
		if (doing.equals(m.doing)) return;
		m.doing = doing;
		m.since = System.currentTimeMillis();
	}

	private static String doing(Minecraft mc, Player p, Mind m, boolean own) {
		long now = System.currentTimeMillis();
		if (own && Utils.isOnSkyblock()) {
			StatusBarTracker.Resource hp = StatusBarTracker.getHealth();
			if (hp.max() > 0 && hp.value() > 0 && hp.value() < hp.max() * 0.25f) return "lowhp";
		}
		if (p.fishing != null) return "fishing";
		if (own && mc.gui.screen() == null && (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() && "digging".equals(tool(p.getMainHandItem())))) m.swungAt = now;
		m.air = p.onGround() || p.isInWater() || p.onClimbable() || p.isPassenger() ? 0 : m.air + 1;
		if (m.swungAt != m.workAt) {
			m.workAt = m.swungAt;
			m.work = tool(p.getMainHandItem());
		}
		if (m.work.equals("digging")) {
			// off to the next burrow: it stops digging as soon as you jump, and soon when you walk on
			boolean moving = Math.abs(p.getX() - p.xo) + Math.abs(p.getZ() - p.zo) > 0.05;
			// the small one in first person doesn't dig at all
			boolean small = own && mc.options.getCameraType().isFirstPerson();
			if (!small && m.air < 4 && now - m.swungAt < (moving ? 400 : DIG_MS)) return m.work;
		} else if (now - m.swungAt < SWING_MS) {
			return m.work;
		}
		// a normal jump is shorter than this
		if (m.air > 15 || own && p.getAbilities().flying) return "fall";
		double dx = p.getX() - p.xo;
		double dz = p.getZ() - p.zo;
		if (dx * dx + dz * dz < 0.0009) return "still";
		return p.isCrouching() ? "sneak" : p.isSprinting() ? "sprint" : "walk";
	}

	/**
	 * Remembers what you are hitting: the block while mining, or a mob you attack. Nothing else (no burrows, crops or trees).
	 * Nothing is searched for, it only knows what your own crosshair is on.
	 */
	private static void aim(Minecraft mc, Player me) {
		String doing = mind(me.getUUID()).doing;
		long now = System.currentTimeMillis();
		if (targetMob != null && gone(targetMob)) {
			// killed: back at once
			target = null;
			targetMob = null;
		}
		if (doing.equals("combat") && mc.hitResult instanceof EntityHitResult hit && !gone(hit.getEntity())) {
			targetMob = hit.getEntity();
			target = middle(targetMob, 1);
			targetAt = now;
		} else if (doing.equals("mining") && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			targetMob = null;
			target = Vec3.atCenterOf(hit.getBlockPos());
			targetAt = now;
		} else if (now - targetAt > 1200 || !doing.equals("combat") && !doing.equals("mining") && now - targetAt > 500 || target != null && target.distanceToSqr(me.position()) > 64) {
			target = null;
			targetMob = null;
		}
	}

	private static boolean gone(Entity e) {
		return e.isRemoved() || e instanceof LivingEntity l && l.isDeadOrDying();
	}

	private static Vec3 middle(Entity e, float partial) {
		return e.getPosition(partial).add(0, Math.min(1.2, e.getBbHeight() * 0.5), 0);
	}

	/** Where the thing you hit is, or null. */
	static @Nullable Vec3 target(float partial) {
		if (targetMob != null && gone(targetMob)) return null;
		if (targetMob != null) target = middle(targetMob, partial);
		return target;
	}

	/** Half as wide as the thing you hit (blocks). */
	static float targetHalf() {
		return targetMob == null ? 0.5f : Math.min(1.2f, targetMob.getBbWidth() / 2);
	}

	/** Called when a player swings the hand (DemonSwingMixin). */
	public static void swung(UUID player) {
		Mind m = MINDS.get(player);
		if (m != null) m.swungAt = System.currentTimeMillis();
	}

	/** What you do with the item in your hand when you swing it. */
	private static String tool(ItemStack stack) {
		String id = stack.getSkyblockId().toUpperCase(Locale.ROOT);
		if (has(id, "DRILL", "GAUNTLET", "PICKAXE", "PICKONIMBUS", "CHISEL", "STONK")) return "mining";
		if (has(id, "SPADE")) return "digging";
		if (has(id, "DAEDALUS", "RAGNAROCK", "SHREDDED", "HALBERD", "SCYTHE", "SWORD", "BLADE", "KATANA", "DAGGER", "BOW", "WAND", "STAFF")) return "combat";
		if (has(id, "_HOE", "HOE_", "DICER", "CACTUS_KNIFE", "FUNGI_CUTTER", "COCO_CHOPPER", "SUNDER")) return "farming";
		if (has(id, "TREECAPITATOR", "_AXE")) return "foraging";
		if (stack.is(ItemTags.PICKAXES)) return "mining";
		if (stack.is(ItemTags.SHOVELS)) return "digging";
		if (stack.is(ItemTags.HOES)) return "farming";
		if (stack.is(ItemTags.AXES)) return "foraging";
		return "combat";
	}

	private static boolean has(String id, String... parts) {
		for (String p : parts) if (id.contains(p)) return true;
		return false;
	}

	private static void onChat(String raw) {
		String text = ChatFormatting.stripFormatting(raw);
		if (text == null) return;
		text = text.trim();
		if (text.contains("SLAYER BOSS SLAIN!") || text.contains("SLAYER QUEST COMPLETE!")) {
			long now = System.currentTimeMillis();
			if (now - bossAt > 10_000) trigger("bossdown");
			bossAt = now;
		} else if (text.contains("LEVEL UP") && (text.contains("SKILL") || text.contains("SKYBLOCK") || text.contains("SLAYER"))) {
			trigger("levelup");
		} else if (text.startsWith("☠ You ")) {
			trigger("death");
		} else if (text.contains("WOW!") && text.contains(" Dye")) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null && (text.startsWith("WOW! ") || text.startsWith("SUPER WOW! ")) && text.contains(mc.player.getName().getString() + " ")) trigger("dyedrop");
		}
	}

	// ---- others see it ----

	private static String wire() {
		DemonBuddySettings s = settings();
		return s.on && s.share ? s.look().toJson().toString() : "";
	}

	private static boolean sending;

	/** Sends the look (never the texts or buttons) when the server has another one. */
	static void sendIfChanged() {
		Minecraft mc = Minecraft.getInstance();
		String wire = wire();
		if (sending || mc.player == null || wire.equals(settings().sent)) return;
		sending = true;
		String uuid = mc.player.getUUID().toString().replace("-", "");
		JsonElement buddy = wire.isEmpty() ? JsonNull.INSTANCE : JsonParser.parseString(wire);
		CompletableFuture.runAsync(() -> {
			boolean ok = false;
			try {
				String auth = DemonAuth.body(uuid);
				if (auth != null) {
					JsonObject body = JsonParser.parseString(auth).getAsJsonObject();
					body.add("buddy", buddy);
					JsonObject o = JsonParser.parseString(Http.sendPostRequest(DemonNames.BASE + "/buddy?uuid=" + uuid, body.toString(), "application/json")).getAsJsonObject();
					ok = !o.has("error");
				}
			} catch (Exception e) {
				LOGGER.info("[Demon] The buddy could not be sent to the Demon server: {}", e.toString());
			}
			boolean sent = ok;
			mc.execute(() -> {
				sending = false;
				if (!sent) return;
				settings().sent = wire;
				VoidSettings.save();
			});
		}, SkyblockerMod.VIRTUAL_THREAD_EXECUTOR);
	}
}
