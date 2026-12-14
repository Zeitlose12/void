package de.hysky.skyblocker.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;

import de.hysky.skyblocker.voidmod.DemonSkin;

/** Demon: buttons on Demon-skinned Skyblocker screens are drawn as glass buttons (see {@link DemonSkin}). */
@Mixin(AbstractButton.class)
public abstract class DemonButtonSkinMixin {
	@Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
	private void skyblocker$demonGlassButton(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (!DemonSkin.active()) return;
		AbstractWidget w = (AbstractWidget) (Object) this;
		DemonSkin.button(graphics, w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.isHoveredOrFocused(), w.active);
		ci.cancel();
	}
}
