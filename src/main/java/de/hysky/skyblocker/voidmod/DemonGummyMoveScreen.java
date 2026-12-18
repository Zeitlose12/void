package de.hysky.skyblocker.voidmod;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Move the "No Gummy active!" warning: drag it where you want it, the mouse wheel makes it bigger or smaller,
 * Esc saves and goes back. Only changes where Demon draws it on your own screen.
 */
public class DemonGummyMoveScreen extends Screen {
	private final @Nullable Screen parent;
	private boolean dragging;
	private double grabX;
	private double grabY;

	public DemonGummyMoveScreen(@Nullable Screen parent) {
		super(Component.literal("Move Gummy warning"));
		this.parent = parent;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		DemonGummy.draw(g, DemonGummy.Kind.MISSING, 1f, System.currentTimeMillis(), true);
		float[] r = rect();
		Glass.rimColor(g, (int) r[0] - 2, (int) r[1] - 2, (int) (r[0] + r[2]) + 2, (int) (r[1] + r[3]) + 2, dragging ? 0.9f : 0.5f, Glass.accentRgb());
		String hint = "Drag to move  ·  Mouse wheel = size (" + Math.round(VoidSettings.get().gummyScale * 100) + " %)  ·  Esc = done";
		int w = this.font.width(hint) + 16;
		int x = (this.width - w) / 2;
		int y = this.height - 30;
		Glass.panel(g, x, y, x + w, y + 18, 1f);
		g.centeredText(this.font, Component.literal(hint), this.width / 2, y + 5, Glass.TEXT);
	}

	/** Where the warning is right now: x, y, width, height (GUI coordinates). */
	private float[] rect() {
		VoidSettings.Data d = VoidSettings.get();
		int[] size = DemonGummy.size(DemonGummy.Kind.MISSING);
		float scale = Math.max(0.6f, Math.min(2.5f, d.gummyScale));
		float w = size[0] * scale;
		float h = size[1] * scale;
		return new float[]{d.gummyX * this.width - w / 2f, d.gummyY * this.height, w, h};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		float[] r = rect();
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && event.x() >= r[0] && event.x() <= r[0] + r[2] && event.y() >= r[1] && event.y() <= r[1] + r[3]) {
			dragging = true;
			grabX = event.x() - (r[0] + r[2] / 2f);
			grabY = event.y() - r[1];
			return true;
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return super.mouseDragged(event, dx, dy);
		VoidSettings.Data d = VoidSettings.get();
		float[] r = rect();
		float cx = (float) (event.x() - grabX);
		float top = (float) (event.y() - grabY);
		// stays fully on screen
		cx = Math.max(r[2] / 2f, Math.min(this.width - r[2] / 2f, cx));
		top = Math.max(0, Math.min(this.height - r[3], top));
		d.gummyX = cx / Math.max(1, this.width);
		d.gummyY = top / Math.max(1, this.height);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging) {
			dragging = false;
			VoidSettings.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		VoidSettings.Data d = VoidSettings.get();
		d.gummyScale = Math.max(0.6f, Math.min(2.5f, Math.round((d.gummyScale + (scrollY > 0 ? 0.1f : -0.1f)) * 10) / 10f));
		VoidSettings.save();
		return true;
	}

	@Override
	public void onClose() {
		VoidSettings.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
