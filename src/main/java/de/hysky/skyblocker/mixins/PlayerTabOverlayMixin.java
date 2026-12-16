package de.hysky.skyblocker.mixins;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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
}
