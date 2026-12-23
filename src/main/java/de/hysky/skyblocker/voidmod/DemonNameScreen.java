package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * /demon → Settings → Customize name: your custom name in Demon's floating panels. The stage in the middle shows your
 * skin with your name over it - click a part of the name (symbol, level, rank, name) to edit it on the right. Looks on
 * the left, previews of chat and tab at the bottom. Nothing is used before Save; Undo goes back to the saved state.
 */
public class DemonNameScreen extends Screen {
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int W = 640;
	private static final int H = 400;
	private static final String[] PART_TITLES = {"Level", "Rank", "Name", "Symbol"};
	private static final String[][] EFFECTS = {{"NONE", "None"}, {"WAVE", "Wave"}, {"SHIMMER", "Shimmer"}, {"PULSE", "Pulse"}};

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;

	/** Working copy - only written to the settings on Save. */
	private List<DemonNameLook.Look> work;
	private int active;
	/** 0 level, 1 rank, 2 name, 3 symbol. */
	private int part = 2;
	private @Nullable DemonColorPicker picker;
	private String status = "";
	private int statusColor = Glass.TEXT_DIM;
	private boolean saving;
	/** The stage in screen pixels (the skin is drawn there after the window). */
	private int[] stage = new int[4];
	private int mouseX;
	private int mouseY;
	/** Speed slider: its track in canvas pixels, and whether it is being dragged. */
	private int speedX0;
	private int speedX1;
	private boolean draggingSpeed;
	/** The "Save your changes?" dialog is open. */
	private boolean askClose;
	/** Look being renamed (-1: none), what is typed, and whether the first key replaces the old name. */
	private int renaming = -1;
	private String renameText = "";
	private boolean renameSelectAll;
	/** Typing your own badge text. */
	private boolean badgeEditing;
	private String badgeText = "";

