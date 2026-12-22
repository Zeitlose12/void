package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Which animation a drop gets ({@link DropLooks}, {@link DyeShatter}) and what comes with several drops at once: their
 * prices and the real Frozen Corpse in its armor.
 */
final class DropAnimations {
	private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
	private static boolean modelWarned;

	private DropAnimations() {}

	/** Whether a look uses its animation (otherwise the classic card). */
	static boolean animated(DropDesign design) {
		VoidDrops.Data d = VoidDrops.get();
		return switch (design) {
			case SLAYER -> !"CARD".equals(d.slayerStyle);
			case TROPHY -> !"CARD".equals(d.trophyStyle);
			case RNG -> !"CARD".equals(d.rngStyle);
			case RAINBOW -> !"CARD".equals(d.rainbowStyle);
			case CRIMSON -> !"CARD".equals(d.crimsonStyle);
			case DYE, NUCLEUS, CORPSE -> true;
		};
	}

	record Group(DropDesign design, String title, int color, List<ItemStack> items, List<String> prices, double total,
			@Nullable LivingEntity model, ItemStack source) {}

	/** Corpse armor as Hypixel dresses the Frozen Corpses (helmet ids as Skyblocker's corpse finder knows them). */
	private static String armorPrefix(String corpse) {
		return switch (corpse) {
			case "LAPIS" -> "LAPIS_ARMOR_";
			case "UMBER" -> "ARMOR_OF_YOG_";
			case "TUNGSTEN" -> "MINERAL_";
			default -> "VANGUARD_";
		};
	}

	private static int corpseColor(String corpse) {
		return switch (corpse) {
			case "LAPIS" -> 0x3A5EE0;
			case "UMBER" -> 0xE0703F;
			case "TUNGSTEN" -> 0xC4C8D0;
			default -> 0x3AA8F0;
		};
	}

	private static ItemStack repo(String id, ItemStack fallback) {
		FlexibleItemStack f = ItemRepository.getItemStack(id);
		ItemStack s = f == null ? ItemStack.EMPTY : f.getStackOrEmpty();
		return s.isEmpty() ? fallback : s.copy();
	}

