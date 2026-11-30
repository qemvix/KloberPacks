package com.kloberpacks.client.pack;

import com.kloberpacks.KloberPacks;
import com.kloberpacks.client.util.PixelBridge;
import com.kloberpacks.resourcepack.ResourcePackLayout;
import com.kloberpacks.resourcepack.ArmourComposite;
import com.kloberpacks.resourcepack.PackEntry;
import com.kloberpacks.resourcepack.PackPlan;
import com.kloberpacks.resourcepack.ResourcePackExporter;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Json;
import com.kloberpacks.util.Log;
import com.kloberpacks.util.ZipUtil;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipFile;

/**
 * Materialises {@link PackPlan} entries into the generated resource pack.
 *
 * <p>Rules that matter:
 * <ul>
 *   <li>Nothing outside {@code resourcepacks/KloberPacks Generated/} is written, and only files listed
 *       in {@value #MANIFEST} are deleted again, so the player's own packs can never be damaged.</li>
 *   <li>Textures the player drew live in {@code config/kloberpacks/custom/} as the source of truth;
 *       applying copies them into the pack. Deleting an override therefore never loses artwork.</li>
 *   <li>Animations are preserved by copying {@code <png>.mcmeta} next to the pixels, and removed again
 *       when an override goes away.</li>
 *   <li>Armour crops are composed per row; an animated armour sheet is applied whole instead, because
 *       frame strips cannot be cropped without destroying the animation.</li>
 * </ul>
 */
public final class GeneratedPackManager {
	private static final String MANIFEST = ".kloberpacks-manifest.txt";

	private final Path packDirectory;
	private final Path customDirectory;
	private final PresetPackService presetService;
	private final Set<String> written = new LinkedHashSet<>();

	public GeneratedPackManager(Path gameDirectory, PresetPackService presetService) {
		this.packDirectory = Minecraft.getInstance().getResourcePackDirectory()
				.resolve(ResourcePackLayout.GENERATED_FOLDER_NAME);
		this.customDirectory = gameDirectory.resolve("config").resolve("kloberpacks").resolve("custom");
		this.presetService = presetService;
	}

	public Path packDirectory() {
		return this.packDirectory;
	}

	// ---------------------------------------------------------------- byte resolution

	/** @return the PNG bytes for a reference, or {@code null} when the source cannot be read */
	public byte[] resolve(TextureRef ref) {
		if (ref == null || ref.isNone()) {
			return null;
		}
		return switch (ref.kind()) {
			case STACK -> readFromStack(ref.path());
			case CUSTOM -> readCustom(ref.path());
			case PRESET -> readFromPreset(ref);
			case PACK -> readFromPackFile(ref);
		};
	}

	/** @return the {@code .png.mcmeta} bytes when the source texture is animated, otherwise null */
	public byte[] resolveMetadata(TextureRef ref) {
		if (ref == null || ref.isNone()) {
			return null;
		}
		return switch (ref.kind()) {
			case STACK -> readFromStack(ref.path() + ".mcmeta");
			case CUSTOM -> readCustomMetadata(ref.path());
			case PRESET -> this.presetService.readTextureMetadata(this.presetService.byId(ref.source()), ref.path());
			case PACK -> readFromPackFile(new TextureRef(TextureRef.Kind.PACK, ref.source(),
					ref.path() + ".mcmeta"));
		};
	}

	private byte[] readFromStack(String identifier) {
		ResourceManager manager = Minecraft.getInstance().getResourceManager();
		Identifier id = Identifier.tryParse(identifier);
		if (id == null) {
			Log.get().warn("Invalid resource identifier {}", identifier);
			return null;
		}
		Optional<Resource> resource = manager.getResource(id);
		if (resource.isEmpty()) {
			return null;
		}
		try (var in = resource.get().open()) {
			return in.readAllBytes();
		} catch (IOException e) {
			Log.get().warn("Could not read {} from the resource stack: {}", identifier, e.getMessage());
			return null;
		}
	}

	private byte[] readFromPackFile(TextureRef ref) {
		Path packPath = InstalledPackLocator.resolve(ref.source());
		if (packPath == null) {
			return null;
		}
		String archivePath = ResourcePackLayout.archivePath(ref.path());
		if (Files.isDirectory(packPath)) {
			Path file = packPath.resolve(archivePath);
			return readIfExists(file);
		}
		try (ZipFile file = new ZipFile(packPath.toFile())) {
			return ZipUtil.readEntry(file, archivePath);
		} catch (IOException e) {
			Log.get().warn("Could not read {} from pack {}: {}", ref.path(), ref.source(), e.getMessage());
			return null;
		}
	}

