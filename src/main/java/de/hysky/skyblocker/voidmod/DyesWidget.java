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
 * rotation multiplier and - while a session runs - the progress per hour.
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

	/** "  +0.300%/h · 1 dye ~14 days" */
	private static String rate(double perHour) {
		if (perHour <= 0) return "";
		return "  +" + DemonDyes.percentFine(perHour).replace(" ", "") + "/h · 1 dye " + roughly(1 / perHour);
	}

	/** Only a rough idea of the time: "~40 min", "~9 h", "~14 days", "~2.5 years". */
	static String roughly(double hours) {
		if (hours < 1) return "~" + Math.max(1, Math.round(hours * 60)) + " min";
		if (hours < 48) return "~" + Math.round(hours) + " h";
		double days = hours / 24;
		return days < 700 ? "~" + Math.round(days) + " days" : String.format(java.util.Locale.ROOT, "~%.1f years", days / 365);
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
			DemonDyeSession session = DemonDyeSession.of(d);
			if (session != null && session.kills() > 0) {
				name.append(Component.literal(rate(session.progressPerHour())).withStyle(session.farming() ? ChatFormatting.GRAY : ChatFormatting.DARK_GRAY));
			}
			float percent = (float) Math.min(100, s.progress * 100);
			addElement(Elements.progressComponent(DemonDyes.icon(d), name, Component.literal(DemonDyes.percentFine(s.progress)), percent, 0xFF000000 | d.color()));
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
			addElement(Elements.progressComponent(ICON, Component.literal("Mythological").withColor(0x6F6F0C), Component.literal("41.027 %"), 41f, 0xFF6F6F0C));
			addElement(new PlainTextElement(Component.literal("Right click a dye in /demon → Dyes").withStyle(ChatFormatting.GRAY)));
		}
	}
}
