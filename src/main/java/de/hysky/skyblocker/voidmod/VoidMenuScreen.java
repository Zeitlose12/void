package de.hysky.skyblocker.voidmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import net.azureaaron.dandelion.api.ButtonOption;
import net.azureaaron.dandelion.api.ConfigCategory;
import net.azureaaron.dandelion.api.KeyMappingOption;
import net.azureaaron.dandelion.api.LabelOption;
import net.azureaaron.dandelion.api.Option;
import net.azureaaron.dandelion.api.OptionGroup;
import net.azureaaron.dandelion.api.OptionListener;
import net.azureaaron.dandelion.api.controllers.ColourController;
import net.azureaaron.dandelion.api.controllers.Controller;
import net.azureaaron.dandelion.api.controllers.EnumController;
import net.azureaaron.dandelion.api.controllers.FloatController;
import net.azureaaron.dandelion.api.controllers.IntegerController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.config.SkyblockerConfigManager;
import de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen;
import de.hysky.skyblocker.utils.Location;

/**
 * Void's menu: categories on the left, a search on top, every feature as a glass card with its
 * switches. Cards show the on/off switches; the rest of a card's settings opens with "⚙".
 * It edits the same config as the classic menu (still there under "Klassisch").
 */
public class VoidMenuScreen extends Screen {
	private static final int SIDE = 128;
	private static final int ROW = 16;
	private static final int GLFW_ESCAPE = 256;
	private final @Nullable Screen parent;
	private final List<ConfigCategory> categories;
	private final List<Hit> hits = new ArrayList<>();
	private final java.util.Set<OptionGroup> open = new java.util.HashSet<>();
	private int category;
	private int scroll;
	private int contentHeight;
	private boolean dirty;
	/** The key binding waiting for a key press (Esc clears it). */
	private @Nullable KeyMapping listeningKey;
	private @Nullable EditBox search;
	private String query = "";
	private int x0;
	private int y0;
	private int x1;
	private int y1;

	private record Hit(int ax, int ay, int bx, int by, Runnable action) {}

	public VoidMenuScreen(@Nullable Screen parent) {
		super(Component.literal("Void"));
		this.parent = parent;
		this.categories = SkyblockerConfigManager.voidCategories();
	}

