package com.kloberpacks.client;

import com.kloberpacks.client.pack.PackActivator;
import com.kloberpacks.client.pack.PresetPackService;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.resourcepack.PackPlan;
import com.kloberpacks.resourcepack.ResourcePackExporter;
import com.kloberpacks.resourcepack.ResourcePackLayout;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TargetDefinition;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Log;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one place that turns "the player clicked Apply" into files, a pack selection and a reload.
 *
 * <p>Ordering matters and is deliberate: the plan is computed from the config, the pack is written, the
 * preset is mounted, and only then is the selection updated and a single reload triggered. Nothing here
 * reloads twice, and nothing here reloads on a preview-only pass.
 */
public final class OverrideApplier {
	private final KloberContext context;

	public OverrideApplier(KloberContext context) {
		this.context = context;
	}

	public record Report(boolean applied, int files, List<String> problems, String message) {
		public boolean hasProblems() {
			return !this.problems.isEmpty();
		}
	}

	public static class ExportReport {
		public Path file;
		public int entries;
		public final List<String> problems = new ArrayList<>();
		public boolean merged;

		public String message() {
			if (!this.problems.isEmpty()) {
				return this.problems.get(0);
			}
			return "Exported " + this.entries + " files to " + (this.file == null ? "?" : this.file.getFileName());
		}
	}

	/**
	 * @param preset     bundled preset to mount, or {@code null} for the vanilla look
	 * @param withReload false to only prepare the files (used before a preview pass)
	 */
	public Report apply(KloberConfig config, PresetDefinition preset, boolean withReload) {
		long start = System.nanoTime();
		Map<String, TargetDefinition> targets = this.context.discovery().targets();
		PackPlan.Result plan = PackPlan.build(config, targets, armourSheets(preset));

		if (plan.isEmpty() && preset == null) {
			// Nothing to override: make sure no stale files stay selected either.
			this.context.generatedPack().removeManagedFiles();
		}

		List<String> problems = new ArrayList<>(plan.warnings());
		int files;
		try {
			files = this.context.generatedPack().write(plan, problems);
		} catch (IOException e) {
			Log.get().error("Could not write the generated pack", e);
			return new Report(false, 0, List.of("Could not write the generated pack: " + e.getMessage()),
					"Apply failed");
		}

		PackActivator.Outcome outcome = this.context.activator().apply(plan, preset, config, withReload);
		problems.addAll(outcome.problems());
		long ms = (System.nanoTime() - start) / 1_000_000;
		String message = withReload
				? "Applied " + files + " file(s) in " + ms + " ms"
				: "Prepared " + files + " file(s)";
		if (!problems.isEmpty()) {
			message += " (" + problems.size() + " warning(s))";
		}
		Log.get().info("Apply finished: {} files, reload={}, problems={}", files, withReload, problems.size());
		for (String problem : problems) {
			Log.get().warn("  - {}", problem);
		}
		return new Report(outcome.reloaded(), files, problems, message);
	}

	/**
	 * Clear every selection and hand the player's own pack ordering back.
	 *
	 * @param restorePacks false when the player only wants their textures cleared but their packs kept
	 */
	public Report resetToDefault(KloberConfig config, boolean restorePacks) {
		config.selections().clear();
		config.setActivePreset("");
		this.context.previewTextures().restore();
		this.context.generatedPack().removeManagedFiles();
		PackActivator.Outcome outcome;
		if (restorePacks) {
			outcome = this.context.activator().restoreBaseline(config);
			for (PresetDefinition definition : this.context.presets().presets()) {
				this.context.presets().unmount(definition);
			}
		} else {
			PackPlan.Result empty = PackPlan.build(config, this.context.discovery().targets(),
					armourSheets(null));
			outcome = this.context.activator().apply(empty, null, config, true);
		}
		List<String> problems = new ArrayList<>(outcome.problems());
		return new Report(outcome.reloaded(), 0, problems,
				restorePacks ? "Reset to vanilla and restored your pack order"
						: "Reset to vanilla textures");
	}

	/** Toggle everything without losing a single selection (spec 12). */
	public Report setGlobalEnabled(boolean enabled) {
		KloberConfig config = this.context.config().config();
		config.setGlobalEnabled(enabled);
		this.context.config().markDirty();
		this.context.config().save();
		if (!enabled) {
			this.context.previewTextures().restore();
		}
		PresetDefinition preset = presetFor(config);
		PackPlan.Result plan = PackPlan.build(config, this.context.discovery().targets(),
				armourSheets(preset));
		PackActivator.Outcome outcome = this.context.activator().apply(plan, preset, config, true);
		return new Report(outcome.reloaded(), 0, outcome.problems(),
				enabled ? "Custom textures enabled" : "Custom textures disabled");
	}

