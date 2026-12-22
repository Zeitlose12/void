package de.hysky.skyblocker.mixins;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.utils.Utils;

@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayMixin {

	@Inject(method = "extractPingIcon", at = @At("HEAD"), cancellable = true)
	private void skyblocker$hideLatencyIcon(CallbackInfo ci) {
		if (Utils.isOnSkyblock()) ci.cancel();
	}

	/** Demon custom names in the vanilla tab list. */
	@ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
	private Component demon$customName(Component original, PlayerInfo info) {
		return de.hysky.skyblocker.voidmod.DemonNames.tab(info, original);
	}

	/** Demon custom names once more right when the name is drawn, after other mods (some build their own tab line). */
	@ModifyArg(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"), index = 1, require = 0)
	private Component demon$customNameDraw(Component name) {
		return de.hysky.skyblocker.voidmod.DemonNames.tabDraw(name);
	}
}
