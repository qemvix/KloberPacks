package com.kloberpacks.client;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Keyboard type used when registering key bindings.
 *
 * <p>26.1 still spells GLFW's key type KEYSYM (26.3 renamed it to KEYBOARD), so the adapter keeps the
 * shared keybind code free of release-specific names.
 */
public final class VersionKeyMapping {
	public static final InputConstants.Type KEYBOARD_TYPE = InputConstants.Type.KEYSYM;

	private VersionKeyMapping() {
	}
}
