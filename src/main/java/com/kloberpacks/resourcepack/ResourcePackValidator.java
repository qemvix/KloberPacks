package com.kloberpacks.resourcepack;

import com.kloberpacks.util.Json;
import com.kloberpacks.util.Log;
import com.kloberpacks.util.ZipUtil;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * Structure checks for a resource pack, run before an export is handed to the player.
 *
 * <p>Minecraft is forgiving about broken packs in ways that are hard to debug from inside a mod (it
 * just silently ignores them), so KloberPacks verifies its own output: metadata present and parseable,
 * every file under {@code assets/<namespace>/...}, PNG magic on image files, and no path traversal.
 */
public final class ResourcePackValidator {
	private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	private ResourcePackValidator() {
	}

	public record Report(List<String> problems, int fileCount, int textureCount, String packDescription) {
		public boolean isValid() {
			return this.problems.isEmpty();
		}

		@Override
		public String toString() {
			return this.fileCount + " files, " + this.textureCount + " textures"
					+ (this.problems.isEmpty() ? ", no problems" : ", " + this.problems.size() + " problems");
		}
	}

	public static Report validateDirectory(Path root) {
		Report report = validateDirectoryUnsafe(root);
		if (report != null) {
			return report;
		}
		return new Report(List.of("Generated pack folder is missing: " + root), 0, 0, "");
	}

	private static Report validateDirectoryUnsafe(Path root) {
		if (root == null || !Files.isDirectory(root)) {
			return null;
		}
		List<String> problems = new ArrayList<>();
		int[] counts = new int[2];
		Path meta = root.resolve("pack.mcmeta");
		String description = "";
		if (!Files.isRegularFile(meta)) {
			problems.add("pack.mcmeta is missing from the archive root");
		} else {
			description = readDescription(meta);
			if (description == null) {
				problems.add("pack.mcmeta is not valid JSON or has no pack section");
			}
		}

		try {
			Files.walkFileTree(root, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
					String relative = root.relativize(file).toString().replace('\\', '/');
					if (relative.equals("pack.mcmeta") || relative.equals("pack.png")) {
						counts[0]++;
						return FileVisitResult.CONTINUE;
					}
					if (!relative.startsWith("assets/") && !relative.startsWith("data/")) {
						problems.add("Unexpected top-level path: " + relative);
						counts[0]++;
						return FileVisitResult.CONTINUE;
					}
					String[] parts = relative.split("/");
					if (parts.length < 3 || parts[1].isEmpty()) {
						problems.add("Missing namespace in " + relative);
					}
					if (relative.endsWith(".png")) {
						counts[1]++;
						if (!hasPngMagic(file)) {
							problems.add("Not a PNG: " + relative);
						}
					} else if (relative.endsWith(".json") || relative.endsWith(".mcmeta")) {
						try {
							Json.parse(Files.readString(file));
						} catch (RuntimeException e) {
							problems.add("Invalid JSON in " + relative + " (" + e.getMessage() + ")");
						}
					}
					counts[0]++;
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException e) {
			problems.add("Could not walk the pack folder: " + e.getMessage());
		}
		return new Report(problems, counts[0], counts[1], description == null ? "" : description);
	}

	/** Same checks for an exported archive, so a bad zip can never be blamed on Minecraft. */
	public static Report validateZip(Path zip) {
		if (zip == null || !Files.isRegularFile(zip)) {
			return new Report(List.of("Archive is missing: " + zip), 0, 0, "");
		}
		List<String> problems = new ArrayList<>();
		int files = 0;
		int textures = 0;
		String description = "";
		try (ZipFile file = new ZipFile(zip.toFile())) {
			if (file.size() == 0) {
				problems.add("Archive contains no entries");
			}
			var entries = file.entries();
			while (entries.hasMoreElements()) {
				java.util.zip.ZipEntry entry = entries.nextElement();
				if (entry.isDirectory()) {
					continue;
				}
				String name = ZipUtil.normalise(entry.getName());
				if (name.isEmpty()) {
					problems.add("Illegal entry name: " + entry.getName());
					continue;
				}
				files++;
				if (name.equals("pack.mcmeta")) {
					description = readDescriptionBytes(readAll(file, entry));
					if (description == null) {
						problems.add("pack.mcmeta inside the archive is not valid");
					}
					continue;
				}
				if (!name.startsWith("assets/") && !name.startsWith("data/")) {
					problems.add("Unexpected top-level path: " + name);
					continue;
				}
				String[] parts = name.split("/");
				if (parts.length < 3 || parts[1].isEmpty()) {
					problems.add("Missing namespace in " + name);
				}
				if (name.endsWith(".png")) {
					textures++;
					byte[] bytes = readAll(file, entry);
					if (!hasPngMagic(bytes)) {
						problems.add("Not a PNG: " + name);
					}
				} else if (name.endsWith(".json") || name.endsWith(".mcmeta")) {
					try {
						Json.parse(new String(readAll(file, entry), java.nio.charset.StandardCharsets.UTF_8));
					} catch (RuntimeException e) {
						problems.add("Invalid JSON in " + name + " (" + e.getMessage() + ")");
					}
				}
			}
		} catch (IOException e) {
			problems.add("Could not open the archive: " + e.getMessage());
		}
		return new Report(problems, files, textures, description == null ? "" : description);
	}

	private static byte[] readAll(ZipFile file, java.util.zip.ZipEntry entry) throws IOException {
		try (var in = file.getInputStream(entry)) {
			return in.readAllBytes();
		}
	}

	private static boolean hasPngMagic(Path file) throws IOException {
		byte[] header = new byte[8];
		try (var in = Files.newInputStream(file)) {
			int read = in.read(header);
			return read == 8 && hasPngMagic(header);
		}
	}

	private static boolean hasPngMagic(byte[] header) {
		if (header.length < PNG_MAGIC.length) {
			return false;
		}
		for (int i = 0; i < PNG_MAGIC.length; i++) {
			if (header[i] != PNG_MAGIC[i]) {
				return false;
			}
		}
		return true;
	}

	private static String readDescription(Path meta) {
		try {
			return readDescriptionBytes(Files.readAllBytes(meta));
		} catch (IOException e) {
			Log.get().warn("Could not read {}", meta, e);
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private static String readDescriptionBytes(byte[] bytes) {
		try {
			Map<String, Object> root = Json.parseObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
			Object pack = root.get("pack");
			if (!(pack instanceof Map)) {
				return null;
			}
			Object description = ((Map<String, Object>) pack).get("description");
			return description == null ? "" : String.valueOf(description);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
