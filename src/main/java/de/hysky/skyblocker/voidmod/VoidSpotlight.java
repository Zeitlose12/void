package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import de.hysky.skyblocker.SkyblockerMod;
import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.itemlist.ItemRepository;
import de.hysky.skyblocker.utils.FlexibleItemStack;

/**
 * Void's item search: a key (Ctrl + K by default, changeable) opens a search bar in the middle of the
 * screen. Typos are fine - the closest items show up underneath. Picking one shows its recipe, prices
 * and uses right there.
 */
public final class VoidSpotlight {
	public static final KeyMapping KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skyblocker.voidSearch", InputConstants.KEY_K, SkyblockerMod.KEYBINDING_CATEGORY));
	private static @Nullable List<Entry> index;

	/** An item in the search index. */
	public record Entry(String name, String lower, FlexibleItemStack stack) {}

	private VoidSpotlight() {}

	@Init
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (KEY.consumeClick()) {
				if (mc.gui.screen() == null && controlDown(mc)) open(mc);
			}
		});
		// also from inventories and menus
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, _, _) -> {
			if (!(screen instanceof AbstractContainerScreen<?>)) return;
			ScreenKeyboardEvents.afterKeyPress(screen).register((_, event) -> {
				if (KEY.matches(event) && controlDown(mc)) open(mc);
			});
		});
	}

	private static boolean controlDown(Minecraft mc) {
		return InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_RCONTROL);
	}

	private static void open(Minecraft mc) {
		mc.gui.setScreen(new VoidSpotlightScreen(mc.gui.screen()));
	}

	/** All items with a name, built once after the item repo is loaded. */
	public static List<Entry> index() {
		if (index != null && !index.isEmpty()) return index;
		List<Entry> list = new ArrayList<>();
		ItemRepository.getItemsStream().forEach(s -> {
			if (s.getStack() == null) return;
			String enchant = DropCard.enchantName(s.getNeuName(), s.getStackOrEmpty());
			String name = enchant != null ? enchant : s.getStackOrEmpty().getHoverName().getString();
			if (name.isBlank()) return;
			list.add(new Entry(name, name.toLowerCase(Locale.ENGLISH), s));
		});
		index = list;
		return list;
	}

	/** Best matches for a query, typos allowed. */
	public static List<Entry> search(String query, int max) {
		String q = query.trim().toLowerCase(Locale.ENGLISH);
		if (q.isEmpty()) return List.of();
		List<Scored> scored = new ArrayList<>();
		for (Entry e : index()) {
			int s = score(e.lower, q);
			if (s < Integer.MAX_VALUE) scored.add(new Scored(e, s));
		}
		scored.sort(Comparator.comparingInt(Scored::score).thenComparingInt(sc -> sc.entry.lower.length()));
		List<Entry> out = new ArrayList<>();
		for (int i = 0; i < scored.size() && out.size() < max; i++) {
			Entry e = scored.get(i).entry;
			boolean dupe = false;
			for (Entry o : out) dupe |= o.lower.equals(e.lower);
			if (!dupe) out.add(e);
		}
		return out;
	}

	private record Scored(Entry entry, int score) {}

	/** Lower is better: exact, starts with, contains, then words with a few typos. */
	private static int score(String name, String q) {
		if (name.equals(q)) return 0;
		if (name.startsWith(q)) return 1;
		if (name.contains(" " + q)) return 2;
		if (name.contains(q)) return 3;
		int allowed = Math.max(1, q.length() / 4);
		int best = distance(name, q);
		for (String word : name.split(" ")) best = Math.min(best, distance(word, q));
		// also compare the query against the same-length start of the name
		if (name.length() > q.length()) best = Math.min(best, distance(name.substring(0, q.length()), q));
		return best <= allowed ? 10 + best : Integer.MAX_VALUE;
	}

	/** Levenshtein distance. */
	private static int distance(String a, String b) {
		if (Math.abs(a.length() - b.length()) > 4) return 99;
		int[] prev = new int[b.length() + 1];
		int[] cur = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) prev[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			cur[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
			}
			int[] t = prev;
			prev = cur;
			cur = t;
		}
		return prev[b.length()];
	}
}
