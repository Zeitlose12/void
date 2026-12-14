package de.hysky.skyblocker.voidmod;

import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * Demon: a small glass panel next to a container (container value, chest profit, Croesus). Only shows text, it
 * can't be clicked.
 */
public class DemonSidePanel extends AbstractWidget {
	/** One row: name on the left, value on the right. */
	public record Line(Component label, Component value) {}

	private Component title = Component.empty();
	private @Nullable Component total;
	private List<Line> lines = List.of();

	public DemonSidePanel(int x, int y) {
		super(x, y, 0, 0, Component.empty());
		this.active = false;
	}

	public void set(Component title, @Nullable Component total, List<Line> lines) {
		this.title = title;
		this.total = total;
		this.lines = lines;
		Font font = Minecraft.getInstance().font;
		int w = font.width(title) + 20;
		if (total != null) w = Math.max(w, font.width(total) + 16);
		for (Line l : lines) w = Math.max(w, font.width(l.label()) + font.width(l.value()) + 26);
		this.width = Math.min(190, Math.max(110, w));
		this.height = 18 + (total != null ? 13 : 0) + lines.size() * 10 + 4;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (total == null && lines.isEmpty()) return;
		Font font = Minecraft.getInstance().font;
		int x = getX();
		int y = getY();
		Glass.floating(g, x, y, x + width, y + height, 1f);
		g.text(font, Component.literal("◆ ").append(title), x + 7, y + 6, Glass.accent(), true);
		int ty = y + 19;
		if (total != null) {
			g.text(font, DemonCanvas.fitComponent(font, total, width - 14), x + 7, ty, 0xFFFAC775, true);
			ty += 13;
		}
		for (Line l : lines) {
			int vw = font.width(l.value());
			g.text(font, DemonCanvas.fitComponent(font, l.label(), width - 22 - vw), x + 7, ty, 0xFF9AA0AC, false);
			g.text(font, l.value(), x + width - 7 - vw, ty, 0xFFE6E8EE, false);
			ty += 10;
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, title);
	}
}
