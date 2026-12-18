package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.ItemUtils;
import de.hysky.skyblocker.utils.Utils;

/**
 * Inferno minion calculator: what your Inferno minions make per day, what the fuel costs, and how long until your Chili
 * Pepper goal. Only maths with Skyblocker's bazaar / AH prices (no request of its own); it reads your setup from an open
 * Inferno minion menu (tier, fuel, Flycatchers) - it never clicks anything.
 *
 * <p>Numbers from the Hypixel SkyBlock Wiki (Inferno Minion, Inferno Minion Fuel) and the items' own lore:
 * action time per tier; harvest every 2 actions; Rising Celsius +18 % per Inferno minion up to 180 %;
 * action time = base / ((1 + speed buffs) * (1 + fuel multiplier)); the fuel's specialty replaces 4 of 5 harvests;
 * only Hypergolic (Legendary) fuel rolls the rare drops, each per harvest; Capsaicin Eyedrops +30 % on those;
 * tier X and XI make 2 Inferno Apex at once; Derpy doesn't double minions that run Inferno fuel.
 */
public final class DemonInferno {
	/** Seconds between actions, tier I to XI. */
	static final int[] ACTION = {1013, 982, 950, 919, 886, 855, 823, 792, 760, 728, 697};
	static final String[] FUELS = {"None", "Rare · 10x", "Epic · 15x", "Hypergolic · 20x"};
	private static final int[] FUEL_X = {0, 10, 15, 20};
	private static final String[] FUEL_PREFIX = {"", "INFERNO_FUEL_", "INFERNO_HEAVY_", "INFERNO_HYPERGOLIC_"};
	private static final String[] GABAGOOL = {"", "FUEL_GABAGOOL", "HEAVY_GABAGOOL", "HYPERGOLIC_GABAGOOL"};
	static final String[] DISTILLATES = {"Magma Cream", "Blaze Rod", "Nether Wart", "Glowstone Dust", "Crude Gabagool"};
	private static final String[] PRODUCT = {"MAGMA_CREAM", "BLAZE_ROD", "NETHER_STALK", "GLOWSTONE_DUST", "CRUDE_GABAGOOL"};
	/** Average specialty items per output: 1-3, 1, 3-7, 2-3, 1. */
	private static final double[] AMOUNT = {2, 1, 5, 2.5, 1};
	/** Chili Pepper goals. */
	static final long[] GOALS = {10, 25, 75, 250, 500, 1000, 2500, 5000, 10000};

	private static final Pattern TITLE = Pattern.compile("Inferno Minion ([IVX]+)");
	private static int ticks;

	private DemonInferno() {}

	/** One item the minions make: name, item id, how many per day, coins per day (-1 = no price). */
	public record Line(String name, String id, double perDay, double coins) {
		boolean safe() {
			return perDay >= 1;
		}
	}

	/** Everything for one day. */
	public record Result(List<Line> lines, double income, double safeIncome, double fuelCost, double eyedropCost,
			boolean missingPrice, double secondsPerAction, double chiliPerDay) {
		double safeProfit() {
			return safeIncome - fuelCost - eyedropCost;
		}

		double avgProfit() {
			return income - fuelCost - eyedropCost;
		}
	}

	public static Result compute(VoidSettings.Data d) {
		int minions = Math.max(0, d.infernoMinions);
		int tier = Math.max(1, Math.min(11, d.infernoTier));
		int fuel = Math.max(0, Math.min(3, d.infernoFuel));
		int dist = Math.max(0, Math.min(4, d.infernoDistillate));
		double buffs = Math.min(1.8, 0.18 * minions) + 0.2 * Math.max(0, Math.min(2, d.infernoFlycatchers))
				+ 0.02 * Math.max(0, Math.min(5, d.infernoBeacon)) + 0.05 * Math.max(0, Math.min(2, d.infernoExpanders))
				+ (d.infernoPostcard ? 0.05 : 0) + (d.infernoScorched ? 0.01 : 0) + (d.infernoInfusion ? 0.10 : 0)
				+ Math.max(0, d.infernoExtraSpeed) / 100.0;
		double secondsPerAction = ACTION[tier - 1] / ((1 + buffs) * (1 + FUEL_X[fuel]));
		double harvests = minions == 0 ? 0 : 86400.0 / (2 * secondsPerAction) * minions;

		List<Line> lines = new ArrayList<>();
		boolean[] missing = {false};
		boolean offer = d.infernoOffer;
		if (fuel == 0) {
			add(lines, missing, "Crude Gabagool", "CRUDE_GABAGOOL", harvests * (d.infernoDerpy ? 2 : 1), offer);
		} else {
			double specialty = harvests * 0.8 * AMOUNT[dist];
			if (dist == 4) {
				add(lines, missing, "Crude Gabagool", "CRUDE_GABAGOOL", specialty + harvests * 0.2, offer);
			} else {
				add(lines, missing, DISTILLATES[dist], PRODUCT[dist], specialty, offer);
				add(lines, missing, "Crude Gabagool", "CRUDE_GABAGOOL", harvests * 0.2, offer);
			}
			if (fuel == 3) {
				double eye = d.infernoEyedrops ? 1.3 : 1;
				add(lines, missing, "Chili Pepper", "CHILI_PEPPER", harvests * eye / 136, offer);
				add(lines, missing, "Inferno Vertex", "INFERNO_VERTEX", harvests * eye / 5950, offer);
				add(lines, missing, "Reaper Pepper", "REAPER_PEPPER", harvests * eye / 458182, offer);
				add(lines, missing, "Inferno Apex", "INFERNO_APEX", harvests * eye / 1309091 * (tier >= 10 ? 2 : 1), offer);
				add(lines, missing, "Gabagool the Fish", "GABAGOOL_THE_FISH", harvests * eye / 3927273, offer);
				add(lines, missing, "Hypergolic Ionized Ceramics", "HYPERGOLIC_IONIZED_CERAMICS", minions, offer);
			}
		}
		double income = 0;
		double safeIncome = 0;
		double chili = 0;
		for (Line l : lines) {
			if (l.coins() > 0) {
				income += l.coins();
				if (l.safe()) safeIncome += l.coins();
			}
			if (l.id().equals("CHILI_PEPPER")) chili = l.perDay();
		}
		double fuelCost = 0;
		if (fuel > 0) {
			double each = fuelPrice(fuel, dist);
			if (each < 0) missing[0] = true;
			else fuelCost = each * minions;
		}
		double eyeCost = 0;
		if (fuel == 3 && d.infernoEyedrops) {
			// 2 charges, one charge = one minion for 24 hours
			OptionalDouble p = ItemUtils.getItemPrice("CAPSAICIN_EYEDROPS", true);
			if (p.isPresent()) eyeCost = p.getAsDouble() / 2 * minions;
			else missing[0] = true;
		}
		return new Result(lines, income, safeIncome, fuelCost, eyeCost, missing[0], secondsPerAction, chili);
	}

