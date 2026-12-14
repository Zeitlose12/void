package de.hysky.skyblocker.skyblock.dwarven.profittrackers;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.ObjectImmutableList;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;

import de.hysky.skyblocker.annotations.RegisterWidget;
import de.hysky.skyblocker.config.screens.powdertracker.PowderFilterConfigScreen;
import de.hysky.skyblocker.skyblock.tabhud.config.OptionWidgetCollector;
import de.hysky.skyblocker.skyblock.tabhud.widget.HudWidget;
import de.hysky.skyblocker.utils.Formatters;
import de.hysky.skyblocker.utils.Location;

@RegisterWidget
public class PowderMiningWidget extends HudWidget {
	private static final Minecraft CLIENT = Minecraft.getInstance();
	public static PowderMiningWidget INSTANCE;

	public PowderMiningWidget() {
		super(new Information("powder_mining_tracker", Component.translatable("skyblocker.powderTracker"), Location.CRYSTAL_HOLLOWS));
		INSTANCE = this;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, float delta) {
		var set = PowderMiningTracker.getShownRewards().object2IntEntrySet();
		if (set.isEmpty()) {
			w = h = 0;
			return;
		}

		if (de.hysky.skyblocker.voidmod.VoidHudStyle.ENABLED) {
			demon(graphics, set);
			return;
		}
		int tempY = 0;
		int maxWidth = 0;

		for (Object2IntMap.Entry<Component> entry : set) {
			Component price = Component.literal(Formatters.INTEGER_NUMBERS.format(entry.getIntValue())).withColor(CommonColors.WHITE);
			Component text = entry.getKey().copy().append(" ").append(price);
			graphics.text(CLIENT.font, text, 0, tempY, CommonColors.WHITE);

			tempY += 10;
			int width = CLIENT.font.width(text);
			if (width > maxWidth) maxWidth = width;
		}
		tempY += 10;
		graphics.text(CLIENT.font, Component.translatable("skyblocker.powderTracker.profit", Formatters.DOUBLE_NUMBERS.format(PowderMiningTracker.getProfit())).withStyle(ChatFormatting.GOLD), 0, tempY, CommonColors.WHITE);

		w = maxWidth;
		h = tempY + 10;
	}

	private static final Component DEMON_TITLE = Component.literal("Powder Mining");

	/** Demon: glass frame, names left, amounts right, profit under a line. */
	private void demon(GuiGraphicsExtractor graphics, it.unimi.dsi.fastutil.objects.ObjectSet<Object2IntMap.Entry<Component>> set) {
		net.minecraft.client.gui.Font font = CLIENT.font;
		int nameW = 0;
		int valueW = 0;
		for (Object2IntMap.Entry<Component> entry : set) {
			nameW = Math.max(nameW, font.width(entry.getKey()));
			valueW = Math.max(valueW, font.width(Formatters.INTEGER_NUMBERS.format(entry.getIntValue())));
		}
		String profit = Formatters.DOUBLE_NUMBERS.format(PowderMiningTracker.getProfit()) + " coins";
		Component profitLabel = Component.literal("Profit");
		nameW = Math.max(nameW, font.width(profitLabel));
		valueW = Math.max(valueW, font.width(profit));
		int pad = 6;
		w = Math.max(pad + nameW + 12 + valueW + pad, font.width(DEMON_TITLE) + 20);
		h = 14 + set.size() * 10 + 6 + 10 + 4;
		de.hysky.skyblocker.voidmod.VoidHudStyle.frame(graphics, w, h, DEMON_TITLE, 0x5DCAA5, true, 0.75f, true);
		int y = 14;
		for (Object2IntMap.Entry<Component> entry : set) {
			graphics.text(font, entry.getKey(), pad, y, CommonColors.WHITE, false);
			String v = Formatters.INTEGER_NUMBERS.format(entry.getIntValue());
			graphics.text(font, Component.literal(v), w - pad - font.width(v), y, CommonColors.WHITE, false);
			y += 10;
		}
		graphics.fill(pad, y + 1, w - pad, y + 2, 0x30FFFFFF);
		y += 5;
		graphics.text(font, profitLabel, pad, y, 0xFF8A8F9C, false);
		graphics.text(font, Component.literal(profit), w - pad - font.width(profit), y, 0xFFFAC775, false);
	}

	@Override
	protected void extractWidgetRenderStateForConfig(GuiGraphicsExtractor graphics, float delta) {
		extractWidgetRenderState(graphics, delta);
	}

	@Override
	public void getOptionWidgets(OptionWidgetCollector collector) {
		super.getOptionWidgets(collector);
		collector.addWidget(Button.builder(
						Component.translatable("skyblocker.config.mining.crystalHollows.powderTrackerFilter"),
						_ -> Minecraft.getInstance().gui.setScreen(new PowderFilterConfigScreen(collector.configScreen(), new ObjectImmutableList<>(PowderMiningTracker.getName2IdMap().keySet()))))
				.tooltip(Tooltip.create(Component.translatable("skyblocker.config.mining.crystalHollows.powderTrackerFilter.@Tooltip")))
				.build());
	}
}
