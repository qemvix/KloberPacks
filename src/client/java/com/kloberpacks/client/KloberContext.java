package com.kloberpacks.client;

import com.kloberpacks.client.discovery.TextureDiscovery;
import com.kloberpacks.client.gui.ThumbnailCache;
import com.kloberpacks.client.pack.GeneratedPackManager;
import com.kloberpacks.client.pack.PackActivator;
import com.kloberpacks.client.pack.PresetPackService;
import com.kloberpacks.client.preview.PreviewTextures;
import com.kloberpacks.config.ConfigManager;
import com.kloberpacks.util.Log;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/**
 * Owns the mod's singletons.
 *
 * <p>There is exactly one instance per client, created during client initialisation and reachable
 * through {@link #get()}. Everything else takes dependencies in its constructor, so the services are
 * individually testable and nothing reaches for a global.
 */
public final class KloberContext {
	private static KloberContext instance;

	private final Path gameDirectory;
	private final ConfigManager config;
	private final PresetPackService presets;
	private final GeneratedPackManager generatedPack;
	private final PackActivator activator;
	private final TextureDiscovery discovery;
	private final ThumbnailCache thumbnails;
	private final PreviewTextures preview;

	private KloberContext() {
		this.gameDirectory = FabricLoader.getInstance().getGameDir();
		this.config = new ConfigManager(this.gameDirectory);
		this.config.load();
		this.presets = new PresetPackService(this.gameDirectory);
		this.generatedPack = new GeneratedPackManager(this.gameDirectory, this.presets);
		this.activator = new PackActivator(Minecraft.getInstance(), this.generatedPack, this.presets);
		this.discovery = new TextureDiscovery(Minecraft.getInstance(), this.presets, this.generatedPack);
		this.thumbnails = new ThumbnailCache(Minecraft.getInstance(), this.generatedPack);
		this.preview = new PreviewTextures(Minecraft.getInstance(), this.generatedPack);
	}

	public static synchronized KloberContext get() {
		if (instance == null) {
			instance = new KloberContext();
			Log.get().info("KloberPacks services ready (game directory {})", instance.gameDirectory);
		}
		return instance;
	}

	public Path gameDirectory() {
		return this.gameDirectory;
	}

	public ConfigManager config() {
		return this.config;
	}

	public PresetPackService presets() {
		return this.presets;
	}

	public GeneratedPackManager generatedPack() {
		return this.generatedPack;
	}

	public PackActivator activator() {
		return this.activator;
	}

	public TextureDiscovery discovery() {
		return this.discovery;
	}

	public ThumbnailCache thumbnails() {
		return this.thumbnails;
	}

	public PreviewTextures previewTextures() {
		return this.preview;
	}

	/** Called after a resource reload: cached stack contents are no longer trustworthy. */
	public void onReload() {
		this.preview.invalidateOnReload();
		this.discovery.invalidate();
		this.thumbnails.clear();
		this.presets.invalidateIndex();
	}
}
