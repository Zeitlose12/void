package de.hysky.skyblocker.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import de.hysky.skyblocker.voidmod.DemonBadges;

/**
 * Demon badges: one more line over a player's name tag. Drawn before the entity (same pose as its name tag), so mods that
 * replace the name tag drawing don't take it away. require = 0: if the game changes these methods, there is just no badge.
 */
@Mixin(EntityRenderer.class)
public class DemonBadgeRenderMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V", at = @At("TAIL"), require = 0)
	private void skyblocker$badgePlayer(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
		((DemonBadges.Holder) state).demon$setBadgePlayer(entity instanceof Player ? entity.getUUID() : null);
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"), require = 0)
	private void skyblocker$submitBadge(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		if (state.nameTag == null || state.nameTagAttachment == null) return;
		Component line = DemonBadges.line(((DemonBadges.Holder) state).demon$badgePlayer());
		if (line == null) return;
		pose.pushPose();
		// above the name line (and above the score line under it, which pushes the name up) - and above SBO's line if it has one
		float lines = (state.scoreText != null ? 2.0f : 1.0f) + (DemonBadges.sboLine(state) ? 1.0f : 0.0f);
		pose.translate(0.0f, DemonBadges.LINE * lines, 0.0f);
		int offset = state instanceof AvatarRenderState avatar && avatar.showExtraEars ? -10 : 0;
		collector.submitNameTag(pose, state.nameTagAttachment, offset, line, !state.isDiscrete, state.lightCoords, camera);
		pose.popPose();
	}
}
