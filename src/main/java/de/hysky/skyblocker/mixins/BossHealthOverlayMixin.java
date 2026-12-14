package de.hysky.skyblocker.mixins;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.util.CommonColors;
import net.minecraft.world.BossEvent;

import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.slayers.SlayerBossBar;

@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
	@Final
	@Shadow
	private Minecraft minecraft;

	@Shadow
	protected abstract void extractBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent bossBar);

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void onRender(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (SkyblockerConfigManager.get().slayers.displayBossbar && SlayerBossBar.shouldRenderBossBar()) {
			LerpingBossEvent bossBar = SlayerBossBar.updateBossBar();
			if (de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED) {
				// Demon: glass boss bar
				de.hysky.skyblocker.voidmod.DemonBossBar.draw(graphics, bossBar.getName(), bossBar.getProgress());
				ci.cancel();
				return;
			}

			int textWidth = this.minecraft.font.width(bossBar.getName());
			graphics.text(this.minecraft.font, bossBar.getName(), graphics.guiWidth() / 2 - textWidth / 2, 3, CommonColors.WHITE);

			this.extractBar(graphics, (graphics.guiWidth() / 2) - 91, 12, bossBar);

			ci.cancel();
		}
	}
}
