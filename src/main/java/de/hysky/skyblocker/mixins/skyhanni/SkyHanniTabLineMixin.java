package de.hysky.skyblocker.mixins.skyhanni;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.network.chat.Component;

/**
 * SkyHanni's Compact Tab List keeps a copy of each tab line and draws that copy until the text changes, so a Demon custom
 * name would stand still there. This gives SkyHanni the line with the look of this very frame, so effects move as in
 * Demon's own tab list. Only lines Demon made itself change (same text); without SkyHanni nothing happens.
 */
@Pseudo
@Mixin(targets = "at.hannibal2.skyhanni.features.misc.compacttablist.TabLine", remap = false)
public class SkyHanniTabLineMixin {

	@ModifyReturnValue(method = "getComponent", at = @At("RETURN"), require = 0, remap = false)
	private Component demon$liveCustomName(Component original) {
		return de.hysky.skyblocker.voidmod.DemonNames.tabAgain(original);
	}
}
