package de.hysky.skyblocker.voidmod;

import java.util.List;

import net.azureaaron.dandelion.api.ConfigCategory;
import net.azureaaron.dandelion.api.Option;
import net.azureaaron.dandelion.api.OptionGroup;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.config.SkyblockerConfigManager;

/**
 * The Skyblocker features Grundsteuer doesn't want in Void (see VOID_FEATURES.md).
 * They are hidden in Void's menu and switched off once at start, so they don't run.
 */
public final class VoidHidden {
	private static final List<String> HIDDEN = List.of(
			"skyblocker.config.general.enableTips",
			"skyblocker.config.general.updateNotifications",
			"skyblocker.config.general.acceptReparty",
			"skyblocker.config.uiAndVisuals.teleportOverlay",
			"skyblocker.config.uiAndVisuals.radialMenu",
			"skyblocker.config.uiAndVisuals.bazaarQuickQuantities",
			"skyblocker.config.uiAndVisuals.backpackPreviewWithoutShift",
			"skyblocker.config.uiAndVisuals.inputCalculator",
			"skyblocker.config.helpers.fishing.hideOtherPlayers",
			"skyblocker.config.helpers.experiments",
			"skyblocker.config.helpers.chocolateFactory",
			"skyblocker.config.helpers.mythologicalRitual",
			"skyblocker.config.helpers.enableCopyUnderbidPrice",
			"skyblocker.config.helpers.fairySouls",
			"skyblocker.config.helpers.buildersWand",
			"skyblocker.config.helpers.greatSpook",
			"skyblocker.config.mining.glacite.autoShareCorpses",
			"skyblocker.config.otherLocations.spidersDen",
			"skyblocker.config.otherLocations.end.enableEnderNodeHelper",
			"skyblocker.config.otherLocations.end.enderNodeWaypointType",
			// glow through walls stays off (same rule as in Dungeons)
			"skyblocker.config.otherLocations.rift.blobbercystGlow",
			"skyblocker.config.slayer.slayerHud",
			"skyblocker.config.misc.richPresence",
			// Dungeons are back, but without the grey-zone parts: solvers, glow/boxes through walls,
			// automatic chat messages and the blood camp prediction stay off
			"skyblocker.config.dungeons.puzzle",
			"skyblocker.config.dungeons.terminals",
			"skyblocker.config.dungeons.devices",
			"skyblocker.config.dungeons.starredMobGlow",
			"skyblocker.config.dungeons.starredMobBoundingBoxes",
			"skyblocker.config.dungeons.classBasedPlayerGlow",
			"skyblocker.config.dungeons.livid",
			"skyblocker.config.dungeons.batMessage",
			"skyblocker.config.dungeons.mimicMessage",
			"skyblocker.config.dungeons.princeMessage",
			"skyblocker.config.dungeons.dungeonScore.enableDungeonScoreMessage",
			"skyblocker.config.dungeons.dungeonScore.enableDungeonCryptsMessage",
			"skyblocker.config.dungeons.dungeonScore.dungeonCryptsMessage",
			"skyblocker.config.dungeons.spiritLeapOverlay.enableLeapMessage",
			"skyblocker.config.dungeons.spiritLeapOverlay.leapMessage",
			"skyblocker.config.dungeons.bloodCampHelper");

	/**
	 * Demon 57: features that are back. Your old Skyblocker values are taken over once (VoidConfigCopy); without a
	 * skyblocker.json they get Skyblocker's default. The Jerry timer is switched on either way (Grundsteuer wants it).
	 */
	private static final List<String> BACK_IN_57 = List.of(
			"skyblocker.config.general.itemTooltip.showEssenceCost",
			"skyblocker.config.helpers.jerry",
			"skyblocker.config.mining.dwarvenMines",
			"skyblocker.config.mining.commissionWaypoints",
			"skyblocker.config.mining.commissionHighlight",
			"skyblocker.config.mining.blockBreakPrediction",
			"skyblocker.config.otherLocations.rift",
			"skyblocker.config.otherLocations.end");

	/**
	 * Commands of features Demon doesn't have: they are not registered at all (Skyblocker's profile viewer, tips,
	 * calculator, chat rules, egg finder, reparty, dungeon solvers and room preview, garden, fairy souls, Diana,
	 * Spider's Den relics).
	 */
	private static final java.util.Set<String> DROPPED_COMMANDS = java.util.Set.of(
			"profileViewer", "tips", "calculator", "chatRules", "eggFinder", "reparty", "deviceSolver", "puzzleSolver",
			"roomPreview", "garden", "fairySouls", "diana", "relics");

