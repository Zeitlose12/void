package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.tabhud.TabHud;
import de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.PositionedWidget;

/**
 * The small menu that opens next to a widget on right-click in the HUD editor, instead of Skyblocker's big
 * side panel: size (also with the mouse wheel over a widget), "only on this island", the widget's own options
 * and remove. Moving is always free by dragging - no anchors.
 */
public final class DemonWidgetMenu {
	private static final int W = 200;
	private static final int ROW = 18;
	private static @Nullable PositionedWidget target;
	private static List<AbstractWidget> options = List.of();
	private static int x;
	private static int y;
	private static int h;

	private DemonWidgetMenu() {}

	@Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
			if (!(screen instanceof WidgetsConfigurationScreen editor) || !VoidHudStyle.ENABLED) return;
			target = null;
			ScreenEvents.afterExtract(screen).register((_, g, mouseX, mouseY, delta) -> draw(editor, g, mouseX, mouseY, delta));
			ScreenMouseEvents.allowMouseClick(screen).register((_, event) -> !click(editor, event));
			ScreenMouseEvents.afterMouseRelease(screen).register((_, _, consumed) -> {
				editor.voidSave();
				return consumed;
			});
			ScreenMouseEvents.allowMouseRelease(screen).register((_, event) -> {
				if (target == null) return true;
				for (AbstractWidget w : options) w.mouseReleased(event);
				return !inside(event.x(), event.y());
			});
			ScreenMouseEvents.allowMouseDrag(screen).register((_, event, dx, dy) -> {
				if (target == null || !inside(event.x(), event.y())) return true;
				for (AbstractWidget w : options) w.mouseDragged(event, dx, dy);
				return false;
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((_, mouseX, mouseY, _, scrollY) -> !scroll(editor, mouseX, mouseY, scrollY));
		});
	}

	private static boolean inside(double mx, double my) {
		return target != null && mx >= x && mx < x + W && my >= y && my < y + h;
	}

	/** Is the quick menu open and under the mouse? (The editor then ignores the widgets behind it.) */
	public static boolean covers(double mx, double my) {
		return VoidHudStyle.ENABLED && inside(mx, my);
	}

	/** "Move freely": tab widgets switch between free and automatic place, others between free and locked. */
	private static boolean isFree(WidgetsConfigurationScreen editor, PositionedWidget t) {
		if (editor.voidCanBeAuto(t)) return editor.voidIsFree(t);
		return !VoidSettings.get().hudLocked.contains(t.widget.getInternalID());
	}

	private static void open(WidgetsConfigurationScreen editor, PositionedWidget widget) {
		target = widget;
		options = new ArrayList<>(editor.voidOptionWidgets(widget));
		h = 8 + 14 + ROW + 10 + ROW + 10 + ROW + (options.isEmpty() ? 0 : 16 + options.size() * 24) + 8 + 20 + 8;
		float s = TabHud.getScaleFactor();
		int wx = Math.round(widget.widget.getX() * s);
		int wy = Math.round(widget.widget.getY() * s);
		int ww = Math.round(widget.widget.getWidth() * s);
		x = wx + ww + 8;
		if (x + W > editor.width - 4) x = wx - W - 8;
		x = Math.max(4, Math.min(x, editor.width - W - 4));
		y = Math.max(4, Math.min(wy, editor.height - h - 4));
	}

	private static void draw(WidgetsConfigurationScreen editor, GuiGraphicsExtractor g, int mx, int my, float delta) {
		PositionedWidget t = target;
		if (t == null) return;
		float px = Minecraft.getInstance().getWindow().getGuiScale();
		Font font = DemonFont.get(px);
		// nearly solid, so the widgets and hints behind don't shine through
		g.fill(x + 1, y + 1, x + W - 1, y + h - 1, Glass.argb(0.78f, 0x12141E));
		Glass.panel(g, x, y, x + W, y + h, 1f);
		int cy = y + 8;
		g.text(font, DemonFont.bold(DemonCanvas.fit(font, t.widget.getInformation().displayName().getString(), W - 20), px), x + 10, cy, Glass.TEXT, true);
		cy += 14;

		int r = x + W - 10;
		// free to move: stays exactly where you drag it
		boolean free = isFree(editor, t);
		boolean canAuto = editor.voidCanBeAuto(t);
		g.text(font, Component.literal("Move freely"), x + 10, cy + 4, Glass.TEXT, true);
		Glass.toggle(g, r - 18, cy + 3, free, 1f);
		cy += ROW;
		String hint = free ? "stays exactly where you drag it" : canAuto ? "is arranged automatically" : "locked – can't be dragged";
		g.text(font, Component.literal(hint), x + 10, cy, Glass.TEXT_DIM, true);
		cy += 10;

		// size
		g.text(font, Component.literal("Size"), x + 10, cy + 4, Glass.TEXT, true);
		String pct = Math.round(t.widget.voidScale() * 100) + " %";
		button(g, font, mx, my, r - 14, cy + 1, 14, "+");
		g.centeredText(font, Component.literal(pct), r - 36, cy + 4, Glass.TEXT);
		button(g, font, mx, my, r - 72, cy + 1, 14, "−");
		cy += ROW;
		g.text(font, Component.literal("or mouse wheel over the widget"), x + 10, cy, Glass.TEXT_DIM, true);
		cy += 10;

		// only on this island
		boolean only = VoidSettings.get().hudIslandOnly.contains(t.widget.getInternalID());
		g.text(font, Component.literal("Only on this island"), x + 10, cy + 4, Glass.TEXT, true);
		Glass.toggle(g, r - 18, cy + 3, only, 1f);
		cy += ROW;

		// the widget's own options (Skyblocker's buttons)
		if (!options.isEmpty()) {
			g.fill(x + 8, cy + 2, x + W - 8, cy + 3, Glass.argb(0.12f, 0xFFFFFF));
			g.text(font, Component.literal("This widget's options"), x + 10, cy + 6, Glass.TEXT_DIM, true);
			cy += 16;
			for (AbstractWidget w : options) {
				w.setPosition(x + 8, cy);
				w.setWidth(W - 16);
				w.extractRenderState(g, mx, my, delta);
				cy += 24;
			}
		}
		cy += 8;

		// remove
		boolean rh = mx >= x + 8 && mx < x + W - 8 && my >= cy && my < cy + 20;
		g.fill(x + 8, cy, x + W - 8, cy + 20, Glass.argb(rh ? 0.32f : 0.18f, 0xF09595));
		Glass.rim(g, x + 8, cy, x + W - 8, cy + 20, 0.5f);
		g.centeredText(font, Component.literal(t.fromTab ? "Hide" : "Remove"), x + W / 2, cy + 6, 0xFFF7C1C1);
	}

	private static void button(GuiGraphicsExtractor g, Font font, int mx, int my, int bx, int by, int w, String label) {
		boolean hover = mx >= bx && mx < bx + w && my >= by && my < by + 14;
		Glass.tile(g, bx, by, bx + w, by + 14, 1f, hover);
		g.centeredText(font, Component.literal(label), bx + w / 2, by + 3, Glass.TEXT);
	}

	/** True when the click was handled here (the editor then doesn't get it). */
	private static boolean click(WidgetsConfigurationScreen editor, MouseButtonEvent event) {
		double mx = event.x();
		double my = event.y();
		PositionedWidget t = target;
		if (t != null && inside(mx, my)) {
			for (AbstractWidget w : options) {
				if (w.isMouseOver(mx, my)) {
					w.mouseClicked(event, false);
					return true;
				}
			}
			int r = x + W - 10;
			int cy = y + 8 + 14;
			if (my >= cy && my < cy + ROW && mx >= r - 22) {
				if (editor.voidCanBeAuto(t)) {
					boolean free = editor.voidIsFree(t);
					PositionedWidget now = editor.voidSetFree(t, !free);
					target = free ? null : now;
					editor.voidSave();
				} else {
					String id = t.widget.getInternalID();
					VoidSettings.Data d = VoidSettings.get();
					if (!d.hudLocked.remove(id)) d.hudLocked.add(id);
					VoidSettings.save();
				}
				return true;
			}
			cy += ROW + 10;
			if (my >= cy && my < cy + ROW) {
				if (mx >= r - 14 && mx < r) resize(editor, t, 0.1f);
				else if (mx >= r - 72 && mx < r - 58) resize(editor, t, -0.1f);
				return true;
			}
			cy += ROW + 10;
			if (my >= cy && my < cy + ROW && mx >= r - 22) {
				String id = t.widget.getInternalID();
				VoidSettings.Data d = VoidSettings.get();
				if (!d.hudIslandOnly.remove(id)) d.hudIslandOnly.add(id);
				VoidSettings.save();
				return true;
			}
			int removeY = y + h - 8 - 20;
			if (my >= removeY && my < removeY + 20 && mx >= x + 8 && mx < x + W - 8) {
				target = null;
				editor.voidRemove(t);
				editor.voidSave();
			}
			return true;
		}
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
			PositionedWidget hovered = editor.voidHovered();
			if (hovered != null) {
				open(editor, hovered);
				return true;
			}
		}
		target = null;
		return false;
	}

	private static boolean scroll(WidgetsConfigurationScreen editor, double mx, double my, double scrollY) {
		if (inside(mx, my)) return true;
		PositionedWidget hovered = editor.voidHovered();
		if (hovered == null) return false;
		resize(editor, hovered, scrollY > 0 ? 0.05f : -0.05f);
		return true;
	}

	private static void resize(WidgetsConfigurationScreen editor, PositionedWidget widget, float step) {
		widget.widget.voidSetScale(Math.round((widget.widget.voidScale() + step) * 100) / 100f);
		editor.voidRefresh();
		editor.voidSave();
	}
}
