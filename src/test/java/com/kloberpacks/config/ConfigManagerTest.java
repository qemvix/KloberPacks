package com.kloberpacks.config;

import com.kloberpacks.texture.TextureRef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A corrupted config must never cost the player their work twice: it is quarantined, not deleted. */
class ConfigManagerTest {
	@TempDir
	Path directory;

	@Test
	void missingFileYieldsDefaults() {
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		assertFalse(manager.lastLoadFailed());
		assertTrue(manager.config().isGlobalEnabled());
		assertTrue(manager.config().selections().isEmpty());
		assertEquals(this.directory.resolve("config").resolve("kloberpacks.json"), manager.file());
	}

	@Test
	void saveThenLoadRoundTrips() throws IOException {
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		manager.config().setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		manager.config().setActivePreset("tokyo_ghoul");
		assertTrue(manager.isDirty());
		assertTrue(manager.save());
		assertFalse(manager.isDirty());

		ConfigManager second = new ConfigManager(this.directory);
		second.load();
		assertEquals(1, second.config().selections().size());
		assertEquals("tokyo_ghoul", second.config().activePreset());
		assertTrue(second.config().isTargetActive("armour.helmet"));
		assertFalse(second.isDirty());
		assertTrue(Files.isRegularFile(second.file()));
	}

	@Test
	void saveWithoutForceIsANoOpWhenClean() throws IOException {
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		manager.save();
		long modified = Files.getLastModifiedTime(manager.file()).toMillis();
		manager.save(false);
		assertEquals(modified, Files.getLastModifiedTime(manager.file()).toMillis(),
				"an unchanged config must not rewrite the file");
	}

	@Test
	void corruptFileIsQuarantinedAndDefaultsAreUsed() throws IOException {
		Path file = this.directory.resolve("config").resolve("kloberpacks.json");
		Files.createDirectories(file.getParent());
		Files.writeString(file, "{ this is not json at all");

		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		assertTrue(manager.lastLoadFailed());
		assertFalse(manager.lastLoadError().isEmpty());
		assertTrue(manager.config().selections().isEmpty());
		assertFalse(Files.exists(file), "the broken file must be moved out of the way");
		assertTrue(Files.exists(file.resolveSibling("kloberpacks.corrupt-1.json")));
	}

	@Test
	void emptyFileIsQuarantinedToo() throws IOException {
		Path file = this.directory.resolve("config").resolve("kloberpacks.json");
		Files.createDirectories(file.getParent());
		Files.writeString(file, "   ");
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		assertTrue(manager.lastLoadFailed());
		assertTrue(Files.exists(file.resolveSibling("kloberpacks.corrupt-1.json")));
	}

	@Test
	void repeatedCorruptionDoesNotOverwriteQuarantines() throws IOException {
		Path file = this.directory.resolve("config").resolve("kloberpacks.json");
		Files.createDirectories(file.getParent());
		for (int i = 1; i <= 3; i++) {
			Files.writeString(file, "oops " + i);
			ConfigManager manager = new ConfigManager(this.directory);
			manager.load();
		}
		for (int i = 1; i <= 3; i++) {
			assertTrue(Files.exists(file.resolveSibling("kloberpacks.corrupt-" + i + ".json")),
					"quarantine " + i + " missing");
		}
	}

	@Test
	void unicodeSurvivesTheRoundTrip() throws IOException {
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		manager.config().addPreset(new KloberConfig.UserPreset("Elik\u00f8rn \u2605", "armour",
				java.util.Map.of("armour.helmet",
						KloberConfig.Selection.of(TextureRef.stack("minecraft:a.png").key())), ""));
		assertTrue(manager.save());

		ConfigManager second = new ConfigManager(this.directory);
		second.load();
		assertTrue(second.config().hasPreset("Elik\u00f8rn \u2605"));
		assertNotEquals(0, second.config().presets().size());
	}

	@Test
	void replaceSwapsTheWholeState() {
		ConfigManager manager = new ConfigManager(this.directory);
		manager.load();
		KloberConfig replacement = KloberConfig.createDefault();
		replacement.setSelection("items.apple", TextureRef.stack("minecraft:a.png").key(), true);
		manager.replace(replacement);
		assertTrue(manager.isDirty());
		assertTrue(manager.config().hasSelection("items.apple"));
		manager.replace(null);
		assertFalse(manager.config().hasSelection("items.apple"));
		assertTrue(manager.isDirty());
	}
}
