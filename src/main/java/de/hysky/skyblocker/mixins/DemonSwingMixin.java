package de.hysky.skyblocker.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import de.hysky.skyblocker.voidmod.DemonBuddies;

/** A player swings the hand: their buddy works along. Only watches. require = 0: without it only your own attack key counts. */
@Mixin(LivingEntity.class)
public class DemonSwingMixin {
	@Inject(method = "swing(Lnet/minecraft/world/InteractionHand;)V", at = @At("HEAD"), require = 0)
	private void demon$swing(InteractionHand hand, CallbackInfo ci) {
		if ((Object) this instanceof Player p && p.level().isClientSide()) DemonBuddies.swung(p.getUUID());
	}
}
