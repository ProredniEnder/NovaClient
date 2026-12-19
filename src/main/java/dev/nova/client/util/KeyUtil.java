package dev.nova.client.util;

import com.mojang.blaze3d.platform.InputConstants;

/** Pomožne funkcije za tipke (GLFW key code <-> ime). */
public final class KeyUtil {
	public static final int NONE = -1;

	private KeyUtil() {
	}

	public static String keyName(int code) {
		if (code <= 0) {
			return "None";
		}
		try {
			return InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
		} catch (Throwable t) {
			return "Key " + code;
		}
	}
}
