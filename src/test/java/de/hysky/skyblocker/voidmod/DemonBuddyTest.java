package de.hysky.skyblocker.voidmod;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DemonBuddyTest {
	private static Map<String, DemonAuraModels.Mesh> models() throws IOException {
		try (InputStream in = DemonBuddyTest.class.getResourceAsStream("/assets/skyblocker/demon/buddy.bin")) {
			Assertions.assertNotNull(in);
			return DemonBuddyModels.read(in);
		}
	}

	/** Every model an animation or a piece of clothing asks for is in the file, and everything stays near the buddy. */
	@Test
	void everythingHasAModel() throws IOException {
		Map<String, DemonAuraModels.Mesh> all = models();
		Set<String> wanted = new HashSet<>();
		for (DemonBuddyMotion.Anim a : DemonBuddyMotion.ANIMS) {
			for (double t = 0; t < 12; t += 0.07) {
				DemonBuddyMotion.Pose p = DemonBuddyMotion.pose(a.id(), t, (shape, x, y, z, size, _, _, _) -> {
					wanted.add("fx_" + shape);
					Assertions.assertTrue(Math.abs(x) < 30 && Math.abs(z) < 30 && y > -20 && y < 45, a.id());
					Assertions.assertTrue(size < 9, a.id());
				});
				for (String k : new String[]{"_L", "_D", "_K"}) wanted.add("body_" + p.face + k);
				if (p.tool != null) wanted.add("tool_" + p.tool);
				if (p.prop != null) wanted.add("prop_" + p.prop);
				if (p.line != null) wanted.add("line");
				Assertions.assertTrue(p.sy > 0.5 && p.sy < 1.5, a.id());
			}
		}
		for (String k : new String[]{"_L", "_D", "_K"}) wanted.addAll(Set.of("arm" + k, "foot" + k, "tip" + k));
		for (DemonBuddyLook.Wear w : DemonBuddyLook.HATS) wanted.add("hat_" + w.id());
		for (DemonBuddyLook.Wear w : DemonBuddyLook.FACES) wanted.add("face_" + w.id());
		for (DemonBuddyLook.Wear w : DemonBuddyLook.NECKS) wanted.addAll(Set.of("neck_" + w.id(), "neck_" + w.id() + "_skin"));
		for (String w : wanted) Assertions.assertTrue(all.containsKey(w), w);
	}

	@Test
	void looksFromTheServer() {
		DemonBuddyLook ok = new DemonBuddyLook(true, 0x74A12E, "Grundsteuer", "santa", "", "scarf", 100, false);
		Assertions.assertEquals(ok, DemonBuddyLook.fromJson(ok.toJson()));
		DemonBuddyLook odd = DemonBuddyLook.fromJson(JsonParser.parseString("{\"mini\":false,\"color\":\"#123456\",\"skin\":\"bad name!\",\"hat\":\"x\",\"face\":\"\",\"neck\":\"\",\"size\":9999,\"left\":true}"));
		Assertions.assertNotNull(odd);
		Assertions.assertEquals("", odd.skin());
		Assertions.assertEquals("", odd.hat());
		Assertions.assertEquals(150, odd.size());
		Assertions.assertNull(DemonBuddyLook.fromJson(JsonParser.parseString("{\"mini\":1}")));
	}

	/** Settings survive saving, and broken ones are repaired instead of crashing. */
	@Test
	void settings() {
		Gson gson = new Gson();
		DemonBuddySettings s = new DemonBuddySettings();
		Assertions.assertFalse(s.on);
		s.when.put("mining", "dance");
		DemonBuddySettings back = gson.fromJson(gson.toJson(s), DemonBuddySettings.class).clean();
		Assertions.assertEquals(8, back.buttons.size());
		Assertions.assertEquals("dance", back.animation("mining"));
		Assertions.assertEquals("fish", back.animation("fishing"));
		DemonBuddySettings broken = gson.fromJson("{\"buttons\":[null,{\"name\":\"x\"}],\"lines\":null,\"idle\":null,\"when\":null}", DemonBuddySettings.class).clean();
		Assertions.assertEquals(1, broken.buttons.size());
		Assertions.assertEquals(0, broken.lines.size());
		for (String[] w : DemonBuddySettings.WHEN.values()) Assertions.assertTrue(Set.of("random", "playful").contains(w[1]) || DemonBuddyMotion.byId(w[1]) != null, w[1]);
		for (String i : DemonBuddySettings.IDLE) Assertions.assertNotNull(DemonBuddyMotion.byId(i));
	}

	@Test
	void seasons() {
		Assertions.assertEquals("santa", DemonBuddySettings.seasonHat(LocalDate.of(2026, 12, 24)));
		Assertions.assertEquals("pumpkin", DemonBuddySettings.seasonHat(LocalDate.of(2026, 10, 31)));
		Assertions.assertEquals("", DemonBuddySettings.seasonHat(LocalDate.of(2026, 7, 1)));
		// Easter Sunday 2027 is March 28
		Assertions.assertEquals("bunny", DemonBuddySettings.seasonHat(LocalDate.of(2027, 3, 28)));
		Assertions.assertEquals("", DemonBuddySettings.seasonHat(LocalDate.of(2027, 3, 30)));
	}

	/** The cursor jumps over a whole {value}, and never leaves the text. */
	@Test
	void cursor() {
		String t = "a {time} b";
		Assertions.assertEquals(8, DemonBuddyText.right(t, 2));
		Assertions.assertEquals(2, DemonBuddyText.left(t, 8));
		Assertions.assertEquals(2, DemonBuddyText.left(t, 5));
		Assertions.assertEquals(9, DemonBuddyText.right(t, 8));
		Assertions.assertEquals(8, DemonBuddyText.left(t, 9));
		Assertions.assertEquals(0, DemonBuddyText.left(t, 0));
		Assertions.assertEquals(t.length(), DemonBuddyText.right(t, t.length()));
	}

	/** Every value says what it counts. */
	@Test
	void counts() {
		Assertions.assertEquals(DemonBuddyText.VALUES.keySet(), DemonBuddyText.COUNTS.keySet());
	}
}
