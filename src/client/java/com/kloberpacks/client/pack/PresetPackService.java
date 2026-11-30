package com.kloberpacks.client.pack;

import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.presets.PresetManifest;
import com.kloberpacks.util.Log;
import com.kloberpacks.util.ZipUtil;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * Owns the bundled texture-pack presets.
 *
 * <p>Each preset is a normal resource-pack archive. The pristine copy lives in
 * {@code config/kloberpacks/presets/} (extracted from the mod jar on first run, so it can always be
 * restored), and a preset is *mounted* by copying that archive into the game's resource-pack folder
 * under a clearly-labelled name. Mounting rather than re-packing means:
 * <ul>
 *   <li>Minecraft's own loader handles the archive, including {@code .mcmeta} animations, atlases and
 *       overlays, so nothing about a community pack is silently dropped;</li>
 *   <li>applying a preset costs a file copy instead of thousands;</li>
 *   <li>the player can see and remove the exact pack KloberPacks added.</li>
 * </ul>
 * KloberPacks' own overrides are layered above the mounted preset by {@link PackActivator}, so a
 * preset never overwrites unrelated content.
 */
public final class PresetPackService {
	private static final String PRESET_FOLDER = "assets/kloberpacks/presets/";

	private final Path gameDirectory;
	private final Path resourcePackDirectory;
	private final Path storeDirectory;
	private final List<PresetDefinition> definitions = new ArrayList<>();
	private final Map<String, PresetIndex> indexes = new LinkedHashMap<>();

	public PresetPackService(Path gameDirectory) {
		this.gameDirectory = gameDirectory;
		this.resourcePackDirectory = Minecraft.getInstance().getResourcePackDirectory();
		this.storeDirectory = gameDirectory.resolve("config").resolve("kloberpacks").resolve("presets");
	}

	/** Texture path plus the archive it came from, for thumbnails and byte reads. */
	public record TextureEntry(String path, int width, int height, boolean animated) {
	}

	/** Cached view of one preset archive. */
	public static final class PresetIndex {
		private final Path archive;
		private final List<TextureEntry> textures;
		private final String title;
		private final String description;

		PresetIndex(Path archive, List<TextureEntry> textures, String title, String description) {
			this.archive = archive;
			this.textures = textures;
			this.title = title;
			this.description = description;
		}

		public Path archive() {
			return this.archive;
		}

		public String title() {
			return this.title;
		}

		public String description() {
			return this.description;
		}

		public List<TextureEntry> textures() {
			return this.textures;
		}

		public List<TextureEntry> under(String prefix) {
			String needle = prefix.endsWith("/") ? prefix : prefix + "/";
			return this.textures.stream()
					.filter(entry -> entry.path().startsWith(needle))
					.sorted(Comparator.comparing(TextureEntry::path))
					.toList();
		}
	}

	public List<PresetDefinition> presets() {
		return List.copyOf(this.definitions);
	}

	public PresetDefinition byId(String id) {
		for (PresetDefinition definition : this.definitions) {
			if (definition.id().equals(id)) {
				return definition;
			}
		}
		return null;
	}

	/**
	 * Load the manifest from the mod jar and extract every archive it lists.
	 *
	 * @return the number of usable presets
	 */
	public int initialise() {
		this.definitions.clear();
		this.indexes.clear();
		String manifest = readManifestFromJar();
		PresetManifest parsed = PresetManifest.parse(manifest);
		if (parsed.presets().isEmpty()) {
			Log.get().warn("No presets are available: the bundled manifest is missing or unreadable");
			return 0;
		}
		try {
			Files.createDirectories(this.storeDirectory);
		} catch (IOException e) {
			Log.get().error("Could not create the preset store at {}", this.storeDirectory, e);
			return 0;
		}
		for (PresetDefinition definition : parsed.presets()) {
			Path target = this.storeDirectory.resolve(definition.archive());
			if (!extractBundledArchive(definition, target)) {
				continue;
			}
			this.definitions.add(definition);
		}
		Log.get().info("Registered {} bundled preset pack(s) from {}", this.definitions.size(), PRESET_FOLDER);
		return this.definitions.size();
	}

	private String readManifestFromJar() {
		try (InputStream in = PresetPackService.class.getClassLoader()
				.getResourceAsStream(PresetManifest.RESOURCE_PATH)) {
			return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			Log.get().error("Could not read the preset manifest", e);
			return null;
		}
	}

	private boolean extractBundledArchive(PresetDefinition definition, Path target) {
		String resource = PRESET_FOLDER + definition.archive();
		if (Files.isRegularFile(target) && Files.isReadable(target) && looksLikeZip(target)) {
			return true;
		}
		try (InputStream in = PresetPackService.class.getClassLoader().getResourceAsStream(resource)) {
			if (in == null) {
				Log.get().error("Bundled preset archive {} is missing from the jar", resource);
				return false;
			}
			Path temp = target.resolveSibling(target.getFileName() + ".tmp");
			Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			Log.get().info("Extracted preset {} ({} KB)", definition.name(), Files.size(target) / 1024);
			return true;
		} catch (IOException e) {
			Log.get().error("Could not extract preset {}", definition.name(), e);
			return false;
		}
	}

	private static boolean looksLikeZip(Path file) {
		byte[] header = new byte[4];
		try (InputStream in = Files.newInputStream(file)) {
			if (in.read(header) != 4) {
				return false;
			}
		} catch (IOException e) {
			return false;
		}
		return header[0] == 'P' && header[1] == 'K' && header[2] == 3 && header[3] == 4;
	}

