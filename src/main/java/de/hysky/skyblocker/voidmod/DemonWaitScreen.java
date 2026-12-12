package de.hysky.skyblocker.voidmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A small "Suche läuft …" window shown between sending a search or amount to Hypixel and Hypixel opening the next
 * menu, so the mouse stays in the menu and you can't turn around by accident. Hypixel's menu replaces it; if none
 * comes within 3 seconds it closes by itself.
 */
public class DemonWaitScreen extends Screen {
	private static final int W = 140;
	private static final int H = 34;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private final long openedAt = System.currentTimeMillis();
	private final String text;

	public DemonWaitScreen(String text) {
		super(Component.literal(text));
		this.text = text;
		canvas.noAnimation();
	}

	@Override
	protected void init() {
		canvas.layout(this.width, this.height);
	}

	@Override
	public void tick() {
		if (System.currentTimeMillis() - openedAt > 3000 && this.minecraft != null && this.minecraft.gui.screen() == this) {
			this.minecraft.gui.setScreen(null);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		canvas.safe(g, () -> {
			canvas.begin(g);
			Glass.panel(g, 0, 0, W, H, 1f);
			int dots = (int) ((System.currentTimeMillis() / 300) % 4);
			g.centeredText(Minecraft.getInstance().font, Component.literal(text + " " + ".".repeat(dots)), W / 2, 13, Glass.TEXT);
			canvas.end(g);
		});
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
