package de.hysky.skyblocker.voidmod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * /demon → Settings → Cosmetics → Open cosmetics: all auras on the left, your skin wearing the chosen one in the middle
 * (drag to turn), colour, amount, speed and size on the right. Nothing is used before Save.
 */
public class DemonAuraScreen extends Screen {
	private static final int GLFW_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
	private static final int W = 640;
	private static final int H = 400;
	private static final Map<String, Item> ICONS = Map.of("KOI", Items.TROPICAL_FISH, "SHARK", Items.PRISMARINE_SHARD, "SHADOW", Items.COAL,
			"RAVENS", Items.FEATHER, "HALO", Items.NETHER_STAR, "SAKURA", Items.CHERRY_SAPLING, "HUNTRESS", Items.BOW, "GEODE", Items.AMETHYST_SHARD,
			"GROVE", Items.OAK_SAPLING, "HELLGATE", Items.WITHER_SKELETON_SKULL);
	private static final String[] SLIDERS = {"Amount", "Speed", "Size"};
	private static final int[][] RANGES = {{50, 150}, {30, 200}, {80, 125}};

	private final @Nullable Screen parent;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private Font ui = net.minecraft.client.Minecraft.getInstance().font;
	private boolean failed;

	/** Working copy - only written to the settings on Save. */
	private String aura = DemonAuras.NONE;
	private final Map<String, Integer> colors = new HashMap<>();
	private final int[] values = new int[3];

	private @Nullable DemonColorPicker picker;
	private String status = "";
	private int statusColor = Glass.TEXT_DIM;
	private boolean saving;
	private boolean askClose;
	/** The figure: how far it is turned (degrees), where a button wants it to turn, walking. */
	private float turn = 24;
	private float turnTo = Float.NaN;
	private boolean turning;
	private boolean walk;
	private int dragging = -1;
	private final int[] stage = new int[4];

