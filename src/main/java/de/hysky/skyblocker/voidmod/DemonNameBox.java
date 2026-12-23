package de.hysky.skyblocker.voidmod;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Boxes for custom names: a part of the name on a coloured sign (pill, tag, ribbon, outline). It is still plain text, so it
 * works everywhere a name is drawn: for every letter there is a piece of the box (a grey glyph in the look's colour), a step
 * back, and the letter on top. Box pieces and letters are in one font, so they share a texture and keep their order.
 */
public final class DemonNameBox {
	public static final String NONE = "NONE";
	public static final List<String> BOXES = List.of(NONE, "PILL", "TAG", "RIBBON", "OUTLINE");
	private static final FontDescription BOX = font("demon_box");
	private static final FontDescription SMALL = font("demon_box_small");
	/** Box pieces: per box 32 codes - left end, right end, then the middle in 1 to 10 pixels. */
	private static final char PIECES = '\uE000';
	/** Steps back: this + n goes n pixels left (1 to 12). */
	private static final char BACK = '\uE100';
	private static final int WIDEST = 10;
	/**
	 * Over heads a glyph with a shadow is drawn a little in front of one without, which keeps the letters in front of the
	 * box at every distance. This shadow is there but too faint to be seen.
	 */
	private static final int UNSEEN_SHADOW = 0x02010101;

	private DemonNameBox() {}

	private static FontDescription font(String name) {
		return new FontDescription.Resource(Identifier.fromNamespaceAndPath("skyblocker", name));
	}

	public static boolean boxed(DemonNameLook.Part p) {
		return !NONE.equals(p.box);
	}

	/** Letters in small capitals (without a box). */
	static Style small(Style style) {
		return style.withFont(SMALL);
	}

	/** "[545]" → "545": the box replaces the brackets. */
	static String inside(String text) {
		return text.length() > 2 && text.startsWith("[") && text.endsWith("]") ? text.substring(1, text.length() - 1) : text;
	}

	/** The text on its box. {@code world}: over a player's head (3D), otherwise on the screen. */
	static MutableComponent paint(String text, DemonNameLook.Part p, long now, Style base, boolean world) {
		String s = inside(text);
		int n = s.length();
		int[] cols = DemonNameLook.colors(p);
		boolean outline = "OUTLINE".equals(p.box);
		boolean dark = !outline && bright(cols, p.gradient);
		FontDescription font = p.small ? SMALL : BOX;
		char pieces = (char) (PIECES + (Math.max(1, BOXES.indexOf(p.box)) - 1) * 32);
		// the box itself: never bold, underlined ..., clicks and hover texts of the line stay
		Style box = base.withFont(font).withBold(false).withItalic(false).withUnderlined(false).withStrikethrough(false).withObfuscated(false);
		if (world) box = box.withShadowColor(0);
		MutableComponent out = Component.empty();
		for (int i = 0; i < n; i++) {
			int rgb = DemonNameLook.color(cols, p, i, n, now);
			Style tile = box.withColor(rgb);
			if (i == 0) out.append(Component.literal(pieces + back(1)).withStyle(tile));
			int ink = outline ? DemonNameLook.mix(rgb, 0xFFFFFF, 0.25f) : dark ? 0x16161C : 0xFFFFFF;
			// the outline is dark inside already, a shadow would only cut into its edge
			int shadow = world ? UNSEEN_SHADOW : outline ? 0 : 0xFF000000 | DemonNameLook.mix(rgb, dark ? 0xFFFFFF : 0x000000, dark ? 0.3f : 0.5f);
			Style letter = base.withFont(font).withColor(ink).withShadowColor(shadow).withBold(p.bold).withItalic(p.italic)
					.withUnderlined(p.underline).withStrikethrough(p.strike);
			Component ch = Component.literal(s.substring(i, i + 1)).withStyle(letter);
			int width = Minecraft.getInstance().font.width(ch);
			if (width > 0) out.append(Component.literal(middle(pieces, width)).withStyle(tile));
			out.append(ch);
			if (i == n - 1) out.append(Component.literal((char) (pieces + 1) + back(1)).withStyle(tile));
		}
		return out;
	}

	/** The middle of the box in this width, then back to where it began. */
	static String middle(char pieces, int width) {
		StringBuilder b = new StringBuilder();
		int left = width;
		while (left > 0) {
			int w = Math.min(WIDEST, left);
			// a glyph moves on by its width + 1
			b.append((char) (pieces + 1 + w)).append(back(1));
			left -= w;
		}
		return b.append(back(width)).toString();
	}

	private static String back(int pixels) {
		StringBuilder b = new StringBuilder();
		int left = pixels;
		while (left > 0) {
			int n = Math.min(12, left);
			b.append((char) (BACK + n));
			left -= n;
		}
		return b.toString();
	}

	/** Whether the colours are so bright that white letters can't be read on them. */
	static boolean bright(int[] cols, boolean gradient) {
		float sum = 0;
		int n = gradient ? cols.length : 1;
		for (int i = 0; i < n; i++) sum += 0.299f * ((cols[i] >> 16) & 255) + 0.587f * ((cols[i] >> 8) & 255) + 0.114f * (cols[i] & 255);
		return sum / n > 178f;
	}
}
