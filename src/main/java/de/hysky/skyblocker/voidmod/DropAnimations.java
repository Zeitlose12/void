package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.joml.Matrix3x2fStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * The three drop animations besides the card: Slayer = blade slash, RNG = slot reel, Trophy fish = jump out of the
 * water. The real item is always shown big. Pure drawing on your own screen, nothing is sent anywhere.
 */
final class DropAnimations {
	private static final long REEL_MS = 1600;
	private static List<ItemStack> reel = List.of();

	private DropAnimations() {}

	/** Which animation a card design uses, or null for the classic card. */
	static boolean animated(DropDesign design) {
		VoidDrops.Data d = VoidDrops.get();
		return switch (design) {
			case SLAYER -> !"CARD".equals(d.slayerStyle);
			case TROPHY -> !"CARD".equals(d.trophyStyle);
			case RNG, GOLD, RAINBOW -> !"CARD".equals(d.rngStyle);
			default -> false;
		};
	}

	/** Called once when a drop shows: the slot reel gets some of your other drops to roll past. */
	static void prepare(DropDesign design, ItemStack target) {
		if (design == DropDesign.SLAYER || design == DropDesign.TROPHY || design == DropDesign.DYE) return;
		List<ItemStack> others = new ArrayList<>();
		List<VoidDrops.Entry> drops = new ArrayList<>(VoidDrops.get().drops);
		Collections.shuffle(drops);
		for (VoidDrops.Entry e : drops) {
			if (others.size() >= 9) break;
			FlexibleItemStack f = ItemRepository.getItemStack(e.id);
			if (f == null) continue;
			ItemStack s = f.getStackOrEmpty();
			if (!s.isEmpty() && !ItemStack.isSameItemSameComponents(s, target)) others.add(s);
		}
		while (others.size() < 6) others.add(target);
		others.add(target);
		reel = others;
	}

	static void draw(GuiGraphicsExtractor g, Font font, ItemStack stack, DropDesign design, String price, String tier, int tierColor,
			long t, float alpha, long now) {
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		float cx = sw / 2f;
		float cy = sh * 0.30f;
		switch (design) {
			case SLAYER -> slash(g, font, stack, design, price, t, alpha, cx, cy, sw);
			case TROPHY -> jump(g, font, stack, price, tier, tierColor, t, alpha, cx, cy);
			default -> reel(g, font, stack, design, price, t, alpha, cx, cy, now);
		}
	}

	// ---- Slayer: a red slash across the screen, the words fly in from both sides ----

	private static void slash(GuiGraphicsExtractor g, Font font, ItemStack stack, DropDesign design, String price, long t, float alpha,
			float cx, float cy, int sw) {
		Matrix3x2fStack pose = g.pose();
		float grow = clamp(t / 280f);
		float lineAlpha = t < 380 ? 1f : Math.max(0f, 1f - (t - 380) / 260f);
		if (lineAlpha > 0) {
			float half = sw * 0.75f * grow;
			pose.pushMatrix();
			pose.translate(cx, cy);
			pose.rotate(-0.31f);
			g.fill((int) -half, -3, (int) half, 3, Glass.argb(lineAlpha * alpha * 0.9f, design.color));
			g.fill((int) -half, -1, (int) half, 1, Glass.argb(lineAlpha * alpha, 0xFFFFFF));
			pose.popMatrix();
		}
		// the item, popping in where the blade went through
		if (t > 120 && alpha > 0.4f) item(g, stack, cx, cy, 3.4f * backOut(clamp((t - 120) / 360f)));
		// "SLAYER" from the left, "DROP!" from the right
		if (t > 220) {
			float p = backOut(clamp((t - 220) / 420f));
			Component left = Component.literal("SLAYER").withStyle(ChatFormatting.BOLD);
			Component right = Component.literal("DROP!").withStyle(ChatFormatting.BOLD);
			float fly = (1f - p) * sw * 0.45f;
			// both words together sit centred over the item ("SLAYER" is wider than "DROP!")
			float shift = (font.width(left) - font.width(right)) / 2f * 2.2f;
			pose.pushMatrix();
			pose.translate(cx + shift - fly, cy - 52);
			pose.scale(2.2f, 2.2f);
			g.text(font, left, -font.width(left) - 2, 0, Glass.argb(alpha, design.color), true);
			pose.popMatrix();
			pose.pushMatrix();
			pose.translate(cx + shift + fly, cy - 52);
			pose.scale(2.2f, 2.2f);
			g.text(font, right, 2, 0, Glass.argb(alpha, design.color), true);
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 650, alpha, cx, cy + 34);
	}

