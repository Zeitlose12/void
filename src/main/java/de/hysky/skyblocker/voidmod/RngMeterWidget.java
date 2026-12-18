package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.skyblock.slayers.SlayerType;
import de.hysky.skyblocker.skyblock.tabhud.widget.ElementBasedWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.Elements;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.PlainTextElement;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Slayer RNG Meter on the HUD: selected drop, stored / needed XP, a bar and about how many bosses are left
 * (see {@link DemonRngMeter}). Move it in the HUD editor like every widget; it shows while you do a slayer quest
 * of tier III or higher (lower tiers don't fill the meter).
 */
@RegisterWidget
public class RngMeterWidget extends ElementBasedWidget {
	private static final MutableComponent TITLE = Component.literal("RNG Meter").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);

	private static final FlexibleItemStack PAPER = new FlexibleItemStack(Items.PAPER);

	private int builtFor = -1;

	public RngMeterWidget() {
		super(TITLE, 0xFF55FF, new Information("demon_rng_meter", Component.literal("RNG Meter")));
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
			addElement(Elements.iconTextComponent(SlayerType.SVEN.dropIcon, Component.literal("Sven Packmaster T5").withStyle(ChatFormatting.GRAY)));
			addElement(Elements.progressComponent(icon("Overflux Capacitor"), Component.literal("Overflux Capacitor").withStyle(ChatFormatting.GOLD),
					Component.literal("62%"), 62f, 0xFF55FF));
			addElement(new PlainTextElement(Component.literal("31.2k / 50k XP").withStyle(ChatFormatting.WHITE)));
			addElement(new PlainTextElement(Component.literal("~13 bosses left").withStyle(ChatFormatting.YELLOW)));
			return;
		}
		addElement(Elements.iconTextComponent(s.icon(), Component.literal(s.head()).withStyle(ChatFormatting.GRAY)));
		Component item = Component.literal(s.item()).withColor(s.itemColor());
		if (s.percent() >= 0 && s.progress() != null) {
			// only the percent goes into the bar (it has a fixed width), the numbers get their own line
			addElement(Elements.progressComponent(icon(s.item()), item, Component.literal(String.format(java.util.Locale.ROOT, "%.0f%%", Math.floor(s.percent()))), s.percent(), 0xFF55FF));
			addElement(new PlainTextElement(Component.literal(s.progress()).withStyle(ChatFormatting.WHITE)));
			if (s.bosses() != null) addElement(new PlainTextElement(Component.literal(s.bosses()).withStyle(ChatFormatting.YELLOW)));
		} else {
			addElement(new PlainTextElement(item));
			if (s.progress() != null) addElement(new PlainTextElement(Component.literal(s.progress()).withStyle(ChatFormatting.YELLOW)));
		}
	}

	private static final Map<String, FlexibleItemStack> ICONS = new HashMap<>();

	/** The RNG item's own picture, looked up once by its name (the paper is shown until the item list is loaded). */
	private static FlexibleItemStack icon(String name) {
		FlexibleItemStack cached = ICONS.get(name);
		if (cached != null) return cached;
		String lower = name.toLowerCase(Locale.ENGLISH);
		for (VoidSpotlight.Entry e : VoidSpotlight.index()) {
			if (e.lower().equals(lower)) {
				ICONS.put(name, e.stack());
				return e.stack();
			}
		}
		if (!VoidSpotlight.index().isEmpty()) ICONS.put(name, PAPER);
		return PAPER;
	}
}
