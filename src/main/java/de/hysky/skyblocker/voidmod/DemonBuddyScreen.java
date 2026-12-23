package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * /demon buddy (or the gear next to your buddy): switch it on and off, its look, clothes, animations, buttons, text and where it
 * is shown. Everything counts at once and is saved when the menu closes.
 */
public class DemonBuddyScreen extends Screen {
	private static final int W = 640;
	private static final int H = 400;
	private static final int ROW = 20;
	private static final String[][] TABS = {{"LOOK", "Look"}, {"OUTFIT", "Outfit"}, {"MOVES", "Animations"}, {"BUTTONS", "Buttons"}, {"TEXT", "Text"}, {"DISPLAY", "Display"}};
	private static final String[] ICONS = {"bundle", "ender_chest", "chest", "barrel", "crafting_table", "diamond_sword", "diamond_pickaxe", "golden_hoe", "golden_shovel",
			"fishing_rod", "bow", "leather_chestplate", "bone", "book", "writable_book", "map", "compass", "clock", "gold_ingot", "emerald", "nether_star", "experience_bottle",
			"purple_dye", "lime_dye", "ender_pearl", "blaze_rod", "cake"};
	private static final String[][] TYPES = {{"COMMAND", "Command"}, {"PANEL", "Numbers"}, {"PAGE", "Demon page"}};
	private static final String[][] STYLES = {{"PLAIN", "Plain"}, {"GRADIENT", "Gradient"}, {"RAINBOW", "Rainbow"}};
	private static final String[][] BOXES = {{"NONE", "No box"}, {"DARK", "Dark"}, {"PILL", "Pill"}, {"TAG", "Tag"}, {"RIBBON", "Ribbon"}, {"OUTLINE", "Outline"}};
	private static final String[][] WHERE = {{"ALWAYS", "Everywhere"}, {"INV", "Inventory"}, {"F5", "While playing"}};
	private static final int X0 = 410;
	private static final int X1 = 634;
	private static final int Y0 = 32;
	private static final int Y1 = 394;
	private static String tab = "LOOK";

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;
	private int scroll;
	private int contentHeight;
	private int chosen;
	/** The line of text that is open. */
	private int openLine;
	private float turn = 0.35f;
	private boolean turning;
	private float moved;
	private boolean sliding;
	private @Nullable DemonColorPicker picker;
	private int pickerY;
	/** The text field being typed in: its key, its text and where the text goes. */
	private @Nullable String editing;
	private String typed = "";
	private int typedMax;
	/** Where the next letter goes. It stays known after typing, so a live value lands there. */
	private int caret;
	private String lastEdited = "";
	private int clickX;
	private Consumer<String> typedTo = _ -> { };
	private boolean selectAll;
	/** An open list: title, options and what a click does. */
	private @Nullable Choice choice;
	private final List<DemonBuddyPip.Figure> small = new ArrayList<>();

	private record Choice(String title, List<String[]> options, String now, Consumer<String> pick) {}

