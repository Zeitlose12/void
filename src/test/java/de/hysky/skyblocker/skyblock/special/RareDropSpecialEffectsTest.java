package de.hysky.skyblocker.skyblock.special;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import de.hysky.skyblocker.utils.SkyBlockIcons;

public class RareDropSpecialEffectsTest {

	@Test
	void dugOutTreasure() {
		Assertions.assertEquals("Braided Griffin Feather", RareDropSpecialEffects.dropName("RARE DROP! You dug out a Braided Griffin Feather!"));
		Assertions.assertEquals("Mythos Fragment", RareDropSpecialEffects.dropName("RARE DROP! You dug out a Mythos Fragment!"));
	}

	@Test
	void mobDrops() {
		Assertions.assertEquals("Enchanted Book (Looting VII", RareDropSpecialEffects.dropName("RARE DROP! Enchanted Book (Looting VII) (+" + 340 + " " + SkyBlockIcons.MAGIC_FIND + " Magic Find)"));
		Assertions.assertEquals("Brain Food", RareDropSpecialEffects.dropName("RARE DROP! Brain Food (+340% ✯ Magic Find)"));
		Assertions.assertEquals("Crown of Greed", RareDropSpecialEffects.dropName("RARE DROP! Crown of Greed (+251 Magic Find)"));
		Assertions.assertEquals("Minos Relic", RareDropSpecialEffects.dropName("RARE DROP! Minos Relic"));
	}

	@Test
	void otherMessages() {
		Assertions.assertNull(RareDropSpecialEffects.dropName("Party > Alice: RARE DROP! Minos Relic"));
		Assertions.assertNull(RareDropSpecialEffects.dropName("Wow! You dug out 20,000 coins!"));
	}

	@Test
	void enchantSpelling() {
		Assertions.assertEquals(RareDropSpecialEffects.enchantKey("Looting VII"), RareDropSpecialEffects.enchantKey("Looting 7"));
		Assertions.assertEquals(RareDropSpecialEffects.enchantKey("Turbo-Wheat V"), RareDropSpecialEffects.enchantKey("Turbo Wheat 5"));
		Assertions.assertNotEquals(RareDropSpecialEffects.enchantKey("Looting VI"), RareDropSpecialEffects.enchantKey("Looting VII"));
	}
}
