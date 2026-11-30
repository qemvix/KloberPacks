package com.kloberpacks.client;

import com.kloberpacks.KloberPacks;
import com.kloberpacks.client.gui.PixelEditorScreen;
import com.kloberpacks.client.gui.TextureCustomizerScreen;
import com.kloberpacks.client.keybind.KloberKeybinds;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.util.Log;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Client entry point.
 *
 * <p>KloberPacks is client-only: {@code fabric.mod.json} declares {@code environment: client}, there
 * is no mod entry point on the server side, and nothing here sends a packet. Texture customisation is
 * local by design, so a vanilla or Fabric server that has never heard of this mod works unchanged.
 */
public final class KloberPacksClient implements ClientModInitializer {
	private static KloberPacksClient instance;

	private KloberContext context;
	private OverrideApplier applier;
	private List<String> lastSelectedPacks = List.of();
	private boolean initialised;

	@Override
	public void onInitializeClient() {
		instance = this;
		// Key bindings are registered immediately so Controls shows them even if the service layer is
		// busy; the heavier setup (preset extraction, config load) happens on the first client tick,
		// when the game directory and resource manager are guaranteed to exist.
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		Log.get().info("{} initialised (client-only, keybind category {})", KloberPacks.MOD_NAME,
				KloberKeybinds.CATEGORY.id());
	}

	public static KloberPacksClient getInstance() {
		return instance;
	}

	public OverrideApplier applier() {
		bootstrap();
		return this.applier;
	}

	private void bootstrap() {
		if (this.initialised) {
			return;
		}
		this.initialised = true;
		this.context = KloberContext.get();
		this.applier = new OverrideApplier(this.context);
		int presets = this.context.presets().initialise();
		Log.get().info("Preset packs available: {}", presets);
	}

	private void tick(Minecraft client) {
		if (!this.initialised) {
			// Do the setup once the game loop is running rather than during initialisation, when the
			// resource-pack directory is not necessarily resolvable yet.
			bootstrap();
		}
		detectExternalReload(client);
		while (KloberKeybinds.OPEN_CUSTOMIZER.consumeClick()) {
			VersionScreenOpen.open(client, new TextureCustomizerScreen());
		}
		while (KloberKeybinds.TOGGLE_ALL.consumeClick()) {
			toggleAll(client);
		}
		while (KloberKeybinds.OPEN_EDITOR.consumeClick()) {
			VersionScreenOpen.open(client, new PixelEditorScreen(null, null));
		}
	}

	private void toggleAll(Minecraft client) {
		KloberConfig config = this.context.config().config();
		boolean enable = !config.isGlobalEnabled();
		OverrideApplier.Report report = this.applier.setGlobalEnabled(enable);
		String message = (enable ? "KloberPacks: custom textures ON" : "KloberPacks: custom textures OFF");
		if (report.hasProblems()) {
			message += " (" + report.problems().size() + " warning(s))";
		}
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.literal(message));
		}
	}

	/**
	 * Invalidate caches when something else changed the pack list (the vanilla pack menu, a server
	 * resource pack, a mod adding packs). Reading the selected ids once per tick is a cheap integer
	 * comparison against a small list, and it is what keeps the browser honest after a reload.
	 */
	private void detectExternalReload(Minecraft client) {
		try {
			List<String> selected = client.getResourcePackRepository().getSelectedIds().stream().toList();
			if (!selected.equals(this.lastSelectedPacks)) {
				this.lastSelectedPacks = selected;
				if (this.context != null) {
					this.context.onReload();
				}
			}
		} catch (RuntimeException e) {
			Log.get().debug("Pack-list watch unavailable: {}", e.getMessage());
		}
	}
}