	public DemonAuraScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Cosmetics"));
		this.parent = parent;
		loadSaved();
	}

	private void loadSaved() {
		VoidSettings.Data d = VoidSettings.get();
		aura = DemonAuraMotion.byId(String.valueOf(d.aura)) == null ? DemonAuras.NONE : d.aura;
		colors.clear();
		for (DemonAuraMotion.Aura a : DemonAuraMotion.AURAS) colors.put(a.id(), DemonAuras.colorOf(a));
		values[0] = clamp(0, d.auraAmount);
		values[1] = clamp(1, d.auraSpeed);
		values[2] = clamp(2, d.auraSize);
	}

	private static int clamp(int slider, int v) {
		return Math.max(RANGES[slider][0], Math.min(RANGES[slider][1], v));
	}

	private boolean changed() {
		VoidSettings.Data d = VoidSettings.get();
		if (!aura.equals(d.aura) || values[0] != d.auraAmount || values[1] != d.auraSpeed || values[2] != d.auraSize) return true;
		for (DemonAuraMotion.Aura a : DemonAuraMotion.AURAS) if (colors.get(a.id()) != DemonAuras.colorOf(a)) return true;
		return false;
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
		if (!canvas.safe(g, () -> draw(g, canvas.x(mx), canvas.y(my))) && this.minecraft != null) {
			failed = true;
			this.minecraft.execute(this::close);
			return;
		}
		// the figure comes after the window (it is drawn in screen pixels), but not over the dialog or the colour picker
		if (!askClose) figure(g);
	}

	/** Your skin with the chosen aura, seen a little from above. */
	private void figure(GuiGraphicsExtractor g) {
		if (this.minecraft == null || this.minecraft.player == null) return;
		if (!Float.isNaN(turnTo)) {
			float way = net.minecraft.util.Mth.wrapDegrees(turnTo - turn);
			turn += way * 0.2f;
			if (Math.abs(way) < 0.5f) turnTo = Float.NaN;
		}
		EntityRenderState state = this.minecraft.getEntityRenderDispatcher().getRenderer(this.minecraft.player).createRenderState(this.minecraft.player, 1.0f);
		state.shadowPieces.clear();
		state.outlineColor = 0;
		state.nameTag = null;
		state.isInvisible = false;
		state.lightCoords = 0xF000F0;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0f + turn;
			living.yRot = 0;
			living.xRot = 0;
			living.scale = 1.0f;
			living.pose = net.minecraft.world.entity.Pose.STANDING;
			living.walkAnimationSpeed = walk ? 0.8f : 0;
			living.walkAnimationPos = walk ? System.currentTimeMillis() % 3_600_000L / 1000f * 9f : 0;
		}
		DemonAuraMotion.Aura a = DemonAuraMotion.byId(aura);
		((DemonBadges.Holder) state).demon$setAuraPreview(a == null ? null : new DemonAuras.Look(aura, colors.get(aura), values[0], values[1], values[2]));
		Quaternionf tilt = new Quaternionf().rotateX(-0.2f);
		g.entity(state, 78 * canvas.scale, new Vector3f(0, 1.2f, 0), new Quaternionf().rotateZ((float) Math.PI).mul(tilt), tilt, stage[0], stage[1], stage[2], stage[3]);
	}

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		canvas.begin(g);
		// title pill
		Component t1 = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
		String t2 = "Cosmetics";
		String free = "Free";
		int w1 = ui.width(t1);
		int tw = 8 + w1 + 6 + ui.width(t2) + 10 + ui.width(free) + 16;
		int tx = (W - tw) / 2;
		Glass.floating(g, tx, 4, tx + tw, 24, 1f);
		g.text(ui, t1, tx + 8, 10, Glass.accent(), true);
		g.text(ui, Component.literal(t2), tx + 14 + w1, 10, Glass.TEXT, true);
		int fx = tx + tw - ui.width(free) - 12;
		Glass.round(g, fx - 4, 7, fx + ui.width(free) + 4, 21, Glass.argb(0.25f, 0x97C459));
		g.text(ui, Component.literal(free), fx, 10, 0xFFC0DD97, false);
		boolean closeHover = DemonCanvas.over(mx, my, W - 26, 4, W - 6, 24);
		Glass.floating(g, W - 26, 4, W - 6, 24, 1f);
		if (closeHover) Glass.round(g, W - 25, 5, W - 7, 23, Glass.argb(0.18f, 0xF09595));
		g.centeredText(ui, Component.literal("✕"), W - 16, 10, closeHover ? 0xFFF09595 : Glass.TEXT);
		canvas.hit(W - 26, 4, W - 6, 24, this::onClose);

		list(g, mx, my, 6, 32, 150, 394);
		stage(g, mx, my, 156, 32, 450, 394);
		editor(g, mx, my, 456, 32, 634, 394);
		if (picker != null) picker.draw(g, ui, canvas, mx, my, 634 - DemonColorPicker.W - 8, 142);
		if (askClose) closeDialog(g, mx, my);
		canvas.end(g);
	}

	private void list(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		g.text(ui, Component.literal("Auras").withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 7, Glass.accent(), true);
		int y = y0 + 21;
		boolean simple = false;
		for (int i = 0; i <= DemonAuraMotion.AURAS.size(); i++) {
			DemonAuraMotion.Aura a = i < DemonAuraMotion.AURAS.size() ? DemonAuraMotion.AURAS.get(i) : null;
			if (a != null && (i == 0 || a.simple() != simple)) {
				g.text(ui, Component.literal(a.simple() ? "Simple" : "Detailed"), x0 + 8, y + 1, Glass.TEXT_DIM, false);
				y += 12;
				simple = a.simple();
			}
			String id = a == null ? DemonAuras.NONE : a.id();
			boolean on = id.equals(aura);
			boolean hover = DemonCanvas.over(mx, my, x0 + 6, y, x1 - 6, y + 25);
			Glass.round(g, x0 + 6, y, x1 - 6, y + 25, on ? Glass.argb(0.28f, Glass.accentRgb()) : Glass.argb(hover ? 0.10f : 0.05f, 0xFFFFFF));
			if (on) Glass.rimColor(g, x0 + 6, y, x1 - 6, y + 25, 0.7f, Glass.accentRgb());
			g.item(new ItemStack(a == null ? Items.BARRIER : ICONS.getOrDefault(id, Items.GLOWSTONE_DUST)), x0 + 10, y + 4);
			g.text(ui, Component.literal(a == null ? "No aura" : a.name()), x0 + 31, y + 4, Glass.TEXT, false);
			boolean worn = id.equals(VoidSettings.get().aura);
			if (worn || a != null) g.text(ui, Component.literal(worn ? "Wearing" : "Free"), x0 + 31, y + 14, worn ? 0xFFC0DD97 : Glass.TEXT_DIM, false);
			canvas.hit(x0 + 6, y, x1 - 6, y + 25, () -> {
				aura = id;
				picker = null;
			});
			y += 27;
		}
	}

	private void stage(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		// evening sky and a meadow, so bright and black auras both stand out
		g.fillGradient(x0 + 5, y0 + 5, x1 - 5, y1 - 118, 0xFF39406E, 0xFFC98A86);
		g.fillGradient(x0 + 5, y1 - 118, x1 - 5, y1 - 5, 0xFF6E9450, 0xFF4B7038);
		stage[0] = sx(x0 + 5);
		stage[1] = sy(y0 + 5);
		stage[2] = sx(x1 - 5);
		stage[3] = sy(y1 - 27);
		if (this.minecraft == null || this.minecraft.player == null) {
			g.centeredText(ui, Component.literal("Join a world to see your skin"), (x0 + x1) / 2, (y0 + y1) / 2, 0xFFEEF0F5);
		}
		canvas.hit(x0 + 5, y0 + 5, x1 - 5, y1 - 27, () -> {
			turning = true;
			turnTo = Float.NaN;
		});
		int y = y1 - 23;
		canvas.button(g, ui, mx, my, x0 + 10, y, 50, 16, "Front", false, () -> turnTo = 0);
		canvas.button(g, ui, mx, my, x0 + 64, y, 50, 16, "Back", false, () -> turnTo = 180);
		canvas.button(g, ui, mx, my, x0 + 118, y, 50, 16, "Walk", walk, () -> walk = !walk);
		String hint = "Drag to turn";
		g.text(ui, Component.literal(hint), x1 - 12 - ui.width(hint), y + 4, 0xFFEEF0F5, true);
	}

	private void editor(GuiGraphicsExtractor g, int mx, int my, int x0, int y0, int x1, int y1) {
		Glass.floating(g, x0, y0, x1, y1, 1f);
		DemonAuraMotion.Aura a = DemonAuraMotion.byId(aura);
		g.text(ui, Component.literal(a == null ? "No aura" : a.name()).withStyle(ChatFormatting.BOLD), x0 + 8, y0 + 7, Glass.accent(), true);
		int y = y0 + 22;
		for (String l : DemonCanvas.wrap(ui, a == null ? "Just you." : a.text(), x1 - x0 - 16)) {
			g.text(ui, Component.literal(l), x0 + 8, y, Glass.TEXT_DIM, false);
			y += 10;
		}
		if (a != null) {
			y = y0 + 58;
			g.text(ui, Component.literal("Colour"), x0 + 8, y, Glass.TEXT_DIM, false);
			y += 12;
			int now = colors.get(a.id());
			int x = x0 + 8;
			boolean ready = false;
			for (int c : a.colors()) {
				ready |= c == now;
				swatch(g, mx, my, x, y, c, c == now, () -> {
					colors.put(a.id(), c);
					picker = null;
				});
				x += 24;
			}
			// your own colour: opens the picker
			swatch(g, mx, my, x + 6, y, now, !ready, () -> picker = new DemonColorPicker(now, c -> colors.put(a.id(), c & 0xFFFFFF), () -> picker = null));
			g.text(ui, Component.literal("own"), x + 30, y + 6, Glass.TEXT_DIM, false);
			y += 30;
			for (int i = 0; i < 3; i++) {
				slider(g, x0 + 8, x1 - 8, y, i);
				y += 30;
			}
		}
		int sy = y1 - 62;
		for (String l : DemonCanvas.wrap(ui, status, x1 - x0 - 16).stream().limit(3).toList()) {
			g.text(ui, Component.literal(l), x0 + 8, sy, statusColor, false);
			sy += 10;
		}
		int half = (x1 - x0 - 20) / 2;
		canvas.button(g, ui, mx, my, x0 + 8, y1 - 24, half, 16, "Undo", false, () -> {
			loadSaved();
			picker = null;
			say("Back to your saved aura", Glass.TEXT_DIM);
		});
		canvas.button(g, ui, mx, my, x0 + 12 + half, y1 - 24, half, 16, saving ? "..." : aura.equals(VoidSettings.get().aura) ? "Save" : "Wear", true, this::save);
	}

	private void swatch(GuiGraphicsExtractor g, int mx, int my, int x, int y, int color, boolean on, Runnable click) {
		Glass.round(g, x, y, x + 20, y + 20, 0xFF000000 | color);
		boolean h = DemonCanvas.over(mx, my, x, y, x + 20, y + 20);
		Glass.rimColor(g, x - 1, y - 1, x + 21, y + 21, on ? 1f : h ? 0.8f : 0.3f, 0xFFFFFF);
		canvas.hit(x, y, x + 20, y + 20, click);
	}

	private void slider(GuiGraphicsExtractor g, int x0, int x1, int y, int i) {
		String value = values[i] + "%";
		g.text(ui, Component.literal(SLIDERS[i]), x0, y, Glass.TEXT_DIM, false);
		g.text(ui, Component.literal(value), x1 - ui.width(value), y, Glass.TEXT, false);
		int knob = x0 + (x1 - x0) * (values[i] - RANGES[i][0]) / (RANGES[i][1] - RANGES[i][0]);
		g.fill(x0, y + 15, x1, y + 17, Glass.argb(0.18f, 0xFFFFFF));
		g.fill(x0, y + 15, knob, y + 17, Glass.accent());
		Glass.round(g, knob - 4, y + 12, knob + 4, y + 20, 0xFFF0F0F5);
		canvas.hit(x0 - 4, y + 9, x1 + 4, y + 23, () -> dragging = i);
	}

	/** Slider position from the mouse (canvas pixels); the track is the same for all three. */
	private void slide(int mx) {
		if (dragging < 0) return;
		int x0 = 456 + 8;
		int x1 = 634 - 8;
		float t = Math.max(0, Math.min(1, (mx - x0) / (float) (x1 - x0)));
		values[dragging] = RANGES[dragging][0] + Math.round(t * (RANGES[dragging][1] - RANGES[dragging][0]));
	}

	private void save() {
		if (saving) return;
		VoidSettings.Data d = VoidSettings.get();
		d.aura = aura;
		d.auraOn = true;
		if (d.auraColors == null) d.auraColors = new HashMap<>();
		colors.forEach((id, c) -> d.auraColors.put(id, DemonAuras.hex(c)));
		d.auraAmount = values[0];
		d.auraSpeed = values[1];
		d.auraSize = values[2];
		VoidSettings.save();
		picker = null;
		saving = true;
		say("Saving ...", Glass.TEXT_DIM);
		boolean none = DemonAuras.NONE.equals(aura);
		DemonAuras.upload(error -> {
			saving = false;
			if (error != null) say("Saved for you. " + error, 0xFFFAC775);
			else say(none ? "Saved - no aura" : "Saved - see it with F5. Other Demon players see it within a few minutes", 0xFF97C459);
		});
	}

	private void say(String text, int color) {
		status = text;
		statusColor = color;
	}

	private int sx(int x) {
		return Math.round(canvas.ox + x * canvas.scale);
	}

	private int sy(int y) {
		return Math.round(canvas.oy + y * canvas.scale);
	}

	/** "Save your changes?" over the whole menu. */
	private void closeDialog(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(0, 0, W, H, 0x88000000);
		canvas.hit(0, 0, W, H, () -> { });
		int dw = 250;
		int dh = 78;
		int x0 = (W - dw) / 2;
		int y0 = (H - dh) / 2;
		Glass.floating(g, x0, y0, x0 + dw, y0 + dh, 1f);
		g.text(ui, Component.literal("Save your changes?").withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 10, Glass.accent(), true);
		g.text(ui, Component.literal("You changed your aura but didn't save it."), x0 + 12, y0 + 26, Glass.TEXT_DIM, false);
		int by = y0 + dh - 26;
		canvas.button(g, ui, mx, my, x0 + dw - 82, by, 70, 16, "Save", true, () -> {
			save();
			close();
		});
		canvas.button(g, ui, mx, my, x0 + dw - 158, by, 70, 16, "Don't save", false, this::close);
		canvas.button(g, ui, mx, my, x0 + 12, by, 56, 16, "Cancel", false, () -> askClose = false);
	}

	// ---- input -------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		int mx = canvas.x(event.x());
		int my = canvas.y(event.y());
		if (picker != null && picker.contains(mx, my) && picker.mouse(mx, my, true)) return true;
		if (picker != null && !picker.contains(mx, my)) picker = null;
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
		boolean hit = canvas.click(event.x(), event.y());
		slide(mx);
		return hit || super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (picker != null && picker.mouse(canvas.x(event.x()), canvas.y(event.y()), false)) return true;
		if (dragging >= 0) {
			slide(canvas.x(event.x()));
			return true;
		}
		if (turning) {
			turn -= (float) dx / canvas.scale * 0.8f;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (picker != null) picker.release();
		dragging = -1;
		turning = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == GLFW_ESCAPE) {
			if (askClose) {
				askClose = false;
				return true;
			}
			if (picker != null) {
				picker = null;
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (!askClose && !failed && changed()) {
			askClose = true;
			picker = null;
			return;
		}
		close();
	}

	private void close() {
		askClose = false;
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** The ids that have an icon (test). */
	static List<String> icons() {
		return List.copyOf(ICONS.keySet());
	}
}
