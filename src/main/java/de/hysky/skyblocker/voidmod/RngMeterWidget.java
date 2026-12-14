package de.hysky.skyblocker.voidmod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.ElementBasedWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.Elements;

/**
 * Slayer RNG Meter on the HUD: selected drop, stored / needed XP, a bar and about how many bosses are left
 * (see {@link DemonRngMeter}). Move it in the HUD editor like every widget; it shows while you do a slayer quest
 * of tier III or higher (lower tiers don't fill the meter).
 */
@RegisterWidget
public class RngMeterWidget extends ElementBasedWidget {
	private static final MutableComponent TITLE = Component.literal("RNG Meter").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);

	private int builtFor = -1;

	public RngMeterWidget() {
		super(TITLE, 0xFF55FF, new Information("demon_rng_meter", Component.literal("RNG Meter (Slayer)")));
	}

	@Override
	public boolean shouldRender() {
		return DemonRngMeter.shown() != null;
	}

	/** Rebuild only when something new is known or the quest changed (not every frame). */
	@Override
	public boolean shouldUpdateBeforeRendering() {
		if (DemonRngMeter.version() == builtFor) return false;
		builtFor = DemonRngMeter.version();
		return true;
	}

	@Override
	public void updateContent() {
		DemonRngMeter.Shown s = DemonRngMeter.shown();
		if (s == null) {
			// the HUD editor shows an example
			addElement(Elements.iconTextComponent(null, Component.literal("Sven Packmaster T5").withStyle(ChatFormatting.GRAY)));
			addElement(Elements.progressComponent(null, Component.literal("Overflux Capacitor · 31,200 / 50,000 XP · ~13 bosses")
					.withStyle(ChatFormatting.GOLD), 62f, 0xFF55FF));
			return;
		}
		addElement(Elements.iconTextComponent(s.type().dropIcon, Component.literal(s.head()).withStyle(ChatFormatting.GRAY)));
		Component item = Component.literal(s.item()).withColor(s.itemColor());
		if (s.progress() == null) {
			addElement(Elements.iconTextComponent(null, item));
		} else if (s.percent() < 0) {
			addElement(Elements.iconTextComponent(null, item));
			addElement(Elements.iconTextComponent(null, Component.literal(s.progress()).withStyle(ChatFormatting.YELLOW)));
		} else {
			addElement(Elements.iconTextComponent(null, item));
			addElement(Elements.progressComponent(null, Component.literal(s.progress()).withStyle(ChatFormatting.WHITE), s.percent(), 0xFF55FF));
		}
	}
}
