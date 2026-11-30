package com.kloberpacks.resourcepack;

import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TargetDefinition;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a {@link KloberConfig} into the exact list of files the generated pack must contain.
 *
 * <p>Target ids are self-describing: {@code <category>.<resource identifier>} for everything except
 * armour, which uses {@code armour.<slot>}. That means the plan can still write the right file even if
 * the runtime target index is unavailable (first launch, discovery failure, a target that disappeared
 * after a Minecraft update), and it keeps two blocks that share one texture on a single target instead
 * of silently duplicating work.
 *
 * <p>Entries are produced in a fixed order so the output is reproducible: armour slots in enum order
 * first, then every other selection sorted by target id.
 */
public final class PackPlan {
	private PackPlan() {
	}

	public record Result(List<PackEntry> entries, List<String> warnings, Set<String> archivePaths) {
		public boolean isEmpty() {
			return this.entries.isEmpty();
		}
	}

	/**
	 * A sheet that can be rebuilt, and where its unmodified pixels come from.
	 *
	 * @param material  material name, e.g. {@code diamond}
	 * @param layerType which equipment group this sheet covers (body or leggings)
	 * @param base      the sheet to crop into - normally the same texture the enabled pack provides, so a
	 *                  pack that repaints the whole sheet keeps its look for every piece the player did not
	 *                  override
	 */
	public record ArmourSheet(String material, ArmourSlot.LayerType layerType, TextureRef base) {
	}

	/**
	 * @param targets      discovered target definitions, keyed by target id (may be partial)
	 * @param armourSheets sheets to rebuild, normally one per material and layer group in the stack
	 */
	public static Result build(KloberConfig config, Map<String, TargetDefinition> targets,
			List<ArmourSheet> armourSheets) {
		List<PackEntry> entries = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		Set<String> paths = new LinkedHashSet<>();

		if (config == null || !config.isGlobalEnabled()) {
			return new Result(List.of(), List.of(), Set.of());
		}

		List<String> ids = new ArrayList<>(config.selections().keySet());

		Map<ArmourSlot, TextureRef> armour = new java.util.EnumMap<>(ArmourSlot.class);
		for (ArmourSlot slot : ArmourSlot.values()) {
			String targetId = ArmourSlot.targetId(slot);
			if (!ids.remove(targetId)) {
				continue;
			}
			if (!config.isTargetActive(targetId)) {
				continue;
			}
			TextureRef ref = TextureRef.parse(config.selection(targetId).refKey());
			if (ref.isNone()) {
				warnings.add("Armour row " + slot.displayName() + " has no texture selected");
				continue;
			}
			armour.put(slot, ref);
		}
		addArmourSheets(entries, warnings, paths, armour, armourSheets);

		List<String> rest = new ArrayList<>(ids);
		rest.sort(null);
		for (String targetId : rest) {
			addGeneric(entries, warnings, paths, config, targetId, targets.get(targetId));
		}

		return new Result(List.copyOf(entries), List.copyOf(warnings), paths);
	}

	/**
	 * One composite sheet per (material, layer group). Helmet, chestplate and boots share the humanoid
	 * sheet; leggings get their own, because vanilla splits leggings from the armour overlay.
	 */
	private static void addArmourSheets(List<PackEntry> entries, List<String> warnings, Set<String> paths,
			Map<ArmourSlot, TextureRef> armour, List<ArmourSheet> sheets) {
		if (armour.isEmpty()) {
			return;
		}
		if (sheets == null || sheets.isEmpty()) {
			warnings.add("No armour sheets available to rebuild, so armour selections are unused");
			return;
		}
		for (ArmourSheet sheet : sheets) {
			List<PackEntry.Layer> layers = new ArrayList<>();
			for (Map.Entry<ArmourSlot, TextureRef> entry : armour.entrySet()) {
				if (entry.getKey().layerType() == sheet.layerType()) {
					layers.add(new PackEntry.Layer(entry.getKey(), entry.getValue()));
				}
			}
			if (layers.isEmpty()) {
				continue;
			}
			String archivePath = ResourcePackLayout.equipmentSheetArchivePath(sheet.material(), sheet.layerType());
			if (!paths.add(archivePath)) {
				warnings.add("Two armour sheets resolve to " + archivePath);
				continue;
			}
			entries.add(new PackEntry.SheetComposite(archivePath, sheet.base(), layers));
		}
	}

	private static void addGeneric(List<PackEntry> entries, List<String> warnings, Set<String> paths,
			KloberConfig config, String targetId, TargetDefinition definition) {
		if (!config.isTargetActive(targetId)) {
			return;
		}
		KloberConfig.Selection selection = config.selection(targetId);
		TextureRef ref = TextureRef.parse(selection.refKey());
		if (ref.isNone()) {
			warnings.add("Ignoring empty selection for " + targetId);
			return;
		}

		List<String> targetPaths = definition != null && !definition.texturePaths().isEmpty()
				? definition.texturePaths()
				: List.of(primaryPathFromId(targetId));
		if (targetPaths.stream().allMatch(String::isEmpty)) {
			warnings.add("Cannot work out which texture " + targetId + " overrides");
			return;
		}

		for (String path : targetPaths) {
			if (path == null || path.isEmpty()) {
				continue;
			}
			if (!ResourcePackLayout.isIdentifier(path)) {
				warnings.add("Skipping invalid resource identifier " + path + " for " + targetId);
				continue;
			}
			if (ref.kind() == TextureRef.Kind.STACK && ref.path().equals(path)) {
				// "the same path from the current stack" is the vanilla look; writing it would only
				// freeze a copy of it in place, so the override is intentionally a no-op.
				warnings.add(path + " already resolves to itself, nothing to write");
				continue;
			}
			String archivePath = ResourcePackLayout.archivePath(path);
			boolean copyMetadata = ref.kind() != TextureRef.Kind.CUSTOM;
			entries.add(new PackEntry.CopyTexture(archivePath, ref, copyMetadata));
			paths.add(archivePath);
		}
	}

	/**
	 * Fallback when the target index has no entry: the id itself carries the identifier, e.g.
	 * {@code items.minecraft:textures/item/bow.png} to {@code minecraft:textures/item/bow.png}.
	 */
	static String primaryPathFromId(String targetId) {
		if (targetId == null) {
			return "";
		}
		int dot = targetId.indexOf('.');
		if (dot < 0 || dot == targetId.length() - 1) {
			return "";
		}
		String category = targetId.substring(0, dot);
		if (TextureCategory.byId(category) == null) {
			return "";
		}
		return targetId.substring(dot + 1);
	}
}
