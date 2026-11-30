package com.kloberpacks.config;

import com.kloberpacks.util.Json;
import com.kloberpacks.util.Log;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads and writes {@code config/kloberpacks.json}.
 *
 * <p>Two rules drive the design. First, the game must never fail to start because of this file: a
 * missing, empty, truncated or invalid-JSON file is logged, moved aside as
 * {@code kloberpacks.json.corrupt-<n>}, and defaults are used instead. Second, a crash mid-write must
 * not leave a half-written config, so saving writes a temporary file and moves it into place,
 * falling back to a plain replace on filesystems without atomic moves.
 */
public final class ConfigManager {
	private static final String FILE_NAME = "kloberpacks.json";

	private final Path file;
	private KloberConfig config = KloberConfig.createDefault();
	private boolean dirty;
	private boolean lastLoadFailed;
	private String lastLoadError;

	public ConfigManager(Path gameDirectory) {
		this.file = gameDirectory.resolve("config").resolve(FILE_NAME);
	}

	public Path file() {
		return this.file;
	}

	public KloberConfig config() {
		return this.config;
	}

	public boolean isDirty() {
		return this.dirty;
	}

	public boolean lastLoadFailed() {
		return this.lastLoadFailed;
	}

	public String lastLoadError() {
		return this.lastLoadError;
	}

	/** Called for every mutation so the screen can flush once instead of on every click. */
	public void markDirty() {
		this.dirty = true;
	}

	public void load() {
		this.lastLoadFailed = false;
		this.lastLoadError = null;
		if (!Files.isRegularFile(this.file)) {
			if (Files.exists(this.file)) {
				Log.get().warn("Config path {} exists but is not a regular file, using defaults", this.file);
				this.lastLoadFailed = true;
				this.lastLoadError = "not a file";
			} else {
				Log.get().info("No config at {}, creating defaults on first save", this.file);
			}
			this.config = KloberConfig.createDefault();
			this.dirty = true;
			return;
		}

		String text;
		try {
			text = Files.readString(this.file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			Log.get().error("Could not read config {}", this.file, e);
			this.lastLoadFailed = true;
			this.lastLoadError = e.getMessage();
			this.config = KloberConfig.createDefault();
			return;
		}

		try {
			Map<String, Object> raw = text.isBlank() ? new LinkedHashMap<>() : Json.parseObject(text);
			if (raw.isEmpty()) {
				throw new Json.JsonException("document is empty");
			}
			int declared = Json.integer(raw, "version", 1);
			this.config = KloberConfig.fromJson(raw);
			Log.get().info("Loaded config (file version {}, {} selections, {} presets)",
					declared, this.config.selections().size(), this.config.presets().size());
			this.dirty = false;
		} catch (RuntimeException e) {
			Path quarantined = quarantine(e.getMessage());
			Log.get().error("Config {} is invalid ({}). Moved to {}; using defaults", this.file, e.getMessage(),
					quarantined);
			this.lastLoadFailed = true;
			this.lastLoadError = e.getMessage();
			this.config = KloberConfig.createDefault();
			this.dirty = true;
		}
	}

	private Path quarantine(String reason) {
		for (int i = 1; i <= 20; i++) {
			Path candidate = this.file.resolveSibling(FILE_NAME.replace(".json", ".corrupt-" + i + ".json"));
			if (!Files.exists(candidate)) {
				try {
					Files.move(this.file, candidate, StandardCopyOption.REPLACE_EXISTING);
					return candidate;
				} catch (IOException e) {
					Log.get().error("Could not move corrupt config out of the way", e);
				}
			}
		}
		return this.file;
	}

	/** @return true when the configuration reached disk */
	public boolean save() {
		return save(true);
	}

	/**
	 * @param force write even when nothing changed since the last successful save
	 */
	public synchronized boolean save(boolean force) {
		if (!force && !this.dirty) {
			return true;
		}
		try {
			Files.createDirectories(this.file.getParent());
			Path temp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
			Files.writeString(temp, this.config.toJsonString(), StandardCharsets.UTF_8);
			try {
				Files.move(temp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
			}
			this.dirty = false;
			return true;
		} catch (IOException e) {
			Log.get().error("Could not save config to {}", this.file, e);
			return false;
		}
	}

	/** Replace the whole state (used by tests and by "Reset to Default"). */
	public void replace(KloberConfig replacement) {
		this.config = replacement == null ? KloberConfig.createDefault() : replacement;
		this.dirty = true;
	}
}