	public DemonNameScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Customize name"));
		this.parent = parent;
		loadSaved();
	}

	private void loadSaved() {
		work = new ArrayList<>();
		for (DemonNameLook.Look l : DemonNames.looks()) work.add(l.copy());
		active = Math.max(0, Math.min(work.size() - 1, VoidSettings.get().nameLook));
	}

	private DemonNameLook.Look look() {
		return work.get(active);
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
		mouseX = mx;
		mouseY = my;
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mx, my)) && this.minecraft != null) {
			failed = true;
			this.minecraft.execute(this::onClose);
			return;
		}
		// your skin on the stage, in screen pixels (after the window so it is on top of the stage background)
		// not while "Save your changes?" is open: the skin would be drawn over the dialog
		if (this.minecraft != null && this.minecraft.player != null && !askClose) {
			int size = Math.round(62 * canvas.scale);
			// the skin turns towards the mouse only a little, so it doesn't stare up while you click the name tag
			int cx = (stage[0] + stage[2]) / 2;
			int cy = (stage[1] + stage[3]) / 2;
			int lookX = cx + (mx - cx) / 3;
			int lookY = cy + (my - cy) / 6;
			InventoryScreen.extractEntityInInventoryFollowsMouse(g, stage[0], stage[1], stage[2], stage[3], size, 0.0625f, lookX, lookY, this.minecraft.player);
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		long now = System.currentTimeMillis();

		// title pill
		Component t1 = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
		String t2 = "Customize name";
		String free = "Free";
		int w1 = ui.width(t1);
		int tw = 8 + w1 + 6 + ui.width(t2) + 10 + ui.width(free) + 8 + 8;
		int tx = (W - tw) / 2;
		Glass.floating(g, tx, 4, tx + tw, 24, 1f);
		g.text(ui, t1, tx + 8, 10, Glass.accent(), true);
		g.text(ui, Component.literal(t2), tx + 8 + w1 + 6, 10, Glass.TEXT, true);
		int fx = tx + tw - ui.width(free) - 12;
		Glass.round(g, fx - 4, 7, fx + ui.width(free) + 4, 21, Glass.argb(0.25f, 0x97C459));
		g.text(ui, Component.literal(free), fx, 10, 0xFFC0DD97, false);
		// close button: its own small glass box
		boolean closeHover = DemonCanvas.over(mx, my, W - 26, 4, W - 6, 24);
		Glass.floating(g, W - 26, 4, W - 6, 24, 1f);
		if (closeHover) Glass.round(g, W - 25, 5, W - 7, 23, Glass.argb(0.18f, 0xF09595));
		g.centeredText(ui, Component.literal("✕"), W - 16, 10, closeHover ? 0xFFF09595 : Glass.TEXT);
		canvas.hit(W - 26, 4, W - 6, 24, this::onClose);

		looksPanel(g, mx, my, 6, 32, 146, 298, now);
		stagePanel(g, mx, my, 152, 32, 450, 298, now);
		editorPanel(g, mx, my, 456, 32, 634, 298, now);
		bottomPanels(g, mx, my, now);
		if (picker != null) picker.draw(g, ui, canvas, mx, my, 456 - DemonColorPicker.W - 4, 60);
		if (askClose) closeDialog(g, mx, my);
		canvas.end(g);
	}

	private void looksPanel(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1, long now) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		g.text(ui, Component.literal("Looks").withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 7, Glass.accent(), true);
		int y = y0 + 22;
		for (int i = 0; i < work.size(); i++) {
			final int index = i;
			DemonNameLook.Look l = work.get(i);
			boolean on = i == active;
			boolean hover = DemonCanvas.over(mx, my, x0 + 6, y, x1 - 6, y + 26);
			Glass.round(g, x0 + 6, y, x1 - 6, y + 26, on ? Glass.argb(0.28f, Glass.accentRgb()) : Glass.argb(hover ? 0.10f : 0.05f, 0xFFFFFF));
			if (on) Glass.rimColor(g, x0 + 6, y, x1 - 6, y + 26, 0.7f, Glass.accentRgb());
			// colour swatch of the name part
			int[] cols = DemonNameLook.colors(l.name);
			for (int k = 0; k < 16; k++) g.fill(x0 + 10 + k, y + 5, x0 + 11 + k, y + 21, 0xFF000000 | DemonNameLook.at(cols, k / 15f));
			if (renaming == i) {
				// typing a new name: a small field with a cursor (Enter keeps it, Esc goes back)
				Glass.round(g, x0 + 30, y + 2, x1 - 20, y + 13, Glass.argb(0.35f, 0x000000));
				Glass.rimColor(g, x0 + 30, y + 2, x1 - 20, y + 13, 0.8f, Glass.accentRgb());
				String shown = DemonCanvas.fit(ui, renameText, x1 - x0 - 56) + ((now / 500) % 2 == 0 ? "_" : "");
				g.text(ui, Component.literal(shown), x0 + 32, y + 4, Glass.TEXT, false);
			} else {
				g.text(ui, Component.literal(DemonCanvas.fit(ui, l.title, x1 - x0 - 58)), x0 + 32, y + 4, Glass.TEXT, false);
				if (on && hover) g.text(ui, Component.literal("✎"), x1 - 30, y + 4, Glass.TEXT_DIM, false);
			}
			g.text(this.font, DemonNameLook.paint(playerName(), l.name, now, Style.EMPTY), x0 + 32, y + 15, 0xFFFFFFFF, false);
			canvas.hit(x0 + 6, y, x1 - 6, y + 26, () -> {
				finishRename();
				active = index;
				picker = null;
			});
			// the name of the chosen look: click it to rename
			if (on && renaming != i) canvas.hit(x0 + 30, y + 2, x1 - 20, y + 13, () -> startRename(index));
			if (hover && work.size() > 1) {
				boolean xh = DemonCanvas.over(mx, my, x1 - 18, y + 2, x1 - 8, y + 12);
				g.text(ui, Component.literal("x"), x1 - 15, y + 3, xh ? 0xFFF09595 : Glass.TEXT_DIM, false);
				canvas.hit(x1 - 18, y + 2, x1 - 8, y + 12, () -> {
					work.remove(index);
					active = Math.max(0, Math.min(active, work.size() - 1));
				});
			}
			y += 30;
		}
		if (work.size() < 8) {
			boolean h = DemonCanvas.over(mx, my, x0 + 6, y, x1 - 6, y + 18);
			Glass.round(g, x0 + 6, y, x1 - 6, y + 18, Glass.argb(h ? 0.10f : 0.04f, 0xFFFFFF));
			g.text(ui, Component.literal("+ New look"), x0 + 12, y + 5, Glass.TEXT_DIM, false);
			canvas.hit(x0 + 6, y, x1 - 6, y + 18, () -> {
				DemonNameLook.Look copy = look().copy();
				copy.title = "Look " + (work.size() + 1);
				work.add(copy);
				active = work.size() - 1;
				startRename(active);
			});
			y += 24;
		}
		int half = (x1 - x0 - 16) / 2;
		canvas.button(g, ui, mx, my, x0 + 6, y1 - 22, half, 16, "Share code", false, () -> {
			if (this.minecraft == null) return;
			this.minecraft.keyboardHandler.setClipboard(DemonNameLook.shareCode(look()));
			say("Code copied - send it to a friend", 0xFF97C459);
		});
		canvas.button(g, ui, mx, my, x0 + 10 + half, y1 - 22, half, 16, "Paste code", false, () -> {
			if (this.minecraft == null) return;
			DemonNameLook.Look l = DemonNameLook.fromShareCode(this.minecraft.keyboardHandler.getClipboard());
			if (l == null) {
				say("No Demon look code in your clipboard", 0xFFF09595);
				return;
			}
			if (work.size() >= 8) work.remove(work.size() - 1);
			work.add(l);
			active = work.size() - 1;
			say("Look added: " + l.title, 0xFF97C459);
		});
	}

	private void stagePanel(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1, long now) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		// sky
		g.fillGradient(x0 + 5, y0 + 5, x1 - 5, y1 - 14, 0xFF4C77AD, 0xFF8DB7E4);
		g.fill(x0 + 5, y1 - 14, x1 - 5, y1 - 5, 0xFF5E8F3A);
		stage = new int[]{sx(x0 + 5), sy(y0 + 60), sx(x1 - 5), sy(y1 - 8)};
		String hint = this.minecraft != null && this.minecraft.player != null ? "Click a part of your name to edit it" : "Join a world to see your skin";
		g.centeredText(ui, Component.literal(hint), (x0 + x1) / 2, y1 - 24, 0xFFEEF0F5);

		// the name tag over the head: symbol, level, rank, name - each part can be clicked
		int[][] ranges = new int[4][2];
		Component tag = DemonNames.restyle(baseTag(), playerName(), look(), DemonNameLook.Where.HEAD, now, true, ranges);
		int width = this.font.width(tag);
		int nx = (x0 + x1) / 2 - width / 2;
		int ny = y0 + 46;
		g.fill(nx - 3, ny - 2, nx + width + 3, ny + 10, 0x40000000);
		g.text(this.font, tag, nx, ny, 0xFFFFFFFF, true);
		badgeLine(g, mx, my, (x0 + x1) / 2, ny - 15, now);
		for (int k = 0; k < 4; k++) {
			final int index = k;
			int[] r = ranges[k];
			if (k == 3 && r[0] < 0) {
				// no symbol yet: a small "+" in front of the tag to add one
				boolean h = DemonCanvas.over(mx, my, nx - 16, ny - 2, nx - 5, ny + 10);
				g.text(ui, Component.literal("+"), nx - 13, ny + 1, h || part == 3 ? Glass.accent() : Glass.TEXT_DIM, false);
				canvas.hit(nx - 16, ny - 2, nx - 5, ny + 10, () -> select(index));
				if (part == 3 && !badgeEditing) Glass.rimColor(g, nx - 17, ny - 4, nx - 4, ny + 12, 1f, Glass.accentRgb());
				continue;
			}
			if (r[0] < 0) continue;
			int a = nx + widthTo(tag, r[0]);
			int b = nx + widthTo(tag, r[1]);
			boolean h = DemonCanvas.over(mx, my, a - 1, ny - 3, b + 1, ny + 11);
			boolean chosen = part == k && !badgeEditing;
			if (h || chosen) Glass.rimColor(g, a - 2, ny - 4, b + 2, ny + 12, chosen ? 1f : 0.45f, Glass.accentRgb());
			if (chosen) {
				int lw = ui.width("editing") + 8;
				int lx = (a + b) / 2 - lw / 2;
				Glass.round(g, lx, ny + 13, lx + lw, ny + 25, Glass.argb(0.75f, Glass.accentRgb()));
				g.text(ui, Component.literal("editing"), lx + 4, ny + 15, Glass.TEXT, false);
			}
			canvas.hit(a - 1, ny - 3, b + 1, ny + 11, () -> select(index));
		}
	}

	private void startRename(int index) {
		finishRename();
		renaming = index;
		textInput(true);
		say("Type the name - Enter keeps it, Esc goes back", 0xFFCECBF6);
		renameText = work.get(index).title;
		renameSelectAll = true;
	}

	/** Keeps the typed name (an empty one keeps the old name). */
	private void finishRename() {
		if (renaming >= 0 && renaming < work.size()) {
			String t = renameText.strip();
			if (!t.isEmpty()) work.get(renaming).title = t;
		}
		renaming = -1;
		textInput(badgeEditing);
	}

	private void setSpeed(int x) {
		if (part == 3 || speedX1 <= speedX0) return;
		float t = Math.max(0f, Math.min(1f, (x - speedX0) / (float) (speedX1 - speedX0)));
		look().part(part).speed = 1 + Math.round(t * 4);
	}

	/**
	 * Your badge over the name tag (only if Grundsteuer gave you one): click it to type your own text, Enter sends it to
	 * the Demon server (which checks it), empty + Enter = the badge's normal text again.
	 */
	private void badgeLine(GuiGraphicsExtractor g, int mx, int my, int cx, int y, long now) {
		if (this.minecraft == null || this.minecraft.player == null) return;
		java.util.UUID me = this.minecraft.player.getUUID();
		if (DemonBadges.normalText(me) == null) return;
		Component line = badgeEditing ? DemonBadges.preview(me, badgeText) : DemonBadges.line(me);
		if (line == null) return;
		int w = this.font.width(line);
		int bx = cx - w / 2;
		boolean hover = DemonCanvas.over(mx, my, bx - 3, y - 2, bx + w + 3, y + 10);
		g.fill(bx - 3, y - 2, bx + w + 3, y + 10, 0x40000000);
		g.text(this.font, line, bx, y, 0xFFFFFFFF, true);
		if (badgeEditing) {
			Glass.rimColor(g, bx - 4, y - 3, bx + w + 4, y + 11, 1f, Glass.accentRgb());
			// make it obvious: the text only goes out with Enter
			String hint = "Enter = send  ·  Esc = cancel";
			int hw = ui.width(hint) + 10;
			Glass.round(g, cx - hw / 2, y - 16, cx + hw / 2, y - 5, Glass.argb(0.80f, Glass.accentRgb()));
			g.text(ui, Component.literal(hint), cx - hw / 2 + 5, y - 14, Glass.TEXT, false);
			if ((now / 500) % 2 == 0) g.fill(bx + w + 1, y, bx + w + 2, y + 8, 0xFFFFFFFF);
		} else {
			if (hover) Glass.rimColor(g, bx - 4, y - 3, bx + w + 4, y + 11, 0.5f, Glass.accentRgb());
			if (hover) g.text(ui, Component.literal("✎ your badge text"), bx + w + 8, y + 1, Glass.TEXT, true);
			canvas.hit(bx - 4, y - 3, bx + w + 4, y + 11, () -> {
				finishRename();
				badgeEditing = true;
				textInput(true);
				// start with what is shown now (your own text or the badge's normal one), so it can be edited letter by letter
				String own = DemonNames.badgeTextOf(me);
				badgeText = own != null ? own : normalWithoutSymbol(me);
				say("Type your badge text (max 20), Enter to send, empty = normal", Glass.TEXT_DIM);
			});
		}
	}

	/**
	 * Since 26.x (SDL) the game only sends typed letters while a text field has the focus: switched on while a look's
	 * name or the badge text is being typed, off again afterwards.
	 */
	private void textInput(boolean on) {
		if (this.minecraft != null) this.minecraft.onTextInputFocusChange(this, on);
	}

	/** "◆ Demon Owner" -> "Demon Owner". */
	private static String normalWithoutSymbol(java.util.UUID me) {
		String n = DemonBadges.normalText(me);
		if (n == null) return "";
		int space = n.indexOf(' ');
		return space > 0 ? n.substring(space + 1) : n;
	}

	private void sendBadgeText() {
		badgeEditing = false;
		textInput(false);
		// unchanged normal text = no own text
		if (this.minecraft != null && this.minecraft.player != null && badgeText.strip().equals(normalWithoutSymbol(this.minecraft.player.getUUID()))) badgeText = "";
		say("Sending badge text ...", Glass.TEXT_DIM);
		DemonNames.uploadBadgeText(badgeText, error -> {
			if (error == null) say(badgeText.isBlank() ? "Badge text back to normal" : "Badge text saved - Demon players see it soon", 0xFF97C459);
			else say(error, 0xFFF09595);
		});
	}

	private void select(int k) {
		part = k;
		picker = null;
	}

	/** Width of the first {@code chars} letters of a component, each with its own style. */
	private int widthTo(Component c, int chars) {
		int[] w = {0};
		int[] n = {0};
		c.visit((style, s) -> {
			for (int i = 0; i < s.length() && n[0] < chars; i++, n[0]++) w[0] += this.font.width(Component.literal(s.substring(i, i + 1)).withStyle(style));
			return n[0] >= chars ? Optional.of(Boolean.TRUE) : Optional.empty();
		}, Style.EMPTY);
		return w[0];
	}

	private void editorPanel(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1, long now) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		g.text(ui, Component.literal(PART_TITLES[part]).withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 7, Glass.accent(), true);
		if (part == 3) {
			symbols(g, mx, my, x0, y0 + 24, x1);
			return;
		}
		DemonNameLook.Part p = look().part(part);
		int y = y0 + 22;
		g.text(ui, Component.literal(p.colors.isEmpty() ? "Colours - none: Hypixel's colour" : "Colours"), x0 + 8, y, Glass.TEXT_DIM, false);
		y += 11;
		for (int i = 0; i < p.colors.size(); i++) {
			final int index = i;
			Integer c = VoidNameStyle.color(p.colors.get(i));
			int rgb = c == null ? 0xFFFFFF : c;
			Glass.round(g, x0 + 6, y, x1 - 6, y + 16, Glass.argb(0.05f, 0xFFFFFF));
			g.fill(x0 + 10, y + 3, x0 + 20, y + 13, 0xFF000000 | rgb);
			Glass.rim(g, x0 + 9, y + 2, x0 + 21, y + 14, 0.5f);
			g.text(ui, Component.literal(p.colors.get(i)), x0 + 26, y + 4, Glass.TEXT, false);
			canvas.hit(x0 + 6, y, x1 - 22, y + 16, () -> picker = new DemonColorPicker(rgb, nc -> p.colors.set(index, String.format(Locale.ROOT, "#%06X", nc & 0xFFFFFF)), () -> picker = null));
			boolean xh = DemonCanvas.over(mx, my, x1 - 20, y, x1 - 6, y + 16);
			g.text(ui, Component.literal("x"), x1 - 15, y + 4, xh ? 0xFFF09595 : Glass.TEXT_DIM, false);
			canvas.hit(x1 - 20, y, x1 - 6, y + 16, () -> {
				p.colors.remove(index);
				picker = null;
			});
			y += 18;
		}
		if (p.colors.size() < 5) {
			boolean h = DemonCanvas.over(mx, my, x0 + 6, y, x1 - 6, y + 14);
			Glass.round(g, x0 + 6, y, x1 - 6, y + 14, Glass.argb(h ? 0.10f : 0.03f, 0xFFFFFF));
			g.text(ui, Component.literal("+ add colour"), x0 + 12, y + 3, Glass.TEXT_DIM, false);
			canvas.hit(x0 + 6, y, x1 - 6, y + 14, () -> p.colors.add(p.colors.isEmpty() ? "#FF6AD5" : p.colors.get(p.colors.size() - 1)));
			y += 18;
		}
		y += 2;
		g.text(ui, Component.literal("Effect"), x0 + 8, y, Glass.TEXT_DIM, false);
		y += 11;
		int tw = (x1 - x0 - 16) / 2;
		for (int i = 0; i < EFFECTS.length; i++) {
			String[] e = EFFECTS[i];
			int ex = x0 + 6 + (i % 2) * (tw + 4);
			int ey = y + (i / 2) * 18;
			boolean on = e[0].equals(p.effect);
			boolean h = DemonCanvas.over(mx, my, ex, ey, ex + tw, ey + 16);
			Glass.round(g, ex, ey, ex + tw, ey + 16, on ? Glass.argb(0.30f, Glass.accentRgb()) : Glass.argb(h ? 0.10f : 0.05f, 0xFFFFFF));
			if (on) Glass.rimColor(g, ex, ey, ex + tw, ey + 16, 0.7f, Glass.accentRgb());
			g.text(ui, Component.literal(e[1]), ex + 5, ey + 4, on ? Glass.TEXT : Glass.TEXT_DIM, false);
			// the effect live on a short word
			DemonNameLook.Part sample = p.copy();
			sample.effect = e[0];
			// not bold and not underlined etc.: the sample word must fit next to "Shimmer"
			sample.bold = false;
			sample.italic = false;
			sample.underline = false;
			sample.strike = false;
			sample.box = DemonNameBox.NONE;
			sample.small = false;
			if (sample.colors.isEmpty()) sample.colors = new ArrayList<>(List.of("#FF6AD5", "#9B6BFF"));
			Component word = DemonNameLook.paint("Demon", sample, now, Style.EMPTY);
			g.text(this.font, word, ex + tw - this.font.width(word) - 5, ey + 4, 0xFFFFFFFF, false);
			canvas.hit(ex, ey, ex + tw, ey + 16, () -> p.effect = e[0]);
		}
		y += 38;
		g.text(ui, Component.literal("Speed"), x0 + 8, y + 2, Glass.TEXT_DIM, false);
		int sx0 = x0 + 50;
		int sx1 = x1 - 16;
		g.fill(sx0, y + 5, sx1, y + 7, Glass.argb(0.18f, 0xFFFFFF));
		int knob = sx0 + (sx1 - sx0) * (p.speed - 1) / 4;
		g.fill(sx0, y + 5, knob, y + 7, Glass.accent());
		Glass.round(g, knob - 4, y + 2, knob + 4, y + 10, 0xFFF0F0F5);
		for (int s = 1; s <= 5; s++) {
			int px = sx0 + (sx1 - sx0) * (s - 1) / 4;
			g.fill(px, y + 9, px + 1, y + 12, Glass.argb(0.35f, 0xFFFFFF));
		}
		g.text(ui, Component.literal(String.valueOf(p.speed)), sx1 + 3, y + 2, Glass.TEXT_DIM, false);
		speedX0 = sx0;
		speedX1 = sx1;
		// the whole track can be clicked and dragged, both ways
		canvas.hit(sx0 - 6, y - 2, sx1 + 6, y + 14, () -> {
			draggingSpeed = true;
			setSpeed(canvas.x(this.mouseX));
		});
		y += 18;
		boxRow(g, mx, my, x0, x1, y, p, now);
		y += 20;
		g.text(ui, Component.literal("Style"), x0 + 8, y + 4, Glass.TEXT_DIM, false);
		String[] st = {"B", "I", "U", "S"};
		boolean[] on = {p.bold, p.italic, p.underline, p.strike};
		for (int i = 0; i < 4; i++) {
			final int index = i;
			int bx = x0 + 50 + i * 22;
			boolean h = DemonCanvas.over(mx, my, bx, y, bx + 18, y + 16);
			Glass.round(g, bx, y, bx + 18, y + 16, on[i] ? Glass.argb(0.34f, Glass.accentRgb()) : Glass.argb(h ? 0.12f : 0.06f, 0xFFFFFF));
			MutableComponent label = Component.literal(st[i]);
			if (i == 0) label.withStyle(ChatFormatting.BOLD);
			if (i == 1) label.withStyle(ChatFormatting.ITALIC);
			if (i == 2) label.withStyle(ChatFormatting.UNDERLINE);
			if (i == 3) label.withStyle(ChatFormatting.STRIKETHROUGH);
			g.text(this.font, label, bx + 6, y + 4, on[i] ? Glass.TEXT : Glass.TEXT_DIM, false);
			canvas.hit(bx, y, bx + 18, y + 16, () -> {
				if (index == 0) p.bold = !p.bold;
				if (index == 1) p.italic = !p.italic;
				if (index == 2) p.underline = !p.underline;
				if (index == 3) p.strike = !p.strike;
			});
		}
		// small capitals
		int cx = x0 + 50 + 4 * 22;
		boolean capsHover = DemonCanvas.over(mx, my, cx, y, x1 - 8, y + 16);
		Glass.round(g, cx, y, x1 - 8, y + 16, p.small ? Glass.argb(0.34f, Glass.accentRgb()) : Glass.argb(capsHover ? 0.12f : 0.06f, 0xFFFFFF));
		g.centeredText(this.font, Component.literal("Caps").withStyle(DemonNameBox.small(Style.EMPTY)), (cx + x1 - 8) / 2, y + 4, p.small ? Glass.TEXT : Glass.TEXT_DIM);
		canvas.hit(cx, y, x1 - 8, y + 16, () -> {
			p.small = !p.small;
			needsColour(p);
		});
		y += 22;
		canvas.button(g, ui, mx, my, x0 + 6, Math.min(y, y1 - 22), x1 - x0 - 12, 16, "Use for all parts", false, () -> {
			for (int k = 0; k < 3; k++) {
				if (k == part) continue;
				DemonNameLook.Part o = look().part(k);
				DemonNameLook.Part c = p.copy();
				c.head = o.head;
				c.tab = o.tab;
				c.chat = o.chat;
				if (k == 0) look().level = c;
				if (k == 1) look().rank = c;
				if (k == 2) look().name = c;
			}
			say("All parts use these colours now", 0xFF97C459);
		});
	}

	/** The boxes a part can sit on: a small sample of each, its name on the left while the mouse is over it. */
	private void boxRow(GuiGraphicsExtractor g, int mx, int my, int x0, int x1, int y, DemonNameLook.Part p, long now) {
		String label = "Box";
		int n = DemonNameBox.BOXES.size();
		int w = (x1 - 8 - (x0 + 50) + 3) / n;
		for (int i = 0; i < n; i++) {
			String box = DemonNameBox.BOXES.get(i);
			int bx = x0 + 50 + i * w;
			boolean on = box.equals(p.box);
			boolean h = DemonCanvas.over(mx, my, bx, y, bx + w - 3, y + 16);
			Glass.round(g, bx, y, bx + w - 3, y + 16, on ? Glass.argb(0.34f, Glass.accentRgb()) : Glass.argb(h ? 0.12f : 0.06f, 0xFFFFFF));
			if (on) Glass.rimColor(g, bx, y, bx + w - 3, y + 16, 0.7f, Glass.accentRgb());
			DemonNameLook.Part sample = new DemonNameLook.Part();
			sample.colors = p.colors.isEmpty() ? new ArrayList<>(List.of("#FF6AD5", "#9B6BFF")) : p.colors;
			sample.gradient = p.gradient;
			sample.box = box;
			g.centeredText(this.font, DemonNameLook.paint("A", sample, now, Style.EMPTY), bx + (w - 3) / 2, y + 4, 0xFFFFFFFF);
			if (h) label = box.charAt(0) + box.substring(1).toLowerCase(Locale.ROOT);
			canvas.hit(bx, y, bx + w - 3, y + 16, () -> {
				p.box = box;
				if (DemonNameBox.boxed(p)) needsColour(p);
			});
		}
		g.text(ui, Component.literal(label), x0 + 8, y + 4, Glass.TEXT_DIM, false);
	}

	/** A box or small capitals only show on a part Demon colours: a part without colours gets a first one. */
	private static void needsColour(DemonNameLook.Part p) {
		if (p.colors.isEmpty()) p.colors.add("#FF6AD5");
	}

	private void symbols(GuiGraphicsExtractor g, int mx, int my, int x0, int y, int x1) {
		g.text(ui, Component.literal("In front of your name"), x0 + 8, y, Glass.TEXT_DIM, false);
		y += 12;
		int cols = 5;
		int cw = (x1 - x0 - 12) / cols;
		for (int i = 0; i < DemonNameLook.SYMBOLS.size(); i++) {
			String sym = DemonNameLook.SYMBOLS.get(i);
			int bx = x0 + 6 + (i % cols) * cw;
			int by = y + (i / cols) * 24;
			boolean on = sym.equals(look().symbol);
			boolean h = DemonCanvas.over(mx, my, bx, by, bx + cw - 4, by + 20);
			Glass.round(g, bx, by, bx + cw - 4, by + 20, on ? Glass.argb(0.32f, Glass.accentRgb()) : Glass.argb(h ? 0.12f : 0.05f, 0xFFFFFF));
			String label = sym.isEmpty() ? "none" : sym;
			Font f = sym.isEmpty() ? ui : this.font;
			int col = sym.isEmpty() ? Glass.TEXT_DIM : 0xFF000000 | DemonNameLook.colors(look().name)[0];
			g.centeredText(f, Component.literal(label), bx + (cw - 4) / 2, by + 6, col);
			canvas.hit(bx, by, bx + cw - 4, by + 20, () -> look().symbol = sym);
		}
		g.text(ui, Component.literal("Uses the first colour of your name"), x0 + 8, y + 4 * 24 + 6, Glass.TEXT_DIM, false);
	}

	private void bottomPanels(GuiGraphicsExtractor g, int mx, int my, long now) {
		int y0 = 304;
		int y1 = 396;
		// chat
		Glass.floating(g, 6, y0, 300, y1, 1f);
		g.text(ui, Component.literal("Chat"), 14, y0 + 7, Glass.TEXT_DIM, false);
		Component line = DemonNames.restyle(baseChat(), playerName(), look(), DemonNameLook.Where.CHAT, 0, true);
		g.fill(10, y0 + 22, 296, y0 + 36, 0x55000000);
		g.text(this.font, cut(line, 280), 14, y0 + 25, 0xFFFFFFFF, true);
		int hy = y0 + 44;
		for (String l : DemonCanvas.wrap(ui, "Chat stays still - effects move in the tab list and over heads", 280)) {
			g.text(ui, Component.literal(l), 14, hy, Glass.TEXT_DIM, false);
			hy += 10;
		}
		// tab
		Glass.floating(g, 306, y0, 454, y1, 1f);
		g.text(ui, Component.literal("Tab list"), 314, y0 + 7, Glass.TEXT_DIM, false);
		Component tab = DemonNames.restyle(baseTag(), playerName(), look(), DemonNameLook.Where.TAB, now, true);
		g.fill(310, y0 + 22, 450, y0 + 36, 0x55000000);
		g.text(this.font, cut(tab, 136), 314, y0 + 25, 0xFFFFFFFF, true);
		// show this part in + save
		Glass.floating(g, 460, y0, 634, y1, 1f);
		int p = part == 3 ? 2 : part;
		DemonNameLook.Part pt = look().part(p);
		g.text(ui, Component.literal(part == 3 ? "Show symbol + name in" : "Show this part in"), 468, y0 + 7, Glass.TEXT_DIM, false);
		String[] where = {"Head", "Tab", "Chat"};
		boolean[] on = {pt.head, pt.tab, pt.chat};
		int x = 468;
		for (int i = 0; i < 3; i++) {
			final int index = i;
			String label = (on[i] ? "✓ " : "") + where[i];
			int w = this.font.width(label) + 10;
			boolean h = DemonCanvas.over(mx, my, x, y0 + 20, x + w, y0 + 36);
			Glass.round(g, x, y0 + 20, x + w, y0 + 36, on[i] ? Glass.argb(0.32f, Glass.accentRgb()) : Glass.argb(h ? 0.12f : 0.05f, 0xFFFFFF));
			g.text(this.font, Component.literal(label), x + 5, y0 + 24, on[i] ? Glass.TEXT : Glass.TEXT_DIM, false);
			canvas.hit(x, y0 + 20, x + w, y0 + 36, () -> {
				if (index == 0) pt.head = !pt.head;
				if (index == 1) pt.tab = !pt.tab;
				if (index == 2) pt.chat = !pt.chat;
			});
			x += w + 4;
		}
		// the status in up to two lines (long messages are not cut off)
		int sy = y0 + 42;
		List<String> lines = DemonCanvas.wrap(ui, status, 158);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			String l = i == 1 && lines.size() > 2 ? DemonCanvas.fit(ui, lines.get(1) + " " + lines.get(2), 158) : lines.get(i);
			g.text(ui, Component.literal(l), 468, sy, statusColor, false);
			sy += 10;
		}
		canvas.button(g, ui, mx, my, 520, y1 - 24, 50, 16, "Undo", false, () -> {
			loadSaved();
			picker = null;
			say("Back to your saved look", Glass.TEXT_DIM);
		});
		canvas.button(g, ui, mx, my, 576, y1 - 24, 50, 16, saving ? "..." : "Save", true, this::save);
	}

	/** A line cut to a width with "..." - every letter keeps its own colour (the preview stays coloured when it is long). */
	private Component cut(Component line, int width) {
		if (this.font.width(line) <= width) return line;
		List<Style> styles = new ArrayList<>();
		String s = DemonNames.flatten(line, styles);
		int room = width - this.font.width("...");
		MutableComponent out = Component.empty();
		int w = 0;
		for (int i = 0; i < s.length(); i++) {
			Component ch = Component.literal(s.substring(i, i + 1)).withStyle(styles.get(i));
			w += this.font.width(ch);
			if (w > room) break;
			out.append(ch);
		}
		return out.append(Component.literal("...").withStyle(ChatFormatting.GRAY));
	}

	private void save() {
		if (saving) return;
		finishRename();
		VoidSettings.Data d = VoidSettings.get();
		List<DemonNameLook.Look> clean = new ArrayList<>();
		for (DemonNameLook.Look l : work) {
			DemonNameLook.Look c = DemonNameLook.clean(l.copy());
			if (c != null) clean.add(c);
		}
		if (clean.isEmpty()) return;
		d.nameLooks = clean;
		d.nameLook = Math.max(0, Math.min(clean.size() - 1, active));
		VoidSettings.save();
		// go on editing exactly what was saved (so "unsaved changes" is only asked when there are some)
		loadSaved();
		picker = null;
		VoidNameStyle.invalidate();
		DemonNames.refresh();
		saving = true;
		say("Saving ...", Glass.TEXT_DIM);
		DemonNames.upload(error -> {
			saving = false;
			if (error == null) say("Saved - other Demon players see it within a few minutes", 0xFF97C459);
			else say("Saved for you. " + error, 0xFFFAC775);
		});
	}

	private void say(String text, int color) {
		status = text;
		statusColor = color;
	}

	// ---- your name tag as Hypixel shows it (the base the look is painted on) ----

	private String playerName() {
		return this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.getGameProfile().name()
				: this.minecraft != null ? this.minecraft.getUser().getName() : "Player";
	}

	/** "[545] [MVP+] Name" with Hypixel's colours: level from the tab list, rank from your name tag. */
	private Component baseTag() {
		VoidSettings.Data d = VoidSettings.get();
		Component shown = this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.getDisplayName() : null;
		String name = playerName();
		String plain = "";
		int at = -1;
		MutableComponent prefix = Component.empty();
		MutableComponent nameText = Component.empty();
		if (shown != null) {
			// Hypixel's name tag (its "§" codes turned into colours) up to the end of your name; what other mods put behind it stays out
			List<Style> styles = new ArrayList<>();
			plain = DemonNames.flatten(shown, styles);
			at = plain.indexOf(name);
			for (int i = 0; at >= 0 && i < at + name.length(); i++) {
				(i < at ? prefix : nameText).append(Component.literal(plain.substring(i, i + 1)).withStyle(styles.get(i)));
			}
		}
		if (at < 0) nameText.append(Component.literal(name).withStyle(ChatFormatting.AQUA));
		String before = at > 0 ? plain.substring(0, at) : "";
		MutableComponent out = Component.empty();
		// level: from the name tag when Hypixel shows it there, otherwise the last one seen in the tab list - never twice
		if (!java.util.regex.Pattern.compile("\\[\\d{1,3}\\]").matcher(before).find() && d.lastLevel > 0) {
			out.append(Component.literal("[").withColor(d.lastBracketColor));
			out.append(Component.literal(String.valueOf(d.lastLevel)).withColor(VoidTitle.levelColor(d.lastLevel)));
			out.append(Component.literal("] ").withColor(d.lastBracketColor));
		}
		out.append(prefix);
		// rank: SkyBlock's name tag has none, so the one from your last own chat line ("[MVP+]")
		Component rank = DemonNames.myRank();
		if (rank != null && !java.util.regex.Pattern.compile("\\[[A-Z]{2,10}\\+{0,3}\\]").matcher(before).find()) {
			if (!out.getString().isEmpty() && !out.getString().endsWith(" ")) out.append(Component.literal(" "));
			out.append(rank).append(Component.literal(" "));
		}
		return out.append(nameText);
	}

	private Component baseChat() {
		return Component.empty().append(baseTag()).append(Component.literal(": anyone up for Sven?").withStyle(ChatFormatting.WHITE));
	}

	private int sx(int x) {
		return Math.round(canvas.ox + x * canvas.scale);
	}

	private int sy(int y) {
		return Math.round(canvas.oy + y * canvas.scale);
	}

	// ---- input -------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		if (picker != null && picker.contains(mx, my) && picker.mouse(mx, my, true)) return true;
		if (picker != null && !picker.contains(mx, my)) picker = null;
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		// a click anywhere keeps the name being typed (the badge text only goes out with Enter)
		finishRename();
		badgeEditing = false;
		textInput(false);
		return canvas.click(event.x(), event.y()) || super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (picker != null && picker.mouse(canvas.x(event.x()), canvas.y(event.y()), false)) return true;
		if (draggingSpeed) {
			setSpeed(canvas.x(event.x()));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (picker != null) picker.release();
		draggingSpeed = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (badgeEditing) {
			String c = event.codepointAsString();
			if (c.length() == 1 && DemonBadges.allowed(c.charAt(0)) && badgeText.length() < 20) badgeText += c;
			return true;
		}
		if (renaming < 0) return super.charTyped(event);
		String c = event.codepointAsString();
		if (c.isEmpty() || Character.isISOControl(c.codePointAt(0)) || c.equals("\u00a7")) return true;
		if (renameSelectAll) {
			renameText = "";
			renameSelectAll = false;
		}
		if (renameText.length() < 24) renameText += c;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (askClose) {
			if (event.key() == GLFW_ESCAPE) askClose = false;
			return true;
		}
		if (badgeEditing) {
			int k = event.key();
			if (k == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || k == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
				sendBadgeText();
			} else if (k == GLFW_ESCAPE) {
				badgeEditing = false;
				textInput(false);
				say("", Glass.TEXT_DIM);
			} else if (k == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE && !badgeText.isEmpty()) {
				badgeText = badgeText.substring(0, badgeText.length() - 1);
			}
			return true;
		}
		if (renaming >= 0) {
			int k = event.key();
			if (k == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || k == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
				finishRename();
			} else if (k == GLFW_ESCAPE) {
				renaming = -1;
				textInput(false);
			} else if (k == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE) {
				if (renameSelectAll) renameText = "";
				else if (!renameText.isEmpty()) renameText = renameText.substring(0, renameText.length() - 1);
				renameSelectAll = false;
			}
			return true;
		}
		if (event.key() == GLFW_ESCAPE && picker != null) {
			picker = null;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		textInput(false);
		super.removed();
	}

	@Override
	public void onClose() {
		// Esc or ✕ with changes that are not saved: ask first
		if (!askClose && changed()) {
			askClose = true;
			finishRename();
			badgeEditing = false;
			textInput(false);
			return;
		}
		close();
	}

	private void close() {
		askClose = false;
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	/** Whether the looks in the menu differ from the saved ones. */
	private boolean changed() {
		com.google.gson.Gson gson = new com.google.gson.Gson();
		return !gson.toJson(work).equals(gson.toJson(DemonNames.looks()))
				|| active != Math.max(0, Math.min(DemonNames.looks().size() - 1, VoidSettings.get().nameLook));
	}

	/** "Save your changes?" over the whole menu: Save, Don't save, Cancel. */
	private void closeDialog(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(0, 0, W, H, 0x88000000);
		// everything behind the dialog: no clicks
		canvas.hit(0, 0, W, H, () -> { });
		int dw = 250;
		int dh = 78;
		int x0 = (W - dw) / 2;
		int y0 = (H - dh) / 2;
		Glass.floating(g, x0, y0, x0 + dw, y0 + dh, 1f);
		g.text(ui, Component.literal("Save your changes?").withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 10, Glass.accent(), true);
		g.text(ui, Component.literal("You changed your look but didn't save it."), x0 + 12, y0 + 26, Glass.TEXT_DIM, false);
		int bw = 70;
		int by = y0 + dh - 26;
		canvas.button(g, ui, mx, my, x0 + dw - 12 - bw, by, bw, 16, "Save", true, () -> {
			save();
			close();
		});
		canvas.button(g, ui, mx, my, x0 + dw - 12 - bw * 2 - 6, by, bw, 16, "Don't save", false, this::close);
		canvas.button(g, ui, mx, my, x0 + 12, by, 56, 16, "Cancel", false, () -> askClose = false);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
