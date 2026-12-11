package de.hysky.skyblocker.mixins;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.TitleScreen;

import de.hysky.skyblocker.voidmod.VoidTitle;

/**
 * Void: hides the Minecraft logo and the yellow splash text when Void's title screen is on,
 * so your name can sit there instead.
 */
@Mixin(TitleScreen.class)
public class VoidTitleScreenMixin {
	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/LogoRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IF)V"))
	private boolean skyblocker$voidHideLogo(LogoRenderer logo, GuiGraphicsExtractor graphics, int width, float alpha) {
		return !VoidTitle.active();
	}

	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/SplashRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V"))
	private boolean skyblocker$voidHideSplash(SplashRenderer splash, GuiGraphicsExtractor graphics, int width, Font font, float alpha) {
		return !VoidTitle.active();
	}
}
