package com.kloberpacks.client.pack;

import com.kloberpacks.util.Log;
import com.kloberpacks.util.ZipUtil;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Maps a Minecraft pack id back to the file on disk.
 *
 * <p>The repository hands out ids such as {@code file/Some Pack.zip} or {@code folder/Some Pack}, and
 * KloberPacks needs the real path to read textures out of packs the player has installed but not
 * enabled. Deriving the path from the id (instead of assuming it is in the stack) is what lets the
 * browser offer those textures at all.
 */
public final class InstalledPackLocator {
	private InstalledPackLocator() {
	}

	/** @return the archive or folder for a pack id, or {@code null} when it is not a folder-source pack */
	public static Path resolve(String packId) {
		if (packId == null || packId.isBlank()) {
			return null;
		}
		Path root = Minecraft.getInstance().getResourcePackDirectory();
		String name = packId;
		int slash = name.indexOf('/');
		if (slash >= 0) {
			name = name.substring(slash + 1);
		}
		if (name.isBlank()) {
			return null;
		}
		// Ids are user-visible strings; never let one escape the resourcepacks folder.
		if (name.contains("..") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
			Log.get().warn("Ignoring suspicious pack id {}", packId);
			return null;
		}
		Path direct = root.resolve(name);
		if (Files.exists(direct)) {
			return direct;
		}
		Path zip = root.resolve(name + ".zip");
		if (Files.isRegularFile(zip)) {
			return zip;
		}
		return null;
	}

	/** Every installable pack in the resource-pack folder, regardless of whether it is enabled. */
	public static List<InstalledPack> scanInstalled() {
		List<InstalledPack> packs = new ArrayList<>();
		Path root = Minecraft.getInstance().getResourcePackDirectory();
		if (!Files.isDirectory(root)) {
			return packs;
		}
		try (Stream<Path> stream = Files.list(root)) {
			List<Path> entries = new ArrayList<>();
			stream.forEach(entries::add);
			entries.sort(null);
			for (Path path : entries) {
				String fileName = path.getFileName().toString();
				if (fileName.equals(com.kloberpacks.resourcepack.ResourcePackLayout.GENERATED_FOLDER_NAME)) {
					packs.add(new InstalledPack("folder/" + fileName, fileName, true, true));
					continue;
				}
				if (Files.isRegularFile(path) && fileName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
					packs.add(new InstalledPack("file/" + fileName, fileName, false, false));
				} else if (Files.isDirectory(path) && Files.isRegularFile(path.resolve("pack.mcmeta"))) {
					packs.add(new InstalledPack("folder/" + fileName, fileName, false, false));
				}
			}
		} catch (IOException e) {
			Log.get().warn("Could not list the resource-pack folder: {}", e.getMessage());
		}
		return packs;
	}

	/** An installed pack as KloberPacks sees it. */
	public record InstalledPack(String packId, String fileName, boolean generated, boolean preset) {
		public String displayName() {
			String name = fileName;
			int dot = name.lastIndexOf('.');
			if (dot > 0) {
				name = name.substring(0, dot);
			}
			name = name.replace("_", " ").replace('-', ' ').trim();
			return name.isEmpty() ? fileName : name;
		}
	}

	/** Read one entry out of an installed pack by id. */
	public static byte[] readEntry(String packId, String identifier) {
		Path path = resolve(packId);
		if (path == null) {
			return null;
		}
		String archivePath = com.kloberpacks.resourcepack.ResourcePackLayout.archivePath(identifier);
		if (Files.isDirectory(path)) {
			try {
				return Files.readAllBytes(path.resolve(archivePath));
			} catch (IOException e) {
				return null;
			}
		}
		try (var file = new java.util.zip.ZipFile(path.toFile())) {
			return ZipUtil.readEntry(file, archivePath);
		} catch (IOException e) {
			Log.get().warn("Could not read {} from {}: {}", identifier, path, e.getMessage());
			return null;
		}
	}
}
