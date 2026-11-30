package com.kloberpacks.client.keybind;

import com.kloberpacks.KloberPacks;
import com.kloberpacks.client.VersionKeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * KloberPacks key bindings, registered through the vanilla key-binding system so they appear in
 * Controls and can be rebound like anything else.
 *
 * <p>No keyboard polling: the click counts are consumed from {@link KeyMapping#consumeClick()} in the
 * client tick, which is the supported way to react to a binding.
 */
public final class KloberKeybinds {
	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.withDefaultNamespace("key.categories." + KloberPacks.MOD_ID));

	public static final KeyMapping OPEN_CUSTOMIZER = register("key." + KloberPacks.MOD_ID + ".open",
			InputConstants.KEY_K);
	public static final KeyMapping TOGGLE_ALL = register("key." + KloberPacks.MOD_ID + ".toggle_all",
			InputConstants.KEY_J);
	public static final KeyMapping OPEN_EDITOR = register("key." + KloberPacks.MOD_ID + ".editor",
			InputConstants.UNKNOWN.getValue());

	private KloberKeybinds() {
	}

	private static KeyMapping register(String name, int key) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(name,
				VersionKeyMapping.KEYBOARD_TYPE, key, CATEGORY));
	}
}