	@Override
	protected void init() {
		int w = Math.min(600, this.width - 20);
		int h = Math.min(360, this.height - 20);
		x0 = (this.width - w) / 2;
		y0 = (this.height - h) / 2;
		x1 = x0 + w;
		y1 = y0 + h;
		EditBox box = new EditBox(this.font, x0 + SIDE + 10, y0 + 8, x1 - x0 - SIDE - 20, 16, Component.literal("Search"));
		box.setHint(Component.literal("Feature suchen…").withStyle(ChatFormatting.GRAY));
		box.setValue(query);
		box.setResponder(q -> {
			query = q.trim().toLowerCase(Locale.ROOT);
			scroll = 0;
		});
		this.addRenderableWidget(box);
		search = box;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		Glass.panel(g, x0, y0, x1, y1, 1f);
		g.fill(x0 + SIDE, y0 + 4, x0 + SIDE + 1, y1 - 4, Glass.argb(0.14f, 0xFFFFFF));
		g.fill(x0 + 1, y0 + 1, x0 + SIDE, y1 - 1, Glass.argb(0.05f, 0xFFFFFF));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		hits.clear();

		// sidebar
		g.text(this.font, Component.literal("◆ Void").withStyle(ChatFormatting.BOLD), x0 + 12, y0 + 12, Glass.TEXT, false);
		int sy = y0 + 32;
		for (int i = 0; i < categories.size(); i++) {
			final int index = i;
			boolean on = i == category && query.isEmpty();
			boolean h = hover(mouseX, mouseY, x0 + 6, sy, x0 + SIDE - 6, sy + 18);
			if (on || h) Glass.tile(g, x0 + 6, sy, x0 + SIDE - 6, sy + 18, 1f, on);
			String name = categories.get(i).name().getString();
			while (name.length() > 3 && this.font.width(name) > SIDE - 24) name = name.substring(0, name.length() - 2) + "…";
			g.text(this.font, Component.literal(name), x0 + 14, sy + 5, on ? Glass.TEXT : Glass.TEXT_DIM, false);
			hits.add(new Hit(x0 + 6, sy, x0 + SIDE - 6, sy + 18, () -> {
				category = index;
				scroll = 0;
				if (search != null) search.setValue("");
			}));
			sy += 20;
		}
		// bottom of sidebar: drop cards, HUD editor, classic menu
		int by = y1 - 86;
		VoidSettings.Data vs = VoidSettings.get();
		sideButton(g, mouseX, mouseY, by - 20, "AH/Bazaar: " + (vs.voidLayout ? "Void" : "Skyblocker"), () -> {
			vs.voidLayout = !vs.voidLayout;
			VoidSettings.save();
		});
		sideButton(g, mouseX, mouseY, by, "Startbild: " + (vs.titleScreen ? "an" : "aus"), () -> {
			vs.titleScreen = !vs.titleScreen;
			VoidSettings.save();
		});
		by += 20;
		sideButton(g, mouseX, mouseY, by, "✦ Drop-Karten", () -> this.minecraft.gui.setScreen(new VoidDropsScreen(this)));
		sideButton(g, mouseX, mouseY, by + 20, "▦ HUD bearbeiten", () -> this.minecraft.gui.setScreen(new WidgetsConfigurationScreen(Location.HUB, this)));
		sideButton(g, mouseX, mouseY, by + 40, "Klassisch", () -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this)));

		// cards
		int cx0 = x0 + SIDE + 10;
		int cx1 = x1 - 10;
		int top = y0 + 30;
		int bottom = y1 - 8;
		g.enableScissor(cx0 - 2, top, cx1 + 2, bottom);
		int y = top - scroll;
		List<OptionGroup> groups = visibleGroups();
		for (OptionGroup group : groups) {
			y = card(g, mouseX, mouseY, group, cx0, cx1, y, top, bottom) + 6;
		}
		if (groups.isEmpty()) {
			g.centeredText(this.font, Component.literal("Nichts gefunden"), (cx0 + cx1) / 2, top + 20, Glass.TEXT_DIM);
		}
		g.disableScissor();
		contentHeight = y + scroll - top;
	}

	private void sideButton(GuiGraphicsExtractor g, int mx, int my, int y, String label, Runnable action) {
		boolean h = hover(mx, my, x0 + 6, y, x0 + SIDE - 6, y + 18);
		Glass.tile(g, x0 + 6, y, x0 + SIDE - 6, y + 18, 1f, h);
		g.text(this.font, Component.literal(label), x0 + 14, y + 5, h ? Glass.TEXT : Glass.TEXT_DIM, false);
		hits.add(new Hit(x0 + 6, y, x0 + SIDE - 6, y + 18, action));
	}

	/** The groups to show: the chosen category, or every match of the search. */
	private List<OptionGroup> visibleGroups() {
		List<OptionGroup> out = new ArrayList<>();
		List<ConfigCategory> source = query.isEmpty() ? List.of(categories.get(category)) : categories;
		for (ConfigCategory c : source) {
			for (OptionGroup group : c.groups()) {
				if (VoidHidden.hidden(group.name())) continue;
				if (rows(group, true).isEmpty()) continue;
				if (!query.isEmpty() && !matches(group)) continue;
				out.add(group);
			}
		}
		return out;
	}

	private boolean matches(OptionGroup group) {
		if (group.name().getString().toLowerCase(Locale.ROOT).contains(query)) return true;
		for (Option<?> o : group.options()) {
			if (o.name().getString().toLowerCase(Locale.ROOT).contains(query)) return true;
		}
		return false;
	}

	/** Options to show in a card; when closed, only the on/off switches and buttons. */
	private List<Option<?>> rows(OptionGroup group, boolean all) {
		List<Option<?>> out = new ArrayList<>();
		for (Option<?> o : group.options()) {
			if (VoidHidden.hidden(o.name())) continue;
			if (o instanceof LabelOption) continue;
			if (!all && !(o.type() == Boolean.class || o instanceof ButtonOption)) continue;
			out.add(o);
		}
		return out;
	}

	private int card(GuiGraphicsExtractor g, int mx, int my, OptionGroup group, int cx0, int cx1, int y, int top, int bottom) {
		boolean expanded = open.contains(group);
		List<Option<?>> all = rows(group, true);
		List<Option<?>> shown = expanded ? all : rows(group, false);
		int extra = all.size() - shown.size();
		String title = group.name().getString();
		if (title.isBlank()) title = categories.get(category).name().getString();
		int h = 22 + shown.size() * ROW + (extra > 0 || expanded ? 4 : 0);
		if (y + h >= top && y <= bottom) {
			Glass.tile(g, cx0, y, cx1, y + h, 1f, false);
			g.text(this.font, Component.literal(title).withStyle(ChatFormatting.BOLD), cx0 + 8, y + 7, Glass.TEXT, false);
			if (extra > 0 || expanded) {
				String gear = expanded ? "⚙ weniger" : "⚙ " + extra + " mehr";
				int gx = cx1 - 8 - this.font.width(gear);
				boolean gh = hover(mx, my, gx - 2, y + 4, cx1 - 4, y + 18);
				g.text(this.font, Component.literal(gear), gx, y + 7, gh ? Glass.ACCENT : Glass.TEXT_DIM, false);
				hits.add(new Hit(gx - 2, Math.max(y + 4, top), cx1 - 4, Math.min(y + 18, bottom), () -> {
					if (!open.remove(group)) open.add(group);
				}));
			}
			int ry = y + 22;
			for (Option<?> o : shown) {
				if (ry + ROW > top && ry < bottom) row(g, mx, my, o, cx0 + 8, cx1 - 8, ry, top, bottom);
				ry += ROW;
			}
		}
		return y + h;
	}

	@SuppressWarnings("unchecked")
	private void row(GuiGraphicsExtractor g, int mx, int my, Option<?> o, int ax, int bx, int y, int top, int bottom) {
		boolean h = hover(mx, my, ax - 4, y, bx + 4, y + ROW);
		if (h) g.fill(ax - 4, y, bx + 4, y + ROW, Glass.argb(0.06f, 0xFFFFFF));
		String name = o.name().getString();
		int maxName = bx - ax - 90;
		while (name.length() > 3 && this.font.width(name) > maxName) name = name.substring(0, name.length() - 2) + "…";
		g.text(this.font, Component.literal(name), ax, y + 4, o.modifiable() ? Glass.TEXT : Glass.TEXT_DIM, false);
		if (h && !o.description().isEmpty()) g.setComponentTooltipForNextFrame(this.font, o.description(), mx, my);
		int clipTop = Math.max(y, top);
		int clipBottom = Math.min(y + ROW, bottom);

		if (o instanceof ButtonOption button) {
			String prompt = button.prompt().getString();
			int w = this.font.width(prompt) + 12;
			boolean bh = hover(mx, my, bx - w, y + 1, bx, y + ROW - 1);
			Glass.tile(g, bx - w, y + 1, bx, y + ROW - 1, 1f, bh);
			g.text(this.font, Component.literal(prompt), bx - w + 6, y + 4, Glass.TEXT, false);
			hits.add(new Hit(bx - w, clipTop, bx, clipBottom, () -> button.action().accept(this)));
			return;
		}
		if (o instanceof KeyMappingOption km) {
			KeyMapping key = km.keyMapping();
			boolean listening = key == listeningKey;
			String text = listening ? "> Taste drücken <" : key.getTranslatedKeyMessage().getString();
			int w = Math.max(50, this.font.width(text) + 14);
			boolean kh = hover(mx, my, bx - w, y + 1, bx, y + ROW - 1);
			Glass.tile(g, bx - w, y + 1, bx, y + ROW - 1, 1f, kh || listening);
			g.centeredText(this.font, Component.literal(text), bx - w / 2, y + 4, listening ? Glass.GOLD : Glass.TEXT);
			hits.add(new Hit(bx - w, clipTop, bx, clipBottom, () -> listeningKey = listening ? null : key));
			return;
		}
		Controller<?> controller = o.controller();
		if (o.type() == Boolean.class) {
			Option<Boolean> b = (Option<Boolean>) o;
			boolean on = Boolean.TRUE.equals(b.binding().get());
			Glass.toggle(g, bx - 18, y + 3, on, o.modifiable() ? 1f : 0.4f);
			if (o.modifiable()) hits.add(new Hit(ax - 4, clipTop, bx + 4, clipBottom, () -> set(b, !on)));
		} else if (controller instanceof EnumController<?>) {
			enumRow(g, mx, my, (Option<Enum<?>>) o, bx, y, clipTop, clipBottom);
		} else if (controller instanceof IntegerController ic) {
			Option<Integer> io = (Option<Integer>) o;
			int step = Math.max(1, ic.step() == null ? 1 : ic.step());
			number(g, mx, my, String.valueOf(io.binding().get()), bx, y, clipTop, clipBottom,
					() -> set(io, Math.max(ic.min() == null ? Integer.MIN_VALUE : ic.min(), io.binding().get() - step)),
					() -> set(io, Math.min(ic.max() == null ? Integer.MAX_VALUE : ic.max(), io.binding().get() + step)));
		} else if (controller instanceof FloatController fc) {
			Option<Float> fo = (Option<Float>) o;
			float min = fc.min() == null ? -Float.MAX_VALUE : fc.min();
			float max = fc.max() == null ? Float.MAX_VALUE : fc.max();
			float step = fc.step() != null && fc.step() > 0 ? fc.step() : fc.min() != null && fc.max() != null ? Math.max(0.05f, (max - min) / 20f) : 0.1f;
			number(g, mx, my, String.format(Locale.GERMAN, "%.2f", fo.binding().get()), bx, y, clipTop, clipBottom,
					() -> set(fo, Math.max(min, fo.binding().get() - step)),
					() -> set(fo, Math.min(max, fo.binding().get() + step)));
		} else if (controller instanceof ColourController) {
			Object value = o.binding().get();
			int rgb = value instanceof java.awt.Color c ? c.getRGB() : 0xFFFFFFFF;
			g.fill(bx - 18, y + 3, bx, y + 13, rgb | 0xFF000000);
			Glass.rim(g, bx - 19, y + 2, bx + 1, y + 14, 0.5f);
			classicLink(g, mx, my, o, bx - 24, y, clipTop, clipBottom);
		} else {
			classicLink(g, mx, my, o, bx, y, clipTop, clipBottom);
		}
	}

	private <E extends Enum<?>> void enumRow(GuiGraphicsExtractor g, int mx, int my, Option<E> o, int bx, int y, int clipTop, int clipBottom) {
		E value = o.binding().get();
		String text = value == null ? "-" : value.toString();
		if (o.controller() instanceof EnumController<?> ec && value != null) {
			try {
				@SuppressWarnings({"unchecked", "rawtypes"})
				Component c = ((java.util.function.Function) ec.formatter()).apply(value) instanceof Component comp ? comp : null;
				if (c != null) text = c.getString();
			} catch (Exception _) {
				// keep the plain name
			}
		}
		int w = Math.min(110, this.font.width(text) + 16);
		boolean h = hover(mx, my, bx - w, y + 1, bx, y + ROW - 1);
		Glass.tile(g, bx - w, y + 1, bx, y + ROW - 1, 1f, h);
		g.text(this.font, Component.literal(text + " ›"), bx - w + 6, y + 4, Glass.TEXT, false);
		hits.add(new Hit(bx - w, clipTop, bx, clipBottom, () -> {
			if (value == null) return;
			Object[] all = value.getClass().getEnumConstants();
			if (all == null || all.length == 0) return;
			@SuppressWarnings("unchecked")
			E next = (E) all[(value.ordinal() + 1) % all.length];
			set(o, next);
		}));
	}

	private void number(GuiGraphicsExtractor g, int mx, int my, String value, int bx, int y, int clipTop, int clipBottom, Runnable minus, Runnable plus) {
		int w = Math.max(28, this.font.width(value) + 8);
		int mX = bx - w - 24;
		g.text(this.font, Component.literal("−"), mX + 3, y + 4, hover(mx, my, mX, y, mX + 12, y + ROW) ? Glass.ACCENT : Glass.TEXT_DIM, false);
		Glass.tile(g, bx - w - 12, y + 1, bx - 12, y + ROW - 1, 1f, false);
		g.centeredText(this.font, Component.literal(value), bx - 12 - w / 2, y + 4, Glass.TEXT);
		g.text(this.font, Component.literal("+"), bx - 8, y + 4, hover(mx, my, bx - 11, y, bx + 2, y + ROW) ? Glass.ACCENT : Glass.TEXT_DIM, false);
		hits.add(new Hit(mX, clipTop, mX + 12, clipBottom, minus));
		hits.add(new Hit(bx - 11, clipTop, bx + 2, clipBottom, plus));
	}

	/** Options Void has no small editor for (lists, text, keys, colours) open the classic menu at that option. */
	private void classicLink(GuiGraphicsExtractor g, int mx, int my, Option<?> o, int bx, int y, int clipTop, int clipBottom) {
		String label = "bearbeiten ›";
		int w = this.font.width(label);
		boolean h = hover(mx, my, bx - w, y, bx, y + ROW);
		g.text(this.font, Component.literal(label), bx - w, y + 4, h ? Glass.ACCENT : Glass.TEXT_DIM, false);
		hits.add(new Hit(bx - w, clipTop, bx, clipBottom, () -> this.minecraft.gui.setScreen(SkyblockerConfigManager.createGUI(this, o.name().getString()))));
	}

	private <T> void set(Option<T> o, T value) {
		o.binding().set(value);
		for (OptionListener<T> l : o.listeners()) {
			try {
				l.onUpdate(o, OptionListener.UpdateType.VALUE_CHANGE);
			} catch (Exception _) {
				// a listener failing must not break the menu
			}
		}
		dirty = true;
	}

	private static boolean hover(double mx, double my, int ax, int ay, int bx, int by) {
		return mx >= ax && mx < bx && my >= ay && my < by;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (super.mouseClicked(event, doubled)) return true;
		if (event.button() != 0) return false;
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (hover(event.x(), event.y(), h.ax, h.ay, h.bx, h.by)) {
				h.action.run();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (listeningKey != null) {
			listeningKey.setKey(event.key() == GLFW_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
			KeyMapping.resetMapping();
			if (this.minecraft != null) this.minecraft.options.save();
			listeningKey = null;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX > x0 + SIDE) {
			int max = Math.max(0, contentHeight - (y1 - y0 - 38));
			scroll = Math.max(0, Math.min(max, scroll - (int) (scrollY * 24)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void removed() {
		if (dirty) SkyblockerConfigManager.voidSave();
		dirty = false;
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
