package com.kloberpacks.client;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Keyboard type used when registering key bindings.
 *
 * <p>26.x keeps Mojang's {@code InputConstants.Type}; the adapter exists so a future release that
 * moves to a different key abstraction only needs one file changed per target.
 */
public final class VersionKeyMapping {
	public static final InputConstants.Type KEYBOARD_TYPE = InputConstants.Type.KEYBOARD;

	private VersionKeyMapping() {
	}
}
