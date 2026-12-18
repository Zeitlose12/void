package de.hysky.skyblocker.skyblock.tabhud.widget.element;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.CommonColors;

import de.hysky.skyblocker.config.SkyblockerConfigManager;

/**
 * Element that consists of a player's skin icon and their name
 */
public class PlayerElement extends Element {

	private static final int SKIN_ICO_DIM = 8;
	private final Component name;
	private final PlayerInfo info;
	/** true = the line is read again every frame (so animated names - Demon's or SBO's - move smoothly). */
	private final boolean live;
	private final Identifier tex;
	private final int iconDim;
	private final int textYOffset;

	public PlayerElement(PlayerInfo ple) {
		this(ple, null, false);
	}

	public PlayerElement(PlayerInfo ple, @Nullable Component name, boolean large) {
		this.name = name != null ? name : ple.getTabListDisplayName() != null ? ple.getTabListDisplayName() : Component.literal("No data").withStyle(ChatFormatting.GRAY);
		this.info = ple;
		// SBO decorates this.name above (its mixin on the second getTabListDisplayName); read live only when SBO's look can be asked again every frame
		this.live = name == null && ple.getTabListDisplayName() != null && de.hysky.skyblocker.voidmod.DemonNames.tabLive();
		this.tex = ple.getSkin().body().texturePath();

		this.iconDim = large ? ICO_DIM.get() : SKIN_ICO_DIM;
		this.textYOffset = large ? (SkyblockerConfigManager.get().uiAndVisuals.tabHud.compactWidgets ? 2 : 4) : 0;

		// width with the custom name (bold or a symbol can make it wider; the colours moving don't change it)
		this.width = this.iconDim + PAD_S + txtRend.width(de.hysky.skyblocker.voidmod.DemonNames.tab(ple, this.name));
		this.height = Math.max(this.iconDim, txtRend.lineHeight);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y) {
		PlayerFaceExtractor.extractRenderState(graphics, tex, x, y, iconDim, true, false, -1);
		Component line = name;
		if (live) {
			Component now = info.getTabListDisplayName();
			line = now != null ? de.hysky.skyblocker.voidmod.DemonNames.tabLine(info, now) : de.hysky.skyblocker.voidmod.DemonNames.tab(info, name);
		} else {
			line = de.hysky.skyblocker.voidmod.DemonNames.tab(info, name);
		}
		graphics.text(txtRend, line, x + iconDim + PAD_S, y + textYOffset, CommonColors.WHITE, false);
	}
}
