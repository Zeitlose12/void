package de.hysky.skyblocker.voidmod;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.HudWidget;
import de.hysky.skyblocker.utils.Utils;

/**
 * Sack value, style B: one small floating line "◆ Sacks 1,04B". When it goes up, "+14,2M" slides in from below,
 * stays a moment and fades away - then the total counts up to the new value.
 */
@RegisterWidget
public class SackValueWidget extends HudWidget {
	private static final int H = 18;
	private static final int PLUS_H = 14;
	/** how long the "+" stays, then how long the total counts up (ms) */
	private static final long SLIDE = 250;
	private static final long HOLD = 2200;
	private static final long FADE = 400;
	private static final long COUNT = 900;

	private double shown = -1;
	private double from;
	private double target = -1;
	private double plus;
	private long plusAt;
	private long countStart;

	public SackValueWidget() {
		super(new Information("demon_sack_value", Component.literal("Sack Value")));
	}

	@Override
	public boolean shouldRender() {
		return VoidSettings.get().sackValue && Utils.isOnSkyblock();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, float delta) {
		double now = DemonSacks.total();
		long ms = System.currentTimeMillis();
		if (now >= 0) {
			if (target < 0) {
				target = now;
				shown = now;
				from = now;
			} else if (Math.abs(now - target) >= 1) {
				if (now > target) {
					// a gain: "+..." first, the total counts up once it has faded
					plus = (ms - plusAt < SLIDE + HOLD + FADE ? plus : 0) + (now - target);
					plusAt = ms;
					from = shown;
					target = now;
					countStart = ms + SLIDE + HOLD;
				} else {
					// less (sold or used something): straight to the new value
					target = now;
					shown = now;
					from = now;
					countStart = 0;
				}
			}
			if (countStart > 0 && ms >= countStart) {
				float u = Math.min(1f, (ms - countStart) / (float) COUNT);
				shown = from + (target - from) * (1 - Math.pow(1 - u, 3));
				if (u >= 1f) {
					shown = target;
					from = target;
					countStart = 0;
				}
			}
		}
		String value = now < 0 ? (DemonSacks.hasCounts() ? "loading..." : "open a sack once") : DemonSacks.format(shown);
		long since = ms - plusAt;
		draw(g, value, now >= 0, plusAt > 0 && since < SLIDE + HOLD + FADE ? plus : 0, since);
	}

	@Override
	protected void extractWidgetRenderStateForConfig(GuiGraphicsExtractor g, float delta) {
		long since = System.currentTimeMillis() % 4000;
		draw(g, DemonSacks.format(1_040_322_118), true, 14_200_000, since);
	}

	private void draw(GuiGraphicsExtractor g, String value, boolean known, double gain, long since) {
		Font font = Minecraft.getInstance().font;
		Component label = Component.literal("◆ Sacks").withStyle(ChatFormatting.BOLD);
		int lw = font.width(label);
		int w = 8 + lw + 6 + font.width(value) + 8;
		g.pose().pushMatrix();
		float vs = voidScale();
		g.pose().scale(vs, vs);
		Glass.floating(g, 0, 0, w, H, 1f);
		g.text(font, label, 8, 5, Glass.accent(), true);
		g.text(font, Component.literal(value).withStyle(known ? ChatFormatting.BOLD : ChatFormatting.ITALIC), 8 + lw + 6, 5, known ? 0xFFFFD24A : Glass.TEXT_DIM, true);
		if (gain > 0) {
			// slides up from below, stays, fades out
			float slide = Math.min(1f, since / (float) SLIDE);
			float ease = 1 - (1 - slide) * (1 - slide);
			float fade = since < SLIDE + HOLD ? 1f : Math.max(0f, 1f - (since - SLIDE - HOLD) / (float) FADE);
			int alpha = Math.round(fade * 255);
			if (alpha > 8) {
				int py = H + 3 + Math.round((1 - ease) * 10);
				String text = "+" + DemonSacks.format(gain);
				int pw = font.width(text) + 12;
				Glass.round(g, 0, py, pw, py + PLUS_H, Glass.argb(0.55f * fade, 0x0E1A10));
				g.text(font, Component.literal(text), 6, py + 3, (alpha << 24) | 0x55FF55, true);
			}
		}
		g.pose().popMatrix();
		this.w = Math.round(w * vs);
		this.h = Math.round((H + 3 + PLUS_H) * vs);
	}
}
