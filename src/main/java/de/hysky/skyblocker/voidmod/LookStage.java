package de.hysky.skyblocker.voidmod;

import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import de.hysky.skyblocker.voidmod.LookKit.Mesh;

import static de.hysky.skyblocker.voidmod.LookKit.PI;
import static de.hysky.skyblocker.voidmod.LookKit.WHITE;
import static de.hysky.skyblocker.voidmod.LookKit.back;
import static de.hysky.skyblocker.voidmod.LookKit.mix;
import static de.hysky.skyblocker.voidmod.LookKit.out;
import static de.hysky.skyblocker.voidmod.LookKit.sin;
import static de.hysky.skyblocker.voidmod.LookKit.step;

/**
 * One frame of a drop animation: shapes, texts and the real items in 3D, drawn in the order they are added. Positions
 * are for a 1080 pixel high screen with x from the middle (a bit smaller than that, around {@link #CY}).
 */
final class LookStage {
	/** The height the drop floats at. */
	static final float CY = 243;
	private static final float SIZE = 0.85f;
	/** More items than this never show at once. */
	private static final ItemStackRenderState[] STATES = new ItemStackRenderState[12];
	/** How big an item's model is (a head is half a block, most items a whole one), so all of them end up equally big. */
	private static final Map<ItemStack, Float> UNITS = new IdentityHashMap<>();

	final GuiGraphicsExtractor g;
	final Font font;
	final float alpha;
	private final float s;
	private final float top;
	private final float px;
	private final float middle;
	private float shakeX;
	private float shakeY;
	private int items;
	Mesh mesh;

