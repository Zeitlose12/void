package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Title screen settings: on/off, name colours from SBO or your own 2 to 5 colour codes, bold and wave,
 * with a live preview of your name on top.
 */
public class VoidTitleSettingsScreen extends Screen {
	private static final int W = 300;
	private final @Nullable Screen parent;
	private final List<EditBox> boxes = new ArrayList<>();
	private int x0;
	private int y0;
	private int x1;
	private int y1;

	public VoidTitleSettingsScreen(@Nullable Screen parent) {
		super(Component.literal("Demon · Startbildschirm"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int h = 250;
		x0 = (this.width - W) / 2;
		x1 = x0 + W;
		y0 = Math.max(6, (this.height - h) / 2);
		y1 = y0 + h;
		boxes.clear();
		VoidSettings.Data d = VoidSettings.get();
		if (!d.nameFromSbo || !VoidNameStyle.sboAvailable()) {
			for (int i = 0; i < d.nameColors.size(); i++) {
				final int index = i;
				EditBox box = new EditBox(this.font, x0 + 40, y0 + 132 + i * 20, 80, 16, Component.literal("Farbe"));
				box.setMaxLength(7);
				box.setValue(d.nameColors.get(i));
				box.setResponder(v -> {
					if (VoidNameStyle.color(v) != null) {
						d.nameColors.set(index, v.startsWith("#") ? v : "#" + v);
						VoidSettings.save();
						VoidNameStyle.invalidate();
					}
				});
				this.addRenderableWidget(box);
				boxes.add(box);
			}
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		Glass.panel(g, x0, y0, x1, y1, 1f);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		VoidSettings.Data d = VoidSettings.get();
		g.text(this.font, Component.literal("Startbildschirm").withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 10, Glass.TEXT, false);
		g.text(this.font, Component.literal("✕"), x1 - 16, y0 + 10, hover(mouseX, mouseY, x1 - 20, y0 + 6, x1 - 6, y0 + 20) ? Glass.TEXT : Glass.TEXT_DIM, false);

		// preview
		Glass.tile(g, x0 + 12, y0 + 26, x1 - 12, y0 + 70, 1f, false);
		VoidTitle.drawName(g, this.font, this.minecraft == null ? "Name" : this.minecraft.getUser().getName(), (x0 + x1) / 2f, y0 + 36, 2.4f, System.currentTimeMillis());

		row(g, mouseX, mouseY, y0 + 78, "Eigener Startbildschirm", d.titleScreen);
		boolean sbo = VoidNameStyle.sboAvailable();
		row(g, mouseX, mouseY, y0 + 96, sbo ? "Farben von SBO übernehmen" : "Farben von SBO (SBO nicht gefunden)", d.nameFromSbo && sbo);
		if (d.nameFromSbo && sbo) {
			g.text(this.font, Component.literal("Demon liest dein gewähltes SBO-Preset – ändern im SBO-Customizer."), x0 + 14, y0 + 118, Glass.TEXT_DIM, false);
			return;
		}
		g.text(this.font, Component.literal("Deine Farben (2–5, z. B. #CAB1EB):"), x0 + 14, y0 + 118, Glass.TEXT_DIM, false);
		for (int i = 0; i < d.nameColors.size(); i++) {
			int y = y0 + 132 + i * 20;
			Integer c = VoidNameStyle.color(d.nameColors.get(i));
			g.text(this.font, Component.literal((i + 1) + "."), x0 + 16, y + 4, Glass.TEXT_DIM, false);
			if (c != null) g.fill(x0 + 126, y + 2, x0 + 140, y + 14, 0xFF000000 | c);
		}
		int ay = y0 + 132 + d.nameColors.size() * 20;
		if (d.nameColors.size() < 5) {
			boolean h = hover(mouseX, mouseY, x0 + 40, ay, x0 + 120, ay + 14);
			g.text(this.font, Component.literal("+ Farbe"), x0 + 42, ay + 3, h ? Glass.ACCENT : Glass.TEXT_DIM, false);
		}
		if (d.nameColors.size() > 2) {
			boolean h = hover(mouseX, mouseY, x0 + 150, ay, x0 + 230, ay + 14);
			g.text(this.font, Component.literal("− Farbe"), x0 + 152, ay + 3, h ? 0xFFFF6B6B : Glass.TEXT_DIM, false);
		}
		row2(g, mouseX, mouseY, x1 - 110, y0 + 132, "Fett", d.nameBold);
		row2(g, mouseX, mouseY, x1 - 110, y0 + 152, "Welle", d.nameWave);
	}

	private void row(GuiGraphicsExtractor g, int mx, int my, int y, String label, boolean on) {
		boolean h = hover(mx, my, x0 + 10, y, x1 - 10, y + 16);
		if (h) g.fill(x0 + 10, y, x1 - 10, y + 16, Glass.argb(0.06f, 0xFFFFFF));
		g.text(this.font, Component.literal(label), x0 + 14, y + 4, Glass.TEXT, false);
		Glass.toggle(g, x1 - 32, y + 3, on, 1f);
	}

	private void row2(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on) {
		g.text(this.font, Component.literal(label), x, y + 4, Glass.TEXT, false);
		Glass.toggle(g, x1 - 32, y + 3, on, 1f);
	}

	private static boolean hover(double mx, double my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() != 0) return false;
		double mx = event.x();
		double my = event.y();
		VoidSettings.Data d = VoidSettings.get();
		if (hover(mx, my, x1 - 20, y0 + 6, x1 - 6, y0 + 20)) {
			onClose();
			return true;
		}
		if (hover(mx, my, x0 + 10, y0 + 78, x1 - 10, y0 + 94)) {
			d.titleScreen = !d.titleScreen;
		} else if (hover(mx, my, x0 + 10, y0 + 96, x1 - 10, y0 + 112) && VoidNameStyle.sboAvailable()) {
			d.nameFromSbo = !d.nameFromSbo;
		} else if (!(d.nameFromSbo && VoidNameStyle.sboAvailable())) {
			int ay = y0 + 132 + d.nameColors.size() * 20;
			if (hover(mx, my, x0 + 40, ay, x0 + 120, ay + 14) && d.nameColors.size() < 5) {
				d.nameColors.add(d.nameColors.get(d.nameColors.size() - 1));
			} else if (hover(mx, my, x0 + 150, ay, x0 + 230, ay + 14) && d.nameColors.size() > 2) {
				d.nameColors.remove(d.nameColors.size() - 1);
			} else if (hover(mx, my, x1 - 110, y0 + 132, x1 - 10, y0 + 148)) {
				d.nameBold = !d.nameBold;
			} else if (hover(mx, my, x1 - 110, y0 + 152, x1 - 10, y0 + 168)) {
				d.nameWave = !d.nameWave;
			} else {
				return false;
			}
		} else {
			return false;
		}
		VoidSettings.save();
		VoidNameStyle.invalidate();
		this.rebuildWidgets();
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
