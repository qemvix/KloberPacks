package com.kloberpacks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Opens a screen through this Minecraft release's UI entry point.
 *
 * <p>26.1 still assigns screens on {@code Minecraft} itself; 26.2 moved the setter onto {@code Gui}.
 */
public final class VersionScreenOpen {
	public static void open(Minecraft client, Screen screen) {
		client.setScreen(screen);
	}

	private VersionScreenOpen() {
	}
}