	/** @return the mounted archive path inside the game's resource-pack folder */
	public Path mount(PresetDefinition definition) throws IOException {
		Files.createDirectories(this.resourcePackDirectory);
		Path source = this.storeDirectory.resolve(definition.archive());
		if (!Files.isRegularFile(source)) {
			throw new IOException("Preset archive is missing from the store: " + source);
		}
		Path mounted = this.resourcePackDirectory.resolve(definition.mountedPackName());
		boolean stale = !Files.isRegularFile(mounted) || Files.size(mounted) != Files.size(source)
				|| Files.getLastModifiedTime(mounted).toMillis() > Files.getLastModifiedTime(source).toMillis() + 5000;
		if (stale) {
			Files.copy(source, mounted, StandardCopyOption.REPLACE_EXISTING);
			Log.get().info("Mounted preset {} as {}", definition.name(), mounted.getFileName());
		}
		return mounted;
	}

	public void unmount(PresetDefinition definition) {
		try {
			Files.deleteIfExists(this.resourcePackDirectory.resolve(definition.mountedPackName()));
		} catch (IOException e) {
			Log.get().warn("Could not remove mounted preset {}: {}", definition.name(), e.getMessage());
		}
	}

	/** Drop cached indexes; call after any archive is added, removed or rewritten. */
	public void invalidateIndex() {
		this.indexes.clear();
	}

	public PresetIndex index(PresetDefinition definition) {
		if (definition == null) {
			return null;
		}
		PresetIndex cached = this.indexes.get(definition.id());
		if (cached != null) {
			return cached;
		}
		PresetIndex built = buildIndex(definition);
		if (built != null) {
			this.indexes.put(definition.id(), built);
		}
		return built;
	}

	private PresetIndex buildIndex(PresetDefinition definition) {
		Path archive = this.storeDirectory.resolve(definition.archive());
		if (!Files.isRegularFile(archive)) {
			return null;
		}
		List<TextureEntry> entries = new ArrayList<>();
		try (ZipFile file = new ZipFile(archive.toFile())) {
			String title = readText(file, "pack.mcmeta");
			var values = file.entries();
			while (values.hasMoreElements()) {
				java.util.zip.ZipEntry entry = values.nextElement();
				if (entry.isDirectory()) {
					continue;
				}
				String name = ZipUtil.normalise(entry.getName());
				if (!name.endsWith(".png") || !name.startsWith("assets/")) {
					continue;
				}
				String identifier = identifierOf(name);
				if (identifier == null) {
					continue;
				}
				boolean animated = file.getEntry(name + ".mcmeta") != null;
				int[] size = pngSize(file, name);
				entries.add(new TextureEntry(identifier, size[0], size[1], animated));
			}
		} catch (IOException | UncheckedIOException e) {
			Log.get().warn("Could not index preset {}: {}", definition.name(), e.getMessage());
			return null;
		}
		entries.sort(Comparator.comparing(TextureEntry::path));
		return new PresetIndex(archive, entries, definition.name(), definition.note() == null ? "" : definition.note());
	}

	/** {@code assets/minecraft/textures/item/bow.png} to {@code minecraft:textures/item/bow.png}. */
	public static String identifierOf(String archivePath) {
		return com.kloberpacks.resourcepack.ResourcePackLayout.identifierFromArchive(archivePath);
	}

	/** Read one PNG out of a preset archive. */
	public byte[] readTexture(PresetDefinition definition, String identifier) {
		if (definition == null) {
			return null;
		}
		PresetIndex index = index(definition);
		if (index == null) {
			return null;
		}
		String archivePath = com.kloberpacks.resourcepack.ResourcePackLayout.archivePath(identifier);
		try (ZipFile file = new ZipFile(index.archive().toFile())) {
			byte[] bytes = ZipUtil.readEntry(file, archivePath);
			if (bytes != null) {
				return bytes;
			}
			Log.get().debug("Texture {} is not present in preset {}", identifier, definition.id());
		} catch (IOException e) {
			Log.get().warn("Could not read {} from preset {}: {}", identifier, definition.id(), e.getMessage());
		}
		return null;
	}

	public byte[] readTextureMetadata(PresetDefinition definition, String identifier) {
		if (definition == null) {
			return null;
		}
		PresetIndex index = index(definition);
		if (index == null) {
			return null;
		}
		try (ZipFile file = new ZipFile(index.archive().toFile())) {
			return ZipUtil.readEntry(file,
					com.kloberpacks.resourcepack.ResourcePackLayout.archivePath(identifier) + ".mcmeta");
		} catch (IOException e) {
			return null;
		}
	}

	/** True when the preset archive actually ships this texture path. */
	public boolean provides(PresetDefinition definition, String identifier) {
		PresetIndex index = index(definition);
		if (index == null) {
			return false;
		}
		for (TextureEntry entry : index.textures()) {
			if (entry.path().equals(identifier)) {
				return true;
			}
		}
		return false;
	}

	private static String readText(ZipFile file, String name) {
		byte[] bytes = ZipUtil.readEntry(file, name);
		return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
	}

	/**
	 * IHDR width/height straight out of the PNG header. Decoding full images just to know their size
	 * would dominate scan time on packs with thousands of textures.
	 */
	private static int[] pngSize(ZipFile file, String name) {
		byte[] bytes = ZipUtil.readEntry(file, name);
		if (bytes == null || bytes.length < 24) {
			return new int[]{0, 0};
		}
		int width = readIntBE(bytes, 16);
		int height = readIntBE(bytes, 20);
		return new int[]{Math.max(0, width), Math.max(0, height)};
	}

	private static int readIntBE(byte[] bytes, int offset) {
		return ((bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16)
				| ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
	}

	public Path storeDirectory() {
		return this.storeDirectory;
	}

	public Path gameDirectory() {
		return this.gameDirectory;
	}

}