	// ---- RNG: a slot reel rolls through your drops and stops on this one ----

	private static void reel(GuiGraphicsExtractor g, Font font, ItemStack stack, DropDesign design, String price, long t, float alpha,
			float cx, float cy, long now) {
		List<ItemStack> cells = reel.isEmpty() ? List.of(stack) : reel;
		Matrix3x2fStack pose = g.pose();
		int cellH = 22;
		int w = 150;
		float p = clamp(t / (float) REEL_MS);
		float eased = 1f - (1f - p) * (1f - p) * (1f - p);
		float offset = eased * (cells.size() - 1) * cellH;
		float pulse = t > REEL_MS && t < REEL_MS + 900 ? 1f + 0.06f * (float) Math.abs(Math.sin((t - REEL_MS) / 150.0)) : 1f;
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.scale(1.6f * pulse, 1.6f * pulse);
		int x0 = -w / 2;
		int y0 = -cellH / 2 - 2;
		int x1 = w / 2;
		int y1 = cellH / 2 + 2;
		g.fill(x0, y0, x1, y1, Glass.argb(alpha * 0.85f, 0x1A1205));
		frame(g, x0, y0, x1, y1, design, alpha, now);
		g.enableScissor(x0 + 2, y0 + 2, x1 - 2, y1 - 2);
		for (int i = 0; i < cells.size(); i++) {
			float y = i * cellH - offset;
			if (y < -cellH * 1.5f || y > cellH * 1.5f) continue;
			ItemStack s = cells.get(i);
			if (alpha > 0.4f) g.item(s, x0 + 6, (int) (y - 8));
			boolean win = i == cells.size() - 1 && t > REEL_MS;
			String name = DemonCanvas.fit(font, DropCard.displayName(s), w - 34);
			g.text(font, Component.literal(name), x0 + 26, (int) (y - 4), Glass.argb(alpha, win ? design.color(now, 0) : 0xE8E2D2), true);
		}
		g.disableScissor();
		pose.popMatrix();
		if (t > REEL_MS) {
			float a = clamp((t - REEL_MS) / 250f) * alpha;
			pose.pushMatrix();
			pose.translate(cx, cy - 46);
			pose.scale(2.2f, 2.2f);
			g.centeredText(font, Component.literal(design.title).withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(a, design.color(now, 0)));
			pose.popMatrix();
		}
		if (t > REEL_MS + 150 && !price.isEmpty()) {
			pose.pushMatrix();
			pose.translate(cx, cy + 28);
			pose.scale(1.4f, 1.4f);
			g.centeredText(font, Component.literal(price), 0, 0, Glass.argb(clamp((t - REEL_MS - 150) / 250f) * alpha, 0xFAC775));
			pose.popMatrix();
		}
	}

	// ---- Trophy fish: the fish jumps out of the water and stays up, its tier above it ----