	private static void add(List<Line> lines, boolean[] missing, String name, String id, double perDay, boolean offer) {
		OptionalDouble p = ItemUtils.getItemPrice(id, offer);
		if (p.isEmpty()) missing[0] = true;
		lines.add(new Line(name, id, perDay, p.isPresent() ? p.getAsDouble() * perDay : -1));
	}

	/**
	 * One fuel (24 h, one minion): the cheaper of buying it and crafting it (1 Gabagool, 2 Inferno Fuel Blocks,
	 * 6 Distillates, bought at their buy price). -1 = unknown.
	 */
	static double fuelPrice(int fuel, int dist) {
		double best = -1;
		OptionalDouble own = ItemUtils.getItemPrice(FUEL_PREFIX[fuel] + PRODUCT[dist], true);
		if (own.isPresent() && own.getAsDouble() > 0) best = own.getAsDouble();
		OptionalDouble gab = ItemUtils.getItemPrice(GABAGOOL[fuel], true);
		OptionalDouble block = ItemUtils.getItemPrice("INFERNO_FUEL_BLOCK", true);
		OptionalDouble distillate = ItemUtils.getItemPrice(PRODUCT[dist] + "_DISTILLATE", true);
		if (gab.isPresent() && block.isPresent() && distillate.isPresent()) {
			double craft = gab.getAsDouble() + 2 * block.getAsDouble() + 6 * distillate.getAsDouble();
			if (craft > 0 && (best < 0 || craft < best)) best = craft;
		}
		return best;
	}

	// ---- reading an open Inferno minion menu ----

	@Init
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DemonInferno::tick);
	}

	private static void tick(Minecraft mc) {
		if (++ticks % 10 != 0 || !Utils.isOnSkyblock()) return;
		Screen screen = mc.gui == null ? null : mc.gui.screen();
		if (screen instanceof AbstractContainerScreen<?> container) read(container);
	}

	private static void read(AbstractContainerScreen<?> container) {
		String title = ChatFormatting.stripFormatting(container.getTitle().getString());
		Matcher m = TITLE.matcher(title == null ? "" : title);
		if (!m.find()) return;
		int tier = roman(m.group(1));
		if (tier < 1 || tier > 11) return;
		int fuel = -1;
		int dist = -1;
		int flycatchers = 0;
		for (Slot slot : container.getMenu().slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			if (stack == null || stack.isEmpty()) continue;
			String id = ItemUtils.getItemId(stack);
			if (id == null || id.isEmpty()) continue;
			if (id.equals("FLYCATCHER_UPGRADE")) flycatchers++;
			for (int f = 1; f <= 3; f++) {
				if (!id.startsWith(FUEL_PREFIX[f]) || id.equals("INFERNO_FUEL_BLOCK")) continue;
				for (int k = 0; k < PRODUCT.length; k++) {
					if (id.equals(FUEL_PREFIX[f] + PRODUCT[k])) {
						fuel = f;
						dist = k;
					}
				}
			}
		}
		VoidSettings.Data d = VoidSettings.get();
		boolean changed = d.infernoTier != tier || d.infernoFlycatchers != flycatchers || fuel > 0 && (d.infernoFuel != fuel || d.infernoDistillate != dist);
		d.infernoTier = tier;
		d.infernoFlycatchers = flycatchers;
		if (fuel > 0) {
			d.infernoFuel = fuel;
			d.infernoDistillate = dist;
		}
		d.infernoReadMs = System.currentTimeMillis();
		if (changed) VoidSettings.save();
	}

	static int roman(String s) {
		int total = 0;
		int last = 0;
		for (int i = s.length() - 1; i >= 0; i--) {
			int v = switch (s.charAt(i)) {
				case 'I' -> 1;
				case 'V' -> 5;
				case 'X' -> 10;
				default -> 0;
			};
			total += v < last ? -v : v;
			last = Math.max(last, v);
		}
		return total;
	}

	/** 12.0 -> "12", 12.5 -> "12.5". */
	static String trim(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
	}

	static String romanOf(int n) {
		String[] r = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
		return r[Math.max(1, Math.min(11, n)) - 1];
	}
}
