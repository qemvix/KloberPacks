package com.kloberpacks.presets;

import com.kloberpacks.util.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The nine community packs are shipped as presets. This test is the guard rail for the bundle: a typo in
 * the manifest, a renamed archive or a pack without metadata silently removes a preset from the UI.
 */
class PresetManifestTest {
	private static final Path PRESET_DIR = Path.of("src", "client", "resources", "assets", "kloberpacks",
			"presets");

	@Test
	void bundledManifestIsPresent() {
		assertTrue(Files.isRegularFile(PRESET_DIR.resolve("presets.json")),
				"missing presets.json in " + PRESET_DIR);
		assertTrue(PresetManifest.RESOURCE_PATH.endsWith("presets/presets.json"),
				PresetManifest.RESOURCE_PATH);
	}

	@Test
	void everyBundledPresetIsUsable() throws IOException {
		String text = Files.readString(PRESET_DIR.resolve("presets.json"), StandardCharsets.UTF_8);
		PresetManifest manifest = PresetManifest.parse(text);
		assertEquals(9, manifest.presets().size(), "expected nine bundled presets");

		List<String> ids = new ArrayList<>();
		for (PresetDefinition definition : manifest.presets()) {
			ids.add(definition.id());
			assertFalse(definition.id().isEmpty());
			assertFalse(definition.name().isEmpty());
			assertTrue(definition.archive().endsWith(".zip"), definition.archive());
			assertTrue(definition.accentArgb() >>> 24 != 0, "accent needs an alpha byte");

			Path archive = PRESET_DIR.resolve(definition.archive());
			assertTrue(Files.isRegularFile(archive), "archive missing: " + archive);
			assertTrue(Files.size(archive) > 1024, "archive looks empty: " + archive);
			try (ZipFile zip = new ZipFile(archive.toFile())) {
				// The mod mounts these as resource packs, so they must be valid packs on their own.
				assertNotNull(zip.getEntry("pack.mcmeta"), archive + " has no pack.mcmeta at the root");
				assertTrue(hasEntryStartingWith(zip, "assets/minecraft/"),
						archive + " has no minecraft namespace");
				assertTrue(countTextures(zip) > 0, archive + " contains no textures");
			}
		}
		assertEquals(ids.stream().distinct().count(), ids.size(), "duplicate preset ids: " + ids);
	}

	private static boolean hasEntryStartingWith(ZipFile zip, String prefix) {
		var entries = zip.entries();
		while (entries.hasMoreElements()) {
			if (entries.nextElement().getName().startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	private static int countTextures(ZipFile zip) {
		int count = 0;
		var entries = zip.entries();
		while (entries.hasMoreElements()) {
			if (entries.nextElement().getName().endsWith(".png")) {
				count++;
			}
		}
		return count;
	}

	@Test
	void malformedManifestDegradesToEmpty() {
		assertTrue(PresetManifest.parse(null).presets().isEmpty());
		assertTrue(PresetManifest.parse("").presets().isEmpty());
		assertTrue(PresetManifest.parse("{ not json").presets().isEmpty());
		assertTrue(PresetManifest.parse("{\"presets\":\"wrong\"}").presets().isEmpty());
	}

	@Test
	void definitionJsonRoundTrips() {
		PresetDefinition source = new PresetDefinition("test", "Test Pack", "author", "test.zip", 0xFF112233,
				"a note", List.of("textures/item", "textures/gui"));
		MapProbe probe = new MapProbe();
		PresetDefinition back = PresetDefinition.fromJson(probe.copy(source.toJson()));
		assertEquals(source, back);
	}

	@Test
	void missingOptionalFieldsGetSafeDefaults() {
		PresetDefinition definition = PresetDefinition.fromJson(MapProbe.of("id", "bare"));
		assertEquals("bare", definition.id());
		assertEquals("bare", definition.name());
		assertEquals("bare.zip", definition.archive());
		assertTrue(definition.highlights().isEmpty());
		assertTrue(definition.author().isEmpty());
	}

	@Test
	void mountedPackNameIsFilesystemSafe() {
		PresetDefinition definition = new PresetDefinition("x", "Bad/Na\\me: *?", "a", "x.zip", 0xFF000000, "",
				List.of());
		String name = definition.mountedPackName();
		assertFalse(name.contains("/"), name);
		assertFalse(name.contains("\\"), name);
		assertFalse(name.contains(":"), name);
		assertFalse(name.contains("*"), name);
		assertTrue(name.endsWith(".zip"), name);
		assertTrue(name.startsWith("KloberPacks Preset - "), name);
	}

	@Test
	void packIdMatchingIsSuffixBased() {
		PresetDefinition definition = new PresetDefinition("x", "Sample", "a", "x.zip", 0xFF000000, "", List.of());
		assertTrue(definition.matchesPackId("file/KloberPacks Preset - Sample.zip"));
		assertTrue(definition.matchesPackId("KloberPacks Preset - Sample.zip"));
		assertFalse(definition.matchesPackId("file/Other.zip"));
		assertFalse(definition.matchesPackId(null));
	}

	@Test
	void manifestSerialisesBackToTheSameSet() {
		String text = Json.write(java.util.Map.of("presets",
				List.of(new PresetDefinition("a", "A", "me", "a.zip", 0xFF00FF00, "note", List.of("x"))
						.toJson())));
		PresetManifest manifest = PresetManifest.parse(text);
		assertEquals(1, manifest.presets().size());
		assertEquals("a", manifest.byId("a").id());
		assertNull(manifest.byId("missing"));
		assertFalse(manifest.toJson().isEmpty());
	}

	/** Small helper so the test does not import a map type everywhere. */
	private static final class MapProbe {
		@SuppressWarnings("unchecked")
		Map<String, Object> copy(Map<String, Object> source) {
			return (Map<String, Object>) Json.parseObject(Json.write(source));
		}

		static Map<String, Object> of(String key, String value) {
			return java.util.Map.of(key, value);
		}
	}
}
