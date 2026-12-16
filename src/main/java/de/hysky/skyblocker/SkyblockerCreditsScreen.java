package de.hysky.skyblocker;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.CommonColors;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.component.ResolvableProfile;

import de.hysky.skyblocker.annotations.Init;
import de.hysky.skyblocker.utils.CodecUtils;
import de.hysky.skyblocker.utils.scheduler.Scheduler;

public class SkyblockerCreditsScreen extends Screen {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Component TITLE = Component.literal("Demon Credits");
	private static final Identifier CREDITS_FILE = SkyblockerMod.id("credits.json");
	private static final Music SKYBLOCKER_CREDITS_MUSIC = new Music(SoundEvents.MUSIC_DISC_CREATOR, 0, 0, true);
	private static final Component SECTION_HEADING = Component.literal("================").withStyle(ChatFormatting.WHITE);
	private static final float SPEEDUP_FACTOR = 5f;
	private static final float SPEEDUP_FACTOR_FAST = 15f;
	private static final float UNMODIFIED_SCROLL_SPEED = 0.75f;
	private float scroll;
	private final List<FormattedCharSequence> lines = new ArrayList<>();
	private final List<Component> narratorComponents = new ArrayList<>();
	private final IntSet centredLines = new IntOpenHashSet();
	private final IntSet headingLines = new IntOpenHashSet();
	private boolean headingNext;
	private int totalScrollLength;
	private boolean speedupActive;
	private final IntSet speedupModifiers = new IntOpenHashSet();
	private float scrollSpeed;
	private int direction;
	private final @Nullable Screen parent;

	protected SkyblockerCreditsScreen(@Nullable Screen parent) {
		super(TITLE);
		this.direction = 1;
		this.scrollSpeed = UNMODIFIED_SCROLL_SPEED;
		this.parent = parent;
	}

