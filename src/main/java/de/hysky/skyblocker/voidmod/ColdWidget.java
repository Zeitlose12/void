package de.hysky.skyblocker.voidmod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.dwarven.GlaciteColdOverlay;
import de.hysky.skyblocker.skyblock.tabhud.widget.ElementBasedWidget;
import de.hysky.skyblocker.skyblock.tabhud.widget.element.Elements;
import de.hysky.skyblocker.utils.FlexibleItemStack;
import de.hysky.skyblocker.utils.Location;

/** Demon: how cold you are in the Glacite Tunnels as a small bar (move it in Edit HUD). */
@RegisterWidget
public class ColdWidget extends ElementBasedWidget {
	private static final MutableComponent TITLE = Component.literal("Cold").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
	private static final FlexibleItemStack ICON = new FlexibleItemStack(Items.PACKED_ICE);
	private int shown = -1;

	public ColdWidget() {
		super(TITLE, 0x85B7EB, new Information("demon_glacite_cold", Component.literal("Glacite Cold"), Location.DWARVEN_MINES, Location.GLACITE_MINESHAFTS));
	}

	@Override
	public boolean shouldRender() {
		return SkyblockerConfigManager.get().mining.glacite.coldOverlay && GlaciteColdOverlay.cold() > 0;
	}

	@Override
	public boolean shouldUpdateBeforeRendering() {
		int c = GlaciteColdOverlay.cold();
		if (c == shown) return false;
		shown = c;
		return true;
	}

	@Override
	public void updateContent() {
		int c = Math.max(0, GlaciteColdOverlay.cold());
		int color = c >= 75 ? 0xFF5A5A : c >= 50 ? 0xFFAA00 : 0x85B7EB;
		addElement(Elements.progressComponent(ICON, Component.literal("❄ -" + c).withStyle(ChatFormatting.AQUA), Component.literal(c + " / 100"), Math.min(100, c), color));
	}
}