	/** A leather piece in the corpse's colour, for pieces the item list doesn't have (Vanguard). */
	private static ItemStack leather(net.minecraft.world.item.Item item, int rgb) {
		ItemStack s = new ItemStack(item);
		s.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(rgb));
		return s;
	}

	static Group group(DropDesign design, @Nullable String corpse, List<ItemStack> items) {
		List<String> prices = new ArrayList<>();
		double total = 0;
		for (ItemStack s : items) {
			double p = DropCard.priceOf(s) * Math.max(1, s.getCount());
			total += p;
			prices.add(p > 0 ? "≈ " + DropCard.coins(p) : "");
		}
		if (design == DropDesign.CORPSE) {
			// always the corpse you opened (Matching); Vanguard for a test or a drop outside a corpse
			String type = corpse == null ? "VANGUARD" : corpse.toUpperCase(java.util.Locale.ROOT);
			String prefix = armorPrefix(type);
			int color = corpseColor(type);
			ItemStack head = repo(prefix + "HELMET", repo("SKYBLOCK_CORPSE_" + type, leather(Items.LEATHER_HELMET, color)));
			ItemStack chest = repo(prefix + "CHESTPLATE", leather(Items.LEATHER_CHESTPLATE, color));
			ItemStack legs = repo(prefix + "LEGGINGS", leather(Items.LEATHER_LEGGINGS, color));
			ItemStack feet = repo(prefix + "BOOTS", leather(Items.LEATHER_BOOTS, color));
			LivingEntity model = null;
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null) {
				try {
					ArmorStand stand = new ArmorStand(mc.level, 0, 0, 0);
					stand.setShowArms(true);
					stand.setNoBasePlate(true);
					stand.setItemSlot(EquipmentSlot.HEAD, head);
					stand.setItemSlot(EquipmentSlot.CHEST, chest);
					stand.setItemSlot(EquipmentSlot.LEGS, legs);
					stand.setItemSlot(EquipmentSlot.FEET, feet);
					model = stand;
				} catch (RuntimeException e) {
					warn(e);
				}
			}
			return new Group(design, type + " CORPSE LOOT!", color, items, prices, total, model, repo("SKYBLOCK_CORPSE_" + type, head));
		}
		return new Group(design, design.title, design.color, items, prices, total, null, new ItemStack(Items.AMETHYST_SHARD));
	}

	private static void warn(Exception e) {
		if (modelWarned) return;
		modelWarned = true;
		LOGGER.warn("[Demon] Corpse model could not be drawn, showing the corpse icon instead", e);
	}

	/**
	 * The real corpse, standing at {@code feet} (an armor stand in the corpse's armor); nothing below {@code ground}
	 * shows, so it can rise out of the snow. If Minecraft can't draw it here, the corpse icon.
	 */
	static void drawCorpse(LookStage s, Group gr, float x, float feet, float ground) {
		if (s.alpha < 0.3f || feet > ground + 215) return;
		int size = Math.max(1, Math.round(s.gui(112)));
		int cx = Math.round(s.guiX(x));
		int cy = Math.round(s.guiY(feet) - size);
		int half = Math.round(size * 1.3f);
		s.g.enableScissor(cx - half * 2, 0, cx + half * 2, Math.round(s.guiY(ground)));
		try {
			if (gr.model() != null) {
				InventoryScreen.extractEntityInInventoryFollowsMouse(s.g, cx - half, cy - half, cx + half, cy + half, size, 0.0625f, cx, cy, gr.model());
				return;
			}
		} catch (RuntimeException e) {
			warn(e);
		} finally {
			s.g.disableScissor();
		}
		s.item(gr.source(), x, feet - 100, 170, 180, 0.35f, 0.14f, 0);
	}

	/** Every price in the drop looks: gold and bold. */
	static Component priceText(String price) {
		return Component.literal(price).withStyle(ChatFormatting.BOLD);
	}

	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, DropDesign design, float alpha, long now) {
		frame(g, x0, y0, x1, y1, 2, design, alpha, now);
	}

	/** A frame {@code th} pixels thick; the rainbow design runs its colors around it. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int th, DropDesign design, float alpha, long now) {
		if (design != DropDesign.RAINBOW) {
			int c = Glass.argb(alpha, design.color);
			g.fill(x0, y0, x1, y0 + th, c);
			g.fill(x0, y1 - th, x1, y1, c);
			g.fill(x0, y0, x0 + th, y1, c);
			g.fill(x1 - th, y0, x1, y1, c);
			return;
		}
		// colours run once around the frame, moving with time
		int seg = 4;
		int perimeter = 2 * (x1 - x0) + 2 * (y1 - y0);
		int pos = 0;
		for (int x = x0; x < x1; x += seg, pos += seg) g.fill(x, y0, Math.min(x1, x + seg), y0 + th, Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int y = y0; y < y1; y += seg, pos += seg) g.fill(x1 - th, y, x1, Math.min(y1, y + seg), Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int x = x1; x > x0; x -= seg, pos += seg) g.fill(Math.max(x0, x - seg), y1 - th, x, y1, Glass.argb(alpha, rainbow(now, pos, perimeter)));
		for (int y = y1; y > y0; y -= seg, pos += seg) g.fill(x0, Math.max(y0, y - seg), x0 + th, y, Glass.argb(alpha, rainbow(now, pos, perimeter)));
	}

	private static int rainbow(long now, int pos, int perimeter) {
		float hue = (pos / (float) perimeter + now / 1500f) % 1f;
		return java.awt.Color.HSBtoRGB(hue, 0.8f, 1f) & 0xFFFFFF;
	}
}
