package de.hysky.skyblocker.voidmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;

/**
 * Hypixel's "type a number" sign (custom amount or price in the Bazaar, a bid…) in Demon's glass look: one
 * field, what Hypixel asks for underneath, Enter to confirm. Closing sends the sign exactly like Minecraft's
 * own sign editor does - with what you typed.
 */
public class DemonSignScreen extends Screen {
	private static final int W = 260;
	private static final int H = 112;
	private static final int GLFW_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE;
	private static final int MAX = 15;
	private final DemonCanvas canvas = new DemonCanvas(W, H);
	private final SignBlockEntity sign;
	private final SignTextSlot front;
	private final String[] lines = new String[4];
	private final int input;
	private final String prompt;
	private Font ui = Minecraft.getInstance().font;
	private String text = "";
	private boolean allSelected;
	private boolean sent;

	public DemonSignScreen(SignBlockEntity sign, SignTextSlot front) {
		super(Component.literal("Enter"));
		this.sign = sign;
		this.front = front;
		Component[] messages = sign.getText(front).getMessages(false).toArray(new Component[0]);
		int in = 0;
		for (int i = 0; i < 4; i++) {
			lines[i] = messages[i].getString();
			if (i > 0 && lines[i].contains("^^^") && in == 0) in = i - 1;
		}
		this.input = in;
		this.text = lines[in];
		StringBuilder p = new StringBuilder();
		for (int i = 0; i < 4; i++) {
			if (i == in || lines[i].isBlank() || lines[i].contains("^^^")) continue;
			if (!p.isEmpty()) p.append(' ');
			p.append(lines[i].trim());
		}
		this.prompt = p.toString();
	}

	/** Is this one of Hypixel's input signs (a line of ^^^ under the field) opened from a Demon window? */
	public static boolean wants(SignBlockEntity sign, SignTextSlot front, Screen current) {
		if (!(current instanceof VoidChestScreen || current instanceof DemonSupercraftScreen)) return false;
		boolean field = false;
		for (Component c : sign.getText(front).getMessages(false)) {
			String line = c.getString();
			// the search sign is Skyblocker's/Demon's search window
			if (line.equalsIgnoreCase("enter query")) return false;
			if (line.contains("^^^")) field = true;
		}
		return field;
	}

	@Override
	protected void init() {
		DemonTextInput.start(this); // 26.3: letters only arrive while text input is on
		canvas.layout(this.width, this.height);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		ui = DemonFont.get(DemonFont.pixels(canvas));
		if (!canvas.safe(g, () -> draw(g, mouseX, mouseY))) onClose();
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int mx = canvas.x(mouseX);
		int my = canvas.y(mouseY);
		canvas.begin(g);
		Glass.panel(g, 0, 0, W, H, 1f);
		g.text(ui, DemonFont.bold(prompt.isEmpty() ? "Enter" : DemonCanvas.fit(ui, prompt, W - 24), DemonFont.pixels(canvas)), 12, 12, Glass.TEXT, true);
		int fy = 32;
		g.fill(10, fy, W - 10, fy + 22, Glass.argb(0.12f, 0xFFFFFF));
		Glass.rim(g, 10, fy, W - 10, fy + 22, 0.5f);
		if (allSelected && !text.isEmpty()) g.fill(15, fy + 5, 17 + ui.width(text), fy + 16, Glass.argb(0.45f, Glass.accentRgb()));
		String shown = text + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		g.text(ui, Component.literal(shown), 16, fy + 7, Glass.TEXT, true);
		g.text(ui, Component.literal("e.g. 64, 1k or 2.5m"), 12, fy + 28, Glass.TEXT_DIM, true);
		int by = H - 28;
		int okW = ui.width("Confirm (Enter)") + 16;
		canvas.button(g, ui, mx, my, W - 10 - okW, by, okW, 18, "Confirm (Enter)", true, this::onClose);
		int cw = ui.width("Cancel") + 16;
		canvas.button(g, ui, mx, my, W - 10 - okW - 6 - cw, by, cw, 18, "Cancel", false, () -> {
			text = "";
			onClose();
		});
		canvas.end(g);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!event.isAllowedChatCharacter()) return false;
		if (allSelected) text = "";
		allSelected = false;
		if (text.length() < MAX) text += event.codepointAsString();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation()) {
			onClose();
			return true;
		}
		if (event.isEscape()) {
			text = "";
			onClose();
			return true;
		}
		if (event.isSelectAll()) {
			allSelected = !text.isEmpty();
			return true;
		}
		if (event.isPaste() && this.minecraft != null) {
			if (allSelected) text = "";
			allSelected = false;
			text = (text + this.minecraft.keyboardHandler.getClipboard().trim());
			if (text.length() > MAX) text = text.substring(0, MAX);
			return true;
		}
		if (event.key() == GLFW_BACKSPACE) {
			if (allSelected || event.hasControlDown()) text = "";
			else if (!text.isEmpty()) text = text.substring(0, text.length() - 1);
			allSelected = false;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		allSelected = false;
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) canvas.click(event.x(), event.y());
		return true;
	}

	@Override
	public void onClose() {
		boolean empty = text.isBlank();
		send();
		// nothing typed (Escape to cancel): close right away, Hypixel won't open a new menu for it
		if (empty) {
			if (this.minecraft != null) this.minecraft.gui.setScreen(null);
			else super.onClose();
			return;
		}
		// keep a small window open until Hypixel shows the next menu
		if (this.minecraft != null) this.minecraft.gui.setScreen(new DemonWaitScreen("Sending"));
		else super.onClose();
	}

	/** Like Minecraft's sign editor: the sign is sent once, when the window goes away. */
	@Override
	public void removed() {
		DemonTextInput.stop(this);
		send();
		super.removed();
	}

	private void send() {
		if (sent) return;
		sent = true;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		lines[input] = text;
		mc.player.connection.send(new ServerboundSignUpdatePacket(sign.getBlockPos(), java.util.List.of(lines[0], lines[1], lines[2], lines[3]), front));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
