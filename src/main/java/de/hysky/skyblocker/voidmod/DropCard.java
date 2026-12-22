package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.item.SkyblockItemRarity;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

/**
 * Void's drop card: the real item on a card that pops in under a big title, with a shine and a few
 * sparkles, then fades out. One card at a time; drops that come while a card shows wait in line (up to 5) and
 * follow one after the other - e.g. Shattered Locket and Skeleton Key out of the same corpse.
 * Drawn on the HUD only while a card is showing, so it costs nothing the rest of the time.
 */
public final class DropCard {
	private static final int W = 124;
	private static final int H = 150;
	private static @Nullable Card current;

	private record Card(ItemStack stack, DropDesign design, String price, String tier, int tierColor, int dyeColor, long start,
			DropAnimations.@Nullable Group group) {}

	/** A drop waiting for its card (group: several drops at once for the Ore / Corpse looks). */
	private record Waiting(ItemStack stack, DropDesign design, @Nullable String tier, @Nullable List<ItemStack> group, @Nullable String corpse) {}

	private static final int MAX_WAITING = 5;
	private static final java.util.ArrayDeque<Waiting> WAITING = new java.util.ArrayDeque<>();

	private DropCard() {}

	@Init
	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, SkyblockerMod.id("void_drop_card"), DropCard::render);
		// /demon drops (and /skyblocker drops) opens the drop card settings
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, _) -> dispatcher.register(ClientCommands.literal(SkyblockerMod.NAMESPACE)
				.then(ClientCommands.literal("drops").executes(Scheduler.queueOpenScreenCommand(() -> new VoidDropsScreen(null))))));
	}

	/** Show a card for this item. {@code tier} replaces the rarity line (e.g. "◆ DIAMOND" for trophy fish). */
	public static void show(ItemStack stack, DropDesign design, @Nullable String tier) {
		if (stack.isEmpty()) return;
		if (design.miningOnly()) {
			showGroup(design, null, List.of(stack));
			return;
		}
		if (busy()) {
			// a card is showing: this one comes right after it
			if (WAITING.size() < MAX_WAITING) WAITING.add(new Waiting(stack.copy(), design, tier, null, null));
			return;
		}
		start(stack, design, tier);
	}

	/**
	 * Several drops at once in one animation (Ore / Corpse looks): they all pop out of the ore or the corpse.
	 * {@code corpse} = LAPIS, UMBER, TUNGSTEN or VANGUARD (null = Vanguard for the corpse look).
	 */
	public static void showGroup(DropDesign design, @Nullable String corpse, List<ItemStack> stacks) {
		List<ItemStack> items = new ArrayList<>();
		for (ItemStack s : stacks) if (!s.isEmpty() && items.size() < 8) items.add(s.copy());
		if (items.isEmpty()) return;
		if (busy()) {
			if (WAITING.size() < MAX_WAITING) WAITING.add(new Waiting(items.getFirst(), design, null, items, corpse));
			return;
		}
		startGroup(design, corpse, items);
	}

	private static boolean busy() {
		Card c = current;
		return c != null && System.currentTimeMillis() - c.start <= lifeOf(c);
	}

	private static long life() {
		return (long) (VoidDrops.get().seconds * 1000);
	}

	/** Group animations take a bit longer: every drop pops out one after the other. */
	private static long lifeOf(Card c) {
		if (c.design == DropDesign.DYE) return Math.max(life(), DyeShatter.LIFE);
		return c.group == null ? life() : Math.max(life(), 3400 + 200L * c.group.items().size());
	}

	/** "≈ 1,2M Coins", or "" without a price. */
	static String priceText(ItemStack stack) {
		double p = priceOf(stack);
		return p > 0 ? "≈ " + coins(p) + " Coins" : "";
	}

	static double priceOf(ItemStack stack) {
		try {
			OptionalDouble p = ItemUtils.getItemPrice(stack.getSkyblockApiId());
			return p.isPresent() ? p.getAsDouble() : 0;
		} catch (Exception _) {
			return 0;
		}
	}

	private static void startGroup(DropDesign design, @Nullable String corpse, List<ItemStack> items) {
		DropAnimations.Group group = DropAnimations.group(design, corpse, items);
		current = new Card(items.getFirst(), design, "", "", design.color, design.color, System.currentTimeMillis(), group);
		Minecraft mc = Minecraft.getInstance();
		float volume = VoidDrops.get().volume;
		if (mc.player != null && volume > 0.01f) playSound(mc, volume);
	}

	private static void start(ItemStack stack, DropDesign design, @Nullable String tier) {
		String price = "";
		try {
			OptionalDouble p = ItemUtils.getItemPrice(stack.getSkyblockApiId());
			if (p.isPresent() && p.getAsDouble() > 0) price = "≈ " + coins(p.getAsDouble()) + " Coins";
		} catch (Exception _) {
			// no price data yet
		}
		String tierText = tier;
		int tierColor = design.color;
		if (tierText == null) {
			SkyblockItemRarity rarity = stack.getSkyblockRarity();
			tierText = rarity == SkyblockItemRarity.UNKNOWN ? "" : rarity.name;
			tierColor = rarity == SkyblockItemRarity.UNKNOWN ? design.color : rarity.color;
		}
		int dye = design.color;
		if (design == DropDesign.DYE) {
			DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
			TextColor nameColor = stack.getHoverName().getStyle().getColor();
			DemonDyes.Dye known = DemonDyes.byName(stack.getHoverName().getString());
			if (known != null) dye = known.color() & 0xFFFFFF;
			else if (dyed != null) dye = dyed.rgb() & 0xFFFFFF;
			else if (nameColor != null) dye = nameColor.getValue() & 0xFFFFFF;
		}
		ItemStack copy = stack.copy();
		current = new Card(copy, design, price, tierText, tierColor, dye, System.currentTimeMillis(), null);
		Minecraft mc = Minecraft.getInstance();
		float volume = VoidDrops.get().volume;
		if (mc.player != null && volume > 0.01f) playSound(mc, volume);
	}

	/**
	 * The drop sound as a menu sound (Master volume, not "Players", so it is as loud as other mods' sounds). Minecraft
	 * plays one sound at most at 100 %: above that (up to 500 %) it is played several times at once, which is louder.
	 */
	static void playSound(Minecraft mc, float volume) {
		int copies = Math.max(1, (int) Math.ceil(volume - 0.001f));
		float each = Math.min(1f, volume / copies);
		for (int i = 0; i < copies; i++) {
			mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, each));
		}
	}

	/** 1.234.567 → "1,2M" like the Light cards. */
	static String coins(double v) {
		String[] units = {"", "k", "M", "B"};
		int u = 0;
		while (v >= 1000 && u < units.length - 1) {
			v /= 1000;
			u++;
		}
		String s = v >= 100 || u == 0 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
		if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
		return s + units[u];
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		// the drop settings draw the test card above their window instead
		if (Minecraft.getInstance().gui.screen() instanceof VoidDropsScreen) return;
		draw(g);
	}

	/** Draws the current card, if there is one. */
	public static void draw(GuiGraphicsExtractor g) {
		Card c = current;
		if (c == null) return;
		long now = System.currentTimeMillis();
		long t = now - c.start;
		long life = lifeOf(c);
		if (t > life) {
			current = null;
			Waiting next = WAITING.poll();
			if (next != null && next.group() != null) startGroup(next.design(), next.corpse(), next.group());
			else if (next != null) start(next.stack(), next.design(), next.tier());
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int sw = g.guiWidth();
		int sh = g.guiHeight();

		float in = Math.min(1f, t / 380f);
		float pop = backOut(in);
		float alpha = Math.min(1f, t / 180f);
		float out = life - t < 600 ? (life - t) / 600f : 1f;
		alpha *= out;
		float lift = (1f - out) * 14f;
		int accent = c.design == DropDesign.DYE ? c.dyeColor : c.design.color(now, 0);
		if (c.group != null) {
			DropLooks.drawGroup(g, font, c.group, t, life, alpha);
			return;
		}
		// every look can use its own animation instead of the card (drop card settings)
		if (DropAnimations.animated(c.design)) {
			if (c.design == DropDesign.DYE) DyeShatter.draw(g, font, c.stack, accent, t, alpha);
			else DropLooks.draw(g, font, c.stack, c.design, c.price, c.tier, c.tierColor, t, life, alpha);
			return;
		}

		Matrix3x2fStack pose = g.pose();
		float cx = sw / 2f;
		float top = sh * 0.14f - lift;
		// everything a bit bigger than before, but never taller than the screen allows
		float big = Math.max(1f, Math.min(1.4f, sh * 0.78f / (top + 26 + H + 24)));
		pose.pushMatrix();
		pose.translate(cx, sh * 0.06f);
		pose.scale(big, big);
		pose.translate(-cx, -sh * 0.06f);

		// title
		pose.pushMatrix();
		pose.translate(cx, top);
		pose.scale(2.2f, 2.2f);
		title(g, font, c.design.title, c.design, accent, now, alpha);
		pose.popMatrix();

		// card
		pose.pushMatrix();
		pose.translate(cx, top + 26 + H / 2f);
		pose.scale(pop, pop);
		pose.translate(-W / 2f, -H / 2f);
		card(g, font, c, accent, now, t, alpha);
		pose.popMatrix();

		// price under the card
		if (!c.price.isEmpty() && t > 700) {
			float a2 = Math.min(1f, (t - 700) / 300f) * out;
			pose.pushMatrix();
			pose.translate(cx, top + 26 + H + 8);
			pose.scale(1.8f, 1.8f);
			g.centeredText(font, DropAnimations.priceText(c.price), 0, 0, Glass.argb(a2, 0xFAC775));
			pose.popMatrix();
		}
		pose.popMatrix();
	}

	/**
	 * "ENCHANTMENT_ULTIMATE_CHIMERA_5" -> "Chimera V", "ENCHANTMENT_LOOTING_7" -> "Looting VII" (Hypixel's names, with the
	 * few ultimates that keep "Ultimate" in their name); null if the id isn't an enchanted book.
	 */
	public static @Nullable String enchantName(String id) {
		return enchantName(id, false);
	}

	/** Like {@link #enchantName(String)}; "LOOTING;7" counts only for an enchanted book (pets look like "BLAZE;4"). */
	public static @Nullable String enchantName(String id, ItemStack stack) {
		String name = enchantName(id, stack.is(Items.ENCHANTED_BOOK));
		if (name == null || !stack.is(Items.ENCHANTED_BOOK)) return name;
		// some ids differ from the name in the game ("LOOTING_NEW;7" = Looting VII, "PRISTINE;4" = Prismatic IV)
		String shown = displayName(stack);
		return shown.isEmpty() || "Enchanted Book".equals(shown) ? name : shown;
	}

	private static @Nullable String enchantName(String id, boolean book) {
		// the item repo calls books "ULTIMATE_CHIMERA;5" / "LOOTING;7", Hypixel's API "ENCHANTMENT_ULTIMATE_CHIMERA_5"
		String s;
		String level = "";
		if (id.startsWith("ENCHANTMENT_")) {
			s = id.substring("ENCHANTMENT_".length());
			int us = s.lastIndexOf('_');
			if (us > 0 && s.substring(us + 1).matches("\\d+")) {
				level = roman(Integer.parseInt(s.substring(us + 1)));
				s = s.substring(0, us);
			}
		} else if (book && id.matches("[A-Z0-9_]+;\\d+")) {
			s = id.substring(0, id.indexOf(';'));
			level = roman(Integer.parseInt(id.substring(id.indexOf(';') + 1)));
		} else {
			return null;
		}
		if (s.startsWith("ULTIMATE_")) s = s.substring("ULTIMATE_".length());
		String name = switch (s) {
			case "WISE" -> "Ultimate Wise";
			case "JERRY" -> "Ultimate Jerry";
			case "REITERATE" -> "Duplex";
			default -> {
				StringBuilder b = new StringBuilder();
				for (String w : s.toLowerCase(java.util.Locale.ROOT).split("_")) {
					if (w.isEmpty()) continue;
					if (!b.isEmpty()) b.append(' ');
					b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
				}
				yield b.toString();
			}
		};
		return level.isEmpty() ? name : name + " " + level;
	}

	/** "PRINCES_CROWN_JEWEL" -> "Princes Crown Jewel" for drops the item list doesn't know (yet). */
	public static String prettyId(String id) {
		StringBuilder b = new StringBuilder();
		for (String w : id.toLowerCase(java.util.Locale.ROOT).split("[_;]")) {
			if (w.isEmpty()) continue;
			if (!b.isEmpty()) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}

	public static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	/** The item's name; for enchanted books the enchantment (first lore line), e.g. "Ultimate Wise V". */
	public static String displayName(ItemStack stack) {
		String name = stack.getHoverName().getString();
		if (stack.is(Items.ENCHANTED_BOOK) || "Enchanted Book".equals(name)) {
			List<Component> lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
			// the first line is "Combinable in Anvil"; the enchant is the first real line after it
			for (Component line : lore) {
				String t = line.getString().trim();
				if (!t.isEmpty() && !t.equalsIgnoreCase("Combinable in Anvil")) return t;
			}
		}
		return name;
	}

	private static void title(GuiGraphicsExtractor g, Font font, String text, DropDesign design, int accent, long now, float alpha) {
		if (design != DropDesign.RAINBOW) {
			g.centeredText(font, Component.literal(text).withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(alpha, accent));
			return;
		}
		Component whole = Component.literal(text).withStyle(ChatFormatting.BOLD);
		int x = -font.width(whole) / 2;
		for (int i = 0; i < text.length(); i++) {
			Component ch = Component.literal(String.valueOf(text.charAt(i))).withStyle(ChatFormatting.BOLD);
			g.text(font, ch, x, 0, Glass.argb(alpha, design.color(now, i)), true);
			x += font.width(ch);
		}
	}

	private static void card(GuiGraphicsExtractor g, Font font, Card c, int accent, long now, long t, float alpha) {
		// glow
		float pulse = 0.55f + 0.45f * (float) Math.sin(now / 260.0);
		for (int i = 1; i <= 4; i++) {
			g.outline(-i * 2, -i * 2, W + i * 4, H + i * 4, Glass.argb(alpha * pulse * (0.5f - i * 0.1f), accent));
		}
		// frame and body
		if (c.design == DropDesign.RAINBOW) DropAnimations.frame(g, 0, 0, W, H, 3, c.design, alpha, now);
		else g.fill(0, 0, W, H, Glass.argb(alpha, accent));
		int bg = c.design.background;
		g.fill(3, 3, W - 3, H - 3, Glass.argb(alpha, bg));
		g.fill(3, 3, W - 3, 4, Glass.argb(alpha * 0.25f, 0xFFFFFF));

		// name
		String name = DemonCanvas.fit(font, displayName(c.stack), W - 12);
		g.centeredText(font, Component.literal(name), W / 2, 8, Glass.argb(alpha, 0xFFFFFF));
		g.fill(8, 19, W - 8, 20, Glass.argb(alpha * 0.4f, accent));

		// item window with the real item, a slow bob and a shine sweeping across
		int wx0 = 9;
		int wy0 = 24;
		int wx1 = W - 9;
		int wy1 = 96;
		g.fill(wx0, wy0, wx1, wy1, Glass.argb(alpha, mix(accent, bg, 0.78f)));
		Glass.rim(g, wx0, wy0, wx1, wy1, alpha * 0.35f);
		if (alpha > 0.4f) {
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			float bob = (float) Math.sin(now / 420.0) * 2f;
			pose.translate(W / 2f, (wy0 + wy1) / 2f + bob);
			pose.scale(3.4f, 3.4f);
			g.item(c.stack, -8, -8);
			pose.popMatrix();
		}
		long sweep = (t + 600) % 2200;
		if (sweep < 700) {
			int sx = wx0 + (int) ((wx1 - wx0 + 30) * (sweep / 700f)) - 20;
			for (int i = 0; i < 10; i++) {
				int x = sx + i;
				if (x <= wx0 || x >= wx1 - 1) continue;
				g.fill(x, wy0 + 1, x + 1, wy1 - 1, Glass.argb(alpha * 0.16f, 0xFFFFFF));
			}
		}

		// tier / rarity
		if (!c.tier.isEmpty()) {
			g.fill(8, 104, W - 8, 105, Glass.argb(alpha * 0.3f, accent));
			g.centeredText(font, Component.literal(c.tier).withStyle(ChatFormatting.BOLD), W / 2, 112, Glass.argb(alpha, c.tierColor));
		}
		g.centeredText(font, Component.literal("✦ ✦"), W / 2, H - 16, Glass.argb(alpha * 0.7f, accent));

		// sparkles rising from the card
		for (int i = 0; i < 12; i++) {
			long life = 1400;
			long local = (t + i * 233L) % life;
			float p = local / (float) life;
			int x = (int) ((i * 97 + 13) % (W - 10)) + 5;
			int y = (int) (H * 0.85f - p * 70f);
			int col = c.design == DropDesign.RAINBOW ? c.design.color(now, i * 3) : accent;
			g.fill(x, y, x + 2, y + 2, Glass.argb(alpha * (1f - p), col));
		}
	}

	private static float backOut(float x) {
		float c1 = 1.70158f;
		float c3 = c1 + 1f;
		return 1f + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
	}

	private static int mix(int a, int b, float towardB) {
		int r = (int) (((a >> 16) & 255) * (1 - towardB) + ((b >> 16) & 255) * towardB);
		int gg = (int) (((a >> 8) & 255) * (1 - towardB) + ((b >> 8) & 255) * towardB);
		int bl = (int) ((a & 255) * (1 - towardB) + (b & 255) * towardB);
		return (r << 16) | (gg << 8) | bl;
	}
}
