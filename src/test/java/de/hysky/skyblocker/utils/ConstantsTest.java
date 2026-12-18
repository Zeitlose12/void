package de.hysky.skyblocker.utils;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class ConstantsTest {
	@BeforeAll
	static void beforeAll() {
		System.setProperty("skyblocker.iAmABoringPersonAndHateFun", "true");
	}

	@Test
	void testPrefix() {
		Assertions.assertEquals("◆ Demon » ", Constants.PREFIX.get().getString());
	}
}
