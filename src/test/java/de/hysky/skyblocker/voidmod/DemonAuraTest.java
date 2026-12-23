package de.hysky.skyblocker.voidmod;

import java.io.IOException;
import java.io.InputStream;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DemonAuraTest {
	@Test
	void modelsMatchTheList() throws IOException {
		try (InputStream in = DemonAuraTest.class.getResourceAsStream("/assets/skyblocker/demon/auras.bin")) {
			Assertions.assertNotNull(in);
			DemonAuraModels.Mesh[] meshes = DemonAuraModels.read(in);
			Assertions.assertEquals(DemonAuraMotion.Model.values().length, meshes.length);
			for (DemonAuraModels.Mesh m : meshes) {
				Assertions.assertTrue(m.quads() > 0);
				for (float f : m.at()) Assertions.assertTrue(Math.abs(f) < 40);
			}
		}
	}

	/** Every aura stays around the player and never needs too many pieces, whatever is chosen. */
	@Test
	void piecesStayNear() {
		for (DemonAuraMotion.Aura a : DemonAuraMotion.AURAS) {
			for (double t = 0; t < 60; t += 1.7) {
				int[] n = {0};
				DemonAuraMotion.draw(a.id(), t, 1.5, 1.25, 0xFFFFFF, new DemonAuraMotion.Out() {
					@Override
					public void piece(DemonAuraMotion.Model model, int color, double x, double y, double z, double rx, double ry, double rz, double scale) {
						n[0]++;
						Assertions.assertTrue(Math.hypot(x, z) < 32 && y > -3 && y < 48, a.id() + " " + model);
						Assertions.assertTrue(scale < 2.5);
					}

					@Override
					public void glow(double x, double y, double z, double size, double alpha, int color) {
						Assertions.assertTrue(alpha <= 1);
					}

					@Override
					public void flat(DemonAuraMotion.Flat kind, double y, double size, double turn, double alpha, int color) {
						Assertions.assertTrue(y > 0);
					}
				});
				Assertions.assertTrue(n[0] > 0 && n[0] < 130, a.id() + " " + n[0]);
			}
		}
	}

	@Test
	void looksFromTheServer() {
		DemonAuras.Look ok = DemonAuras.Look.fromJson(JsonParser.parseString("{\"id\":\"KOI\",\"color\":\"#FF6A2C\",\"amount\":999,\"speed\":1,\"size\":100}"));
		Assertions.assertNotNull(ok);
		Assertions.assertEquals(150, ok.amount());
		Assertions.assertEquals(30, ok.speed());
		Assertions.assertEquals(ok, DemonAuras.Look.fromJson(ok.toJson()));
		Assertions.assertNull(DemonAuras.Look.fromJson(JsonParser.parseString("{\"id\":\"WINGS\"}")));
		Assertions.assertNull(DemonAuras.Look.fromJson(JsonParser.parseString("[]")));
	}

	@Test
	void colours() {
		// a * picked + b, never over 255
		Assertions.assertEquals(0xFF336699, DemonAuraModels.color(0xFF000000, 0x336699));
		Assertions.assertEquals(0xFFFFFFFF, DemonAuraModels.color(0xFF808080, 0xFFFFFF));
	}
}
