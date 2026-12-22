package de.hysky.skyblocker.voidmod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.ElementBasedWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.Elements;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.PlainTextElement;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Dyes on the HUD: the dyes you pinned in /demon → Dyes (right click on a dye) with their progress, this year's
 * rotation multiplier.
 * Move it in the HUD editor like every widget. The look gets its own design later.
 */
@RegisterWidget
public class DyesWidget extends ElementBasedWidget {
	private static final MutableComponent TITLE = Component.literal("Dyes").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
	private static final FlexibleItemStack ICON = new FlexibleItemStack(Items.DYE.magenta());
	private int tick;

	public DyesWidget() {
		super(TITLE, 0xFF55FF, new Information("demon_dyes", Component.literal("Dyes")));
	}

	@Override
	public boolean shouldRender() {
		for (DemonDyes.Dye d : DemonDyes.all()) if (DemonDyes.saved(d).pinned) return true;
		return false;
	}

	/** Twice a second is enough (progress changes on API updates, the ETA by the minute). */
	@Override
	public boolean shouldUpdateBeforeRendering() {
		return tick++ % 10 == 0;
	}

	@Override
	public void updateContent() {
		boolean any = false;
		for (DemonDyes.Dye d : DemonDyes.all()) {
			DemonDyes.Saved s = DemonDyes.saved(d);
			if (!s.pinned) continue;
			any = true;
			MutableComponent name = Component.literal(d.name()).withColor(d.color());
			int rot = DemonDyes.activeRotation(s);
			if (rot > 1) name.append(Component.literal(" " + rot + "x").withStyle(ChatFormatting.GOLD));
			float percent = (float) Math.min(100, s.progress * 100);
			addElement(Elements.progressComponent(DemonDyes.icon(d), name, Component.literal(DemonDyes.percent(s.progress)), percent, 0xFF000000 | d.color()));
		}
		if (any) {
			double luck = DemonDyes.luck();
			double at = DemonDyes.player().values.getOrDefault("apiAt", 0d);
			String line = (Double.isNaN(luck) ? "" : String.format(java.util.Locale.ROOT, "Luck %.2fx · ", luck))
					+ (at > 0 ? "data " + DemonDyes.ago(System.currentTimeMillis() - (long) at) : "press Grab from API once");
			addElement(new PlainTextElement(Component.literal(line).withStyle(ChatFormatting.GRAY)));
		}
		if (!any) {
			// the HUD editor shows an example
			addElement(Elements.progressComponent(ICON, Component.literal("Mythological").withColor(0x6F6F0C), Component.literal("41.0 %"), 41f, 0xFF6F6F0C));
			addElement(new PlainTextElement(Component.literal("Right click a dye in /demon → Dyes").withStyle(ChatFormatting.GRAY)));
		}
	}
}
