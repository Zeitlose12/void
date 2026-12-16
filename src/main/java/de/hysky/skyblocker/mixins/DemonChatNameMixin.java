package de.hysky.skyblocker.mixins;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.voidmod.DemonNames;

/**
 * Demon custom names in chat, right where the finished line becomes a GuiMessage. order = 3000 runs after SBO (2000), so a
 * name SBO already painted is seen as painted and left exactly as SBO made it (same object, its animations keep working).
 */
@Mixin(ChatComponent.class)
public class DemonChatNameMixin {
	@ModifyArg(
			method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;<init>(ILnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V"),
			index = 1,
			order = 3000,
			require = 0
	)
	private Component skyblocker$demonChatName(Component line, @Local(argsOnly = true) GuiMessageSource source) {
		if (source == GuiMessageSource.SYSTEM_CLIENT) return line;
		return DemonNames.chatLine(line);
	}
}
