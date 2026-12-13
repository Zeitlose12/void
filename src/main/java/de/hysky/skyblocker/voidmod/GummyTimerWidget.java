package de.hysky.skyblocker.voidmod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.skyblock.slayers.SlayerManager;
import de.hysky.skyblocker.skyblock.tabhud.widget.ElementBasedWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.Elements;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.Location;

/**
 * Small timer for the Re-heated Gummy Polar Bear: move it in the HUD editor like every widget. It only shows
 * while you do a slayer quest on the Crimson Isle.
 */
@RegisterWidget
public class GummyTimerWidget extends ElementBasedWidget {
	private static final MutableComponent TITLE = Component.literal("Gummy").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
	private static final FlexibleItemStack FALLBACK = new FlexibleItemStack(Items.HONEY_BOTTLE);

	public GummyTimerWidget() {
		super(TITLE, 0xFAC775, new Information("demon_gummy_timer", Component.literal("Gummy Timer"), Location.CRIMSON_ISLE));
	}

	@Override
	public boolean shouldRender() {
		return SlayerManager.isInSlayerQuest() || DemonGummy.remaining() > 0 && SlayerManager.isFightingSlayer();
	}

	private long lastSecond = -1;

	/** Rebuild only when the shown second changes (not every frame). */
	@Override
	public boolean shouldUpdateBeforeRendering() {
		long sec = DemonGummy.remaining() / 1000;
		if (sec == lastSecond) return false;
		lastSecond = sec;
		return true;
	}

	@Override
	public void updateContent() {
		long left = DemonGummy.remaining();
		FlexibleItemStack icon = ItemRepository.filesImported() ? ItemRepository.getItemStack("REHEATED_GUMMY_POLAR_BEAR") : null;
		Component text = Component.literal("Gummy ").withStyle(ChatFormatting.WHITE).append(left > 0
				? Component.literal(DemonGummy.format(left)).withStyle(left <= 60_000 ? ChatFormatting.GOLD : ChatFormatting.GREEN)
				: Component.literal("inactive").withStyle(ChatFormatting.RED));
		addElement(Elements.iconTextComponent(icon != null ? icon : FALLBACK, text));
	}
}