	private static void jump(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, String tier, int tierColor, long t, float alpha,
			float cx, float cy) {
		Matrix3x2fStack pose = g.pose();
		float waterY = cy + 64;
		// water with a few moving wave crests
		g.fill((int) cx - 120, (int) waterY, (int) cx + 120, (int) waterY + 12, Glass.argb(alpha * 0.55f, 0x185FA5));
		g.fill((int) cx - 120, (int) waterY, (int) cx + 120, (int) waterY + 1, Glass.argb(alpha * 0.8f, 0x85B7EB));
		for (int i = 0; i < 6; i++) {
			int wx = (int) (cx - 120 + ((t / 12 + i * 40) % 240));
			g.fill(wx, (int) waterY - 1, wx + 10, (int) waterY, Glass.argb(alpha * 0.7f, 0xB5D4F4));
		}
		// splash where the fish leaves the water
		if (t < 800) {
			float s = t / 800f;
			for (int i = 0; i < 7; i++) {
				float dx = (i - 3) * 9f * s;
				float dy = -40f * s * (1 + (i % 3) * 0.4f) + 60f * s * s;
				int px = (int) (cx - 90 + dx);
				int py = (int) (waterY + dy);
				g.fill(px, py, px + 2, py + 2, Glass.argb(alpha * (1f - s), 0xB5D4F4));
			}
		}
		// the jump: from the water on the left up to the middle, turning straight
		float p = clamp(t / 1100f);
		float x = cx - 90f * (1f - p);
		float y = waterY + 6 + (cy - waterY - 6) * backOut(p);
		if (alpha > 0.4f) {
			pose.pushMatrix();
			pose.translate(x, y);
			pose.rotate(-0.7f * (1f - p));
			pose.scale(3.4f, 3.4f);
			g.item(stack, -8, -8);
			pose.popMatrix();
		}
		if (t > 900 && !tier.isEmpty()) {
			float a = clamp((t - 900) / 250f) * alpha;
			pose.pushMatrix();
			pose.translate(cx, cy - 46);
			pose.scale(1.8f, 1.8f);
			Component badge = Component.literal(tier).withStyle(ChatFormatting.BOLD);
			int bw = font.width(badge) / 2 + 5;
			g.fill(-bw, -3, bw, 11, Glass.argb(a * 0.75f, 0x0C2030));
			g.centeredText(font, badge, 0, 0, Glass.argb(a, tierColor));
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 950, alpha, cx, cy + 32);
	}

	// ---- shared ----

	private static void item(GuiGraphicsExtractor g, ItemStack stack, float x, float y, float scale) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		g.item(stack, -8, -8);
		pose.popMatrix();
	}

	private static void nameAndPrice(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, long t, long from, float alpha, float cx, float y) {
		if (t < from) return;
		float a = clamp((t - from) / 250f) * alpha;
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, y);
		pose.scale(1.3f, 1.3f);
		g.centeredText(font, Component.literal(DropCard.displayName(stack)), 0, 0, Glass.argb(a, 0xFFFFFF));
		if (!price.isEmpty()) g.centeredText(font, Component.literal(price), 0, 11, Glass.argb(a, 0xFAC775));
		pose.popMatrix();
	}

	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, DropDesign design, float alpha, long now) {
		frame(g, x0, y0, x1, y1, 2, design, alpha, now);
	}

	/** A frame {@code th} pixels thick; the rainbow design runs its colors around it. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int th, DropDesign design, float alpha, long now) {
		if (design != DropDesign.RAINBOW) {
			int c = Glass.argb(alpha, design.color);
			g.fill(x0, y0, x1, y0 + th, c);
			g.fill(x0, y1 - th, x1, y1, c);
			g.fill(x0, y0, x0 + th, y1, c);
			g.fill(x1 - th, y0, x1, y1, c);
			return;
		}
		// colours run once around the frame, moving with time
		int seg = 4;
		int perimeter = 2 * (x1 - x0) + 2 * (y1 - y0);
		int pos = 0;
		for (int x = x0; x < x1; x += seg, pos += seg) g.fill(x, y0, Math.min(x1, x + seg), y0 + th, Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int y = y0; y < y1; y += seg, pos += seg) g.fill(x1 - th, y, x1, Math.min(y1, y + seg), Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int x = x1; x > x0; x -= seg, pos += seg) g.fill(Math.max(x0, x - seg), y1 - th, x, y1, Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int y = y1; y > y0; y -= seg, pos += seg) g.fill(x0, Math.max(y0, y - seg), x0 + th, y, Glass.argb(alpha, rainbow(now, pos, perimeter)));
	}

	private static int rainbow(long now, int pos, int perimeter) {
		float hue = (pos / (float) perimeter + now / 1500f) % 1f;
		return java.awt.Color.HSBtoRGB(hue, 0.8f, 1f) & 0xFFFFFF;
	}

	private static float clamp(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	private static float backOut(float x) {
		float c1 = 1.70158f;
		float c3 = c1 + 1f;
		return 1f + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
	}
}
