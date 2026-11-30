package com.kloberpacks.client.pack;

import com.kloberpacks.client.VersionScreenOpen;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.resourcepack.PackPlan;
import com.kloberpacks.resourcepack.ResourcePackLayout;
import com.kloberpacks.util.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Decides which packs Minecraft should have enabled, and reloads without restarting the game.
 *
 * <p>Priority is explicit. {@code PackRepository.setSelected} keeps the order it is given (verified
 * against the 26.3 implementation, which maps the id collection straight into the selected list), so
 * KloberPacks builds the list as:
 *
 * <pre>
 *   player's own packs (unchanged order)  &lt;  active preset  &lt;  KloberPacks Generated
 * </pre>
 *
 * <p>The player's original list is captured once into {@code baseline_packs} before KloberPacks ever
 * writes to it. That is what lets "Reset to Default" hand their ordering back instead of guessing, and
 * it means enabling a preset never reorders anything they chose themselves.
 */
public final class PackActivator {
	private final Minecraft client;
	private final GeneratedPackManager generated;
	private final PresetPackService presets;

	public PackActivator(Minecraft client, GeneratedPackManager generated, PresetPackService presets) {
		this.client = client;
		this.generated = generated;
		this.presets = presets;
	}

	public record Outcome(boolean reloaded, List<String> selected, List<String> problems) {
		public String describe() {
			if (!this.problems.isEmpty()) {
				return this.problems.get(0);
			}
			return this.reloaded ? "Applied " + this.selected.size() + " pack layer(s)" : "Nothing to apply";
		}
	}

	/** Ids Minecraft currently has enabled, in priority order. */
	public List<String> selectedIds() {
		try {
			List<String> out = new ArrayList<>();
			PackRepository repository = this.client.getResourcePackRepository();
			for (Pack pack : repository.getSelectedPacks()) {
				out.add(pack.getId());
			}
			return out;
		} catch (RuntimeException e) {
			Log.get().warn("Could not read the selected pack list: {}", e.getMessage());
			return new ArrayList<>(this.client.options.resourcePacks);
		}
	}

	/** Ids available in the repository (installed, whether enabled or not). */
	public Set<String> availableIds() {
		Set<String> out = new LinkedHashSet<>();
		try {
			out.addAll(this.client.getResourcePackRepository().getAvailableIds());
		} catch (RuntimeException e) {
			Log.get().warn("Could not list available packs: {}", e.getMessage());
		}
		return out;
	}

	/** Find a repository id whose file name matches, tolerating the {@code file/} and {@code folder/} prefixes. */
	public String findPackId(String fileName) {
		if (fileName == null || fileName.isBlank()) {
			return null;
		}
		String needle = fileName.toLowerCase(Locale.ROOT);
		for (String id : availableIds()) {
			String bare = id.contains("/") ? id.substring(id.indexOf('/') + 1) : id;
			if (bare.toLowerCase(Locale.ROOT).equals(needle)
					|| bare.toLowerCase(Locale.ROOT).equals(needle.replace(".zip", ""))) {
				return id;
			}
		}
		return null;
	}

	/**
	 * Store the player's own ordering the first time KloberPacks is about to change it. Called before
	 * any activation so a later reset is faithful.
	 */
	public void captureBaseline(KloberConfig config) {
		if (config.isBaselineCaptured()) {
			return;
		}
		List<String> baseline = new ArrayList<>();
		for (String id : selectedIds()) {
			if (!isKloberPack(id)) {
				baseline.add(id);
			}
		}
		config.setBaselineResourcePacks(baseline);
		Log.get().info("Captured the player's resource-pack order ({} pack(s))", baseline.size());
	}

