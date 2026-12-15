package de.hysky.skyblocker.voidmod;

import java.lang.reflect.Method;

import net.minecraft.client.Minecraft;

/**
 * Typing into Demon's own text fields (search bars, name boxes, number fields).
 *
 * <p>From Minecraft 26.3 on (SDL input), typed letters only reach a screen while text input is switched on for it;
 * vanilla's EditBox does that when it gets focus. Demon draws its own fields, so its screens switch it on when they
 * open and off when they close. On 26.2 the game always delivers letters and there is nothing to switch, so this does
 * nothing there. Looked up once by name, so the same jar code works on both versions.
 */
public final class DemonTextInput {
	private static boolean looked;
	private static Method manager;
	private static Method start;
	private static Method stop;

	private DemonTextInput() {}

	private static Object manager() {
		if (!looked) {
			looked = true;
			try {
				manager = Minecraft.class.getMethod("textInputManager");
				Class<?> type = manager.getReturnType();
				start = type.getMethod("startTextInput", Object.class);
				stop = type.getMethod("stopTextInput", Object.class);
			} catch (ReflectiveOperationException | RuntimeException _) {
				manager = null; // 26.2: letters always arrive
			}
		}
		if (manager == null) return null;
		try {
			return manager.invoke(Minecraft.getInstance());
		} catch (ReflectiveOperationException | RuntimeException _) {
			return null;
		}
	}

	/** Call when a Demon screen with a text field opens (its init). */
	public static void start(Object owner) {
		Object m = manager();
		if (m == null) return;
		try {
			start.invoke(m, owner);
		} catch (ReflectiveOperationException | RuntimeException _) {
			// typing just stays off
		}
	}

	/** Call when that screen closes (its removed). Only stops it if this screen started it. */
	public static void stop(Object owner) {
		Object m = manager();
		if (m == null) return;
		try {
			stop.invoke(m, owner);
		} catch (ReflectiveOperationException | RuntimeException _) {
			// nothing to stop
		}
	}
}
