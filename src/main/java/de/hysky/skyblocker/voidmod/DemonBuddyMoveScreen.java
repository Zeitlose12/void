package de.hysky.skyblocker.voidmod;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Place the small buddy of first person: drag it, the mouse wheel makes it bigger or smaller, Esc saves and goes back. */
public class DemonBuddyMoveScreen extends Screen {
	private final @Nullable Screen parent;
	private boolean dragging;
	private double grabX;
	private double grabY;

	public DemonBuddyMoveScreen(@Nullable Screen parent) {
		super(Component.literal("Place your buddy"));
		this.parent = parent;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		DemonBuddySettings s = DemonBuddies.settings();
		DemonBuddyHud.draw(g, s, DemonBuddies.mine(true), 0, 0);
		float[] r = DemonBuddyHud.place(this.width, this.height, s);
		Glass.rimColor(g, (int) (r[0] - r[2]) - 2, (int) (r[1] - r[2]) - 2, (int) (r[0] + r[2]) + 2, (int) (r[1] + r[2]) + 2, dragging ? 0.9f : 0.5f, Glass.accentRgb());
		String hint = "Drag to move  ·  Mouse wheel = size (" + s.hudSize + " %)  ·  Esc = done";
		int w = this.font.width(hint) + 16;
		int x = (this.width - w) / 2;
		int y = this.height - 30;
		Glass.panel(g, x, y, x + w, y + 18, 1f);
		g.centeredText(this.font, Component.literal(hint), this.width / 2, y + 5, Glass.TEXT);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		float[] r = DemonBuddyHud.place(this.width, this.height, DemonBuddies.settings());
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || Math.abs(event.x() - r[0]) > r[2] + 4 || Math.abs(event.y() - r[1]) > r[2] + 4) return super.mouseClicked(event, doubled);
		dragging = true;
		grabX = event.x() - r[0];
		grabY = event.y() - r[1];
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return super.mouseDragged(event, dx, dy);
		DemonBuddySettings s = DemonBuddies.settings();
		s.hudX = (float) Math.max(0, Math.min(1, (event.x() - grabX) / Math.max(1, this.width)));
		s.hudY = (float) Math.max(0, Math.min(1, (event.y() - grabY) / Math.max(1, this.height)));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		DemonBuddySettings s = DemonBuddies.settings();
		s.hudSize = Math.max(50, Math.min(250, s.hudSize + (scrollY > 0 ? 10 : -10)));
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