	private byte[] readFromPreset(TextureRef ref) {
		var definition = this.presetService.byId(ref.source());
		if (definition == null) {
			Log.get().warn("Preset {} is no longer installed, texture {} unavailable",
					ref.source(), ref.path());
			return null;
		}
		return this.presetService.readTexture(definition, ref.path());
	}

	private byte[] readCustom(String identifier) {
		return readIfExists(customFile(identifier, ".png"));
	}

	private byte[] readCustomMetadata(String identifier) {
		return readIfExists(customFile(identifier, ".png.mcmeta"));
	}

	private Path customFile(String identifier, String suffix) {
		String[] parts = ResourcePackLayout.split(identifier);
		String relative = parts[1];
		int index = relative.indexOf("custom/");
		if (index >= 0) {
			relative = relative.substring(index + "custom/".length());
		}
		if (relative.endsWith(".png")) {
			relative = relative.substring(0, relative.length() - ".png".length());
		}
		return this.customDirectory.resolve(ResourcePackLayout.sanitise(relative) + suffix);
	}

	private static byte[] readIfExists(Path file) {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try {
			return Files.readAllBytes(file);
		} catch (IOException e) {
			Log.get().warn("Could not read {}", file, e);
			return null;
		}
	}

	// ---------------------------------------------------------------- writing

	/**
	 * Write the plan. The previous contents are removed first so a deselected texture cannot linger.
	 *
	 * @return the number of files written
	 */
	public int write(PackPlan.Result plan, List<String> problems) throws IOException {
		removeManagedFiles();
		Files.createDirectories(this.packDirectory);
		if (plan == null || plan.isEmpty()) {
			writeMetadata();
			return 0;
		}
		int count = 0;
		for (PackEntry entry : plan.entries()) {
			try {
				count += writeEntry(entry, problems);
			} catch (IOException | RuntimeException e) {
				problems.add(entry.archivePath() + ": " + e.getMessage());
				Log.get().error("Could not write {} into the generated pack", entry.archivePath(), e);
			}
		}
		writeMetadata();
		writeManifest();
		return count;
	}

	private int writeEntry(PackEntry entry, List<String> problems) throws IOException {
		if (entry instanceof PackEntry.CopyTexture copy) {
			return writeCopy(copy, problems);
		}
		if (entry instanceof PackEntry.SheetComposite sheet) {
			return writeSheetComposite(sheet, problems);
		}
		if (entry instanceof PackEntry.StaticFile staticFile) {
			writeFile(staticFile.archivePath(), staticFile.content().getBytes(StandardCharsets.UTF_8));
			return 1;
		}
		return 0;
	}

	private int writeCopy(PackEntry.CopyTexture copy, List<String> problems) throws IOException {
		byte[] bytes = resolve(copy.source());
		if (bytes == null) {
			problems.add("Missing source texture " + copy.source().key() + " for " + copy.archivePath());
			return 0;
		}
		if (!PixelBridge.looksLikePng(bytes)) {
			problems.add("Source " + copy.source().key() + " is not a PNG, skipped");
			return 0;
		}
		writeFile(copy.archivePath(), bytes);
		int written = 1;
		if (copy.withMetadata()) {
			byte[] metadata = resolveMetadata(copy.source());
			if (metadata != null && metadata.length > 0) {
				writeFile(copy.archivePath() + ".mcmeta", metadata);
				written++;
			}
		}
		return written;
	}

	/**
	 * Rebuild one equipment sheet: the material's own pixels with each chosen armour piece cropped into
	 * the region vanilla expects for it. The file lands where the vanilla (or pack) sheet already is, so
	 * nothing under {@code assets/<ns>/equipment/} has to be rewritten - which is what lets an enabled
	 * preset keep its own armour definitions for every piece the player did not override.
	 */
	private int writeSheetComposite(PackEntry.SheetComposite sheet, List<String> problems) throws IOException {
		byte[] baseBytes = resolve(sheet.base());
		int[] base = null;
		int width = 0;
		int height = 0;
		if (baseBytes != null && PixelBridge.looksLikePng(baseBytes)) {
			try (NativeImage image = PixelBridge.decode(baseBytes)) {
				width = image.getWidth();
				height = image.getHeight();
				base = PixelBridge.imageToPixels(image);
			}
		}

		List<ArmourComposite.Layer> layers = new ArrayList<>();
		for (PackEntry.Layer layer : sheet.layers()) {
			byte[] bytes = resolve(layer.source());
			if (bytes == null || !PixelBridge.looksLikePng(bytes)) {
				problems.add("Missing armour texture " + layer.source().key() + " for "
						+ layer.slot().displayName());
				continue;
			}
			try (NativeImage image = PixelBridge.decode(bytes)) {
				int layerWidth = image.getWidth();
				int layerHeight = image.getHeight();
				if (width <= 0 || height <= 0) {
					// No base sheet at all: fall back to the piece's own resolution. Armour sheets are laid
					// out on the same grid in every resource pack, so the region still lines up.
					width = layerWidth;
					height = layerHeight;
				}
				layers.add(new ArmourComposite.Layer(layer.slot(), PixelBridge.imageToPixels(image), layerWidth,
						layerHeight));
			}
		}
		if (layers.isEmpty() || width <= 0 || height <= 0) {
			return 0;
		}

		int[] pixels = ArmourComposite.composite(base, width, height, layers);
		try (NativeImage out = new NativeImage(width, height, false)) {
			PixelBridge.pixelsToImage(pixels, width, height, out);
			writeImage(sheet.archivePath(), out);
		}
		int written = 1;
		byte[] metadata = resolveMetadata(sheet.base());
		if (metadata != null && metadata.length > 0) {
			// The composite preserves the full frame grid, so an animated base sheet keeps its timing.
			writeFile(sheet.archivePath() + ".mcmeta", metadata);
			written++;
		}
		return written;
	}

