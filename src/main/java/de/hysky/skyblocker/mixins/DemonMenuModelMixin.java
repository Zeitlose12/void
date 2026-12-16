package de.hysky.skyblocker.mixins;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;

import de.hysky.skyblocker.voidmod.DemonNameScreen;

/**
 * The skin in Demon's Customize name menu shows no name tag of its own (the menu draws the clickable one), like SBO's
 * menu. Only in that menu; require = 0: if it can't apply, the model just keeps its name tag.
 */
@Mixin(InventoryScreen.class)
public class DemonMenuModelMixin {
	@ModifyReturnValue(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"), require = 0)
	private static EntityRenderState skyblocker$noNameTagInDemonMenu(EntityRenderState state, LivingEntity entity) {
		if (state != null && Minecraft.getInstance().gui.screen() instanceof DemonNameScreen) {
			state.nameTag = null;
			state.scoreText = null;
		}
		return state;
	}
}
