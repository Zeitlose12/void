package de.hysky.skyblocker.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.render.pip.GuiEntityRenderer;

import de.hysky.skyblocker.voidmod.DemonAuras;

/** Tells Demon's auras when a player is drawn inside a menu: there only the Cosmetics menu shows one. */
@Mixin(GuiEntityRenderer.class)
public class DemonGuiEntityMixin {
	@Unique
	private static final String METHOD = "renderToTexture(Lnet/minecraft/client/renderer/state/gui/pip/GuiEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V";

	@Inject(method = METHOD, at = @At("HEAD"))
	private void skyblocker$auraMenuStart(CallbackInfo ci) {
		DemonAuras.inMenu = true;
	}

	@Inject(method = METHOD, at = @At("RETURN"))
	private void skyblocker$auraMenuEnd(CallbackInfo ci) {
		DemonAuras.inMenu = false;
	}
}
