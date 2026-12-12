package de.hysky.skyblocker.mixins;

import java.util.Locale;

import com.mojang.authlib.GameProfile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignBlockEntity;

import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.config.configs.UIAndVisualsConfig;
import de.hysky.skyblocker.skyblock.auction.AuctionViewScreen;
import de.hysky.skyblocker.skyblock.auction.EditBidPopup;
import de.hysky.skyblocker.skyblock.dungeon.DungeonScore;
import de.hysky.skyblocker.skyblock.dungeon.partyfinder.PartyFinderScreen;
import de.hysky.skyblocker.skyblock.hunting.safari.SafariUtils;
import de.hysky.skyblocker.skyblock.item.HotbarSlotLock;
import de.hysky.skyblocker.skyblock.item.ItemProtection;
import de.hysky.skyblocker.skyblock.rift.HealingMelonIndicator;
import de.hysky.skyblocker.skyblock.searchoverlay.OverlayScreen;
import de.hysky.skyblocker.skyblock.searchoverlay.SearchOverManager;
import de.hysky.skyblocker.utils.Utils;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin extends AbstractClientPlayer {
	@Shadow
	@Final
	protected Minecraft minecraft;

	public LocalPlayerMixin(ClientLevel world, GameProfile profile) {
		super(world, profile);
	}

	@Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
	public void skyblocker$dropSelectedItem(CallbackInfoReturnable<Boolean> cir) {
		ItemStack item = this.getMainHandItem();

		if (Utils.isOnSkyblock() && (ItemProtection.isItemProtected(item) || HotbarSlotLock.isLocked(this.getInventory().getSelectedSlot()))) {
			boolean shouldDropInDungeons = SkyblockerConfigManager.get().dungeons.allowDroppingProtectedItems && DungeonScore.isDungeonStarted();
			boolean shouldDropShiningCoins = SkyblockerConfigManager.get().hunting.hauntedBiome.ignoreSlotLockingForShiningCoins && SafariUtils.isInHauntedBiome() && item.getSkyblockId().equals("SHINING_COIN");

			if (!shouldDropInDungeons && !shouldDropShiningCoins) {
				cir.setReturnValue(false);
			}
		}
	}

	@Inject(method = "hurtTo", at = @At("RETURN"))
	public void skyblocker$updateHealth(CallbackInfo ci) {
		HealingMelonIndicator.updateHealth();
	}

	@Inject(method = "openTextEdit", at = @At("HEAD"), cancellable = true)
	public void skyblocker$redirectEditSignScreen(SignBlockEntity sign, boolean front, CallbackInfo ci) {
		// Fancy Party Finder
		if (!PartyFinderScreen.isInKuudraPartyFinder && minecraft.gui.screen() instanceof PartyFinderScreen partyFinderScreen && !partyFinderScreen.isAborted() && sign.getText(front).getMessage(3, false).getString().toLowerCase(Locale.ENGLISH).contains("level")) {
			partyFinderScreen.updateSign(sign, front);
			ci.cancel();
			return;
		}

		if (minecraft.gui.screen() instanceof AuctionViewScreen auctionViewScreen) {
			this.minecraft.gui.setScreen(new EditBidPopup(auctionViewScreen, sign, front, auctionViewScreen.minBid));
			ci.cancel();
		}

		// Demon: Hypixel's "type an amount/price" sign, opened from a Demon window, in Demon's look
		if (minecraft.gui.screen() != null && de.hysky.skyblocker.voidmod.DemonSignScreen.wants(sign, front, minecraft.gui.screen())) {
			minecraft.gui.setScreen(new de.hysky.skyblocker.voidmod.DemonSignScreen(sign, front));
			ci.cancel();
			return;
		}

		// Search Overlay
		if (minecraft.gui.screen() != null) {
			UIAndVisualsConfig.SearchOverlay config = SkyblockerConfigManager.get().uiAndVisuals.searchOverlay;
			boolean isInputSign = sign.getText(front).getMessage(3, false).getString().equalsIgnoreCase("enter query");
			if (!isInputSign) return;

			String title = de.hysky.skyblocker.voidmod.VoidChestScreen.searchContext(minecraft.gui.screen());
			if (config.enableAuctionHouse && title.contains("Auction") ||
					config.enableIronmanAuctionHouse && title.contains("Cosmetics")) {
				SearchOverManager.updateSign(sign, front, SearchOverManager.SearchLocation.AUCTION);
				minecraft.gui.setScreen(OverlayScreen.create());
				ci.cancel();
			} else if (config.enableBazaar && title.contains("Bazaar")) {
				SearchOverManager.updateSign(sign, front, SearchOverManager.SearchLocation.BAZAAR);
				minecraft.gui.setScreen(OverlayScreen.create());
				ci.cancel();
			} else if (config.enableMuseum && title.contains("Museum")) {
				SearchOverManager.updateSign(sign, front, SearchOverManager.SearchLocation.MUSEUM);
				minecraft.gui.setScreen(OverlayScreen.create());
				ci.cancel();
			}
		}
	}
}
