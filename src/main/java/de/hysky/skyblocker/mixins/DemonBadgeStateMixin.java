package de.hysky.skyblocker.mixins;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.client.renderer.entity.state.EntityRenderState;

import de.hysky.skyblocker.voidmod.DemonBadges;

/** Which player a render state belongs to, for Demon's badge line over the name tag. */
@Mixin(EntityRenderState.class)
public class DemonBadgeStateMixin implements DemonBadges.Holder {
	@Unique
	private @Nullable UUID demon$badge;

	@Override
	public @Nullable UUID demon$badgePlayer() {
		return demon$badge;
	}

	@Override
	public void demon$setBadgePlayer(@Nullable UUID player) {
		demon$badge = player;
	}
}
