package de.hysky.skyblocker.voidmod;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.Style;

public class DemonNameBoxTest {
	/** Box pieces move on by their width + 1, steps back by their number: together a middle piece must end where it began. */
	@Test
	void middleEndsWhereItBegan() {
		for (int width = 1; width <= 25; width++) {
			int x = 0;
			int right = 0;
			for (char c : DemonNameBox.middle('\uE020', width).toCharArray()) {
				if (c >= '\uE100') {
					x -= c - '\uE100';
				} else {
					int w = c - '\uE020' - 1;
					Assertions.assertTrue(w >= 1 && w <= 10);
					right = x + w;
					x += w + 1;
				}
			}
			Assertions.assertEquals(0, x);
			Assertions.assertEquals(width, right);
		}
	}

	@Test
	void bracketsAreReplaced() {
		Assertions.assertEquals("545", DemonNameBox.inside("[545]"));
		Assertions.assertEquals("MVP+", DemonNameBox.inside("[MVP+]"));
		Assertions.assertEquals("Grundsteuer", DemonNameBox.inside("Grundsteuer"));
	}

	@Test
	void readableLetters() {
		Assertions.assertTrue(DemonNameBox.bright(new int[]{0xFFFF55, 0xFFFFFF}, true));
		Assertions.assertFalse(DemonNameBox.bright(new int[]{0xFF6AD5, 0xC77DFF, 0x9B6BFF}, true));
	}

	@Test
	void unknownBoxIsNone() {
		DemonNameLook.Look look = DemonNameLook.fromJson("{\"name\":{\"colors\":[\"#FF6AD5\"],\"box\":\"SOMETHING\"},\"rank\":{\"box\":\"PILL\",\"small\":true}}");
		Assertions.assertNotNull(look);
		Assertions.assertEquals("NONE", look.name.box);
		Assertions.assertEquals("PILL", look.rank.box);
		Assertions.assertTrue(look.rank.small);
		Assertions.assertEquals("PILL", look.copy().rank.box);
	}

	@Test
	void plainNamesStayAsTheyWere() {
		DemonNameLook.Part p = new DemonNameLook.Part();
		p.colors = List.of("#FF6AD5", "#9B6BFF");
		Assertions.assertEquals("Grundsteuer", DemonNameLook.paint("Grundsteuer", p, 0, Style.EMPTY).getString());
	}

	/** Minecraft refuses a whole font if a sheet's ascent is more than its height - then every letter is an empty box. */
	@Test
	void fontsLoad() throws java.io.IOException {
		for (String name : new String[]{"demon_box", "demon_box_small"}) {
			try (java.io.InputStream in = DemonNameBoxTest.class.getResourceAsStream("/assets/skyblocker/font/" + name + ".json")) {
				Assertions.assertNotNull(in);
				com.google.gson.JsonObject font = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
				for (com.google.gson.JsonElement e : font.getAsJsonArray("providers")) {
					com.google.gson.JsonObject p = e.getAsJsonObject();
					if (!p.get("type").getAsString().equals("bitmap")) continue;
					Assertions.assertTrue(p.get("ascent").getAsInt() <= p.get("height").getAsInt(), name + " " + p.get("file"));
				}
			}
		}
	}
}
