package com.kloberpacks.resourcepack;

import com.kloberpacks.KloberPacks;
import com.kloberpacks.util.Json;
import com.kloberpacks.util.Log;
import com.kloberpacks.util.ZipUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Produces the installable {@code .zip} a player can drop into Minecraft's own pack menu.
 *
 * <p>Two modes exist because players export for two reasons:
 * <ul>
 *   <li>{@link #exportOverrides} - just the KloberPacks layer, for sharing a look without shipping
 *       somebody else's pack.</li>
 *   <li>{@link #exportMerged} - the active preset's archive with the KloberPacks layer applied on top,
 *       so the result is a single self-contained pack that installs anywhere.</li>
 * </ul>
 * Every export is validated afterwards; a failed validation is reported instead of a "success" that
 * Minecraft would silently reject.
 */
public final class ResourcePackExporter {
	private ResourcePackExporter() {
	}

	public record ExportResult(boolean success, Path file, int entries, List<String> problems) {
		public String message() {
			if (this.success) {
				return "Exported " + this.entries + " files to " + this.file.getFileName();
			}
			return "Export failed: " + (this.problems.isEmpty() ? "unknown error" : this.problems.get(0));
		}
	}

	/**
	 * @param packFormatMajor resource pack format major, i.e. {@code SharedConstants.RESOURCE_PACK_FORMAT_MAJOR}
	 * @param packFormatMinor matching minor version
	 */
	public static String buildPackMetadata(int packFormatMajor, int packFormatMinor, String description) {
		Map<String, Object> pack = new LinkedHashMap<>();
		pack.put("pack_format", (long) packFormatMajor);
		pack.put("description", description);
		// The wide range keeps the pack loadable across a version bump without regenerating it.
		pack.put("min_format", List.of((long) packFormatMajor, (long) packFormatMinor));
		pack.put("max_format", List.of((long) packFormatMajor, 9999L));
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("pack", pack);
		return Json.write(root);
	}

	public static ExportResult exportOverrides(Path packDirectory, Path zipOut, int major, int minor) {
		List<String> problems = new ArrayList<>();
		if (!Files.isDirectory(packDirectory)) {
			return new ExportResult(false, zipOut, 0, List.of("No generated pack to export yet"));
		}
		// Make sure the metadata inside the archive matches the running game version.
		try {
			Files.createDirectories(packDirectory);
			Files.writeString(packDirectory.resolve("pack.mcmeta"),
					buildPackMetadata(major, minor, KloberPacks.MOD_NAME + " custom textures"),
					StandardCharsets.UTF_8);
		} catch (IOException e) {
			problems.add("Could not write pack.mcmeta: " + e.getMessage());
		}

		ResourcePackValidator.Report report = ResourcePackValidator.validateDirectory(packDirectory);
		if (!report.isValid()) {
			Log.get().warn("Generated pack has {} problems, exporting anyway", report.problems().size());
		}
		try {
			Files.createDirectories(zipOut.getParent());
			int count = ZipUtil.createFromDirectory(zipOut, packDirectory);
			ResourcePackValidator.Report zipReport = ResourcePackValidator.validateZip(zipOut);
			List<String> all = new ArrayList<>(report.problems());
			all.addAll(zipReport.problems());
			if (count == 0) {
				all.add("Archive is empty");
			}
			return new ExportResult(all.isEmpty() && count > 0, zipOut, count, all);
		} catch (IOException e) {
			Log.get().error("ZIP export failed for {}", zipOut, e);
			return new ExportResult(false, zipOut, 0, List.of("Could not write the archive: " + e.getMessage()));
		}
	}

	/**
	 * Merge the preset archive with the generated overrides. Override files win; anything the preset
	 * provides and KloberPacks does not touch is copied through untouched.
	 */
	public static ExportResult exportMerged(Path packDirectory, Path presetArchive, Path zipOut,
			int major, int minor) {
		if (presetArchive == null || !Files.isRegularFile(presetArchive)) {
			return exportOverrides(packDirectory, zipOut, major, minor);
		}
		Map<String, byte[]> overrides = new LinkedHashMap<>();
		if (Files.isDirectory(packDirectory)) {
			try {
				Files.walkFileTree(packDirectory, new SimpleFileVisitor<>() {
					@Override
					public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
						String relative = packDirectory.relativize(file).toString().replace('\\', '/');
						if (relative.equals("pack.mcmeta")) {
							return FileVisitResult.CONTINUE;
						}
						overrides.put(ZipUtil.normalise(relative), Files.readAllBytes(file));
						return FileVisitResult.CONTINUE;
					}
				});
			} catch (IOException e) {
				return new ExportResult(false, zipOut, 0, List.of("Could not read the generated pack: " + e.getMessage()));
			}
		}
		overrides.put("pack.mcmeta", buildPackMetadata(major, minor,
				KloberPacks.MOD_NAME + " merged pack").getBytes(StandardCharsets.UTF_8));
		try {
			Files.createDirectories(zipOut.getParent());
			int count = ZipUtil.createMerged(zipOut, presetArchive, overrides);
			ResourcePackValidator.Report report = ResourcePackValidator.validateZip(zipOut);
			return new ExportResult(report.isValid() && count > 0, zipOut, count, report.problems());
		} catch (IOException e) {
			Log.get().error("Merged export failed for {}", zipOut, e);
			return new ExportResult(false, zipOut, 0, List.of("Could not write the archive: " + e.getMessage()));
		}
	}
}
