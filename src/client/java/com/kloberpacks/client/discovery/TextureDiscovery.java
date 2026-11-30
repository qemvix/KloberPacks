package com.kloberpacks.client.discovery;

import com.kloberpacks.client.pack.GeneratedPackManager;
import com.kloberpacks.client.pack.InstalledPackLocator;
import com.kloberpacks.client.pack.PresetPackService;
import com.kloberpacks.resourcepack.ResourcePackLayout;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TargetDefinition;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Finds out, at runtime, what can actually be customised.
 *
 * <p>Nothing here is a hardcoded catalogue. The three sources of truth are:
 * <ol>
 *   <li>the item registry, for anything that appears in an inventory slot;</li>
 *   <li>the resource stack ({@code listResources}), for every texture path that currently resolves -
 *       which already includes whatever packs and mods the player has installed;</li>
 *   <li>the preset archives and the installed resource-pack folder, for alternative versions of the
 *       same path, including packs the player has <em>not</em> enabled.</li>
 * </ol>
 *
 * <p>Targets are path-centric ({@code blocks.minecraft:textures/block/stone.png}) rather than
 * object-centric. That is deliberate: a texture shared by many blocks is one target, so overriding it
 * cannot produce contradictory selections, and the UI can say "shared by N models".
 *
 * <p>Results are cached and only rebuilt after a resource reload, never per frame.
 */
public final class TextureDiscovery {
	/** Top-level texture folders that belong to the armour category rather than misc. */
	private static final Set<String> ARMOUR_FOLDERS = Set.of(
			"minecraft:textures/entity/equipment/humanoid/",
			"minecraft:textures/entity/equipment/humanoid_leggings/",
			"minecraft:textures/models/armor/");

	private static final List<String> MISC_PREFIXES = List.of(
			"minecraft:textures/particle/",
			"minecraft:textures/environment/",
			"minecraft:textures/misc/",
			"minecraft:textures/mob_effect/",
			"minecraft:textures/colormap/",
			"minecraft:textures/gui/",
			"minecraft:textures/entity/",
			"minecraft:textures/shield/",
			"minecraft:textures/painting/",
			"minecraft:textures/models/");

	private static final Map<String, TextureCategory> ITEM_NAME_HINTS = buildNameHints();

	private final Minecraft client;
	private final PresetPackService presetService;
	private final GeneratedPackManager generatedPack;

	private final Map<String, TargetDefinition> targets = new LinkedHashMap<>();
	private final Map<String, List<TextureOption>> optionCache = new ConcurrentHashMap<>();
	private final Map<String, List<String>> usageIndex = new ConcurrentHashMap<>();
	private final Set<String> availableTextures = new LinkedHashSet<>();
	private final AtomicBoolean usageScanRunning = new AtomicBoolean();
	private volatile boolean built;
	private volatile boolean usageScanDone;

	public TextureDiscovery(Minecraft client, PresetPackService presetService,
			GeneratedPackManager generatedPack) {
		this.client = client;
		this.presetService = presetService;
		this.generatedPack = generatedPack;
	}

	/** One selectable texture for a target. */
	public record TextureOption(String label, String origin, TextureRef ref, int width, int height,
			boolean animated, boolean readable) {

		public String key() {
			return this.ref.key();
		}

		public String secondary() {
			String size = this.width > 0 ? this.width + "x" + this.height : "unknown size";
			return (this.animated ? "animated " + size : size) + " - " + this.origin;
		}
	}

	// ---------------------------------------------------------------- lifecycle

	/** Called on join and after every reload: the stack contents may have changed completely. */
	public void invalidate() {
		this.built = false;
		this.targets.clear();
		this.optionCache.clear();
		this.availableTextures.clear();
		this.usageIndex.clear();
		this.usageScanDone = false;
	}

	private synchronized void ensureBuilt() {
		if (this.built) {
			return;
		}
		long start = System.nanoTime();
		this.availableTextures.clear();
		this.targets.clear();
		scanAvailableTextures();
		buildArmourTargets();
		buildItemTargets();
		buildBlockTargets();
		buildMiscTargets();
		this.built = true;
		Log.get().info("Texture discovery finished: {} texture paths, {} targets in {} ms",
				this.availableTextures.size(), this.targets.size(),
				(System.nanoTime() - start) / 1_000_000);
		startUsageScan();
	}

	// ---------------------------------------------------------------- public views

	public Map<String, TargetDefinition> targets() {
		ensureBuilt();
		return Map.copyOf(this.targets);
	}

