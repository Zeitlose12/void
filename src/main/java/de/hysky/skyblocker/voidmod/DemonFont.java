package de.hysky.skyblocker.voidmod;

import java.lang.reflect.Field;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/**
 * Demon's clean UI font (Inter, OFL): a {@link Font} whose default font is ours, so every text call in Demon's
 * windows uses it without changing each call. Glyphs it lacks (symbols) fall back to Minecraft's font.
 * The font comes in versions for 2, 3 and 4 screen pixels per unit, so text is drawn 1:1 and stays sharp.
 * If our font is missing for any reason, Minecraft's normal font is used - never a crash or empty boxes.
 */
public final class DemonFont {
	/** Fonts you can pick in /demon → Einstellungen. */
	public static final String[] CHOICES = {"inter", "nunito", "minecraft"};
	private static final java.util.Map<String, Font> REGULAR = new java.util.HashMap<>();
	/** A font that doesn't exist: Minecraft answers it with its "missing" font, which we compare against. */
	private static final FontDescription MISSING = new FontDescription.Resource(Identifier.fromNamespaceAndPath("skyblocker", "demon_does_not_exist"));
	private static Font.@Nullable Provider base;
	private static boolean noBase;

	/** The font picked in the settings ("inter", "nunito" or "minecraft"). */
	public static String choice() {
		VoidSettings.Data d = VoidSettings.get();
		// Demon 15: Minecraft's own font (like Light) is the new default - switch once, then your choice counts
		if (!d.fontLight) {
			d.fontLight = true;
			d.font = "minecraft";
			VoidSettings.save();
		}
		return d.font == null ? "minecraft" : d.font;
	}

	public static String label(String choice) {
		return switch (choice) {
			case "nunito" -> "Nunito";
			case "minecraft" -> "Minecraft";
			default -> "Inter";
		};
	}

	private static FontDescription id(boolean bold, int i) {
		String base = "nunito".equals(choice()) ? "demon_n" : "demon_";
		return new FontDescription.Resource(Identifier.fromNamespaceAndPath("skyblocker", base + (bold ? "b" : "r") + i));
	}

	private DemonFont() {}

	private static int pick(float pixelsPerUnit) {
		return Math.max(2, Math.min(4, Math.round(pixelsPerUnit)));
	}

	/** Screen pixels per window unit for a canvas. */
	public static float pixels(DemonCanvas canvas) {
		return Minecraft.getInstance().getWindow().getGuiScale() * canvas.scale;
	}

	/** The clean font for this many screen pixels per unit (Minecraft's font if ours isn't available). */
	public static Font get(float pixelsPerUnit) {
		Minecraft mc = Minecraft.getInstance();
		Font.Provider provider = provider();
		int i = pick(pixelsPerUnit);
		if ("minecraft".equals(choice())) return mc.font;
		FontDescription mine = id(false, i);
		if (provider == null || !loaded(provider, mine)) return mc.font;
		return REGULAR.computeIfAbsent(choice() + i, _ -> new Font(new Font.Provider() {
				@Override
				public GlyphSource glyphs(FontDescription description) {
					return provider.glyphs(FontDescription.DEFAULT.equals(description) ? mine : description);
				}

				@Override
				public EffectGlyph effect() {
					return provider.effect();
				}
			}));
	}

	/** Bold (semi-bold) text in the clean font; plain bold text if the font isn't available. */
	public static Component bold(String text, float pixelsPerUnit) {
		Font.Provider provider = provider();
		FontDescription id = id(true, pick(pixelsPerUnit));
		if ("minecraft".equals(choice()) || provider == null || !loaded(provider, id)) return Component.literal(text).withStyle(s -> s.withBold(true));
		return Component.literal(text).withStyle(s -> s.withFont(id));
	}

	private static boolean loaded(Font.Provider provider, FontDescription id) {
		try {
			return provider.glyphs(id) != provider.glyphs(MISSING);
		} catch (RuntimeException _) {
			return false;
		}
	}

	private static Font.@Nullable Provider provider() {
		if (base != null || noBase) return base;
		try {
			for (Field f : Font.class.getDeclaredFields()) {
				if (f.getType() == Font.Provider.class) {
					f.setAccessible(true);
					base = (Font.Provider) f.get(Minecraft.getInstance().font);
					break;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException _) {
			base = null;
		}
		if (base == null) noBase = true;
		return base;
	}
}
