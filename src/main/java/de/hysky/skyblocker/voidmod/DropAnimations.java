package de.hysky.skyblocker.voidmod;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * The drop animations besides the card: Slayer = blade slash, RNG = slot reel, Gold = jackpot, Rainbow = supernova,
 * Crimson = blood moon, Dye = paint, Trophy fish / frogs = jump out of the water. The real item is always shown big.
 * Pure drawing on your own screen, nothing is sent anywhere.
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
			case RNG -> !"CARD".equals(d.rngStyle);
			case GOLD -> !"CARD".equals(d.goldStyle);
			case RAINBOW -> !"CARD".equals(d.rainbowStyle);
			case CRIMSON -> !"CARD".equals(d.crimsonStyle);
			case DYE -> !"CARD".equals(d.dyeStyle);
			case NUCLEUS, PRISM, CORPSE -> true;
		};
	}

	/** Called once when a drop shows: the slot reel gets some of your other drops to roll past. */
	static void prepare(DropDesign design, ItemStack target) {
		if (design != DropDesign.RNG) return;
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
			int accent, long t, float alpha, long now) {
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		float cx = sw / 2f;
		float cy = sh * 0.30f;
		switch (design) {
			case SLAYER -> slash(g, font, stack, design, price, t, alpha, cx, cy, sw);
			case TROPHY -> jump(g, font, stack, price, tier, tierColor, t, alpha, cx, cy);
			case GOLD -> jackpot(g, font, stack, price, t, alpha, cx, cy);
			case RAINBOW -> supernova(g, font, stack, price, t, alpha, cx, cy, sw, sh, now);
			case CRIMSON -> bloodMoon(g, font, stack, price, t, alpha, cx, cy, sw, sh);
			case DYE -> {
				// dyes: further into the middle of the screen and twice as big (as far as the screen allows)
				float dcy = sh * 0.42f;
				float big = Math.max(1f, Math.min(2f, sh * 0.9f / 320f));
				Matrix3x2fStack pose = g.pose();
				pose.pushMatrix();
				pose.translate(cx, dcy);
				pose.scale(big, big);
				pose.translate(-cx, -dcy);
				String style = VoidDrops.get().dyeStyle;
				if ("INK".equals(style)) inkBloom(g, font, stack, price, accent, t, alpha, cx, dcy, now);
				else if ("FLY".equals(style)) flyIn(g, font, stack, price, accent, t, alpha, cx, dcy, now);
				else paint(g, font, stack, price, accent, t, alpha, cx, dcy, now);
				pose.popMatrix();
			}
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
		if (t > 120 && alpha > 0.4f) item(g, stack, cx, cy, 4.0f * backOut(clamp((t - 120) / 360f)));
		// "SLAYER" from the left, "DROP!" from the right
		if (t > 220) {
			float p = backOut(clamp((t - 220) / 420f));
			Component left = Component.literal("SLAYER").withStyle(ChatFormatting.BOLD);
			Component right = Component.literal("DROP!").withStyle(ChatFormatting.BOLD);
			float fly = (1f - p) * sw * 0.45f;
			// both words together sit centred over the item ("SLAYER" is wider than "DROP!")
			float shift = (font.width(left) - font.width(right)) / 2f * 2.7f;
			pose.pushMatrix();
			pose.translate(cx + shift - fly, cy - 64);
			pose.scale(2.7f, 2.7f);
			g.text(font, left, -font.width(left) - 2, 0, Glass.argb(alpha, design.color), true);
			pose.popMatrix();
			pose.pushMatrix();
			pose.translate(cx + shift + fly, cy - 64);
			pose.scale(2.7f, 2.7f);
			g.text(font, right, 2, 0, Glass.argb(alpha, design.color), true);
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 650, alpha, cx, cy + 42);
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
			pose.scale(1.7f, 1.7f);
			g.centeredText(font, priceText(price), 0, 0, Glass.argb(clamp((t - REEL_MS - 150) / 250f) * alpha, 0xFAC775));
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


	// ---- Dye: paint drops fall, splash, run down, and a colour swirl paints the dye in ----

	private static void paint(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, int color, long t, float alpha,
			float cx, float cy, long now) {
		int dark = shade(color, 0.55f);
		int light = mix(color, 0xFFFFFF, 0.45f);
		// big paint drops fall in with a trail
		for (int i = 0; i < 9; i++) {
			long start = i * 40L;
			float p = clamp((t - start) / 400f);
			if (t < start || p >= 1f) continue;
			float x = cx - 96 + i * 24 + (i % 2) * 7;
			float y = cy - 140 + 140 * p * p;
			g.fill((int) x - 1, (int) y - 16, (int) x + 2, (int) y - 4, Glass.argb(alpha * 0.45f, color));
			disc(g, x, y, 4, 5, Glass.argb(alpha, color));
			disc(g, x - 1, y - 2, 1.5f, 1.5f, Glass.argb(alpha * 0.8f, light));
		}
		if (t > 400) {
			float sp = backOut(clamp((t - 400) / 360f));
			float fade = t < 1000 ? 1f : Math.max(0.35f, 1f - (t - 1000) / 900f);
			// soft glow, then the splash blob with a highlight
			disc(g, cx, cy, 58 * sp, 48 * sp, Glass.argb(alpha * 0.22f * fade, color));
			disc(g, cx, cy, 42 * sp, 35 * sp, Glass.argb(alpha * 0.92f * fade, color));
			disc(g, cx - 12 * sp, cy - 10 * sp, 12 * sp, 8 * sp, Glass.argb(alpha * 0.5f * fade, light));
			// splatter flying out
			float fly = clamp((t - 400) / 650f);
			for (int i = 0; i < 22; i++) {
				double a = rnd(i, 7) * Math.PI * 2;
				float d = (34 + rnd(i, 8) * 40) * (0.35f + fly);
				float r = 2.5f + rnd(i, 9) * 3f;
				disc(g, cx + (float) Math.cos(a) * d, cy + (float) Math.sin(a) * d * 0.8f + fly * fly * 14, r, r,
						Glass.argb(alpha * (1f - fly * 0.55f), i % 4 == 0 ? dark : i % 5 == 0 ? light : color));
			}
			// thick paint running down under the blob
			for (int i = 0; i < 7; i++) {
				float len = clamp((t - 480 - i * 45) / 1000f) * (22 + rnd(i, 10) * 26);
				if (len <= 0) continue;
				float x = cx - 30 + i * 10;
				g.fill((int) x - 2, (int) (cy + 22), (int) x + 2, (int) (cy + 22 + len), Glass.argb(alpha * 0.95f * fade, color));
				disc(g, x, cy + 22 + len, 3f, 3.5f, Glass.argb(alpha * fade, color));
			}
		}
		// a colour swirl spins round the dye
		if (t > 800) {
			float in = backOut(clamp((t - 800) / 450f));
			int[] cols = {color, 0xFFFFFF, dark};
			for (int k = 0; k < 3; k++) {
				float r = (46 + k * 6) * in;
				double spin = now / (380.0 - k * 70) * (k == 1 ? -1 : 1);
				for (int i = 0; i < 40; i++) {
					double a = i / 40.0 * Math.PI * 2 + spin;
					int x = (int) (cx + Math.cos(a) * r);
					int y = (int) (cy + Math.sin(a) * r * 0.78f);
					g.fill(x - 1, y - 1, x + 2, y + 2, Glass.argb(alpha * Math.min(1f, in) * 0.9f, cols[k]));
				}
			}
		}
		if (t > 760 && alpha > 0.4f) item(g, stack, cx, cy, 3.6f * backOut(clamp((t - 760) / 380f)));
		// "DYE DROP!" painted in letter by letter, each letter drops in
		if (t > 880) {
			String title = "DYE DROP!";
			Component whole = Component.literal(title).withStyle(ChatFormatting.BOLD);
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx, cy - 70);
			pose.scale(2.7f, 2.7f);
			int x = -font.width(whole) / 2;
			for (int i = 0; i < title.length(); i++) {
				long lt = t - 880 - i * 55L;
				Component ch = Component.literal(String.valueOf(title.charAt(i))).withStyle(ChatFormatting.BOLD);
				if (lt > 0) {
					float drop = (1f - backOut(clamp(lt / 220f))) * -8f;
					g.text(font, ch, x, (int) drop, Glass.argb(alpha * clamp(lt / 120f), i % 2 == 0 ? color : light), true);
				}
				x += font.width(ch);
			}
			pose.popMatrix();
		}
		// a few white sparkles at the end
		if (t > 1300) {
			for (int i = 0; i < 10; i++) {
				float tw = (float) Math.abs(Math.sin(now / 160.0 + i * 1.7));
				float x = cx - 80 + rnd(i, 11) * 160;
				float y = cy - 50 + rnd(i, 12) * 100;
				g.fill((int) x, (int) y - 2, (int) x + 1, (int) y + 3, Glass.argb(alpha * tw, 0xFFFFFF));
				g.fill((int) x - 2, (int) y, (int) x + 3, (int) y + 1, Glass.argb(alpha * tw, 0xFFFFFF));
			}
		}
		nameAndPrice(g, font, stack, price, t, 1300, alpha, cx, cy + 50);
	}

	// ---- Dye (Fly-in): like the totem animation it flies in spinning, but then it stays, with effects ----

	private static void flyIn(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, int color, long t, float alpha,
			float cx, float cy, long now) {
		int light = mix(color, 0xFFFFFF, 0.5f);
		long fly = 700;
		Matrix3x2fStack pose = g.pose();
		// shock wave and flash when it arrives
		if (t > fly - 60 && t < fly + 600) {
			float k = (t - fly + 60) / 660f;
			if (k < 0.3f) disc(g, cx, cy, 20 + k * 220, 20 + k * 220, Glass.argb((0.3f - k) * 2.2f * alpha, 0xFFFFFF));
			ring(g, cx, cy, 18 + k * 160, 18 + k * 160, Glass.argb((1 - k) * alpha, color));
			ring(g, cx, cy, 10 + k * 110, 10 + k * 110, Glass.argb((1 - k) * 0.7f * alpha, light));
		}
		if (t > fly) {
			float a = clamp((t - fly) / 400f) * alpha;
			// glow behind it, breathing
			float breath = 1f + 0.08f * (float) Math.sin(now / 380.0);
			disc(g, cx, cy, 70 * breath, 70 * breath, Glass.argb(0.16f * a, color));
			disc(g, cx, cy, 44 * breath, 44 * breath, Glass.argb(0.22f * a, light));
			// rings that keep pulsing out
			for (int r = 0; r < 2; r++) {
				float pulse = ((now + r * 700) % 1400) / 1400f;
				ring(g, cx, cy, 30 + pulse * 60, 30 + pulse * 60, Glass.argb((1 - pulse) * 0.6f * a, color));
			}
			// colour bubbles rising and sparkles twinkling around it
			for (int i = 0; i < 8; i++) {
				float ph = ((now + i * 300) % 2400) / 2400f;
				float bx = cx - 60 + i * 17 + (float) Math.sin(now / 500.0 + i) * 4;
				float by = cy + 50 - ph * 120;
				disc(g, bx, by, 2.5f, 2.5f, Glass.argb((1 - ph) * 0.8f * a, i % 3 == 0 ? light : color));
			}
			for (int i = 0; i < 12; i++) {
				float tw = (float) Math.abs(Math.sin(now / 170.0 + i * 1.9));
				float x = cx + (float) Math.cos(i * 2.4) * (52 + i * 4);
				float y = cy + (float) Math.sin(i * 1.7) * 48;
				int sa = Glass.argb(a * tw, 0xFFFFFF);
				g.fill((int) x, (int) y - 3, (int) x + 1, (int) y + 4, sa);
				g.fill((int) x - 3, (int) y, (int) x + 4, (int) y + 1, sa);
			}
		}
		// the dye: flies in from below, small and far, spinning like a totem (turning around itself and tilting),
		// overshoots, then floats in the middle
		float scale;
		float turn;
		float tilt;
		float y;
		if (t < fly) {
			float p = t / (float) fly;
			scale = 0.4f + backOut(p) * 3.6f;
			turn = (float) Math.cos(p * Math.PI * 4);
			tilt = (1f - p) * 1.6f;
			y = cy + 110 * (1f - p) * (1f - p);
		} else {
			scale = 4f + 0.12f * (float) Math.sin(now / 420.0);
			turn = 1f;
			tilt = 0.08f * (float) Math.sin(now / 700.0);
			y = cy + 5 * (float) Math.sin(now / 520.0);
		}
		if (alpha > 0.35f) {
			pose.pushMatrix();
			pose.translate(cx, y);
			pose.rotate(tilt);
			// turning around itself: squeeze it sideways (a thin edge when it's side-on)
			pose.scale(scale * Math.max(0.08f, Math.abs(turn)), scale);
			g.item(stack, -8, -8);
			pose.popMatrix();
		}
		// title and price
		if (t > 900) {
			float a = clamp((t - 900) / 300f) * alpha;
			pose.pushMatrix();
			pose.translate(cx, cy - 92);
			pose.scale(2.2f, 2.2f);
			g.centeredText(font, Component.literal("DYE DROP!").withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(a, color));
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 950, alpha, cx, cy + 58);
	}

	// ---- Dye (Ink Bloom): one drop falls into water, the colour blooms out in curling clouds ----

	private static void inkBloom(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, int color, long t, float alpha,
			float cx, float cy, long now) {
		int light = mix(color, 0xFFFFFF, 0.45f);
		int dark = shade(color, 0.5f);
		// a soft water tint around the middle (not the whole screen)
		float tint = clamp(t / 400f) * (t > 2400 ? Math.max(0.3f, 1f - (t - 2400) / 1500f) : 1f);
		disc(g, cx, cy, 120, 80, Glass.argb(alpha * 0.22f * tint, 0x0A1E2D));
		if (t < 450) {
			float p = clamp(t / 380f);
			float y = cy - 80 + 50 * p * p;
			g.fill((int) cx, (int) y - 30, (int) cx + 1, (int) y - 4, Glass.argb(alpha * 0.5f, color));
			disc(g, cx, y, 4, 4, Glass.argb(alpha, color));
			return;
		}
		long b = t - 450;
		// rings on the water where it went in
		if (b < 700) {
			for (int k = 0; k < 3; k++) {
				float r = 6 + b * 0.06f + k * 8;
				ring(g, cx, cy - 28, r, r * 0.3f, Glass.argb(alpha * (1f - b / 700f) * 0.6f, 0xC8F0FF));
			}
		}
		// the ink: six curling arms of soft blobs that grow out
		float grow = 1f - (float) Math.pow(1f - clamp(b / 1100f), 3);
		for (int arm = 0; arm < 6; arm++) {
			double base = arm / 6.0 * Math.PI * 2 + 0.4 + now / 9000.0;
			for (int j = 0; j < 14; j++) {
				float f = j / 13f;
				double a = base + f * 1.6 * (arm % 2 == 0 ? 1 : -1);
				float r = (10 + f * 62) * grow;
				float x = cx + (float) Math.cos(a) * r;
				float y = cy + (float) Math.sin(a) * r * 0.75f;
				float rr = (3 + f * 9) * grow + 1;
				int c = (arm + j) % 3 == 0 ? color : (arm + j) % 3 == 1 ? light : dark;
				disc(g, x, y, rr, rr, Glass.argb(alpha * 0.55f * (1f - f * 0.6f), c));
			}
		}
		disc(g, cx, cy, 20 * grow, 20 * grow, Glass.argb(alpha * 0.75f, color));
		// light rays through the water and bubbles rising
		if (b > 500) {
			float in = clamp((b - 500) / 400f);
			Matrix3x2fStack pose = g.pose();
			for (int i = 0; i < 5; i++) {
				pose.pushMatrix();
				pose.translate(cx - 100 + i * 45, cy - 80);
				pose.rotate(0.35f);
				g.fill(0, 0, 8, 170, Glass.argb(alpha * 0.07f * in, 0xC8F0FF));
				pose.popMatrix();
			}
			for (int i = 0; i < 12; i++) {
				float x = cx - 90 + rnd(i, 3) * 180;
				float y = cy + 70 - ((b - 500) * (0.03f + rnd(i, 4) * 0.03f) + rnd(i, 5) * 140) % 150;
				ring(g, x, y, 2, 2, Glass.argb(alpha * 0.7f * in, 0xDDF5FF));
			}
		}
		if (b > 450 && alpha > 0.4f) item(g, stack, cx, cy, 3.6f * backOut(clamp((b - 450) / 420f)));
		if (b > 550) {
			float p = clamp((b - 550) / 350f);
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx, cy - 70 + (1f - p) * 6);
			pose.scale(2.7f, 2.7f);
			g.centeredText(font, Component.literal("DYE DROP!").withStyle(ChatFormatting.BOLD), 0, 0,
					Glass.argb(alpha * p, b < 1100 ? mix(0xFFFFFF, color, clamp((b - 550) / 550f)) : color));
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 1400, alpha, cx, cy + 50);
	}

	// ---- Mining looks: Ore and Corpse (several drops at once) ----

	private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
	private static boolean modelWarned;
	/** How long the ore / the corpse shakes before it bursts. */
	private static final long BURST_AT = 1100;
	private static final long POP_EVERY = 300;
	private static final long FLIGHT = 520;

	/** What a group animation shows: the drops, their prices, the corpse model or the ore block. */
	record Group(DropDesign design, String title, int color, List<ItemStack> items, List<String> prices, double total,
			@Nullable LivingEntity model, ItemStack source) {}

	/** Corpse armor as Hypixel dresses the Frozen Corpses (helmet ids as Skyblocker's corpse finder knows them). */
	private static String armorPrefix(String corpse) {
		return switch (corpse) {
			case "LAPIS" -> "LAPIS_ARMOR_";
			case "UMBER" -> "ARMOR_OF_YOG_";
			case "TUNGSTEN" -> "MINERAL_";
			default -> "VANGUARD_";
		};
	}

	/** The five Crystal Nucleus crystals: Amber, Jade, Sapphire, Amethyst, Topaz. */
	private static final int[] CRYSTALS = {0xF0A020, 0x3CD060, 0x3A7CFF, 0xB050FF, 0xF0E040};

	private static int corpseColor(String corpse) {
		return switch (corpse) {
			case "LAPIS" -> 0x3A5EE0;
			case "UMBER" -> 0xE0703F;
			case "TUNGSTEN" -> 0xC4C8D0;
			default -> 0x3AA8F0;
		};
	}

	private static ItemStack repo(String id, ItemStack fallback) {
		FlexibleItemStack f = ItemRepository.getItemStack(id);
		ItemStack s = f == null ? ItemStack.EMPTY : f.getStackOrEmpty();
		return s.isEmpty() ? fallback : s.copy();
	}

	/** A leather piece in the corpse's colour, for pieces the item list doesn't have (Vanguard). */
	private static ItemStack leather(net.minecraft.world.item.Item item, int rgb) {
		ItemStack s = new ItemStack(item);
		s.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(rgb));
		return s;
	}

	static Group group(DropDesign design, @Nullable String corpse, List<ItemStack> items) {
		List<String> prices = new ArrayList<>();
		double total = 0;
		for (ItemStack s : items) {
			double p = DropCard.priceOf(s) * Math.max(1, s.getCount());
			total += p;
			prices.add(p > 0 ? "≈ " + DropCard.coins(p) : "");
		}
		if (design == DropDesign.CORPSE) {
			// always the corpse you opened (Matching); Vanguard for a test or a drop outside a corpse
			String type = corpse == null ? "VANGUARD" : corpse.toUpperCase(java.util.Locale.ROOT);
			String prefix = armorPrefix(type);
			int color = corpseColor(type);
			ItemStack head = repo(prefix + "HELMET", repo("SKYBLOCK_CORPSE_" + type, leather(Items.LEATHER_HELMET, color)));
			ItemStack chest = repo(prefix + "CHESTPLATE", leather(Items.LEATHER_CHESTPLATE, color));
			ItemStack legs = repo(prefix + "LEGGINGS", leather(Items.LEATHER_LEGGINGS, color));
			ItemStack feet = repo(prefix + "BOOTS", leather(Items.LEATHER_BOOTS, color));
			LivingEntity model = null;
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null) {
				try {
					ArmorStand stand = new ArmorStand(mc.level, 0, 0, 0);
					stand.setShowArms(true);
					stand.setNoBasePlate(true);
					stand.setItemSlot(EquipmentSlot.HEAD, head);
					stand.setItemSlot(EquipmentSlot.CHEST, chest);
					stand.setItemSlot(EquipmentSlot.LEGS, legs);
					stand.setItemSlot(EquipmentSlot.FEET, feet);
					model = stand;
				} catch (RuntimeException e) {
					warn(e);
				}
			}
			return new Group(design, type + " CORPSE LOOT!", color, items, prices, total, model, repo("SKYBLOCK_CORPSE_" + type, head));
		}
		return new Group(design, design.title, design.color, items, prices, total, null, new ItemStack(Items.AMETHYST_SHARD));
	}

	private static void warn(Exception e) {
		if (modelWarned) return;
		modelWarned = true;
		LOGGER.warn("[Demon] Corpse model could not be drawn, showing the corpse icon instead", e);
	}

	/**
	 * The ore (or the corpse) glows up from inside, shakes harder and harder with dust falling off, cracks, then bursts
	 * with a flash, a shock wave, flying chunks and glitter; every drop pops out with a sparkle trail, lands with a flash
	 * and a bounce, and keeps a pulsing ring and rising sparks; name, price and the total below.
	 */
	static void drawGroup(GuiGraphicsExtractor g, Font font, Group gr, long t, long life, float alpha, long now) {
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		boolean corpse = gr.design() == DropDesign.CORPSE;
		boolean nucleus = gr.design() == DropDesign.NUCLEUS || gr.design() == DropDesign.PRISM;
		boolean prism = gr.design() == DropDesign.PRISM;
		// the whole scene shakes for a moment when it bursts
		float kick = t >= BURST_AT && t < BURST_AT + 260 ? (1f - (t - BURST_AT) / 260f) * 4f : 0f;
		float cx = sw / 2f + (float) Math.sin(t / 9.0) * kick;
		float cy = sh * 0.30f + (float) Math.cos(t / 11.0) * kick;
		int n = gr.items().size();
		int light = mix(gr.color(), 0xFFFFFF, 0.5f);
		Matrix3x2fStack pose = g.pose();

		// title
		pose.pushMatrix();
		pose.translate(cx, cy - 74);
		float tp = backOut(clamp(t / 320f));
		pose.scale(2.2f * tp, 2.2f * tp);
		g.centeredText(font, Component.literal(gr.title()).withStyle(ChatFormatting.BOLD), 0, -4, Glass.argb(alpha, gr.color()));
		pose.popMatrix();

		// the source
		float grow = backOut(clamp(t / 300f));
		float k0 = clamp(t / (float) BURST_AT);
		float shake = t < BURST_AT ? (float) Math.sin(t / 14.0) * k0 * k0 * 6f : 0f;
		if (nucleus) {
			drawNucleus(g, cx, cy, prism, t, k0, grow, alpha, now);
		} else if (t < BURST_AT || corpse) {
			// it glows up from inside, stronger and stronger
			float glow = corpse && t >= BURST_AT ? 0.5f : k0;
			disc(g, cx, cy - 6, (30 + 22 * glow) * grow, (30 + 22 * glow) * grow, Glass.argb(0.10f + 0.22f * glow * alpha, gr.color()));
			disc(g, cx, cy - 6, (16 + 12 * glow) * grow, (16 + 12 * glow) * grow, Glass.argb(0.25f * glow * alpha, light));
			if (corpse) {
				drawCorpse(g, gr, cx + shake, cy, grow, alpha);
			} else {
				item(g, gr.source(), cx + shake, cy - 6, 4.2f * grow);
				// glowing cracks spreading over the ore
				for (int i = 0; i < 7; i++) {
					double a = i * 0.9 + 0.4;
					float len = 30 * k0 * (0.5f + rnd(i, 9) * 0.6f);
					float bx = cx + shake + (float) Math.cos(a) * len * 0.55f;
					float by = cy - 6 + (float) Math.sin(a) * len * 0.55f;
					line(g, cx + shake, cy - 6, bx, by, Glass.argb(alpha * k0, light));
					line(g, bx, by, bx + (float) Math.cos(a + 0.6) * len * 0.45f, by + (float) Math.sin(a + 0.6) * len * 0.45f, Glass.argb(alpha * k0 * 0.8f, 0xFFFFFF));
				}
			}
			// dust and pebbles fall off while it shakes
			if (t < BURST_AT) {
				for (int i = 0; i < 10; i++) {
					float ph = ((t + i * 137) % 700) / 700f;
					float x = cx + (rnd(i, 21) - 0.5f) * 56;
					float y = cy + 18 + ph * ph * 44;
					int size = 1 + (int) (rnd(i, 23) * 3);
					g.fill((int) x, (int) y, (int) x + size, (int) y + size, Glass.argb((1 - ph) * alpha * k0, corpse ? 0xCFEFFF : i % 2 == 0 ? 0x5A6570 : 0x8A96A0));
				}
			}
		}
		// burst: flash, two shock waves, chunks that spin away and fall, glitter that drizzles down
		if (t >= BURST_AT) {
			long b = t - BURST_AT;
			if (b < 260) disc(g, cx, cy - 6, 20 + b * 1.1f, 20 + b * 1.1f, Glass.argb((1f - b / 260f) * 0.75f * alpha, 0xFFFFFF));
			for (int w2 = 0; w2 < 2; w2++) {
				float k = clamp((b - w2 * 140) / 700f);
				if (k > 0 && k < 1) ring(g, cx, cy - 6, 12 + k * (130 + w2 * 40), (12 + k * (130 + w2 * 40)) * 0.8f, Glass.argb((1 - k) * alpha, w2 == 0 ? gr.color() : 0xFFFFFF));
			}
			float k = clamp(b / 1100f);
			if (k < 1) {
				for (int i = 0; i < 30; i++) {
					double a = i / 30.0 * Math.PI * 2 + rnd(i, 3) * 0.4;
					float speed = 0.5f + rnd(i, 5) * 0.9f;
					float x = cx + (float) Math.cos(a) * 150 * speed * k;
					float y = cy - 6 + (float) Math.sin(a) * 110 * speed * k + k * k * 120;
					int size = corpse || nucleus ? 2 + (int) (rnd(i, 7) * 3) : 3 + (int) (rnd(i, 7) * 4);
					int col = nucleus ? CRYSTALS[i % 5]
							: corpse ? (i % 3 == 0 ? 0xFFFFFF : gr.color())
							: (i % 3 == 0 ? 0x7FD8FF : i % 3 == 1 ? 0x4A5560 : 0x6A7580);
					// a chunk that tumbles: drawn as a square and a slanted one
					g.fill((int) x, (int) y, (int) x + size, (int) y + size, Glass.argb((1 - k) * alpha, col));
					if (!corpse && !nucleus && size > 4) g.fill((int) x + 1, (int) y - 1, (int) x + size - 1, (int) y + size + 1, Glass.argb((1 - k) * alpha * 0.7f, shade(col, 0.7f)));
				}
			}
			// glitter drizzles down after the burst
			for (int i = 0; i < 16; i++) {
				float ph = ((b + i * 173) % 1400) / 1400f;
				if (b < 200 || b > 2600) break;
				float x = cx + (rnd(i, 41) - 0.5f) * 220;
				float y = cy - 60 + ph * 150;
				int sa = Glass.argb((float) Math.sin(ph * Math.PI) * alpha * 0.9f, i % 2 == 0 ? 0xFFFFFF : light);
				g.fill((int) x, (int) y - 1, (int) x + 1, (int) y + 2, sa);
				g.fill((int) x - 1, (int) y, (int) x + 2, (int) y + 1, sa);
			}
		}

		// the drops
		float spacing = Math.min(92, (sw * 0.85f) / Math.max(1, n));
		float rowY = cy + 66;
		long lastLand = BURST_AT + 80 + (n - 1) * POP_EVERY + FLIGHT;
		for (int i = 0; i < n; i++) {
			long from = BURST_AT + 80 + i * POP_EVERY;
			float p = clamp((t - from) / (float) FLIGHT);
			if (p <= 0) continue;
			float tx = cx + (i - (n - 1) / 2f) * spacing;
			long sinceLand = t - from - FLIGHT;
			if (p < 1f) {
				// sparkle trail behind the flying drop
				for (int tr = 1; tr <= 5; tr++) {
					float q = Math.max(0, p - tr * 0.05f);
					float qe = 1f - (1f - q) * (1f - q) * (1f - q);
					float qx = cx + (tx - cx) * qe;
					float qy = (cy - 10) + (rowY - (cy - 10)) * qe - 80f * (float) Math.sin(qe * Math.PI);
					int ta = Glass.argb(alpha * (1f - tr / 6f) * 0.8f, tr % 2 == 0 ? 0xFFFFFF : gr.color());
					g.fill((int) qx - 1, (int) qy - 1, (int) qx + 2, (int) qy + 2, ta);
				}
			} else {
				float ga = clamp(sinceLand / 300f) * alpha;
				// a flash when it lands
				if (sinceLand < 220) disc(g, tx, rowY, 14 + sinceLand * 0.12f, 14 + sinceLand * 0.12f, Glass.argb((1f - sinceLand / 220f) * 0.7f * alpha, 0xFFFFFF));
				// soft glow and a ring that keeps pulsing out
				disc(g, tx, rowY, 24, 24, Glass.argb(0.20f * ga, gr.color()));
				float pulse = ((now + i * 260) % 1300) / 1300f;
				ring(g, tx, rowY, 14 + pulse * 22, 14 + pulse * 22, Glass.argb((1f - pulse) * 0.7f * ga, gr.color()));
				// sparks rising up from it
				for (int s2 = 0; s2 < 5; s2++) {
					float ph = ((now + s2 * 211 + i * 97) % 1200) / 1200f;
					float sx = tx + (rnd(s2 + i * 7, 31) - 0.5f) * 34;
					float sy = rowY + 10 - ph * 40;
					int sa = Glass.argb((float) Math.sin(ph * Math.PI) * ga, s2 % 2 == 0 ? 0xFFFFFF : light);
					g.fill((int) sx, (int) sy, (int) sx + 2, (int) sy + 2, sa);
				}
			}
			float e = 1f - (1f - p) * (1f - p) * (1f - p);
			float x = cx + (tx - cx) * e;
			float y = (cy - 10) + (rowY - (cy - 10)) * e - 80f * (float) Math.sin(Math.min(1f, e) * Math.PI);
			float bounce = sinceLand >= 0 && sinceLand < 260 ? 1f + 0.25f * (float) Math.sin(sinceLand / 260.0 * Math.PI) : 1f;
			item(g, gr.items().get(i), x, y, 3f * bounce);
			if (sinceLand < 0) continue;
			float a2 = clamp((sinceLand - 120) / 250f) * alpha;
			// bold letters are a bit wider: leave room for that
			int maxW = (int) ((spacing / 1.2f - 6) * 0.88f);
			pose.pushMatrix();
			pose.translate(tx, rowY + 30);
			pose.scale(1.2f, 1.2f);
			String name = DemonCanvas.fit(font, DropCard.displayName(gr.items().get(i)), maxW);
			g.centeredText(font, Component.literal(name).withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(a2, 0xFFFFFF));
			if (!gr.prices().get(i).isEmpty()) {
				pose.translate(0, 11);
				pose.scale(1.1f, 1.1f);
				g.centeredText(font, priceText(gr.prices().get(i)), 0, 0, Glass.argb(a2, 0xFAC775));
			}
			pose.popMatrix();
		}
		// total
		if (t > lastLand) {
			float a3 = clamp((t - lastLand - 250) / 300f) * alpha;
			String sum = n + (n == 1 ? " drop" : " drops") + (gr.total() > 0 ? " · ≈ " + DropCard.coins(gr.total()) + " Coins" : "");
			pose.pushMatrix();
			pose.translate(cx, rowY + 66);
			pose.scale(1.4f, 1.4f);
			g.centeredText(font, Component.literal(sum).withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(a3, 0x6FE3A5));
			pose.popMatrix();
		}
	}

	/** The real corpse: an armor stand in the corpse's armor; if Minecraft can't draw it here, the corpse icon. */
	private static void drawCorpse(GuiGraphicsExtractor g, Group gr, float x, float cy, float grow, float alpha) {
		if (alpha < 0.35f) return;
		if (gr.model() != null) {
			try {
				int size = (int) (40 * grow);
				int x0 = (int) (x - 34);
				int y0 = (int) (cy - 64);
				InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x0 + 68, y0 + 104, Math.max(1, size), 0.0625f, x, cy - 40, gr.model());
				return;
			} catch (RuntimeException e) {
				warn(e);
			}
		}
		item(g, gr.source(), x, cy - 6, 4.2f * grow);
	}

	/** A small crystal: a glowing diamond (a gem shape) in its colour with a white highlight. */
	private static void crystal(GuiGraphicsExtractor g, float x, float y, float r, int col, float alpha) {
		disc(g, x, y, r * 1.4f, r * 1.4f, Glass.argb(0.35f * alpha, col));
		for (int dy = -(int) r; dy <= (int) r; dy++) {
			float w = r - Math.abs(dy); // widest in the middle, a point at top and bottom
			g.fill((int) (x - w), (int) (y + dy), (int) (x + w), (int) (y + dy + 1), Glass.argb(alpha, col));
		}
		g.fill((int) (x - r * 0.35f), (int) (y - r * 0.4f), (int) (x - r * 0.35f) + 2, (int) (y + r * 0.15f), Glass.argb(0.7f * alpha, 0xFFFFFF));
	}

	/** An upward triangle (a prism): a faint fill with edges that glow in flowing rainbow. */
	private static void prismTriangle(GuiGraphicsExtractor g, float x, float y, float r, long t, float alpha) {
		disc(g, x, y + r * 0.2f, r * 1.5f, r * 1.5f, Glass.argb(0.16f * alpha, 0xFFFFFF));
		for (int dy = -(int) r; dy <= (int) r; dy++) {
			float w = (dy + r) / 2f; // a point at the top, full width at the base
			g.fill((int) (x - w), (int) (y + dy), (int) (x + w), (int) (y + dy + 1), Glass.argb(0.16f * alpha, 0xDFE8FF));
		}
		rainbowEdge(g, x, y - r, x - r, y + r, t, alpha);
		rainbowEdge(g, x, y - r, x + r, y + r, t, alpha);
		rainbowEdge(g, x - r, y + r, x + r, y + r, t, alpha);
	}

	/** One edge of the prism, drawn as little segments whose rainbow hue flows along it over time. */
	private static void rainbowEdge(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, long t, float alpha) {
		int seg = 26;
		for (int i = 0; i < seg; i++) {
			float a = i / (float) seg;
			float b = (i + 1) / (float) seg;
			float hue = (a * 0.6f + t / 1100f) % 1f;
			int col = Color.HSBtoRGB(hue, 0.85f, 1f) & 0xFFFFFF;
			line(g, x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * b, y0 + (y1 - y0) * b, Glass.argb(alpha, col));
		}
	}

	/**
	 * The Crystal Nucleus: the five crystals circle inward and merge (Nucleus), or a prism in the middle splits a white
	 * beam into the five colours (Prism). After the burst the drops pop out with the shared animation.
	 */
	private static void drawNucleus(GuiGraphicsExtractor g, float cx, float cy, boolean prism, long t, float k0, float grow, float alpha, long now) {
		float y = cy - 6;
		if (prism) {
			// a prism triangle with flowing rainbow edges; the five colours split out to the right as it charges
			float s = (18 + 10 * k0) * grow;
			disc(g, cx, y, (20 + 18 * k0) * grow, (20 + 18 * k0) * grow, Glass.argb(0.18f * alpha * (0.4f + k0), 0xB050FF));
			for (int i = 0; i < 5; i++) {
				float a = (i - 2) * 0.30f; // fan out around straight right
				float len = (34 + 110 * k0) * grow;
				float ex = cx + (float) Math.cos(a) * len;
				float ey = y + (float) Math.sin(a) * len;
				int col = CRYSTALS[i];
				line(g, cx + s * 0.4f, y, ex, ey, Glass.argb(0.9f * alpha * (0.3f + 0.7f * k0), col));
				// a brighter core along the beam and a little glow at its tip
				line(g, cx + s * 0.4f, y, cx + s * 0.4f + (ex - cx - s * 0.4f) * 0.6f, y + (ey - y) * 0.6f, Glass.argb(0.6f * alpha * k0, mix(col, 0xFFFFFF, 0.5f)));
				disc(g, ex, ey, 3f * k0, 3f * k0, Glass.argb(0.8f * alpha * k0, col));
			}
			prismTriangle(g, cx, y, s, t, alpha);
			return;
		}
		// five crystals circling in toward the centre, then merging
		float glow = 10 + 24 * k0;
		disc(g, cx, y, glow * grow, glow * grow, Glass.argb(0.22f * alpha, 0xB050FF));
		disc(g, cx, y, (glow * 0.6f) * grow, (glow * 0.6f) * grow, Glass.argb(0.25f * alpha, 0xFFFFFF));
		for (int i = 0; i < 5; i++) {
			double an = i / 5.0 * Math.PI * 2 + t * 0.012;
			float r = (72 * (1 - k0) + 6) * grow;
			float x = cx + (float) Math.cos(an) * r;
			float cyc = y + (float) Math.sin(an) * r * 0.62f;
			crystal(g, x, cyc, (6 + 3 * k0) * grow, CRYSTALS[i], alpha);
			if (k0 > 0.4f) line(g, x, cyc, cx, y, Glass.argb((k0 - 0.4f) * alpha, CRYSTALS[i]));
		}
	}

	private static int mix(int a, int b, float f) {
		int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
		int gg = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
		int bb = (int) ((a & 255) * (1 - f) + (b & 255) * f);
		return (r << 16) | (gg << 8) | bb;
	}

	// ---- Gold: golden rays, coins burst out, the title slams in, a coin pile stays ----

	private static void jackpot(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, long t, float alpha,
			float cx, float cy) {
		Matrix3x2fStack pose = g.pose();
		float grow = clamp(t / 400f);
		// short rays right around the item - you keep playing, it's not a casino screen
		float len = 72f * grow;
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.rotate(t / 2400f);
		for (int i = 0; i < 16; i++) {
			pose.pushMatrix();
			pose.rotate((float) (i / 16.0 * Math.PI * 2));
			g.fill(14, -3, (int) len, 3, Glass.argb(alpha * 0.13f * (t > 1800 ? Math.max(0.4f, 1f - (t - 1800) / 1500f) : 1f), 0xFAC775));
			g.fill(14, -1, (int) len, 1, Glass.argb(alpha * 0.18f, 0xFFE7A8));
			pose.popMatrix();
		}
		pose.popMatrix();
		// coins burst out and fall
		if (t > 300) {
			float s = (t - 300) / 1000f;
			for (int i = 0; i < 20; i++) {
				double a = rnd(i, 1) * Math.PI * 2;
				float speed = 40 + rnd(i, 2) * 55;
				float x = cx + (float) Math.cos(a) * speed * s;
				float y = cy + (float) Math.sin(a) * speed * s * 0.8f + 90 * s * s;
				float fade = clamp(1.6f - s);
				if (fade <= 0) continue;
				coin(g, x, y, Glass.argb(alpha * fade, 0xF5B82E), Glass.argb(alpha * fade, 0xFFE08A));
			}
		}
		// a pile of coins under the item
		if (t > 1100) {
			int n = Math.min(18, (int) ((t - 1100) / 40));
			for (int i = 0; i < n; i++) {
				float x = cx - 54 + i * 6.4f;
				float y = cy + 62 - (i % 4) * 2 - (i > 5 && i < 12 ? 3 : 0);
				coin(g, x, y, Glass.argb(alpha, 0xF5B82E), Glass.argb(alpha, 0xFFE08A));
			}
		}
		if (t > 480 && alpha > 0.4f) item(g, stack, cx, cy, 3.2f * backOut(clamp((t - 480) / 380f)));
		if (t > 700) {
			float p = clamp((t - 700) / 220f);
			float scale = 2.2f + (1f - p) * 1.6f;
			float shake = t < 1050 ? (float) Math.sin(t / 18.0) * 2.5f * (1f - clamp((t - 700) / 350f)) : 0f;
			pose.pushMatrix();
			pose.translate(cx + shake, cy - 56);
			pose.scale(scale, scale);
			g.centeredText(font, Component.literal("CRAZY RARE!").withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(alpha * p, 0xFAC775));
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 1000, alpha, cx, cy + 32);
	}

	// ---- Rainbow: light is pulled in, a flash, a colourful shock wave and sparks, the item shoots out ----

	private static void supernova(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, long t, float alpha,
			float cx, float cy, int sw, int sh, long now) {
		if (t < 620) {
			for (int i = 0; i < 24; i++) {
				double a = i / 24.0 * Math.PI * 2;
				float r = 95f * (1f - ((t / 620f + i * 0.137f) % 1f));
				float r2 = Math.max(0, r - 9);
				line(g, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2,
						Glass.argb(alpha * 0.7f, 0xFFFFFF));
			}
			float pulse = 3f + 2f * (float) Math.abs(Math.sin(t / 70.0)) + t / 200f;
			disc(g, cx, cy, pulse + 3, pulse + 3, Glass.argb(alpha * 0.4f, 0xFFFFFF));
			disc(g, cx, cy, pulse, pulse, Glass.argb(alpha, 0xFFFFFF));
			return;
		}
		long b = t - 620;
		// a short soft flash
		if (b < 260) g.fill(0, 0, sw, sh, Glass.argb(alpha * 0.32f * (1f - b / 260f), 0xFFFFFF));
		// shock wave rings
		if (b < 900) {
			for (int k = 0; k < 4; k++) {
				float r = b * 0.38f + k * 13;
				float fade = 1f - b / 900f;
				ring(g, cx, cy, r, r * 0.8f, Glass.argb(alpha * fade, DropDesign.RAINBOW.color(now, k * 4)));
			}
		}
		// sparks: fly out fast, then drift down slowly
		for (int i = 0; i < 40; i++) {
			double a = rnd(i, 3) * Math.PI * 2;
			float speed = 0.09f + rnd(i, 4) * 0.08f;
			float fly = Math.min(b, 700) * speed + Math.max(0, b - 700) * speed * 0.15f;
			float x = cx + (float) Math.cos(a) * fly;
			float y = cy + (float) Math.sin(a) * fly * 0.8f + Math.max(0, b - 700) * 0.02f;
			float fade = b < 1500 ? 1f : Math.max(0f, 1f - (b - 1500) / 1200f);
			if (fade <= 0) continue;
			int col = DropDesign.RAINBOW.color(now, i * 2);
			g.fill((int) x, (int) y, (int) x + 2, (int) y + 2, Glass.argb(alpha * fade, col));
		}
		// the item shoots out a bit too big and settles
		if (alpha > 0.4f) item(g, stack, cx, cy, 3.4f * backOut(clamp(b / 300f)) + 1.0f * clamp(b / 150f) * (1f - clamp(b / 500f)));
		if (b > 150) {
			String title = "RARE DROP!";
			float a = clamp((b - 150) / 250f) * alpha;
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx, cy - 68);
			pose.scale(2.7f, 2.7f);
			Component whole = Component.literal(title).withStyle(ChatFormatting.BOLD);
			int x = -font.width(whole) / 2;
			for (int i = 0; i < title.length(); i++) {
				Component ch = Component.literal(String.valueOf(title.charAt(i))).withStyle(ChatFormatting.BOLD);
				g.text(font, ch, x, 0, Glass.argb(a, DropDesign.RAINBOW.color(now, i)), true);
				x += font.width(ch);
			}
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 1200, alpha, cx, cy + 44);
	}

	// ---- Crimson: the screen edges turn blood red, a red moon rises and cracks open, the item inside ----

	private static void bloodMoon(GuiGraphicsExtractor g, Font font, ItemStack stack, String price, long t, float alpha,
			float cx, float cy, int sw, int sh) {
		float edge = clamp(t / 600f) * (t > 2200 ? Math.max(0.55f, 1f - (t - 2200) / 1500f) : 1f);
		for (int i = 0; i < 14; i++) {
			int c = Glass.argb(alpha * edge * 0.30f * (1f - i / 14f), 0x7A0000);
			int th = 3;
			g.fill(0, i * th, sw, i * th + th, c);
			g.fill(0, sh - i * th - th, sw, sh - i * th, c);
			g.fill(i * th, (i + 1) * th, i * th + th, sh - (i + 1) * th, c);
			g.fill(sw - i * th - th, (i + 1) * th, sw - i * th, sh - (i + 1) * th, c);
		}
		float rise = backOut(clamp((t - 250) / 750f));
		float shake = t > 1000 && t < 1300 ? (float) Math.sin(t / 15.0) * 2f : 0f;
		float my = cy + 130 * (1f - rise);
		if (t > 250) {
			disc(g, cx + shake, my, 43, 43, Glass.argb(alpha * 0.25f, 0xFF2020));
			disc(g, cx + shake, my, 36, 36, Glass.argb(alpha * 0.92f, 0x8B0000));
			disc(g, cx - 11 + shake, my - 10, 10, 10, Glass.argb(alpha * 0.6f, 0xA31515));
			disc(g, cx + 12 + shake, my + 11, 6, 6, Glass.argb(alpha * 0.5f, 0x6A0000));
		}
		// cracks burst out of the moon
		if (t > 1000) {
			float c = clamp((t - 1000) / 300f);
			for (int i = 0; i < 6; i++) {
				double a = i * 1.05 + 0.3;
				float r0 = 31;
				float r1 = r0 + 29 * c;
				line(g, cx + (float) Math.cos(a) * r0, my + (float) Math.sin(a) * r0, cx + (float) Math.cos(a) * r1, my + (float) Math.sin(a) * r1,
						Glass.argb(alpha, 0xFF4040));
			}
		}
		if (t > 1050 && alpha > 0.4f) item(g, stack, cx + shake, my, 3.5f * backOut(clamp((t - 1050) / 380f)));
		if (t > 1100) {
			float p = clamp((t - 1100) / 250f);
			float s2 = t < 1450 ? (float) Math.sin(t / 16.0) * 2f * (1f - p) : 0f;
			Matrix3x2fStack pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx + s2, cy - 72);
			pose.scale(2.7f, 2.7f);
			g.centeredText(font, Component.literal("INSANE DROP!").withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(alpha * p, 0xFF3030));
			pose.popMatrix();
		}
		nameAndPrice(g, font, stack, price, t, 1400, alpha, cx, cy + 54);
	}

	// ---- shared ----

	/** A filled ellipse, drawn as one row of pixels per line. */
	private static void disc(GuiGraphicsExtractor g, float cx, float cy, float rx, float ry, int argb) {
		if (rx < 0.5f || ry < 0.5f) return;
		int r = (int) Math.ceil(ry);
		for (int dy = -r; dy <= r; dy++) {
			float f = 1f - (dy * dy) / (ry * ry);
			if (f <= 0) continue;
			int w = (int) (rx * Math.sqrt(f));
			g.fill((int) cx - w, (int) cy + dy, (int) cx + w + 1, (int) cy + dy + 1, argb);
		}
	}

	/** A thin ellipse outline made of small dots. */
	private static void ring(GuiGraphicsExtractor g, float cx, float cy, float rx, float ry, int argb) {
		int n = Math.max(24, (int) (rx * 0.9f));
		for (int i = 0; i < n; i++) {
			double a = i / (double) n * Math.PI * 2;
			int x = (int) (cx + Math.cos(a) * rx);
			int y = (int) (cy + Math.sin(a) * ry);
			g.fill(x - 1, y - 1, x + 1, y + 1, argb);
		}
	}

	private static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int argb) {
		Matrix3x2fStack pose = g.pose();
		float len = (float) Math.hypot(x1 - x0, y1 - y0);
		if (len < 0.5f) return;
		pose.pushMatrix();
		pose.translate(x0, y0);
		pose.rotate((float) Math.atan2(y1 - y0, x1 - x0));
		g.fill(0, 0, (int) Math.ceil(len), 1, argb);
		pose.popMatrix();
	}

	private static void coin(GuiGraphicsExtractor g, float x, float y, int body, int shine) {
		g.fill((int) x - 3, (int) y - 2, (int) x + 3, (int) y + 2, body);
		g.fill((int) x - 2, (int) y - 1, (int) x + 2, (int) y, shine);
	}

	/** The same "random" number for the same coin or spark every frame. */
	private static float rnd(int i, int salt) {
		int h = i * 0x9E3779B1 + salt * 0x85EBCA77;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return (h & 0xFFFF) / 65535f;
	}

	private static int shade(int rgb, float f) {
		return ((int) (((rgb >> 16) & 255) * f) << 16) | ((int) (((rgb >> 8) & 255) * f) << 8) | (int) ((rgb & 255) * f);
	}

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
		pose.scale(1.6f, 1.6f);
		g.centeredText(font, Component.literal(DropCard.displayName(stack)).withStyle(ChatFormatting.BOLD), 0, 0, Glass.argb(a, 0xFFFFFF));
		if (!price.isEmpty()) {
			pose.translate(0, 11);
			pose.scale(1.1f, 1.1f);
			g.centeredText(font, priceText(price), 0, 0, Glass.argb(a, 0xFAC775));
		}
		pose.popMatrix();
	}

	/** Every price in the drop looks: gold and bold. */
	static Component priceText(String price) {
		return Component.literal(price).withStyle(ChatFormatting.BOLD);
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