	public TargetDefinition target(String id) {
		ensureBuilt();
		return this.targets.get(id);
	}

	public List<TargetDefinition> targets(TextureCategory category) {
		ensureBuilt();
		List<TargetDefinition> out = new ArrayList<>();
		for (TargetDefinition definition : this.targets.values()) {
			if (definition.category() == category) {
				out.add(definition);
			}
		}
		out.sort(Comparator.comparing(TargetDefinition::label, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(TargetDefinition::id));
		return out;
	}

	/** Materials that have an armour sheet in the stack; drives which equipment JSONs get patched. */
	public List<String> armourMaterials() {
		ensureBuilt();
		Set<String> materials = new LinkedHashSet<>();
		for (String path : this.availableTextures) {
			for (ArmourSlot.LayerType type : ArmourSlot.LayerType.values()) {
				String prefix = "minecraft:textures/entity/equipment/" + type.folder() + "/";
				if (path.startsWith(prefix) && path.endsWith(".png")) {
					String name = path.substring(prefix.length(), path.length() - 4);
					if (!name.endsWith("_overlay") && !name.contains("leather")) {
						materials.add(name);
					} else if (name.equals("leather")) {
						materials.add(name);
					}
				}
			}
		}
		// Legacy 1.20-style sheets are still shipped by some packs; fold them in by name.
		for (String path : this.availableTextures) {
			if (path.startsWith("minecraft:textures/models/armor/") && path.endsWith("_layer_1.png")) {
				String name = path.substring(path.lastIndexOf('/') + 1, path.length() - "_layer_1.png".length());
				materials.add(name);
			}
		}
		List<String> out = new ArrayList<>(materials);
		out.sort(null);
		return out;
	}

	/** Texture options for an armour row: every sheet in the matching equipment folder. */
	public List<TextureOption> armourOptions(ArmourSlot slot) {
		ensureBuilt();
		String folder = "minecraft:textures/entity/equipment/" + slot.layerType().folder() + "/";
		List<TextureOption> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (String path : this.availableTextures) {
			if (!path.startsWith(folder) || !path.endsWith(".png")) {
				continue;
			}
			if (path.endsWith("_overlay.png")) {
				continue;
			}
			String name = path.substring(folder.length(), path.length() - 4);
			if (seen.add(name)) {
				out.add(stackOption(path, prettify(name)));
			}
		}
		// Preset and installed-pack versions of the same file names.
		for (String path : new ArrayList<>(seen)) {
			String identifier = folder + path + ".png";
			out.addAll(alternativesFor(identifier).stream()
					.filter(option -> option.ref().kind() != TextureRef.Kind.STACK)
					.toList());
		}
		out.sort(Comparator.comparing(TextureOption::label, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	/** All selectable versions of one texture path, across every source. */
	public List<TextureOption> optionsForTarget(TargetDefinition target) {
		if (target == null) {
			return List.of();
		}
		if (target.armourSlot() != null) {
			return armourOptions(target.armourSlot());
		}
		List<TextureOption> out = new ArrayList<>();
		for (String path : target.texturePaths()) {
			out.addAll(alternativesFor(path));
		}
		return out;
	}

	/**
	 * @param identifier e.g. {@code minecraft:textures/item/iron_sword.png}
	 * @return the current stack version, then every pack/preset/custom variant, in a stable order
	 */
	public List<TextureOption> alternativesFor(String identifier) {
		if (identifier == null || identifier.isEmpty()) {
			return List.of();
		}
		List<TextureOption> cached = this.optionCache.get(identifier);
		if (cached != null) {
			return cached;
		}
		List<TextureOption> out = new ArrayList<>();
		out.add(stackOption(identifier, "Vanilla / current"));
		Set<String> dedupe = new HashSet<>();
		dedupe.add(identifier);

		for (InstalledPackLocator.InstalledPack pack : InstalledPackLocator.scanInstalled()) {
			if (pack.generated()) {
				continue;
			}
			byte[] bytes = InstalledPackLocator.readEntry(pack.packId(), identifier);
			if (bytes != null) {
				int[] size = pngDimensions(bytes);
				out.add(new TextureOption(prettify(baseName(identifier)), pack.displayName(),
						TextureRef.pack(pack.packId(), identifier), size[0], size[1],
						hasEntry(pack.packId(), identifier + ".mcmeta"), true));
			}
		}

		for (var definition : this.presetService.presets()) {
			byte[] bytes = this.presetService.readTexture(definition, identifier);
			if (bytes == null) {
				continue;
			}
			int[] size = pngDimensions(bytes);
			boolean animated = this.presetService.readTextureMetadata(definition, identifier) != null;
			String key = definition.id() + "|" + identifier;
			if (dedupe.add(key)) {
				out.add(new TextureOption(prettify(baseName(identifier)) + " - " + definition.name(),
						definition.name() + " preset", TextureRef.preset(definition.id(), identifier),
						size[0], size[1], animated, true));
			}
		}

		for (String custom : this.generatedPack.listCustomTextures()) {
			byte[] bytes = this.generatedPack.resolve(TextureRef.custom(custom));
			if (bytes == null) {
				continue;
			}
			int[] size = pngDimensions(bytes);
			out.add(new TextureOption(prettify(baseName(custom)) + " (drawn)", KloberNames.CUSTOM_ORIGIN,
					TextureRef.custom(custom), size[0], size[1], false, true));
		}

		List<TextureOption> result = List.copyOf(out);
		this.optionCache.put(identifier, result);
		return result;
	}

	/** Which models/items/blockstates reference a texture, once the background scan has filled it in. */
	public List<String> usersOf(String identifier) {
		List<String> users = this.usageIndex.get(identifier);
		return users == null ? List.of() : users;
	}

	// ---------------------------------------------------------------- scanning

	private void scanAvailableTextures() {
		ResourceManager manager = this.client.getResourceManager();
		try {
			Map<Identifier, Resource> found = manager.listResources("textures",
					path -> path.getPath().endsWith(".png"));
			for (Identifier id : found.keySet()) {
				this.availableTextures.add(id.toString());
			}
		} catch (RuntimeException e) {
			Log.get().error("Texture scan failed, the browser will be limited: {}", e.getMessage());
		}
		this.availableTextures.add("minecraft:textures/misc/unknown_server.png");
		Log.get().info("Discovered {} texture paths in the active resource stack", this.availableTextures.size());
	}

	private void buildArmourTargets() {
		for (ArmourSlot slot : ArmourSlot.values()) {
			String folder = "minecraft:textures/entity/equipment/" + slot.layerType().folder() + "/";
			List<String> paths = new ArrayList<>();
			for (String path : this.availableTextures) {
				if (path.startsWith(folder) && path.endsWith(".png") && !path.endsWith("_overlay.png")) {
					paths.add(path);
				}
			}
			paths.sort(null);
			this.targets.put(ArmourSlot.targetId(slot), TargetDefinition.armour(slot, paths));
		}
	}

	private void buildItemTargets() {
		List<Identifier> ids = new ArrayList<>();
		try {
			ids.addAll(BuiltInRegistries.ITEM.keySet());
		} catch (RuntimeException e) {
			Log.get().error("Item registry unavailable, falling back to texture paths only", e);
		}
		Set<String> claimed = new HashSet<>();
		for (Identifier id : ids) {
			List<String> paths = texturePathsForItem(id, claimed);
			if (paths.isEmpty()) {
				continue;
			}
			Item item = BuiltInRegistries.ITEM.getValue(id);
			String label = itemLabel(id, item);
			TextureCategory category = classify(id.getPath(), label);
			String targetId = category.id() + "." + paths.get(0);
			if (this.targets.containsKey(targetId)) {
				continue;
			}
			this.targets.put(targetId, new TargetDefinition(targetId, category, label,
					"", paths, id.getPath()));
			claimed.addAll(paths);
		}
	}

	/**
	 * Conventional path first (fast, correct for the overwhelming majority of items), then the model
	 * chain for the rest - potions, shields, animated items and modded items do not follow it.
	 */
	private List<String> texturePathsForItem(Identifier id, Set<String> claimed) {
		List<String> candidates = new ArrayList<>();
		String base = "minecraft:textures/item/" + id.getPath();
		candidates.add(base + ".png");
		candidates.add("kloberpacks:textures/item/" + id.getPath() + ".png");
		String legacy = "minecraft:textures/items/" + id.getPath();
		candidates.add(legacy + ".png");
		List<String> existing = new ArrayList<>();
		for (String candidate : candidates) {
			if (this.availableTextures.contains(candidate)) {
				existing.add(candidate);
			}
		}
		if (!existing.isEmpty()) {
			return existing;
		}
		List<String> fromModel = resolveModelTextures(id);
		List<String> filtered = new ArrayList<>();
		for (String path : fromModel) {
			if (this.availableTextures.contains(path) && !claimed.contains(path) && !isArmourPath(path)) {
				filtered.add(path);
			}
		}
		return filtered;
	}

	/**
	 * Walk {@code items/<name>.json} to {@code models/item/<name>.json} and collect the {@code layer0}
	 * (and friends) texture references, following {@code parent} chains.
	 */
	private List<String> resolveModelTextures(Identifier itemId) {
		List<String> out = new ArrayList<>();
		Set<String> visited = new HashSet<>();
		resolveModelRecursive(itemId.getNamespace() + ":models/item/" + itemId.getPath() + ".json",
				out, visited, 0);
		if (out.isEmpty()) {
			resolveModelRecursive(itemId.getNamespace() + ":items/" + itemId.getPath() + ".json",
					out, visited, 0);
		}
		return out;
	}

	private void resolveModelRecursive(String modelId, List<String> out, Set<String> visited, int depth) {
		if (depth > 8 || !visited.add(modelId)) {
			return;
		}
		Map<String, Object> json = readJson(modelId);
		if (json == null) {
			return;
		}
		Map<String, Object> textures = new LinkedHashMap<>(texturesOf(json));
		for (Object value : textures.values()) {
			if (value instanceof String s) {
				String resolved = resolveTextureReference(modelId, s);
				if (resolved != null && !out.contains(resolved)) {
					out.add(resolved);
				}
			}
		}
		String parent = com.kloberpacks.util.Json.string(json, "parent", null);
		if (parent != null) {
			resolveModelRecursive(resolveModelReference(modelId, parent), out, visited, depth + 1);
		}
	}

	private Map<String, Object> texturesOf(Map<String, Object> json) {
		Object textures = json.get("textures");
		return textures instanceof Map ? castMap(textures) : Map.of();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> castMap(Object value) {
		return (Map<String, Object>) value;
	}

	/** {@code minecraft:item/iron_sword} to {@code minecraft:textures/item/iron_sword.png}. */
	private static String resolveTextureReference(String modelId, String reference) {
		if (reference == null || reference.isBlank() || reference.startsWith("#")) {
			return null;
		}
		String[] parts = ResourcePackLayout.split(reference);
		String path = parts[1];
		if (path.startsWith("textures/")) {
			return parts[0] + ":" + path;
		}
		if (path.startsWith("item/") || path.startsWith("block/") || path.startsWith("entity/")
				|| path.startsWith("models/") || path.startsWith("gui/") || path.startsWith("misc/")
				|| path.startsWith("particle/") || path.startsWith("environment/")) {
			return parts[0] + ":textures/" + path;
		}
		if (!path.contains("/")) {
			// A bare name inside a model in models/block means textures/block/<name>.png.
			String folder = modelId.contains("/block/") ? "block" : "item";
			return parts[0] + ":textures/" + folder + "/" + path + ".png";
		}
		return null;
	}

	private static String resolveModelReference(String fromModelId, String parent) {
		String[] parts = ResourcePackLayout.split(parent);
		String path = parts[1];
		if (path.startsWith("models/")) {
			return parts[0] + ":" + path + ".json";
		}
		return parts[0] + ":models/" + path + ".json";
	}

	private Map<String, Object> readJson(String identifier) {
		Identifier id = Identifier.tryParse(identifier);
		if (id == null) {
			return null;
		}
		Optional<Resource> resource = this.client.getResourceManager().getResource(id);
		if (resource.isEmpty()) {
			return null;
		}
		try (var in = resource.get().open()) {
			return com.kloberpacks.util.Json.parseObject(new String(in.readAllBytes(),
					java.nio.charset.StandardCharsets.UTF_8));
		} catch (Exception e) {
			return null;
		}
	}

	private void buildBlockTargets() {
		String prefix = "minecraft:textures/block/";
		for (String path : this.availableTextures) {
			if (!path.startsWith(prefix) || isArmourPath(path)) {
				continue;
			}
			String targetId = TextureCategory.BLOCKS.id() + "." + path;
			if (this.targets.containsKey(targetId)) {
				continue;
			}
			this.targets.put(targetId, new TargetDefinition(targetId, TextureCategory.BLOCKS,
					prettify(baseName(path)), "", List.of(path), folderOf(path)));
		}
	}

	private void buildMiscTargets() {
		for (String path : this.availableTextures) {
			if (isArmourPath(path) || path.startsWith("minecraft:textures/block/")
					|| path.startsWith("minecraft:textures/item/")
					|| path.startsWith("minecraft:textures/items/")) {
				continue;
			}
			boolean misc = false;
			for (String prefix : MISC_PREFIXES) {
				if (path.startsWith(prefix)) {
					misc = true;
					break;
				}
			}
			if (!misc) {
				continue;
			}
			String targetId = TextureCategory.MISC.id() + "." + path;
			if (this.targets.containsKey(targetId)) {
				continue;
			}
			this.targets.put(targetId, new TargetDefinition(targetId, TextureCategory.MISC,
					prettify(baseName(path)), "", List.of(path), subGroupOf(path)));
		}
	}

	/**
	 * Background pass that reads model/blockstate JSONs so the UI can say which blocks share a texture.
	 * Deliberately off the render thread and capped: it is a convenience, not a requirement.
	 */
	private void startUsageScan() {
		if (!this.usageScanRunning.compareAndSet(false, true)) {
			return;
		}
		net.minecraft.util.Util.ioPool().execute(() -> {
			try {
				Map<String, List<String>> index = new HashMap<>();
				scanReferences("models", index);
				scanReferences("blockstates", index);
				this.usageIndex.putAll(index);
				this.usageScanDone = true;
				Log.get().info("Model reference scan complete for {} textures", index.size());
			} catch (RuntimeException e) {
				Log.get().warn("Model reference scan aborted: {}", e.getMessage());
			} finally {
				this.usageScanRunning.set(false);
			}
		});
	}

	private void scanReferences(String folder, Map<String, List<String>> index) {
		ResourceManager manager = this.client.getResourceManager();
		Map<Identifier, Resource> files;
		try {
			files = manager.listResources(folder, path -> path.getPath().endsWith(".json"));
		} catch (RuntimeException e) {
			return;
		}
		int limit = 12_000;
		int count = 0;
		for (Map.Entry<Identifier, Resource> entry : files.entrySet()) {
			if (count++ > limit) {
				Log.get().info("Model reference scan capped at {} files", limit);
				return;
			}
			String text;
			try (var in = entry.getValue().open()) {
				text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			} catch (Exception e) {
				continue;
			}
			for (String reference : extractTextureReferences(text)) {
				String resolved = resolveTextureReference(entry.getKey().toString(), reference);
				if (resolved == null) {
					continue;
				}
				index.computeIfAbsent(resolved, key -> new ArrayList<>()).add(entry.getKey().getPath());
			}
		}
	}

	/** Cheap string scan: only {@code "layer0": "..."} style entries are needed for the summary line. */
	private static List<String> extractTextureReferences(String json) {
		List<String> out = new ArrayList<>();
		int index = 0;
		while ((index = json.indexOf("\": \"", index)) > 0) {
			int valueStart = index + 4;
			int valueEnd = json.indexOf('"', valueStart);
			if (valueEnd < 0) {
				break;
			}
			String key = readBackwardsKey(json, index);
			if (key != null && (key.startsWith("layer") || key.equals("texture") || key.equals("all"))) {
				String value = json.substring(valueStart, valueEnd);
				if (!value.startsWith("#") && !value.isBlank()) {
					out.add(value);
				}
			}
			index = valueEnd;
		}
		return out;
	}

	/**
	 * @param closingQuote position of the {@code "} that ends the key name, i.e. the first character of
	 *                     the {@code ": "} match
	 */
	private static String readBackwardsKey(String json, int closingQuote) {
		if (closingQuote <= 0) {
			return null;
		}
		int quote = json.lastIndexOf('"', closingQuote - 1);
		if (quote < 0) {
			return null;
		}
		String key = json.substring(quote + 1, closingQuote);
		return key.startsWith("#") ? null : key;
	}

	// ---------------------------------------------------------------- helpers

	private TextureOption stackOption(String identifier, String origin) {
		boolean animated = this.client.getResourceManager()
				.getResource(parseOr(identifier + ".mcmeta")).isPresent();
		int[] size = pngDimensions(this.generatedPack.resolve(TextureRef.stack(identifier)));
		return new TextureOption(prettify(baseName(identifier)), origin, TextureRef.stack(identifier),
				size[0], size[1], animated, size[0] > 0);
	}

	private static Identifier parseOr(String identifier) {
		Identifier parsed = Identifier.tryParse(identifier);
		return parsed == null ? Identifier.withDefaultNamespace("missingno") : parsed;
	}

	private static boolean hasEntry(String packId, String identifier) {
		return InstalledPackLocator.readEntry(packId, identifier) != null;
	}

	private static int[] pngDimensions(byte[] bytes) {
		if (bytes == null || bytes.length < 24) {
			return new int[]{0, 0};
		}
		try {
			int width = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16) | ((bytes[18] & 0xFF) << 8)
					| (bytes[19] & 0xFF);
			int height = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16) | ((bytes[22] & 0xFF) << 8)
					| (bytes[23] & 0xFF);
			if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
				return new int[]{0, 0};
			}
			return new int[]{width, height};
		} catch (RuntimeException e) {
			return new int[]{0, 0};
		}
	}

	private String itemLabel(Identifier id, Item item) {
		try {
			if (item != null) {
				String translated = item.getDescriptionId();
				net.minecraft.network.chat.Component component =
						net.minecraft.network.chat.Component.translatable(translated);
				String text = component.getString();
				if (text != null && !text.equals(translated) && !text.isBlank()) {
					return text;
				}
			}
		} catch (RuntimeException e) {
			Log.get().debug("Could not localise {}", id);
		}
		return prettify(id.getPath());
	}

	private static TextureCategory classify(String itemPath, String label) {
		String value = itemPath.toLowerCase(Locale.ROOT);
		for (Map.Entry<String, TextureCategory> entry : ITEM_NAME_HINTS.entrySet()) {
			if (value.contains(entry.getKey())) {
				return entry.getValue();
			}
		}
		return TextureCategory.ITEMS;
	}

	private static Map<String, TextureCategory> buildNameHints() {
		Map<String, TextureCategory> hints = new LinkedHashMap<>();
		hints.put("sword", TextureCategory.WEAPONS);
		hints.put("spear", TextureCategory.WEAPONS);
		hints.put("mace", TextureCategory.WEAPONS);
		hints.put("trident", TextureCategory.WEAPONS);
		hints.put("bow", TextureCategory.WEAPONS);
		hints.put("crossbow", TextureCategory.WEAPONS);
		hints.put("shield", TextureCategory.WEAPONS);
		hints.put("arrow", TextureCategory.WEAPONS);
		hints.put("wind_charge", TextureCategory.WEAPONS);
		hints.put("pickaxe", TextureCategory.TOOLS);
		hints.put("axe", TextureCategory.TOOLS);
		hints.put("shovel", TextureCategory.TOOLS);
		hints.put("hoe", TextureCategory.TOOLS);
		hints.put("brush", TextureCategory.TOOLS);
		hints.put("shears", TextureCategory.TOOLS);
		hints.put("fishing_rod", TextureCategory.TOOLS);
		hints.put("on_a_stick", TextureCategory.TOOLS);
		hints.put("flint_and_steel", TextureCategory.TOOLS);
		hints.put("bucket", TextureCategory.TOOLS);
		hints.put("spyglass", TextureCategory.TOOLS);
		hints.put("compass", TextureCategory.TOOLS);
		hints.put("clock", TextureCategory.TOOLS);
		return hints;
	}

	private static boolean isArmourPath(String identifier) {
		for (String prefix : ARMOUR_FOLDERS) {
			if (identifier.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	private static String folderOf(String path) {
		int slash = path.lastIndexOf('/');
		return slash < 0 ? "" : path.substring(0, slash);
	}

	private static String subGroupOf(String path) {
		String withoutNamespace = path.substring(path.indexOf(':') + 1);
		String[] parts = withoutNamespace.split("/");
		if (parts.length >= 3) {
			return parts[1] + "/" + parts[2];
		}
		return parts.length >= 2 ? parts[1] : "other";
	}

	static String baseName(String path) {
		int slash = path.lastIndexOf('/');
		String name = slash < 0 ? path : path.substring(slash + 1);
		if (name.endsWith(".png")) {
			name = name.substring(0, name.length() - 4);
		}
		if (name.endsWith(".json")) {
			name = name.substring(0, name.length() - 5);
		}
		return name;
	}

	/** {@code iron_sword_layer_0} to {@code Iron Sword Layer 0}. */
	static String prettify(String name) {
		if (name == null || name.isEmpty()) {
			return "Unnamed";
		}
		String[] words = name.replace('-', '_').split("_");
		StringBuilder out = new StringBuilder();
		for (String word : words) {
			if (word.isEmpty()) {
				continue;
			}
			if (!out.isEmpty()) {
				out.append(' ');
			}
			out.append(Character.toUpperCase(word.charAt(0)));
			if (word.length() > 1) {
				out.append(word.substring(1));
			}
		}
		return out.isEmpty() ? name : out.toString();
	}

	private static final class KloberNames {
		static final String CUSTOM_ORIGIN = "drawn in KloberPacks";

		private KloberNames() {
		}
	}
}