	/** False for the commands of features Demon leaves out (see {@link #DROPPED_COMMANDS}). */
	public static boolean keepCommands(String feature) {
		return !DROPPED_COMMANDS.contains(feature);
	}

	private VoidHidden() {}

	public static String key(Component name) {
		return name.getContents() instanceof TranslatableContents t ? t.getKey() : name.getString();
	}

	public static boolean hidden(Component name) {
		String key = key(name);
		for (String h : HIDDEN) {
			if (key.startsWith(h)) return true;
		}
		return false;
	}

	/** Switches the hidden features and every switch in the left-out categories off at start, so their code stays idle. */
	@Init
	public static void init() {
		ClientLifecycleEvents.CLIENT_STARTED.register(_ -> switchOff());
	}

	@SuppressWarnings("unchecked")
	private static boolean backIn57() {
		VoidSettings.Data d = VoidSettings.get();
		if (d.featuresBack57) return false;
		boolean restored = de.hysky.skyblocker.VoidConfigCopy.restoredFromSkyblocker();
		boolean changed = false;
		for (ConfigCategory category : SkyblockerConfigManager.voidCategories()) {
			for (OptionGroup group : groups(category)) {
				String groupKey = key(group.name());
				for (Option<?> option : group.options()) {
					String k = key(option.name());
					if (hidden(option.name()) || !(startsWithAny(k) || startsWithAny(groupKey))) continue;
					if (option.type() != Boolean.class && !option.type().isEnum()) continue;
					Option<Object> o = (Option<Object>) option;
					boolean jerry = k.equals("skyblocker.config.helpers.jerry.enableJerryTimer");
					// your old Skyblocker values were taken over already: only the Jerry timer gets switched on
					if (restored && !jerry) continue;
					Object value = jerry ? Boolean.TRUE : o.binding().defaultValue();
					if (!java.util.Objects.equals(o.binding().get(), value)) {
						o.binding().set(value);
						changed = true;
					}
				}
			}
		}
		d.featuresBack57 = true;
		VoidSettings.save();
		return changed;
	}

	/** All groups of a category, including the options without a group (Skyblocker's "root group"). */
	static List<OptionGroup> groups(ConfigCategory category) {
		OptionGroup root = category.rootGroup();
		if (root == null) return category.groups();
		List<OptionGroup> all = new java.util.ArrayList<>(category.groups().size() + 1);
		all.add(root);
		all.addAll(category.groups());
		return all;
	}

	/** Demon 67: Skyblocker's storage overlay is back and switched on once (Grundsteuer wants it); after that it's your switch. */
	private static boolean storageBack67() {
		VoidSettings.Data d = VoidSettings.get();
		if (d.storageBack67) return false;
		d.storageBack67 = true;
		VoidSettings.save();
		if (SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.enabled) return false;
		SkyblockerConfigManager.get().uiAndVisuals.storageOverlay.enabled = true;
		return true;
	}

	private static boolean startsWithAny(String key) {
		for (String k : BACK_IN_57) {
			if (key.startsWith(k)) return true;
		}
		return false;
	}

	private static void switchOff() {
		try {
			boolean changed = false;
			for (ConfigCategory category : SkyblockerConfigManager.voidCategories()) {
				for (OptionGroup group : groups(category)) {
					boolean groupHidden = hidden(group.name());
					for (Option<?> option : group.options()) {
						if (!(groupHidden || hidden(option.name())) || option.type() != Boolean.class) continue;
						@SuppressWarnings("unchecked")
						Option<Boolean> b = (Option<Boolean>) option;
						if (Boolean.TRUE.equals(b.binding().get())) {
							b.binding().set(false);
							changed = true;
						}
					}
				}
			}
			for (ConfigCategory category : SkyblockerConfigManager.voidExcludedCategories()) {
				for (OptionGroup group : groups(category)) {
					for (Option<?> option : group.options()) {
						if (option.type() != Boolean.class) continue;
						@SuppressWarnings("unchecked")
						Option<Boolean> b = (Option<Boolean>) option;
						if (Boolean.TRUE.equals(b.binding().get())) {
							b.binding().set(false);
							changed = true;
						}
					}
				}
			}
			changed |= backIn57();
			changed |= storageBack67();
			if (changed) SkyblockerConfigManager.voidSave();
		} catch (Exception e) {
			com.mojang.logging.LogUtils.getLogger().warn("[Demon] Could not switch off hidden features", e);
		}
	}
}
