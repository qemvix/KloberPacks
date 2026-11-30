package com.kloberpacks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Opens a screen through this Minecraft release's UI entry point. */
public final class VersionScreenOpen {
	public static void open(Minecraft client, Screen screen) {
		client.gui.setScreen(screen);
	}

	private VersionScreenOpen() {
	}
}