	/** Which bundled preset the config currently asks for, or {@code null}. */
	public PresetDefinition presetFor(KloberConfig config) {
		String active = config.activePreset();
		if (active == null || active.isEmpty() || "default".equalsIgnoreCase(active)) {
			return null;
		}
		PresetDefinition definition = this.context.presets().byId(active);
		if (definition == null && config.preset(active) != null) {
			String base = config.preset(active).basePreset();
			definition = base.isEmpty() ? null : this.context.presets().byId(base);
		}
		return definition;
	}

	/** Pending (not yet applied) armour selections, for the live model preview. */
	public Map<ArmourSlot, TextureRef> pendingArmour(KloberConfig config) {
		Map<ArmourSlot, TextureRef> out = new LinkedHashMap<>();
		for (ArmourSlot slot : ArmourSlot.values()) {
			String targetId = ArmourSlot.targetId(slot);
			if (!config.isTargetActive(targetId)) {
				continue;
			}
			TextureRef ref = TextureRef.parse(config.selection(targetId).refKey());
			if (!ref.isNone()) {
				out.put(slot, ref);
			}
		}
		return out;
	}

	public Set<String> armourSheetMaterials() {
		return new LinkedHashSet<>(this.context.discovery().armourMaterials());
	}

	/**
	 * Every equipment sheet the plan can rebuild, each pointing at the best available base pixels.
	 *
	 * <p>When a preset is active and ships that sheet, the preset's own file is the base: otherwise a
	 * one-piece armour selection would crop onto the vanilla sheet and silently undo the rest of the pack.
	 */
	private List<PackPlan.ArmourSheet> armourSheets(PresetDefinition preset) {
		List<PackPlan.ArmourSheet> out = new ArrayList<>();
		for (String material : this.context.discovery().armourMaterials()) {
			for (ArmourSlot.LayerType type : ArmourSlot.LayerType.values()) {
				String identifier = ResourcePackLayout.equipmentSheetIdentifier(material, type);
				TextureRef base = TextureRef.stack(identifier);
				if (preset != null && this.context.presets().provides(preset, identifier)) {
					base = TextureRef.preset(preset.id(), identifier);
				}
				out.add(new PackPlan.ArmourSheet(material, type, base));
			}
		}
		return out;
	}

	/** Export the generated layer, or the preset plus the layer when {@code merged} is true. */
	public ExportReport export(boolean merged) {
		ExportReport report = new ExportReport();
		report.merged = merged;
		Path resourcePacks = Minecraft.getInstance().getResourcePackDirectory();
		Path out = resourcePacks.resolve(ResourcePackLayout.GENERATED_ZIP_NAME);
		KloberConfig config = this.context.config().config();
		PresetDefinition preset = merged ? presetFor(config) : null;
		if (merged && preset == null) {
			report.problems.add("No preset is active, so there is nothing to merge. "
					+ "The KloberPacks layer alone was exported.");
			preset = null;
		}
		ResourcePackExporter.ExportResult result = merged
				? ResourcePackExporter.exportMerged(this.context.generatedPack().packDirectory(),
						preset == null ? null : this.context.presets().storeDirectory()
								.resolve(preset.archive()), out,
						SharedConstants.RESOURCE_PACK_FORMAT_MAJOR, SharedConstants.RESOURCE_PACK_FORMAT_MINOR)
				: ResourcePackExporter.exportOverrides(this.context.generatedPack().packDirectory(), out,
						SharedConstants.RESOURCE_PACK_FORMAT_MAJOR, SharedConstants.RESOURCE_PACK_FORMAT_MINOR);
		report.file = result.file();
		report.entries = result.entries();
		report.problems.addAll(result.problems());
		Log.get().info("Export {} -> {} entries, {} problems", out.getFileName(), result.entries(),
				result.problems().size());
		return report;
	}

	public void notify(Minecraft client, String message, boolean error) {
		if (client.player == null) {
			return;
		}
		client.player.sendOverlayMessage(Component.literal(message));
		if (error) {
			Log.get().warn("Reported to player: {}", message);
		}
	}
}
