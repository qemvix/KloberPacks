package com.kloberpacks.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Small zip helpers. Kept free of Minecraft types so the exporter can be tested standalone. */
public final class ZipUtil {
	private ZipUtil() {
	}

	/**
	 * Write {@code entries} (path to bytes, path separators always {@code /}) as a stored-or-deflated
	 * archive. Duplicate paths are collapsed, and empty paths are skipped rather than producing a
	 * corrupt entry.
	 *
	 * @return the number of entries written
	 */
	public static int create(Path zip, Iterable<Map.Entry<String, byte[]>> entries) throws IOException {
		List<String> seen = new ArrayList<>();
		try (OutputStream out = Files.newOutputStream(zip);
				ZipOutputStream zout = new ZipOutputStream(out)) {
			int count = 0;
			for (Map.Entry<String, byte[]> entry : entries) {
				String name = normalise(entry.getKey());
				if (name.isEmpty() || entry.getValue() == null || seen.contains(name)) {
					continue;
				}
				seen.add(name);
				ZipEntry zipEntry = new ZipEntry(name);
				// PNGs and JSON are already compressed; DEFLATED keeps community packs small.
				zipEntry.setMethod(ZipEntry.DEFLATED);
				zout.putNextEntry(zipEntry);
				zout.write(entry.getValue());
				zout.closeEntry();
				count++;
			}
			zout.finish();
			return count;
		}
	}

	/** Recursively zip {@code root}, storing paths relative to it. */
	public static int createFromDirectory(Path zip, Path root) throws IOException {
		List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
				if (attrs.size() > 256L * 1024 * 1024) {
					Log.get().warn("Skipping oversized file {} in zip export", file);
					return FileVisitResult.CONTINUE;
				}
				String relative = root.relativize(file).toString().replace('\\', '/');
				entries.add(Map.entry(relative, Files.readAllBytes(file)));
				return FileVisitResult.CONTINUE;
			}
		});
		return create(zip, entries);
	}

	/**
	 * Copy every entry of {@code source} except those also present in {@code overrides}, then write the
	 * overrides. Used to export "preset pack + KloberPacks customisations" as one installable archive.
	 *
	 * @return the number of entries written
	 */
	public static int createMerged(Path zip, Path source, Map<String, byte[]> overrides) throws IOException {
		List<Map.Entry<String, byte[]>> entries = new ArrayList<>();
		if (source != null && Files.isRegularFile(source)) {
			try (ZipFile zipFile = new ZipFile(source.toFile())) {
				var values = zipFile.entries();
				while (values.hasMoreElements()) {
					ZipEntry entry = values.nextElement();
					if (entry.isDirectory() || entry.getName().equals("pack.mcmeta")) {
						continue;
					}
					String name = normalise(entry.getName());
					if (name.isEmpty() || overrides.containsKey(name)) {
						continue;
					}
					try (InputStream in = zipFile.getInputStream(entry)) {
						entries.add(Map.entry(name, in.readAllBytes()));
					}
				}
			}
		}
		entries.addAll(overrides.entrySet());
		return create(zip, entries);
	}

	/** Read one entry as bytes, or {@code null} when missing. */
	public static byte[] readEntry(ZipFile file, String name) {
		ZipEntry entry = file.getEntry(normalise(name));
		if (entry == null) {
			return null;
		}
		try (InputStream in = file.getInputStream(entry)) {
			return in.readAllBytes();
		} catch (IOException e) {
			Log.get().warn("Could not read zip entry {}: {}", name, e.getMessage());
			return null;
		}
	}

	public static List<String> listEntries(Path zip) throws IOException {
		List<String> names = new ArrayList<>();
		try (ZipFile file = new ZipFile(zip.toFile())) {
			var values = file.entries();
			while (values.hasMoreElements()) {
				names.add(values.nextElement().getName());
			}
		}
		return names;
	}

	public static String normalise(String path) {
		if (path == null) {
			return "";
		}
		String value = path.replace('\\', '/');
		while (value.startsWith("/")) {
			value = value.substring(1);
		}
		// Reject traversal outright: pack files come from user-editable JSON and archives.
		if (value.toUpperCase(Locale.ROOT).contains("..")) {
			for (String segment : value.split("/")) {
				if (segment.equals("..")) {
					return "";
				}
			}
		}
		return value;
	}
}