	public boolean isKloberPack(String id) {
		if (id == null) {
			return false;
		}
		String lower = id.toLowerCase(Locale.ROOT);
		if (lower.contains(ResourcePackLayout.GENERATED_FOLDER_NAME.toLowerCase(Locale.ROOT))) {
			return true;
		}
		for (PresetDefinition definition : this.presets.presets()) {
			if (definition.matchesPackId(id)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Write the generated pack, mount the active preset and reload.
	 *
	 * @param plan       entries computed by {@link PackPlan}; an empty plan means "no overrides"
	 * @param preset     the bundled preset to mount, or {@code null} for none
	 * @param config     used for the baseline capture and for the global toggle
	 * @param reload     false to only prepare files (used by the preview pipeline)
	 */
	public Outcome apply(PackPlan.Result plan, PresetDefinition preset, KloberConfig config, boolean reload) {
		List<String> problems = new ArrayList<>();
		try {
			this.generated.write(plan, problems);
		} catch (IOException e) {
			Log.get().error("Could not write the generated resource pack", e);
			return new Outcome(false, List.of(), List.of("Could not write the generated pack: " + e.getMessage()));
		}

		captureBaseline(config);

		List<String> desired = new ArrayList<>();
		for (String id : config.baselineResourcePacks()) {
			if (!isKloberPack(id) && availableIds().contains(id)) {
				desired.add(id);
			}
		}
		// Anything the player enabled after the baseline was captured stays in the list.
		for (String id : selectedIds()) {
			if (!isKloberPack(id) && !desired.contains(id)) {
				desired.add(id);
			}
		}

		if (preset != null && config.isGlobalEnabled()) {
			try {
				this.presets.mount(preset);
				// The id is looked up so any prefix spelling the running version uses is respected, with
				// the documented archive form as a fallback: the reload below registers it for real.
				String id = findPackId(preset.mountedPackName());
				if (id == null) {
					id = "file/" + preset.mountedPackName();
					Log.get().info("Preset {} is not in the repository yet, expecting id {}", preset.name(), id);
				}
				if (!desired.contains(id)) {
					desired.add(id);
				}
			} catch (IOException e) {
				problems.add("Could not mount preset " + preset.name() + ": " + e.getMessage());
			}
		} else if (preset != null) {
			this.presets.unmount(preset);
		}

		if (config.isGlobalEnabled()) {
			String generatedId = findPackId(ResourcePackLayout.GENERATED_FOLDER_NAME);
			if (generatedId == null) {
				// First run: the folder was only just written, so the repository has not seen it. Its id
				// for a directory pack is stable, and the reload performed below discovers it - selecting it
				// now avoids reloading twice.
				generatedId = "folder/" + ResourcePackLayout.GENERATED_FOLDER_NAME;
			}
			desired.remove(generatedId);
			desired.add(generatedId);
		}

		if (!reload) {
			return new Outcome(false, desired, problems);
		}

		try {
			PackRepository repository = this.client.getResourcePackRepository();
			repository.reload();
			repository.setSelected(desired);
			this.client.options.updateResourcePacks(repository);
			this.client.options.save();
		} catch (RuntimeException e) {
			Log.get().error("Could not update the resource pack selection", e);
			return new Outcome(false, desired, append(problems, "Could not change the pack selection: " + e.getMessage()));
		}
		runReload();
		return new Outcome(true, desired, problems);
	}

	/** Hand the player's own ordering back and drop every KloberPacks layer. */
	public Outcome restoreBaseline(KloberConfig config) {
		List<String> problems = new ArrayList<>();
		List<String> desired = new ArrayList<>(config.baselineResourcePacks());
		desired.removeIf(this::isKloberPack);
		for (PresetDefinition definition : this.presets.presets()) {
			this.presets.unmount(definition);
		}
		try {
			PackRepository repository = this.client.getResourcePackRepository();
			repository.reload();
			repository.setSelected(desired);
			this.client.options.updateResourcePacks(repository);
			this.client.options.save();
		} catch (RuntimeException e) {
			problems.add("Could not restore the pack selection: " + e.getMessage());
		}
		runReload();
		return new Outcome(true, desired, problems);
	}

	private void runReload() {
		try {
			this.client.reloadResourcePacks();
		} catch (RuntimeException e) {
			Log.get().error("Resource reload failed", e);
		}
	}

	private static List<String> append(List<String> list, String extra) {
		List<String> out = new ArrayList<>(list);
		out.add(extra);
		return out;
	}

	/** Used by the close path so a dialog can hand control back to the previous screen. */
	public void openScreen(net.minecraft.client.gui.screens.Screen screen) {
		VersionScreenOpen.open(this.client, screen);
	}
}
