package de.hysky.skyblocker.voidmod;

import java.util.Map;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.skyblock.tabhud.config.WidgetsConfigurationScreen;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.LayerConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.ScreenConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetConfig;
import de.hysky.skyblocker.skyblock.tabhud.screenbuilder.WidgetManager;
import de.hysky.skyblocker.skyblock.tabhud.widget.HudWidget;
import de.hysky.skyblocker.utils.Location;

/**
 * Void's additions to the HUD editor (Skyblocker's editor with all its features stays):
 * a glass bar on top with "One layout for all islands" and, for the selected widget, "Only on this island".
 * With one layout on, closing the editor copies what you set here to every island - except widgets
 * marked "only on this island" and widgets an island doesn't have (they keep their own place).
 */
public final class VoidHud {
	private static final int BAR_W = 300;

	private VoidHud() {}

	@Init
	public static void init() {
		ScreenEvents.AFTER_INIT.register((_, screen, width, _) -> {
			if (!(screen instanceof WidgetsConfigurationScreen editor)) return;
			ScreenEvents.afterExtract(screen).register((_, g, mouseX, mouseY, _) -> drawBar(g, editor, width, mouseX, mouseY));
			ScreenMouseEvents.allowMouseClick(screen).register((_, event) -> !clickBar(editor, width, event.x(), event.y(), event.button()));
			ScreenEvents.remove(screen).register(_ -> sync(editor.getCurrentLocation()));
		});
	}

	private static void drawBar(GuiGraphicsExtractor g, WidgetsConfigurationScreen editor, int width, int mx, int my) {
		Font font = Minecraft.getInstance().font;
		VoidSettings.Data d = VoidSettings.get();
		int x0 = (width - BAR_W) / 2;
		HudWidget selected = editor.voidSelectedWidget();
		int h = selected == null ? 20 : 38;
		Glass.panel(g, x0, 4, x0 + BAR_W, 4 + h, 1f);
		g.text(font, Component.literal("Ein Layout für alle Inseln"), x0 + 8, 10, Glass.TEXT, false);
		Glass.toggle(g, x0 + BAR_W - 26, 9, d.hudOneLayout, 1f);
		if (selected != null) {
			boolean only = d.hudIslandOnly.contains(selected.getInternalID());
			String label = "„" + selected.getInternalID() + "“ nur auf dieser Insel";
			while (label.length() > 6 && font.width(label) > BAR_W - 44) label = label.substring(0, label.length() - 2);
			g.text(font, Component.literal(label), x0 + 8, 28, d.hudOneLayout ? Glass.TEXT : Glass.TEXT_DIM, false);
			Glass.toggle(g, x0 + BAR_W - 26, 27, only, d.hudOneLayout ? 1f : 0.4f);
		}
	}

	/** True when the click was on the bar (then the editor doesn't get it). */
	private static boolean clickBar(WidgetsConfigurationScreen editor, int width, double mx, double my, int button) {
		if (button != 0) return false;
		int x0 = (width - BAR_W) / 2;
		if (mx < x0 || mx > x0 + BAR_W || my < 4) return false;
		VoidSettings.Data d = VoidSettings.get();
		if (my < 24) {
			d.hudOneLayout = !d.hudOneLayout;
			VoidSettings.save();
			return true;
		}
		HudWidget selected = editor.voidSelectedWidget();
		if (selected != null && my < 42) {
			String id = selected.getInternalID();
			if (!d.hudIslandOnly.remove(id)) d.hudIslandOnly.add(id);
			VoidSettings.save();
			return true;
		}
		return false;
	}

	/** Copies the layout of {@code source} to every other island (see the class description). */
	public static void sync(@Nullable Location source) {
		VoidSettings.Data d = VoidSettings.get();
		if (!d.hudOneLayout || source == null || !WidgetManager.ALLOWED_LOCATIONS.contains(source)) return;
		try {
			ScreenConfig from = WidgetManager.getScreenConfig(source);
			for (Location loc : WidgetManager.ALLOWED_LOCATIONS) {
				if (loc == source) continue;
				ScreenConfig to = WidgetManager.getScreenConfig(loc);
				for (WidgetManager.ScreenLayer layer : WidgetManager.ScreenLayer.values()) {
					LayerConfig src = from.get(layer);
					LayerConfig dst = to.get(layer);
					for (Map.Entry<String, WidgetConfig> e : src.widgets().entrySet()) {
						String id = e.getKey();
						if (d.hudIslandOnly.contains(id)) continue;
						HudWidget widget = WidgetManager.WIDGET_INSTANCES.get(id);
						if (widget == null || !widget.getInformation().available().test(loc)) continue;
						WidgetConfig cfg = e.getValue();
						dst.widgets().put(id, new WidgetConfig(cfg.config().map(JsonObject::deepCopy), cfg.position()));
					}
				}
				try {
					to.hiddenTabWidgets().clear();
					to.hiddenTabWidgets().addAll(from.hiddenTabWidgets());
				} catch (UnsupportedOperationException _) {
					// that island keeps its own hidden widgets
				}
			}
			WidgetManager.saveConfig();
		} catch (Exception e) {
			LogUtils.getLogger().warn("[Void] Could not copy the HUD layout to the other islands", e);
		}
	}
}
