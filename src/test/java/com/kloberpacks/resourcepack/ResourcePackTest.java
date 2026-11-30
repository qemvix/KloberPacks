package com.kloberpacks.resourcepack;

import com.kloberpacks.util.Json;
import com.kloberpacks.util.ZipUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Writing a resource pack is the mod's only filesystem side effect, so its checks are strict. */
class ResourcePackTest {
	@TempDir
	Path directory;

	/** 1x1 transparent PNG, enough for the magic-byte checks. */
	private static final byte[] PNG = new byte[]{
			(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
			0, 0, 0, 13, 'I', 'H', 'D', 'R', 0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0,
			0x1F, 0x15, (byte) 0xC4, (byte) 0x89, 0, 0, 0, 10, 'I', 'D', 'A', 'T', 0x78, (byte) 0x9C,
			0x63, 0, 1, 0, 0, 5, 0, 1, 0x0D, 0x0A, 0x2D, (byte) 0xB4, 0, 0, 0, 0, 'I', 'E', 'N', 'D',
			(byte) 0xAE, 0x42, 0x60, (byte) 0x82};

	private Path samplePack() {
		try {
			Path root = this.directory.resolve("pack");
			Files.createDirectories(root.resolve("assets/minecraft/textures/item"));
			Files.createDirectories(root.resolve("assets/kloberpacks/textures/custom"));
			Files.createDirectories(root.resolve("assets/minecraft/equipment"));
			Files.write(root.resolve("assets/minecraft/textures/item/bow.png"), PNG);
			Files.write(root.resolve("assets/kloberpacks/textures/custom/my_bow.png"), PNG);
			Files.writeString(root.resolve("assets/minecraft/equipment/diamond.json"),
					"{\"layers\":{\"humanoid\":[{\"texture\":\"minecraft:diamond\"},"
							+ "{\"texture\":\"kloberpacks:custom/helmet\"}]}}");
			Files.writeString(root.resolve("pack.mcmeta"),
					ResourcePackExporter.buildPackMetadata(97, 1, "KloberPacks test"));
			return root;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Test
	void metadataCarriesTheVersionRange() {
		String json = ResourcePackExporter.buildPackMetadata(97, 1, "Hello");
		Map<String, Object> root = Json.parseObject(json);
		Map<String, Object> pack = Json.object(root, "pack");
		assertEquals(97, Json.integer(pack, "pack_format", 0));
		assertEquals("Hello", Json.string(pack, "description", ""));
		assertEquals(2, Json.array(pack, "min_format").size());
		assertEquals(2, Json.array(pack, "max_format").size());
	}

	@Test
	void validDirectoryPasses() {
		ResourcePackValidator.Report report = ResourcePackValidator.validateDirectory(samplePack());
		assertTrue(report.isValid(), report.problems().toString());
		assertEquals(2, report.textureCount());
		assertEquals("KloberPacks test", report.packDescription());
	}

	@Test
	void missingMetadataIsReported() {
		Path root = samplePack();
		try {
			Files.delete(root.resolve("pack.mcmeta"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		ResourcePackValidator.Report report = ResourcePackValidator.validateDirectory(root);
		assertFalse(report.isValid());
		assertTrue(report.problems().stream().anyMatch(problem -> problem.contains("pack.mcmeta")));
	}

	@Test
	void brokenJsonAndFakePngAreCaught() {
		try {
			Path root = samplePack();
			Files.writeString(root.resolve("assets/minecraft/textures/item/broken.json"), "{ nope");
			Files.write(root.resolve("assets/minecraft/textures/item/fake.png"), "not a png".getBytes());
			Files.writeString(root.resolve("stray.txt"), "unexpected");
			ResourcePackValidator.Report report = ResourcePackValidator.validateDirectory(root);
			assertFalse(report.isValid());
			assertTrue(report.problems().stream().anyMatch(problem -> problem.contains("broken.json")));
			assertTrue(report.problems().stream().anyMatch(problem -> problem.contains("fake.png")));
			assertTrue(report.problems().stream().anyMatch(problem -> problem.contains("stray.txt")));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Test
	void missingDirectoryIsReportedNotThrown() {
		ResourcePackValidator.Report report = ResourcePackValidator.validateDirectory(
				this.directory.resolve("nope"));
		assertFalse(report.isValid());
		assertTrue(report.problems().get(0).contains("missing"));
	}

	@Test
	void exportWritesAReadableZip() {
		Path out = this.directory.resolve("out.zip");
		ResourcePackExporter.ExportResult result = ResourcePackExporter.exportOverrides(samplePack(), out, 97, 1);
		assertTrue(result.success(), result.problems().toString());
		assertTrue(result.entries() >= 4, "entries: " + result.entries());
		try (ZipFile zip = new ZipFile(out.toFile())) {
			assertEquals(result.entries(), zip.size());
			assertNotNull(zip.getEntry("pack.mcmeta"));
			assertNotNull(zip.getEntry("assets/minecraft/textures/item/bow.png"));
			assertNotNull(zip.getEntry("assets/kloberpacks/textures/custom/my_bow.png"));
			assertNotNull(zip.getEntry("assets/minecraft/equipment/diamond.json"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Test
	void exportOfMissingSourceFailsCleanly() {
		ResourcePackExporter.ExportResult result = ResourcePackExporter.exportOverrides(
				this.directory.resolve("nothing"), this.directory.resolve("x.zip"), 97, 1);
		assertFalse(result.success());
		assertEquals("No generated pack to export yet", result.problems().get(0));
	}

	@Test
	void mergedExportLetsOverridesWin() throws IOException {
		Path base = this.directory.resolve("base.zip");
		Map<String, byte[]> baseEntries = new LinkedHashMap<>();
		baseEntries.put("pack.mcmeta", ResourcePackExporter.buildPackMetadata(97, 1, "Base")
				.getBytes(StandardCharsets.UTF_8));
		baseEntries.put("assets/minecraft/textures/item/bow.png", "from base".getBytes(StandardCharsets.UTF_8));
		baseEntries.put("assets/minecraft/textures/item/arrow.png", PNG);
		ZipUtil.create(base, baseEntries.entrySet());

		ResourcePackExporter.ExportResult result = ResourcePackExporter.exportMerged(samplePack(), base,
				this.directory.resolve("merged.zip"), 97, 1);
		assertTrue(result.success(), result.problems().toString());
		try (ZipFile zip = new ZipFile(this.directory.resolve("merged.zip").toFile())) {
			byte[] bow = zip.getInputStream(zip.getEntry("assets/minecraft/textures/item/bow.png")).readAllBytes();
			assertEquals(PNG.length, bow.length, "the generated override must replace the base copy");
			assertNotNull(zip.getEntry("assets/minecraft/textures/item/arrow.png"),
					"untouched base files must survive the merge");
			assertNotNull(zip.getEntry("assets/kloberpacks/textures/custom/my_bow.png"));
			String meta = new String(zip.getInputStream(zip.getEntry("pack.mcmeta")).readAllBytes(),
					StandardCharsets.UTF_8);
			assertTrue(meta.contains("KloberPacks"), meta);
		}
	}

	@Test
	void mergedExportWithoutAPresetFallsBack() {
		ResourcePackExporter.ExportResult result = ResourcePackExporter.exportMerged(samplePack(), null,
				this.directory.resolve("merged2.zip"), 97, 1);
		assertTrue(result.success());
		assertTrue(result.entries() > 0);
	}

	@Test
	void sanitisingFoldsAwayIllegalCharacters() {
		assertEquals("my_bow", ResourcePackLayout.sanitise("My Bow"));
		assertEquals("my_bow", ResourcePackLayout.sanitise("  My   Bow  "));
		assertEquals("a_b_c", ResourcePackLayout.sanitise("a_b c"));
		assertEquals("untitled", ResourcePackLayout.sanitise(null));
		assertEquals("untitled", ResourcePackLayout.sanitise("!!!"));
		assertEquals("caf", ResourcePackLayout.sanitise("caf\u00e9"));
		assertTrue(ResourcePackLayout.sanitise("x".repeat(200)).length() <= 48);
		assertEquals("packs/mine", ResourcePackLayout.sanitise("packs//mine"));
		assertTrue(ResourcePackLayout.sanitise("My Cool Pack!").equals("my_cool_pack"));
	}

	@Test
	void identifierRulesMatchMinecraft() {
		assertTrue(ResourcePackLayout.isIdentifier("minecraft:textures/item/bow.png"));
		assertTrue(ResourcePackLayout.isIdentifier("kloberpacks:custom/x.png"));
		assertFalse(ResourcePackLayout.isIdentifier("minecraft:Bow.PNG"));
		assertFalse(ResourcePackLayout.isIdentifier("no-colon"));
		assertFalse(ResourcePackLayout.isIdentifier(null));
	}

	@Test
	void zipEntriesRoundTrip() throws IOException {
		Map<String, byte[]> entries = new LinkedHashMap<>();
		entries.put("pack.mcmeta", "{}".getBytes(StandardCharsets.UTF_8));
		entries.put("assets/minecraft/a.png", PNG);
		Path zip = this.directory.resolve("z.zip");
		assertEquals(2, ZipUtil.create(zip, entries.entrySet()));
		List<String> names = ZipUtil.listEntries(zip);
		assertEquals(List.of("pack.mcmeta", "assets/minecraft/a.png"), names,
				"listEntries preserves the stored order");
		try (ZipFile file = new ZipFile(zip.toFile())) {
			assertTrue(java.util.Arrays.equals(PNG, ZipUtil.readEntry(file, "assets/minecraft/a.png")));
		}
	}
}