	private void writeMetadata() throws IOException {
		String json = ResourcePackExporter.buildPackMetadata(
				SharedConstants.RESOURCE_PACK_FORMAT_MAJOR,
				SharedConstants.RESOURCE_PACK_FORMAT_MINOR,
			 KloberPacks.MOD_NAME + " custom textures");
		Files.writeString(this.packDirectory.resolve("pack.mcmeta"), json, StandardCharsets.UTF_8);
	}

	private void writeFile(String archivePath, byte[] bytes) throws IOException {
		Path target = this.packDirectory.resolve(archivePath);
		Files.createDirectories(target.getParent());
		Files.write(target, bytes);
		this.written.add(archivePath);
	}

	private void writeImage(String archivePath, NativeImage image) throws IOException {
		Path target = this.packDirectory.resolve(archivePath);
		Files.createDirectories(target.getParent());
		image.writeToFile(target);
		this.written.add(archivePath);
	}

	private void writeManifest() throws IOException {
		List<String> lines = new ArrayList<>(this.written);
		lines.sort(null);
		Files.writeString(this.packDirectory.resolve(MANIFEST),
				String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
	}

	private void loadManifest() {
		this.written.clear();
		Path manifest = this.packDirectory.resolve(MANIFEST);
		if (!Files.isRegularFile(manifest)) {
			return;
		}
		try {
			for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
				String trimmed = line.trim();
				if (!trimmed.isEmpty()) {
					this.written.add(ZipUtil.normalise(trimmed));
				}
			}
		} catch (IOException e) {
			Log.get().warn("Could not read the generated-pack manifest", e);
		}
	}

	/** Delete exactly the files this manager wrote (plus their .mcmeta companions). */
	public void removeManagedFiles() {
		loadManifest();
		Set<String> targets = new LinkedHashSet<>(this.written);
		for (String path : this.written) {
			if (path.endsWith(".png")) {
				targets.add(path + ".mcmeta");
			}
		}
		for (String path : targets) {
			deleteQuietly(this.packDirectory.resolve(path));
		}
		this.written.clear();
	}

	private static void deleteQuietly(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			Log.get().warn("Could not remove stale generated file {}", file, e);
		}
	}

	// ---------------------------------------------------------------- custom textures

	/**
	 * Save a texture the player drew. The file becomes a selectable option for every target of the same
	 * image type, and survives toggles and preset changes.
	 *
	 * @return the identifier to store in a {@link TextureRef}, or null when the save failed
	 */
	public String saveCustomTexture(String name, int[] pixels, int width, int height) {
		String sanitised = ResourcePackLayout.sanitise(name);
		try {
			Files.createDirectories(this.customDirectory);
			Path file = this.customDirectory.resolve(sanitised + ".png");
			PixelBridge.writePng(file, pixels, width, height);
			return ResourcePackLayout.customTextureId(sanitised);
		} catch (IOException e) {
			Log.get().error("Could not save custom texture {}", name, e);
			return null;
		}
	}

	public List<String> listCustomTextures() {
		List<String> out = new ArrayList<>();
		if (!Files.isDirectory(this.customDirectory)) {
			return out;
		}
		try (var stream = Files.list(this.customDirectory)) {
			stream.filter(path -> path.getFileName().toString().endsWith(".png"))
					.forEach(path -> out.add(ResourcePackLayout.customTextureId(
							path.getFileName().toString().replace(".png", ""))));
		} catch (IOException e) {
			Log.get().warn("Could not list custom textures", e);
		}
		out.sort(null);
		return out;
	}

}