	LookStage(GuiGraphicsExtractor g, Font font, float alpha) {
		this.g = g;
		this.font = font;
		this.alpha = alpha;
		float full = Math.min(g.guiHeight() / 1080f, g.guiWidth() / 1760f);
		this.s = full * SIZE;
		this.top = CY * (full - this.s);
		this.middle = g.guiWidth() / 2f;
		this.px = 1f / (this.s * Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()));
		this.mesh = new Mesh(this.px, alpha);
	}

	/** The whole scene jumps for a moment. */
	void shake(float t, float from, float last, float strength) {
		if (t < from || t > from + last) return;
		float k = strength * (1 - (t - from) / last);
		int step = (int) (t * 40);
		shakeX += (LookKit.rnd(step, 1) - 0.5f) * k;
		shakeY += (LookKit.rnd(step, 2) - 0.5f) * k;
	}

	private void push() {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(middle, top);
		pose.scale(s, s);
		pose.translate(shakeX, shakeY);
	}

	/** Draws the shapes collected so far (what comes next is in front of them). */
	void flush() {
		if (mesh.corners == 0) return;
		push();
		mesh.submit(g);
		g.pose().popMatrix();
		mesh = new Mesh(px, alpha);
	}

	/** Design position to GUI pixels. */
	float guiX(float x) {
		return middle + (x + shakeX) * s;
	}

	float guiY(float y) {
		return top + (y + shakeY) * s;
	}

	float gui(float size) {
		return size * s;
	}

	/** Text centred on x, y; {@code size} = one font pixel, smaller if it would get wider than {@code maxWidth}. */
	void text(Component text, float x, float y, float size, float maxWidth, float a, int rgb, boolean shadow) {
		int argb = Glass.argb(Math.min(1, a) * alpha, rgb);
		if (argb >>> 24 < 8) return;
		flush();
		float w = Math.max(1, font.width(text) - 1);
		float scale = Math.min(size, maxWidth / w);
		push();
		Matrix3x2fStack pose = g.pose();
		pose.translate(x - w * scale / 2, y - 3.5f * scale);
		pose.scale(scale, scale);
		g.text(font, text, 0, 0, argb, shadow);
		pose.popMatrix();
	}

	/** The real item in 3D, {@code size} wide. {@code room}: its biggest size in this animation (the area it is drawn in stays the same). */
	void item(ItemStack stack, float x, float y, float size, float room, float yaw, float pitch, float roll) {
		if (size * s < 2 || stack.isEmpty() || items >= STATES.length || alpha <= 0.02f) return;
		flush();
		Minecraft mc = Minecraft.getInstance();
		ItemStackRenderState state = STATES[items] == null ? STATES[items] = new ItemStackRenderState() : STATES[items];
		items++;
		mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.FIXED, mc.level, null, 0);
		float cx = guiX(x);
		float cy = guiY(y);
		int half = (int) Math.ceil(room * 0.8f * s) + 1;
		int x0 = Math.round(cx) - half;
		int y0 = Math.round(cy) - half;
		int x1 = x0 + half * 2;
		int y1 = y0 + half * 2;
		ScreenRectangle scissor = g.scissorStack.peek();
		// "fixed" shows an item from behind, like in an item frame: half a turn more
		g.guiRenderState.addPicturesInPictureState(new DyeHeadRenderer.State(state, pitch, yaw + PI, -roll, size * s / unit(stack, state), cx - x0 - half,
				cy - y0 - half, x0, y0, x1, y1, scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
	}

	private static float unit(ItemStack stack, ItemStackRenderState state) {
		if (UNITS.size() > 40) UNITS.clear();
		return UNITS.computeIfAbsent(stack, _ -> {
			float fallback = stack.is(Items.PLAYER_HEAD) ? 0.5f : 1;
			try {
				AABB box = state.getModelBoundingBox();
				float widest = (float) Math.max(box.getXsize(), box.getYsize());
				return widest > 0.1f && widest < 8 ? widest : fallback;
			} catch (RuntimeException _) {
				return fallback;
			}
		});
	}

	/** The drop itself: spins in {@code q} seconds after the burst, then sways; it shrinks away at the end. */
	void hero(ItemStack stack, float t, float q, float size, float fromY) {
		if (q <= 0) return;
		float p = step(q, 0, 0.36f);
		float grow = (0.4f + 0.6f * back(p)) * (1 + 0.12f * sin(p * PI)) * back(Math.min(1, alpha));
		item(stack, 0, CY + 5 * sin(t * 2.2f) + fromY * (1 - out(step(q, 0, 0.5f))), size * grow, size * 1.2f,
				-7.85f * (1 - out(step(q, 0, 0.75f))) + 0.35f + 0.42f * sin(t * 1.5f) * step(q, 0.4f, 0.9f), 0.14f + 0.08f * sin(t * 1.9f), 0);
	}

	// ---- the words every look ends with ----

	/** A dark band that fades out on every side. */
	private void band(float k) {
		float[] xs = {-470, -188, 188, 470};
		float[] xa = {0, 1, 1, 0};
		float[] ys = {346, 376, 406, 486, 515, 545};
		float[] ya = {0, 0.32f, 0.62f, 0.62f, 0.32f, 0};
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 5; j++) {
				mesh.quad(xs[i], ys[j], mesh.color(k * xa[i] * ya[j], 0x060709), xs[i], ys[j + 1], mesh.color(k * xa[i] * ya[j + 1], 0x060709),
						xs[i + 1], ys[j + 1], mesh.color(k * xa[i + 1] * ya[j + 1], 0x060709), xs[i + 1], ys[j], mesh.color(k * xa[i + 1] * ya[j], 0x060709));
			}
		}
	}

	/** Title, name and price below the drop. {@code letters}: a colour per letter (they swing then), null for one colour. */
	void words(float t, float from, String title, String name, String price, int color, @Nullable IntUnaryOperator letters) {
		float a = step(t, from, from + 0.14f);
		if (a <= 0) return;
		band(a);
		text(Component.literal(title), 0, 395 - 18 * (1 - out(a)), 5 + 1.6f * (1 - out(step(t, from, from + 0.28f))), 700, a, WHITE, true);
		float n = step(t, from + 0.14f, from + 0.33f);
		if (n > 0) {
			float size = 7 * (1 + 0.42f * sin(n * PI) * (1 - n));
			float y = 456 + 16 * (1 - out(n));
			Component whole = bold(name);
			float w = Math.max(1, font.width(whole) - 1);
			float scale = Math.min(size, 640 / w);
			if (letters == null) {
				text(whole, 5, y + 5, size, 640, n, mix(color, 0, 0.6f), false);
				text(whole, 0, y, size, 640, n, mix(color, WHITE, 0.1f), false);
			} else {
				float x = -w * scale / 2;
				for (int i = 0; i < name.length(); i++) {
					Component letter = bold(name.substring(i, i + 1));
					float lw = font.width(letter) * scale;
					float ly = y + 4 * sin(t * 4 - i * 0.55f);
					text(letter, x + (lw - scale) / 2 + 5, ly + 5, scale, 999, n, mix(letters.applyAsInt(i), 0, 0.7f), false);
					text(letter, x + (lw - scale) / 2, ly, scale, 999, n, letters.applyAsInt(i), false);
					x += lw;
				}
			}
		}
		float p = step(t, from + 0.5f, from + 0.7f);
		if (p > 0 && !price.isEmpty()) text(bold(price), 0, 510 + 8 * (1 - out(p)), 3.7f, 760, p, 0xFFCF6B, true);
	}

	/** The name again, huge and see-through behind the drop, drifting by. */
	void drift(float t, float from, String name, int color, @Nullable IntUnaryOperator letters) {
		if (t < from) return;
		MutableComponent text = bold(letters == null ? name : "");
		if (letters != null) {
			for (int i = 0; i < name.length(); i++) text.append(bold(name.substring(i, i + 1)).withColor(letters.applyAsInt(i)));
		}
		text(text, -105 + 340 * (1 - (float) Math.exp(-(t - from) / 3.1f)), 262, 18.6f, 1560, 0.5f * step(t, from, from + 0.8f), mix(color, WHITE, 0.2f), false);
	}

	static MutableComponent bold(String text) {
		return Component.literal(text).withStyle(ChatFormatting.BOLD);
	}

	static String upper(String text) {
		return text.toUpperCase(Locale.ROOT);
	}
}