	@Init
	public static void initClass() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, _) -> dispatcher.register(ClientCommands.literal(SkyblockerMod.NAMESPACE)
				.then(ClientCommands.literal("credits")
						.executes(Scheduler.queueOpenScreenCommand(() -> new SkyblockerCreditsScreen(null))))));
	}

	private float calculateScrollSpeed() {
		return this.speedupActive
				? UNMODIFIED_SCROLL_SPEED * (SPEEDUP_FACTOR + this.speedupModifiers.size() * SPEEDUP_FACTOR_FAST) * this.direction
						: UNMODIFIED_SCROLL_SPEED * this.direction;
	}

	@Override
	public void tick() {
		this.minecraft.getMusicManager().tick();
		this.minecraft.getSoundManager().tick(false);
		// Demon: scrolled by hand, so it never closes on its own
	}

	@Override
	public boolean keyPressed(KeyEvent keyEvent) {
		if (keyEvent.isUp()) {
			this.direction = -1;
		} else if (keyEvent.key() == InputConstants.KEY_LCONTROL || keyEvent.key() == InputConstants.KEY_RCONTROL) {
			this.speedupModifiers.add(keyEvent.key());
		} else if (keyEvent.key() == InputConstants.KEY_SPACE) {
			this.speedupActive = true;
		}

		this.scrollSpeed = this.calculateScrollSpeed();
		return super.keyPressed(keyEvent);
	}

	@Override
	public boolean keyReleased(KeyEvent keyEvent) {
		if (keyEvent.isUp()) {
			this.direction = 1;
		}

		if (keyEvent.key() == InputConstants.KEY_SPACE) {
			this.speedupActive = false;
		} else if (keyEvent.key() == InputConstants.KEY_LCONTROL || keyEvent.key() == InputConstants.KEY_RCONTROL) {
			this.speedupModifiers.remove(keyEvent.key());
		}

		this.scrollSpeed = this.calculateScrollSpeed();
		return super.keyReleased(keyEvent);
	}

	@Override
	public void init() {
		if (this.lines.isEmpty()) {
			Credits credits = this.readCreditsFile();
			List<String> contributors = SkyblockerMod.SKYBLOCKER_MOD.getMetadata().getContributors().stream()
					.map(Person::getName)
					.toList();

			// Demon: Demon's own credits first, then everything from Skyblocker
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Demon").withStyle(ChatFormatting.LIGHT_PURPLE), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(Component.literal("Made by Grundsteuer").withStyle(ChatFormatting.WHITE), true, true);
			this.addEmptyLine();
			this.addCreditsLine(Component.literal("A fork of Skyblocker - every Skyblocker feature").withStyle(ChatFormatting.GRAY), true, true);
			this.addCreditsLine(Component.literal("and the base of this mod are the work of").withStyle(ChatFormatting.GRAY), true, true);
			this.addCreditsLine(Component.literal("the Skyblocker team, listed below.").withStyle(ChatFormatting.GRAY), true, true);
			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(Component.literal("Thanks to").withStyle(ChatFormatting.YELLOW), true, true);
			this.addEmptyLine();
			String[][] thanks = {
					{"DyeAddons by Anlg", "dye data and formulas (Apache-2.0)"},
					{"SBO by SkyblockOverhaul", "idea: Tracking from /stats (Apache-2.0)"},
					{"SkyHanni", "ideas for the RNG Meter and the slayer profit tracker"},
					{"SkyHanni-REPO", "slayer profit item list (MIT)"},
					{"SkyHelper-Networth", "where Hypixel keeps wardrobe and toolkits"}};
			for (String[] t : thanks) {
				this.addCreditsLine(Component.literal(t[0]).withStyle(ChatFormatting.WHITE), true, true);
				this.addCreditsLine(Component.literal(t[1]).withStyle(ChatFormatting.GRAY), true, true);
				this.addEmptyLine();
			}
			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Skyblocker").withStyle(ChatFormatting.GOLD), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Authors").withStyle(ChatFormatting.YELLOW), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			for (Author author : credits.authors()) {
				this.addCreditsLine(author.asText(), true, true);
				this.addEmptyLine();
			}

			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Creative Team").withStyle(ChatFormatting.YELLOW), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			for (String member : credits.creativeTeam()) {
				this.addCreditsLine(Component.literal(member).withStyle(ChatFormatting.WHITE), false, true);
				this.addEmptyLine();
			}

			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Code Contributors").withStyle(ChatFormatting.YELLOW), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			// Demon: three names per line, so the list isn't endless
			for (int c = 0; c < contributors.size(); c += 3) {
				String row = String.join("   ·   ", contributors.subList(c, Math.min(contributors.size(), c + 3)));
				this.addCreditsLine(Component.literal(row).withStyle(ChatFormatting.WHITE), true, true);
			}
			this.addCreditsLine(Component.literal("and any other code contributors not listed").withStyle(ChatFormatting.WHITE), false, true);
			this.addEmptyLine();

			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Translations").withStyle(ChatFormatting.YELLOW), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			for (Translation translation : credits.translations()) {
				this.addCreditsLine(Component.literal(translation.name()).withStyle(ChatFormatting.GRAY), false, true);

				for (String translator : translation.translators()) {
					Component text = Component.empty()
							.append("           ")
							.append(Component.literal(translator).withStyle(ChatFormatting.WHITE));
					this.addCreditsLine(text, false, true);
				}

				this.addEmptyLine();
			}

			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addCreditsLine(Component.literal("Libraries").withStyle(ChatFormatting.YELLOW), true, true);
			this.addCreditsLine(SECTION_HEADING, true, false);
			this.addEmptyLine();
			this.addEmptyLine();

			for (Library library : credits.libraries()) {
				Component libraryCreditText = Component.empty()
						.append("           ")
						.append(Component.literal(library.credit()).withStyle(ChatFormatting.WHITE));
				this.addCreditsLine(Component.literal(library.name()).withStyle(ChatFormatting.GRAY), false, true);
				this.addCreditsLine(libraryCreditText, false, true);
				this.addEmptyLine();
			}

			this.addEmptyLine();
			this.addEmptyLine();
			this.addCreditsLine(Component.literal("Special thanks to all of our users!").withStyle(ChatFormatting.YELLOW), true, true);

			this.totalScrollLength = this.lines.size() * 12;
		}
	}

	@Override
	public Component getNarrationMessage() {
		return CommonComponents.joinForNarration(this.narratorComponents.toArray(Component[]::new));
	}

	private Credits readCreditsFile() {
		try (BufferedReader reader = this.minecraft.getResourceManager().openAsReader(CREDITS_FILE)) {
			return Credits.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow();
		} catch (Exception e) {
			LOGGER.error("[Skyblocker Credits] Failed to load credits file.", e);
		}

		return Credits.EMPTY;
	}

	private void addEmptyLine() {
		// Demon: never two empty lines in a row
		if (!this.lines.isEmpty() && this.lines.getLast() == FormattedCharSequence.EMPTY) return;
		this.lines.add(FormattedCharSequence.EMPTY);
		this.narratorComponents.add(CommonComponents.EMPTY);
	}

	private void addCreditsLine(Component text, boolean centred, boolean narratable) {
		// Demon: no "=====" rules - the title between them becomes a glass bar instead
		if (text == SECTION_HEADING) {
			this.headingNext = !this.headingNext;
			return;
		}
		if (this.headingNext) this.headingLines.add(this.lines.size());
		if (centred) {
			this.centredLines.add(this.lines.size());
		}

		this.lines.add(text.getVisualOrderText());

		if (narratable) {
			this.narratorComponents.add(text);
		}
	}

	/**
	 * Demon: a glass panel instead of the scrolling vanilla-style credits. "◆ Demon" big in the accent colour on top,
	 * all credits under it, scrolled with the mouse wheel (the old scroll started below the screen, so it looked empty).
	 */
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		int pw = Math.min(480, this.width - 40);
		int x0 = (this.width - pw) / 2;
		int y0 = 16;
		int y1 = this.height - 16;
		de.hysky.skyblocker.voidmod.Glass.floating(graphics, x0, y0, x0 + pw, y1, 1f);
		// the name, like on the top left of the menu, just bigger
		Component name = Component.literal("◆ Demon").withStyle(ChatFormatting.BOLD);
		graphics.pose().pushMatrix();
		graphics.pose().translate(this.width / 2f, y0 + 12);
		graphics.pose().scale(2f, 2f);
		graphics.centeredText(this.font, name, 0, 0, de.hysky.skyblocker.voidmod.Glass.accent());
		graphics.pose().popMatrix();
		graphics.centeredText(this.font, Component.literal("Credits"), this.width / 2, y0 + 34, de.hysky.skyblocker.voidmod.Glass.TEXT_DIM);
		int top = y0 + 50;
		int bottom = y1 - 8;
		graphics.fill(x0 + 12, top - 4, x0 + pw - 12, top - 3, de.hysky.skyblocker.voidmod.Glass.argb(0.15f, 0xFFFFFF));

		int contentH = this.lines.size() * 12;
		float maxScroll = Math.max(0, contentH - (bottom - top));
		this.scroll = Math.max(0f, Math.min(maxScroll, this.scroll));
		graphics.enableScissor(x0, top, x0 + pw, bottom);
		int yPos = top - (int) this.scroll;
		for (int i = 0; i < this.lines.size(); i++) {
			if (yPos + 12 > top && yPos < bottom) {
				FormattedCharSequence line = this.lines.get(i);
				if (this.headingLines.contains(i)) {
					// a soft accent bar with the title, like the section headers in /demon
					int bx0 = x0 + 24;
					int bx1 = x0 + pw - 24;
					de.hysky.skyblocker.voidmod.Glass.round(graphics, bx0, yPos - 3, bx1, yPos + 11,
							de.hysky.skyblocker.voidmod.Glass.argb(0.16f, de.hysky.skyblocker.voidmod.Glass.accentRgb()));
					graphics.centeredText(this.font, line, this.width / 2, yPos, CommonColors.WHITE);
				} else if (this.centredLines.contains(i)) {
					graphics.centeredText(this.font, line, this.width / 2, yPos, CommonColors.WHITE);
				} else {
					graphics.text(this.font, line, x0 + 16, yPos, CommonColors.WHITE);
				}
			}
			yPos += 12;
		}
		graphics.disableScissor();
		if (maxScroll > 0 && this.scroll < maxScroll) {
			graphics.centeredText(this.font, Component.literal("scroll for more ↓"), this.width / 2, y1 - 10, de.hysky.skyblocker.voidmod.Glass.TEXT_DIM);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		this.scroll -= (float) verticalAmount * 24f;
		return true;
	}


	@Override
	protected void extractMenuBackground(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		float v = this.scroll * 0.5f;
		Screen.extractMenuBackgroundTexture(graphics, Screen.MENU_BACKGROUND, 0, 0, 0f, v, width, height);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	@Override
	public void removed() {
		this.minecraft.getMusicManager().stopPlaying(SKYBLOCKER_CREDITS_MUSIC);
	}

	@Override
	public Music getBackgroundMusic() {
		return SKYBLOCKER_CREDITS_MUSIC;
	}

	private record Credits(List<Author> authors, List<String> creativeTeam, List<Translation> translations, List<Library> libraries) {
		private static final Codec<Credits> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Author.CODEC.listOf().fieldOf("authors").forGetter(Credits::authors),
				Codec.STRING.listOf().fieldOf("creativeTeam").forGetter(Credits::creativeTeam),
				Translation.CODEC.listOf().fieldOf("translations").forGetter(Credits::translations),
				Library.CODEC.listOf().fieldOf("libraries").forGetter(Credits::libraries)
				).apply(instance, Credits::new));
		private static final Credits EMPTY = new Credits(List.of(new Author("Error", UUID.fromString("647ffd4c-f99c-4b06-a8f8-66cf1a587e57"), CommonColors.RED)), List.of(), List.of(), List.of());
	}

	private record Author(String name, UUID uuid, int colour) {
		private static final Codec<Author> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("name").forGetter(Author::name),
				UUIDUtil.STRING_CODEC.fieldOf("uuid").forGetter(Author::uuid),
				ExtraCodecs.STRING_RGB_COLOR.optionalFieldOf("colour", CommonColors.WHITE).forGetter(Author::colour)
				).apply(instance, Author::new));

		public Component asText() {
			// Preload profile so the texture is immediately available
			ResolvableProfile profile = ResolvableProfile.createUnresolved(this.uuid);
			Minecraft.getInstance().playerSkinRenderCache().lookup(profile);

			return Component.empty()
					.append(Component.object(new PlayerSprite(profile, true)))
					.append(Component.literal(" " + this.name).withColor(this.colour));
		}
	}

	private record Translation(String code, String name, List<String> translators) {
		private static final Codec<Translation> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("code").forGetter(Translation::code),
				Codec.STRING.fieldOf("name").forGetter(Translation::name),
				CodecUtils.sortedListCodec(Codec.STRING, String::compareToIgnoreCase).fieldOf("translators").forGetter(Translation::translators)
				).apply(instance, Translation::new));
	}

	private record Library(String name, String credit) {
		private static final Codec<Library> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("name").forGetter(Library::name),
				Codec.STRING.fieldOf("credit").forGetter(Library::credit)
				).apply(instance, Library::new));
	}
}
