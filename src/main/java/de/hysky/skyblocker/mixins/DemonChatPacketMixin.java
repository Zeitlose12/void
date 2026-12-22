package de.hysky.skyblocker.mixins;

import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import de.hysky.skyblocker.voidmod.DemonDyeKills;
import de.hysky.skyblocker.voidmod.DemonSacks;

/**
 * Demon: reads (never changes or cancels) chat for the sack value and the dye counter before chat mods can hide or rewrite it.
 */
@Mixin(value = ClientPacketListener.class, priority = 500)
public class DemonChatPacketMixin {
	@Inject(method = "handleSystemChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
	private void demon$readChat(ClientboundSystemChatPacket packet, CallbackInfo ci) {
		if (packet.overlay()) return;
		try {
			DemonSacks.onChat(packet.content());
			DemonDyeKills.onChat(packet.content());
		} catch (RuntimeException e) {
			// a line we can't read must never break the connection
			LoggerFactory.getLogger("Demon").warn("[Demon] Could not read a chat line", e);
		}
	}
}