	public DemonBuddyScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Buddy"));
		this.parent = parent;
	}

	private static DemonBuddySettings set() {
		return DemonBuddies.settings();
	}

	@Override
	protected void init() {
		canvas.layout(this.width, this.height);
	}

	// ---- drawing -----------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (failed) return;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		small.clear();
		if (!canvas.safe(g, () -> draw(g, canvas.x(mx), canvas.y(my))) && this.minecraft != null) {
			failed = true;
			this.minecraft.execute(this::onClose);
			return;
		}
		// the buddies are drawn in real screen pixels, so after the window
		if (set().on) DemonBuddyRing.buddy(g, set(), sx(258), sy(188), 1.55f * canvas.scale, turn, DemonBuddies.mine(true));
		if (!small.isEmpty() && choice == null && picker == null) {
			g.enableScissor(Math.round(sx(X0 + 4)), Math.round(sy(Y0 + 24)), Math.round(sx(X1 - 4)), Math.round(sy(Y1 - 5)));
			DemonBuddyPip.show(g, true, List.copyOf(small), Math.round(sx(X0 + 4)), Math.round(sy(Y0 + 24)), Math.round(sx(X1 - 4)), Math.round(sy(Y1 - 5)));
			g.disableScissor();
		}
	}

	private float sx(float x) {
		return canvas.ox + x * canvas.scale;
	}

	private float sy(float y) {
		return canvas.oy + y * canvas.scale;
	}

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		canvas.begin(g);
		Component t1 = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
		int w1 = ui.width(t1);
		int tw = 22 + w1 + ui.width("Buddy");
		int tx = (W - tw) / 2;
		Glass.floating(g, tx, 4, tx + tw, 24, 1f);
		g.text(ui, t1, tx + 8, 10, Glass.accent(), true);
		g.text(ui, Component.literal("Buddy"), tx + 14 + w1, 10, Glass.TEXT, true);
		// the idea for a buddy like this comes from Obisasam's streams
		String thanks = "Inspired by Obisasam";
		int cx = tx + tw + 10;
		int cw = 24 + ui.width(thanks);
		Glass.floating(g, cx, 4, cx + cw, 24, 1f);
		g.text(ui, Component.literal("❤"), cx + 8, 10, 0xFFFF7FA8, true);
		g.text(ui, Component.literal(thanks), cx + 19, 10, Glass.TEXT_DIM, true);
		boolean closeHover = DemonCanvas.over(mx, my, W - 26, 4, W - 6, 24);
		Glass.floating(g, W - 26, 4, W - 6, 24, 1f);
		if (closeHover) Glass.round(g, W - 25, 5, W - 7, 23, Glass.argb(0.18f, 0xF09595));
		g.centeredText(ui, Component.literal("✕"), W - 16, 10, closeHover ? 0xFFF09595 : Glass.TEXT);
		canvas.hit(W - 26, 4, W - 6, 24, this::onClose);

		side(g, mx, my);
		stage(g, mx, my);
		options(g, mx, my);
		if (picker != null) picker.draw(g, ui, canvas, mx, my, X1 - DemonColorPicker.W - 8, Math.max(Y0 + 26, Math.min(Y1 - DemonColorPicker.H - 8, pickerY)));
		if (choice != null) choices(g, mx, my, choice);
		canvas.end(g);
	}

	private void side(GuiGraphicsExtractor g, int mx, int my) {
		DemonBuddySettings s = set();
		Glass.floating(g, 6, Y0, 106, Y1, 1f);
		// the main switch
		Glass.round(g, 12, Y0 + 6, 100, Y0 + 28, Glass.argb(s.on ? 0.28f : 0.10f, s.on ? Glass.accentRgb() : 0xFFFFFF));
		g.text(ui, Component.literal(s.on ? "Buddy on" : "Buddy off").withStyle(ChatFormatting.BOLD), 18, Y0 + 13, Glass.TEXT, true);
		Glass.toggle(g, 78, Y0 + 12, s.on, 1f);
		canvas.hit(12, Y0 + 6, 100, Y0 + 28, this::toggle);
		int y = Y0 + 38;
		for (String[] t : TABS) {
			boolean on = t[0].equals(tab);
			boolean h = DemonCanvas.over(mx, my, 12, y, 100, y + 22);
			Glass.round(g, 12, y, 100, y + 22, on ? Glass.argb(0.28f, Glass.accentRgb()) : Glass.argb(h ? 0.10f : 0f, 0xFFFFFF));
			if (on) Glass.rimColor(g, 12, y, 100, y + 22, 0.7f, Glass.accentRgb());
			g.text(ui, Component.literal(t[1]), 20, y + 7, on ? Glass.TEXT : Glass.TEXT_DIM, false);
			canvas.hit(12, y, 100, y + 22, () -> {
				tab = t[0];
				scroll = 0;
				stopTyping();
				picker = null;
			});
			y += 25;
		}
		canvas.button(g, ui, mx, my, 12, Y1 - 24, 88, 18, "Done", true, this::onClose);
	}

	private void toggle() {
		set().on = !set().on;
		if (set().on) DemonBuddies.trigger("join");
	}

	private void stage(GuiGraphicsExtractor g, int mx, int my) {
		int x0 = 112;
		int x1 = 404;
		Glass.floating(g, x0, Y0, x1, Y1, 1f);
		g.fillGradient(x0 + 5, Y0 + 5, x1 - 5, Y0 + 210, 0xFF39406E, 0xFFC98A86);
		g.fillGradient(x0 + 5, Y0 + 210, x1 - 5, Y1 - 5, 0xFF5E8045, 0xFF3C5A2D);
		DemonBuddySettings s = set();
		if (!s.on) {
			g.centeredText(ui, Component.literal("Your buddy is switched off"), 258, 176, 0xFFFFFFFF);
			canvas.button(g, ui, mx, my, 213, 192, 90, 18, "Switch it on", true, this::toggle);
			return;
		}
		canvas.hit(x0 + 5, Y0 + 5, x1 - 5, Y1 - 5, () -> {
			turning = true;
			moved = 0;
		});
		float k = 1.55f;
		g.pose().pushMatrix();
		g.pose().translate(258, 188);
		g.pose().scale(k, k);
		int n = s.buttons.size();
		int over = -1;
		int r = Math.round(DemonBuddyRing.BUTTON * k);
		for (int i = 0; i < n; i++) {
			int bx = 258 + Math.round(DemonBuddyRing.bx(i, n) * k);
			int by = 188 + Math.round(DemonBuddyRing.by(i, n) * k);
			if (DemonCanvas.over(mx, my, bx - r, by - r, bx + r, by + r)) over = i;
			int index = i;
			canvas.hit(bx - r, by - r, bx + r, by + r, () -> {
				tab = "BUTTONS";
				chosen = index;
				scroll = 0;
				stopTyping();
				picker = null;
			});
		}
		DemonBuddyRing.buttons(g, s.buttons, s.ring, over, "BUTTONS".equals(tab) ? chosen : -1);
		g.pose().popMatrix();
		g.pose().pushMatrix();
		g.pose().translate(258, 0);
		DemonBuddyRing.text(g, this.font, s, 316, true);
		if (over >= 0) {
			g.pose().translate(0, 188);
			g.pose().scale(k, k);
			DemonBuddyRing.name(g, this.font, s.buttons, over);
		}
		g.pose().popMatrix();
		g.text(ui, Component.literal("Drag to turn"), x0 + 12, Y1 - 17, 0xCCFFFFFF, true);
	}

	// ---- the options on the right --------------------------------------------------------------------------

	private void options(GuiGraphicsExtractor g, int mx, int my) {
		Glass.floating(g, X0, Y0, X1, Y1, 1f);
		String title = "";
		for (String[] t : TABS) if (t[0].equals(tab)) title = t[1];
		g.text(ui, Component.literal(title).withStyle(ChatFormatting.BOLD), X0 + 8, Y0 + 8, Glass.accent(), true);
		int top = Y0 + 24;
		int bottom = Y1 - 5;
		scroll = Math.max(0, Math.min(Math.max(0, contentHeight - (bottom - top)), scroll));
		canvas.scissor(g, X0 + 3, top, X1 - 3, bottom);
		// nothing outside the visible part reacts to the mouse
		int hy = my >= top && my < bottom && picker == null && choice == null ? my : -1000;
		int y = top + 2 - scroll;
		int end = switch (tab) {
			case "OUTFIT" -> outfit(g, mx, hy, y);
			case "MOVES" -> moves(g, mx, hy, y);
			case "BUTTONS" -> buttons(g, mx, hy, y);
			case "TEXT" -> text(g, mx, hy, y);
			case "DISPLAY" -> display(g, mx, hy, y);
			default -> look(g, mx, hy, y);
		};
		canvas.unscissor(g);
		contentHeight = end - y + 8;
		if (contentHeight > bottom - top) {
			int track = bottom - top;
			int bar = Math.max(16, track * track / contentHeight);
			int by = top + (track - bar) * scroll / Math.max(1, contentHeight - track);
			g.fill(X1 - 4, by, X1 - 2, by + bar, Glass.argb(0.35f, 0xFFFFFF));
		}
	}

	private int look(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = hint(g, y, "Any dye, any colour, or a small version of a player.");
		y = segments(g, mx, my, y, new String[][]{{"DYE", "Dye"}, {"MINI", "Mini-Me"}}, s.mini ? "MINI" : "DYE", v -> s.mini = v.equals("MINI"));
		if (s.mini) {
			y = field(g, mx, my, y, "skin", "Minecraft name (empty = you)", s.skin, 16, v -> s.skin = v.replaceAll("[^A-Za-z0-9_]", ""));
			return hint(g, y, "The skin of that player is loaded from Mojang, that takes a moment the first time.");
		}
		int now = DemonBuddySettings.rgb(s.color, 0x74A12E);
		int x = X0 + 8;
		String hover = null;
		for (DemonDyes.Dye d : DemonDyes.all()) {
			if (x + 20 > X1 - 8) {
				x = X0 + 8;
				y += 23;
			}
			boolean h = DemonCanvas.over(mx, my, x, y, x + 20, y + 20);
			if (h) hover = d.name() + " Dye";
			Glass.round(g, x, y, x + 20, y + 20, 0xFF000000 | d.color());
			boolean on = !s.followDye && d.color() == now;
			Glass.rimColor(g, x - 1, y - 1, x + 21, y + 21, on ? 1f : h ? 0.8f : 0.25f, 0xFFFFFF);
			canvas.hit(x, y, x + 20, y + 20, () -> {
				s.color = DemonAuras.hex(d.color());
				s.followDye = false;
			});
			x += 23;
		}
		y += 28;
		String name = "Own colour";
		for (DemonDyes.Dye d : DemonDyes.all()) if (d.color() == now) name = d.name() + " Dye";
		y = colorRow(g, y, hover != null ? hover : name, s.color, v -> {
			s.color = v;
			s.followDye = false;
		});
		return toggleRow(g, y, "Always wear the dye I'm hunting", s.followDye, () -> s.followDye = !s.followDye);
	}

	private int outfit(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = toggleRow(g, y, "Seasonal hat when none is picked", s.season, () -> s.season = !s.season);
		y = clothes(g, mx, my, y, "Head", DemonBuddyLook.HATS, s.hat, 0, v -> s.hat = v);
		y = clothes(g, mx, my, y, "Face", DemonBuddyLook.FACES, s.face, 1, v -> s.face = v);
		return clothes(g, mx, my, y, "Neck", DemonBuddyLook.NECKS, s.neck, 2, v -> s.neck = v);
	}

	private int clothes(GuiGraphicsExtractor g, int mx, int my, int y, String title, List<DemonBuddyLook.Wear> all, String worn, int slot, Consumer<String> pick) {
		g.text(ui, Component.literal(title), X0 + 8, y + 3, Glass.TEXT, true);
		y += 15;
		int cw = 51;
		int ch = 58;
		DemonBuddyLook base = set().look();
		for (int i = 0; i <= all.size(); i++) {
			DemonBuddyLook.Wear w = i == 0 ? null : all.get(i - 1);
			String id = w == null ? "" : w.id();
			int x = X0 + 8 + i % 4 * (cw + 1);
			int cy = y + i / 4 * (ch + 2);
			boolean on = id.equals(worn);
			boolean h = DemonCanvas.over(mx, my, x, cy, x + cw, cy + ch);
			Glass.round(g, x, cy, x + cw, cy + ch, on ? Glass.argb(0.30f, Glass.accentRgb()) : Glass.argb(h ? 0.12f : 0.05f, 0xFFFFFF));
			if (on) Glass.rimColor(g, x, cy, x + cw, cy + ch, 0.7f, Glass.accentRgb());
			List<String> name = DemonCanvas.wrap(ui, w == null ? "Nothing" : w.name(), cw - 4);
			for (int l = 0; l < Math.min(2, name.size()); l++) g.centeredText(ui, Component.literal(name.get(l)), x + cw / 2, cy + ch - 9 * Math.min(2, name.size()) - 1 + l * 9, Glass.TEXT);
			canvas.hit(x, cy, x + cw, cy + ch, () -> pick.accept(id));
			if (w == null || cy + ch < Y0 + 24 || cy > Y1 - 5) continue;
			DemonBuddyLook l = base.wearing(slot == 0 ? id : "", slot == 1 ? id : "", slot == 2 ? id : "");
			float k = canvas.scale;
			float midX = (X0 + X1) / 2f;
			float midY = (Y0 + 24 + Y1 - 5) / 2f;
			small.add(new DemonBuddyPip.Figure(l, "breathe", 1.1, (x + cw / 2f - midX) * k, (cy + 36 - midY) * k, (slot == 0 ? 1.35f : 1.9f) * k, 0.35f, 0.14f));
		}
		return y + (all.size() / 4 + 1) * (ch + 2) + 4;
	}

	private int moves(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = hint(g, y, "Pick what your buddy does and when.");
		for (Map.Entry<String, String[]> e : DemonBuddySettings.WHEN.entrySet()) {
			String key = e.getKey();
			String now = s.animation(key);
			g.text(ui, Component.literal(e.getValue()[0]), X0 + 8, y + 5, Glass.TEXT, false);
			int bw = 96;
			canvas.button(g, ui, mx, my, X1 - 10 - bw, y, bw, 16, animName(now) + " ›", false, () -> {
				List<String[]> all = new ArrayList<>();
				all.add(new String[]{"none", "Nothing"});
				all.add(new String[]{"random", "Random idle"});
				all.add(new String[]{"playful", "Poke, dance, flip"});
				for (DemonBuddyMotion.Anim a : DemonBuddyMotion.ANIMS) all.add(new String[]{a.id(), a.name()});
				choice = new Choice(e.getValue()[0], all, now, v -> {
					s.when.put(key, v);
					if (DemonBuddyMotion.byId(v) != null) DemonBuddies.play(v);
				});
			});
			y += 19;
		}
		y += 4;
		g.text(ui, Component.literal("Random idle uses"), X0 + 8, y + 3, Glass.TEXT, true);
		y += 15;
		int x = X0 + 8;
		for (String id : DemonBuddySettings.IDLE) {
			boolean on = s.idle.contains(id);
			String name = animName(id);
			int w = ui.width(name) + 12;
			if (x + w > X1 - 8) {
				x = X0 + 8;
				y += 19;
			}
			canvas.button(g, ui, mx, my, x, y, w, 16, name, on, () -> {
				if (on) s.idle.remove(id);
				else s.idle.add(id);
				DemonBuddies.play(id);
			});
			x += w + 4;
		}
		return y + 20;
	}

	private static String animName(String id) {
		DemonBuddyMotion.Anim a = DemonBuddyMotion.byId(id);
		if (a != null) return a.name();
		return "random".equals(id) ? "Random idle" : "playful".equals(id) ? "Poke, dance, flip" : "Nothing";
	}

	private int buttons(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = hint(g, y, "One click sends one command. Up to 12 buttons.");
		for (int i = 0; i < s.buttons.size(); i++) {
			DemonBuddySettings.Button b = s.buttons.get(i);
			int index = i;
			boolean on = i == chosen;
			boolean h = DemonCanvas.over(mx, my, X0 + 8, y, X1 - 60, y + ROW);
			Glass.round(g, X0 + 6, y, X1 - 8, y + ROW, on ? Glass.argb(0.26f, Glass.accentRgb()) : Glass.argb(h ? 0.10f : 0.05f, 0xFFFFFF));
			g.item(DemonBuddyRing.icon(b.icon), X0 + 9, y + 2);
			g.text(ui, Component.literal(DemonCanvas.fit(ui, b.name, 120)), X0 + 30, y + 6, Glass.TEXT, false);
			canvas.hit(X0 + 8, y, X1 - 60, y + ROW, () -> {
				chosen = on ? -1 : index;
				stopTyping();
				picker = null;
			});
			mini(g, mx, my, X1 - 58, y + 3, "↑", () -> swap(index, index - 1));
			mini(g, mx, my, X1 - 42, y + 3, "↓", () -> swap(index, index + 1));
			mini(g, mx, my, X1 - 26, y + 3, "x", () -> {
				s.buttons.remove(index);
				stopTyping();
			});
			y += ROW + 3;
			if (on) y = button(g, mx, my, y, b);
		}
		y += 3;
		int x = X0 + 8;
		if (s.buttons.size() < 12) {
			x = canvas.fitButton(g, ui, mx, my, x, y, 40, 16, "+ Add button", true, () -> {
				s.buttons.add(new DemonBuddySettings.Button());
				chosen = s.buttons.size() - 1;
				stopTyping();
			}) + 4;
		}
		x = canvas.fitButton(g, ui, mx, my, x, y, 40, 16, "Clear", false, () -> {
			s.buttons.clear();
			stopTyping();
		}) + 4;
		canvas.fitButton(g, ui, mx, my, x, y, 40, 16, "Examples", false, () -> {
			s.buttons = DemonBuddySettings.examples();
			chosen = -1;
			stopTyping();
		});
		return y + 20;
	}

	private void swap(int a, int b) {
		List<DemonBuddySettings.Button> all = set().buttons;
		if (b < 0 || b >= all.size()) return;
		java.util.Collections.swap(all, a, b);
		if (chosen == a) chosen = b;
		else if (chosen == b) chosen = a;
		stopTyping();
	}

	/** Everything about one button. */
	private int button(GuiGraphicsExtractor g, int mx, int my, int y, DemonBuddySettings.Button b) {
		int x = X0 + 8;
		for (String i : ICONS) {
			String id = "minecraft:" + i;
			if (x + 20 > X1 - 10) {
				x = X0 + 8;
				y += 22;
			}
			boolean on = id.equals(b.icon);
			boolean h = DemonCanvas.over(mx, my, x, y, x + 20, y + 20);
			Glass.round(g, x, y, x + 20, y + 20, on ? Glass.argb(0.45f, Glass.accentRgb()) : Glass.argb(h ? 0.16f : 0.07f, 0xFFFFFF));
			g.item(DemonBuddyRing.icon(id), x + 2, y + 2);
			canvas.hit(x, y, x + 20, y + 20, () -> b.icon = id);
			x += 23;
		}
		y += 25;
		y = field(g, mx, my, y, "icon", "Or any item id, like HYPERION", b.icon.startsWith("minecraft:") ? "" : b.icon, 60, v -> b.icon = v.isBlank() ? "minecraft:chest" : v);
		y = field(g, mx, my, y, "name", "Name", b.name, 24, v -> b.name = v);
		y = segments(g, mx, my, y, TYPES, b.type, v -> {
			b.type = v;
			stopTyping();
			if (v.equals("PAGE")) b.command = DemonBuddyRing.PAGES[0];
			else if (!b.command.startsWith("/")) b.command = v.equals("PANEL") ? "/backpack {n}" : "/warp hub";
			else if (v.equals("PANEL") && !b.command.contains("{n}")) b.command += " {n}";
		});
		if (b.type.equals("PAGE")) {
			g.text(ui, Component.literal("Opens"), X0 + 8, y + 5, Glass.TEXT_DIM, false);
			canvas.button(g, ui, mx, my, X1 - 106, y, 96, 16, b.command + " ›", false, () -> {
				List<String[]> all = new ArrayList<>();
				for (String p : DemonBuddyRing.PAGES) all.add(new String[]{p, p});
				choice = new Choice("Demon page", all, b.command, v -> b.command = v);
			});
			y += 20;
		} else {
			y = field(g, mx, my, y, "command", b.type.equals("PANEL") ? "Command, {n} is the number" : "Command, like /loadouts", b.command, 100, v -> b.command = v.startsWith("/") ? v : "/" + v);
		}
		if (b.type.equals("PANEL")) {
			y = number(g, mx, my, y, "First number", b.from, v -> b.from = Math.max(0, Math.min(99, v)));
			y = number(g, mx, my, y, "Last number", b.to, v -> b.to = Math.max(b.from, Math.min(b.from + 35, v)));
		}
		return colorRow(g, y, "Colour", b.color, v -> b.color = v) + 4;
	}

	private int text(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = hint(g, y, "Up to 4 lines. Click one to change it. The menu shows example values where there are none yet.");
		for (int i = 0; i < s.lines.size(); i++) {
			DemonBuddySettings.Line l = s.lines.get(i);
			int index = i;
			boolean on = i == openLine;
			boolean h = DemonCanvas.over(mx, my, X0 + 8, y, X1 - 28, y + ROW);
			Glass.round(g, X0 + 6, y, X1 - 8, y + ROW, on ? Glass.argb(0.26f, Glass.accentRgb()) : Glass.argb(h ? 0.10f : 0.05f, 0xFFFFFF));
			// the line as it will look
			DemonBuddyText.Shown shown = DemonBuddyText.paint(l, false, true);
			canvas.scissor(g, X0 + 8, y, X1 - 28, y + ROW);
			g.text(this.font, l.text.isBlank() ? Component.literal("Empty line") : shown.text(), X0 + 13, y + 6, Glass.TEXT_DIM | 0xFF000000, true);
			canvas.hit(X0 + 8, y, X1 - 28, y + ROW, () -> {
				openLine = on ? -1 : index;
				stopTyping();
				picker = null;
			});
			canvas.unscissor(g);
			mini(g, mx, my, X1 - 26, y + 3, "x", () -> {
				s.lines.remove(index);
				stopTyping();
			});
			y += ROW + 4;
			if (on) y = line(g, mx, my, y, l, index);
		}
		if (s.lines.size() < 4) {
			canvas.fitButton(g, ui, mx, my, X0 + 8, y + 2, 40, 16, "+ Add line", true, () -> {
				s.lines.add(new DemonBuddySettings.Line());
				openLine = s.lines.size() - 1;
				stopTyping();
			});
		}
		return y + 22;
	}

	/** Everything about one line of text. */
	private int line(GuiGraphicsExtractor g, int mx, int my, int y, DemonBuddySettings.Line l, int index) {
		y = field(g, mx, my, y, "line" + index, "Your text", l.text, 100, v -> l.text = v);
		if (DemonBuddyText.empty(l.text)) y = hint(g, y, DemonBuddyText.why(l.text));
		String limits = DemonBuddyText.limits(l.text);
		if (!limits.isEmpty()) y = hint(g, y, limits);
		canvas.button(g, ui, mx, my, X0 + 8, y, X1 - X0 - 18, 16, "+ Insert a live value ›", false, () -> {
			List<String[]> all = new ArrayList<>();
			for (String v : DemonBuddyText.VALUES.keySet()) all.add(new String[]{v, Character.toUpperCase(v.charAt(0)) + v.substring(1).replace('_', ' '), DemonBuddyText.COUNTS.getOrDefault(v, "")});
			choice = new Choice("Insert a live value", all, "", v -> {
				// where the cursor was, else at the end
				String key = "line" + index;
				int at = key.equals(lastEdited) ? Math.min(caret, l.text.length()) : l.text.length();
				String add = (at > 0 && l.text.charAt(at - 1) != ' ' ? " " : "") + "{" + v + "}" + (at < l.text.length() && l.text.charAt(at) != ' ' ? " " : "");
				if (l.text.length() + add.length() <= 100) l.text = l.text.substring(0, at) + add + l.text.substring(at);
				else add = "";
				edit(key, l.text, 100, t -> l.text = t, at + add.length());
			});
		});
		y += 24;
		y = pick(g, mx, my, y, "Letters", STYLES, l.style, v -> l.style = v);
		y = pick(g, mx, my, y, "Box", BOXES, l.box, v -> l.box = v);
		y = pick(g, mx, my, y, "Show", WHERE, l.where, v -> l.where = v);
		if (!l.style.equals("RAINBOW")) y = colorRow(g, y, l.style.equals("GRADIENT") ? "First colour" : "Colour", l.c1, v -> l.c1 = v);
		if (l.style.equals("GRADIENT")) y = colorRow(g, y, "Second colour", l.c2, v -> l.c2 = v);
		return y + 8;
	}

	/** A row with its value on a button that opens the list. */
	private int pick(GuiGraphicsExtractor g, int mx, int my, int y, String label, String[][] all, String now, Consumer<String> to) {
		String name = now;
		for (String[] o : all) if (o[0].equals(now)) name = o[1];
		g.text(ui, Component.literal(label), X0 + 8, y + 5, Glass.TEXT, false);
		canvas.button(g, ui, mx, my, X1 - 116, y, 106, 16, name + " ›", false, () -> choice = new Choice(label, List.of(all), now, to));
		return y + 19;
	}

	private int display(GuiGraphicsExtractor g, int mx, int my, int y) {
		DemonBuddySettings s = set();
		y = toggleRow(g, y, "Show next to the inventory", s.showInventory, () -> s.showInventory = !s.showInventory);
		y = toggleRow(g, y, "Show in F5", s.showWorld, () -> s.showWorld = !s.showWorld);
		y = toggleRow(g, y, "Show in first person (small)", s.showHud, () -> s.showHud = !s.showHud);
		if (s.showHud) {
			y = toggleRow(g, y, "Text in first person", s.hudText, () -> s.hudText = !s.hudText);
			y = toggleRow(g, y, "Flies to what you mine or hit", s.hudFly, () -> s.hudFly = !s.hudFly);
			canvas.button(g, ui, mx, my, X0 + 8, y, X1 - X0 - 18, 16, "Place it on your screen ›", false, () -> {
				if (this.minecraft != null) this.minecraft.gui.setScreen(new DemonBuddyMoveScreen(this));
			});
			y += 22;
		}
		y = toggleRow(g, y, "Ring behind the buttons", s.ring, () -> s.ring = !s.ring);
		y = toggleRow(g, y, "Hide in dungeons", s.hideDungeons, () -> s.hideDungeons = !s.hideDungeons);
		y = toggleRow(g, y, "Other Demon players see mine", s.share, () -> s.share = !s.share);
		y = toggleRow(g, y, "Show other players' buddies", s.others, () -> s.others = !s.others);
		y = hint(g, y, "Others only see the look and what it does, never your text or your buttons.");
		g.text(ui, Component.literal("Side in F5"), X0 + 8, y + 3, Glass.TEXT, true);
		y = segments(g, mx, my, y + 14, new String[][]{{"L", "Left"}, {"R", "Right"}}, s.left ? "L" : "R", v -> s.left = v.equals("L"));
		String size = s.size + "%";
		g.text(ui, Component.literal("Size in F5"), X0 + 8, y + 3, Glass.TEXT, true);
		g.text(ui, Component.literal(size), X1 - 10 - ui.width(size), y + 3, Glass.TEXT, false);
		y += 15;
		int l = X0 + 12;
		int r = X1 - 14;
		int knob = l + (r - l) * (s.size - 60) / 90;
		g.fill(l, y + 4, r, y + 6, Glass.argb(0.18f, 0xFFFFFF));
		g.fill(l, y + 4, knob, y + 6, Glass.accent());
		Glass.round(g, knob - 4, y + 1, knob + 4, y + 9, 0xFFF0F0F5);
		canvas.hit(l - 4, y - 2, r + 4, y + 12, () -> sliding = true);
		y += 18;
		g.text(ui, Component.literal("Pictures per second in the inventory"), X0 + 8, y + 3, Glass.TEXT, true);
		y = segments(g, mx, my, y + 14, new String[][]{{"60", "60"}, {"30", "30"}, {"15", "15"}, {"0", "Still"}}, Integer.toString(s.fps), v -> s.fps = Integer.parseInt(v));
		y = hint(g, y, "Hold the mouse on your buddy in the inventory and drag it to move everything.");
		canvas.fitButton(g, ui, mx, my, X0 + 8, y, 40, 16, "Back to its place", false, () -> {
			s.moveX = 0;
			s.moveY = 0;
		});
		return y + 20;
	}

	// ---- parts -------------------------------------------------------------------------------------------

	private int hint(GuiGraphicsExtractor g, int y, String text) {
		for (String l : DemonCanvas.wrap(ui, text, X1 - X0 - 20)) {
			g.text(ui, Component.literal(l), X0 + 8, y + 1, Glass.TEXT_DIM, false);
			y += 10;
		}
		return y + 5;
	}

	private void mini(GuiGraphicsExtractor g, int mx, int my, int x, int y, String text, Runnable click) {
		boolean h = DemonCanvas.over(mx, my, x, y, x + 14, y + 14);
		Glass.round(g, x, y, x + 14, y + 14, Glass.argb(h ? 0.22f : 0.08f, 0xFFFFFF));
		g.centeredText(ui, Component.literal(text), x + 7, y + 3, Glass.TEXT);
		canvas.hit(x, y, x + 14, y + 14, click);
	}

	/** Choices next to each other, more lines when they don't fit. */
	private int segments(GuiGraphicsExtractor g, int mx, int my, int y, String[][] all, String now, Consumer<String> pick) {
		int x = X0 + 8;
		for (String[] o : all) {
			int w = ui.width(o[1]) + 12;
			if (x + w > X1 - 8) {
				x = X0 + 8;
				y += 19;
			}
			canvas.button(g, ui, mx, my, x, y, w, 16, o[1], o[0].equals(now), () -> pick.accept(o[0]));
			x += w + 4;
		}
		return y + 21;
	}

	private int toggleRow(GuiGraphicsExtractor g, int y, String label, boolean on, Runnable click) {
		g.text(ui, Component.literal(DemonCanvas.fit(ui, label, X1 - X0 - 44)), X0 + 8, y + 4, Glass.TEXT, false);
		Glass.toggle(g, X1 - 30, y + 3, on, 1f);
		canvas.hit(X0 + 6, y, X1 - 8, y + 16, click);
		return y + 18;
	}

	private int colorRow(GuiGraphicsExtractor g, int y, String label, String color, Consumer<String> to) {
		int rgb = DemonBuddySettings.rgb(color, 0xFFFFFF);
		g.text(ui, Component.literal(label), X0 + 8, y + 5, Glass.TEXT, false);
		String hex = DemonAuras.hex(rgb);
		g.text(ui, Component.literal(hex), X1 - 38 - ui.width(hex), y + 5, Glass.TEXT_DIM, false);
		Glass.round(g, X1 - 32, y + 1, X1 - 12, y + 16, 0xFF000000 | rgb);
		Glass.rimColor(g, X1 - 32, y + 1, X1 - 12, y + 16, 0.5f, 0xFFFFFF);
		int at = y + 20;
		canvas.hit(X1 - 34, y, X1 - 10, y + 17, () -> {
			pickerY = at;
			picker = new DemonColorPicker(rgb, c -> to.accept(DemonAuras.hex(c)), () -> picker = null);
		});
		return y + 20;
	}

	private int number(GuiGraphicsExtractor g, int mx, int my, int y, String label, int value, java.util.function.IntConsumer to) {
		g.text(ui, Component.literal(label), X0 + 8, y + 4, Glass.TEXT, false);
		mini(g, mx, my, X1 - 60, y + 1, "−", () -> to.accept(value - 1));
		g.centeredText(ui, Component.literal(Integer.toString(value)), X1 - 34, y + 4, Glass.TEXT);
		mini(g, mx, my, X1 - 24, y + 1, "+", () -> to.accept(value + 1));
		return y + 18;
	}

	private int field(GuiGraphicsExtractor g, int mx, int my, int y, String key, String label, String value, int max, Consumer<String> to) {
		if (!label.isEmpty()) {
			g.text(ui, Component.literal(label), X0 + 8, y + 1, Glass.TEXT_DIM, false);
			y += 11;
		}
		boolean on = key.equals(editing);
		boolean h = DemonCanvas.over(mx, my, X0 + 8, y, X1 - 10, y + 16);
		Glass.round(g, X0 + 8, y, X1 - 10, y + 16, Glass.argb(0.38f, 0x000000));
		Glass.rimColor(g, X0 + 8, y, X1 - 10, y + 16, on ? 0.9f : h ? 0.5f : 0.2f, on ? Glass.accentRgb() : 0xFFFFFF);
		int room = X1 - X0 - 30;
		int from = 0;
		String shown = DemonCanvas.fit(ui, value, room);
		if (on) {
			// the cursor always stays visible
			while (from < caret && ui.width(typed.substring(from, caret)) > room) from++;
			shown = typed.substring(from);
			while (shown.length() > 1 && ui.width(shown) > room) shown = shown.substring(0, shown.length() - 1);
		}
		if (on && selectAll && !shown.isEmpty()) g.fill(X0 + 11, y + 3, X0 + 13 + ui.width(shown), y + 13, Glass.argb(0.45f, Glass.accentRgb()));
		g.text(ui, Component.literal(shown), X0 + 12, y + 4, Glass.TEXT, false);
		if (on && System.currentTimeMillis() / 500 % 2 == 0) {
			int cx = X0 + 12 + ui.width(typed.substring(from, caret));
			g.fill(cx, y + 3, cx + 1, y + 13, Glass.TEXT);
		}
		int first = from;
		canvas.hit(X0 + 8, y, X1 - 10, y + 16, () -> {
			picker = null;
			// the cursor goes to the letter you clicked
			int at = first;
			while (at < value.length()) {
				int next = DemonBuddyText.right(value, at);
				if (X0 + 12 + (ui.width(value.substring(first, at)) + ui.width(value.substring(first, next))) / 2 > clickX) break;
				at = next;
			}
			edit(key, value, max, to, at);
			selectAll = !on && !key.startsWith("line");
		});
		return y + 20;
	}

	private void edit(String key, String value, int max, Consumer<String> to, int at) {
		editing = key;
		lastEdited = key;
		typed = value;
		typedMax = Math.max(max, value.length());
		typedTo = to;
		caret = Math.max(0, Math.min(value.length(), at));
		selectAll = false;
		DemonTextInput.start(this);
	}

	private void stopTyping() {
		if (editing != null) DemonTextInput.stop(this);
		editing = null;
	}

	/** The open list over the options: two columns, or one when the options have a note behind them. */
	private void choices(GuiGraphicsExtractor g, int mx, int my, Choice c) {
		canvas.hit(0, 0, W, H, () -> choice = null);
		boolean notes = !c.options.isEmpty() && c.options.getFirst().length > 2;
		int rows = notes ? c.options.size() : (c.options.size() + 1) / 2;
		int h = 26 + rows * 17 + 4;
		int y0 = Math.max(Y0, Math.min(Y1 - h, (Y0 + Y1 - h) / 2));
		Glass.round(g, X0, y0, X1, y0 + h, 0xF41E2026);
		Glass.rim(g, X0, y0, X1, y0 + h, 0.3f);
		g.text(ui, Component.literal(c.title).withStyle(ChatFormatting.BOLD), X0 + 8, y0 + 8, Glass.accent(), true);
		int cw = notes ? X1 - X0 - 14 : (X1 - X0 - 16) / 2;
		for (int i = 0; i < c.options.size(); i++) {
			String[] o = c.options.get(i);
			int x = X0 + 7 + i / rows * (cw + 2);
			int y = y0 + 24 + i % rows * 17;
			boolean on = o[0].equals(c.now);
			boolean hover = DemonCanvas.over(mx, my, x, y, x + cw, y + 15);
			Glass.round(g, x, y, x + cw, y + 15, on ? Glass.argb(0.32f, Glass.accentRgb()) : Glass.argb(hover ? 0.16f : 0.05f, 0xFFFFFF));
			g.text(ui, Component.literal(DemonCanvas.fit(ui, o[1], cw - 8)), x + 5, y + 4, Glass.TEXT, false);
			if (notes) g.text(ui, Component.literal(o[2]), x + cw - 5 - ui.width(o[2]), y + 4, Glass.TEXT_DIM, false);
			canvas.hit(x, y, x + cw, y + 15, () -> {
				choice = null;
				c.pick.accept(o[0]);
			});
		}
	}

	// ---- input -------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		if (picker != null && picker.contains(mx, my) && picker.mouse(mx, my, true)) return true;
		if (picker != null && !picker.contains(mx, my)) {
			picker = null;
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		stopTyping();
		clickX = mx;
		boolean hit = canvas.click(event.x(), event.y());
		slide(mx);
		return hit || super.mouseClicked(event, doubled);
	}

	private void slide(int mx) {
		if (!sliding) return;
		float t = Math.max(0, Math.min(1, (mx - X0 - 12) / (float) (X1 - X0 - 26)));
		set().size = 60 + Math.round(t * 18) * 5;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (picker != null && picker.mouse(canvas.x(event.x()), canvas.y(event.y()), false)) return true;
		if (sliding) {
			slide(canvas.x(event.x()));
			return true;
		}
		if (turning) {
			moved += (float) Math.abs(dx);
			turn += (float) dx / canvas.scale * 0.014f;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (picker != null) picker.release();
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		// a click on the buddy itself, not a drag
		if (turning && moved < 3 && DemonCanvas.over(mx, my, 205, 130, 311, 240)) DemonBuddies.trigger("click");
		sliding = false;
		turning = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (choice == null && picker == null && canvas.x(x) >= X0) {
			scroll -= (int) Math.signum(scrollY) * 24;
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (editing == null) return super.charTyped(event);
		String c = event.codepointAsString();
		if (c.isEmpty() || Character.isISOControl(c.codePointAt(0)) || c.equals("§")) return true;
		insert(c);
		return true;
	}

	/** Puts something in at the cursor (instead of everything if all is selected). */
	private void insert(String c) {
		String before = selectAll ? "" : typed.substring(0, caret);
		type(before + c + (selectAll ? "" : typed.substring(caret)), before.length() + c.length());
	}

	private void type(String text, int at) {
		if (text.length() > typedMax) return;
		selectAll = false;
		typed = text;
		caret = at;
		typedTo.accept(text);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (editing != null) {
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER || k == InputConstants.KEY_ESCAPE) {
				stopTyping();
			} else if (k == InputConstants.KEY_BACKSPACE) {
				int from = DemonBuddyText.left(typed, caret);
				if (selectAll) type("", 0);
				else type(typed.substring(0, from) + typed.substring(caret), from);
			} else if (k == InputConstants.KEY_DELETE) {
				if (selectAll) type("", 0);
				else type(typed.substring(0, caret) + typed.substring(DemonBuddyText.right(typed, caret)), caret);
			} else if (k == InputConstants.KEY_LEFT) {
				caret = selectAll ? 0 : DemonBuddyText.left(typed, caret);
				selectAll = false;
			} else if (k == InputConstants.KEY_RIGHT) {
				caret = selectAll ? typed.length() : DemonBuddyText.right(typed, caret);
				selectAll = false;
			} else if (k == InputConstants.KEY_HOME || k == InputConstants.KEY_END) {
				caret = k == InputConstants.KEY_HOME ? 0 : typed.length();
				selectAll = false;
			} else if (k == InputConstants.KEY_V && event.hasControlDownWithQuirk() && this.minecraft != null) {
				String paste = this.minecraft.keyboardHandler.getClipboard().replaceAll("[\\p{Cntrl}§]", "");
				insert(paste.substring(0, Math.max(0, Math.min(paste.length(), typedMax - (selectAll ? 0 : typed.length())))));
			} else if (k == InputConstants.KEY_A && event.hasControlDownWithQuirk()) {
				selectAll = true;
			}
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE && (picker != null || choice != null)) {
			picker = null;
			choice = null;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		stopTyping();
		DemonBuddies.changed();
		super.removed();
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
