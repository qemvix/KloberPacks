package com.kloberpacks.config;

import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The whole KloberPacks state, as an in-memory, Minecraft-independent data object.
 *
 * <p>Four levels of enablement exist on purpose and are kept separate, because a player expects
 * "turn this off for now" to never lose their work:
 * <ol>
 *   <li>the selected texture for a target ({@link Selection#refKey()})</li>
 *   <li>whether that individual selection is enabled ({@link Selection#enabled()})</li>
 *   <li>whether its category is enabled ({@link #isCategoryEnabled(TextureCategory)})</li>
 *   <li>whether all custom textures are enabled ({@link #isGlobalEnabled()})</li>
 * </ol>
 * The effective state is derived by {@link #isTargetActive(String)}; nothing ever deletes a
 * selection when a toggle flips.
 */
public final class KloberConfig {
	/** Current on-disk format. Bump this and add a rule to {@link ConfigMigration} on change. */
	public static final int CURRENT_VERSION = 3;

	/** Pseudo-category meaning "the preset covers every category". */
	public static final String SCOPE_ALL = "all";

	/** A texture choice for one target, plus its own enable flag. */
	public record Selection(String refKey, boolean enabled) {
		public static Selection of(String refKey) {
			return new Selection(refKey, true);
		}

		public Selection withRefKey(String key) {
			return new Selection(key, this.enabled);
		}

		public Selection withEnabled(boolean value) {
			return new Selection(this.refKey, value);
		}

		public Map<String, Object> toJson() {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("texture", this.refKey);
			map.put("enabled", this.enabled);
			return map;
		}

		public static Selection fromJson(Map<String, Object> map) {
			String key = Json.string(map, "texture", Json.string(map, "ref", null));
			if (key == null) {
				return null;
			}
			return new Selection(key, Json.bool(map, "enabled", true));
		}
	}

	/** A player-authored preset: a named snapshot of selections, optionally limited to one category. */
	public static final class UserPreset {
		private final String name;
		private final String scope;
		private final Map<String, Selection> selections;
		private final String basePreset;

		public UserPreset(String name, String scope, Map<String, Selection> selections, String basePreset) {
			this.name = name;
			this.scope = scope == null || scope.isBlank() ? SCOPE_ALL : scope.toLowerCase(Locale.ROOT);
			this.selections = new LinkedHashMap<>(selections);
			this.basePreset = basePreset == null ? "" : basePreset;
		}

		public String name() {
			return this.name;
		}

		public String scope() {
			return this.scope;
		}

		public Map<String, Selection> selections() {
			return this.selections;
		}

		/** Which bundled preset this was built on, so applying the preset can re-mount that pack. */
		public String basePreset() {
			return this.basePreset;
		}

		public boolean covers(TextureCategory category) {
			return SCOPE_ALL.equals(this.scope)
					|| (category != null && this.scope.equals(category.id()));
		}

		public Map<String, Object> toJson() {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("scope", this.scope);
			map.put("base", this.basePreset);
			Map<String, Object> entries = new LinkedHashMap<>();
			for (Map.Entry<String, Selection> entry : this.selections.entrySet()) {
				entries.put(entry.getKey(), entry.getValue().toJson());
			}
			map.put("selections", entries);
			return map;
		}

		public static UserPreset fromJson(String name, Map<String, Object> map) {
			Map<String, Object> selections = Json.object(map, "selections");
			Map<String, Selection> parsed = new LinkedHashMap<>();
			for (Map.Entry<String, Object> entry : selections.entrySet()) {
				if (entry.getValue() instanceof Map<?, ?> raw) {
					Selection selection = Selection.fromJson(cast(raw));
					if (selection != null) {
						parsed.put(entry.getKey(), selection);
					}
				}
			}
			return new UserPreset(name, Json.string(map, "scope", SCOPE_ALL), parsed, Json.string(map, "base", ""));
		}
	}

	/** Persisted pixel-editor preferences. */
	public record EditorPreferences(int zoom, boolean mirrorHorizontal, boolean mirrorVertical,
			List<Integer> recentColours, int lastWidth, int lastHeight) {
		public static EditorPreferences defaults() {
			return new EditorPreferences(16, false, false, new ArrayList<>(), 16, 16);
		}

		public EditorPreferences withZoom(int value) {
			return new EditorPreferences(clamp(value, 2, 48), this.mirrorHorizontal, this.mirrorVertical,
					this.recentColours, this.lastWidth, this.lastHeight);
		}

		public EditorPreferences withMirror(boolean horizontal, boolean vertical) {
			return new EditorPreferences(this.zoom, horizontal, vertical, this.recentColours,
					this.lastWidth, this.lastHeight);
		}

		public EditorPreferences withSize(int width, int height) {
			return new EditorPreferences(this.zoom, this.mirrorHorizontal, this.mirrorVertical,
					this.recentColours, width, height);
		}

		/** Newest first, capped so the recent list cannot grow without bound. */
		public EditorPreferences withRecentColour(int argb) {
			List<Integer> recent = new ArrayList<>();
			recent.add(argb);
			for (Integer existing : this.recentColours) {
				if (existing != null && existing != argb && recent.size() < 12) {
					recent.add(existing);
				}
			}
			return new EditorPreferences(this.zoom, this.mirrorHorizontal, this.mirrorVertical, recent,
					this.lastWidth, this.lastHeight);
		}

		private static int clamp(int value, int min, int max) {
			return Math.max(min, Math.min(max, value));
		}

		public Map<String, Object> toJson() {
			Map<String, Object> map = new LinkedHashMap<>();
			map.put("zoom", this.zoom);
			map.put("mirror_horizontal", this.mirrorHorizontal);
			map.put("mirror_vertical", this.mirrorVertical);
			List<Object> recent = new ArrayList<>(this.recentColours);
			map.put("recent_colours", recent);
			map.put("width", this.lastWidth);
			map.put("height", this.lastHeight);
			return map;
		}

		public static EditorPreferences fromJson(Map<String, Object> map) {
			List<Integer> recent = new ArrayList<>();
			for (Object value : Json.array(map, "recent_colours")) {
				if (value instanceof Number n) {
					recent.add(n.intValue());
				}
			}
			return new EditorPreferences(
					Json.integer(map, "zoom", 16),
					Json.bool(map, "mirror_horizontal", false),
					Json.bool(map, "mirror_vertical", false),
					recent,
					Json.integer(map, "width", 16),
					Json.integer(map, "height", 16));
		}
	}

	private int configVersion = CURRENT_VERSION;
	private boolean globalEnabled = true;
	private final Map<String, Boolean> categoryEnabled = new LinkedHashMap<>();
	private final Map<String, Selection> selections = new LinkedHashMap<>();
	private final Map<String, UserPreset> presets = new LinkedHashMap<>();
	private String activePreset = "";
	private EditorPreferences editor = EditorPreferences.defaults();
	private List<String> baselineResourcePacks = new ArrayList<>();
	private boolean baselineCaptured;

	public static KloberConfig createDefault() {
		KloberConfig config = new KloberConfig();
		for (TextureCategory category : TextureCategory.values()) {
			config.categoryEnabled.put(category.id(), true);
		}
		return config;
	}

	// ---------------------------------------------------------------- toggles

	public boolean isGlobalEnabled() {
		return this.globalEnabled;
	}

	public void setGlobalEnabled(boolean value) {
		this.globalEnabled = value;
	}

	public boolean isCategoryEnabled(TextureCategory category) {
		return category == null || this.categoryEnabled.getOrDefault(category.id(), true);
	}

	public void setCategoryEnabled(TextureCategory category, boolean value) {
		if (category != null) {
			this.categoryEnabled.put(category.id(), value);
		}
	}

	/**
	 * A category counts as "on" when at least one of its selections is enabled. Used to draw the
	 * category switch in a mixed state and to avoid switching a category off by accident.
	 */
	public boolean hasAnyEnabledSelection(TextureCategory category) {
		if (category == null) {
			return false;
		}
		String prefix = category.id() + ".";
		for (Map.Entry<String, Selection> entry : this.selections.entrySet()) {
			if (entry.getKey().startsWith(prefix) && entry.getValue().enabled()
					&& !entry.getValue().refKey().equals(com.kloberpacks.texture.TextureRef.NONE_KEY)) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- selections

	public Map<String, Selection> selections() {
		return this.selections;
	}

	/** Never null: an unset target reads back as the none-selection so callers can chain safely. */
	public Selection selection(String targetId) {
		Selection selection = this.selections.get(targetId);
		return selection == null ? Selection.of(com.kloberpacks.texture.TextureRef.NONE_KEY) : selection;
	}

	public boolean hasSelection(String targetId) {
		Selection selection = this.selections.get(targetId);
		return selection != null && !selection.refKey().equals(com.kloberpacks.texture.TextureRef.NONE_KEY);
	}

	/** Store a selection. Passing {@code null} or the none-reference clears it. */
	public void setSelection(String targetId, String refKey, boolean enabled) {
		if (refKey == null || refKey.equals(com.kloberpacks.texture.TextureRef.NONE_KEY)) {
			this.selections.remove(targetId);
			return;
		}
		this.selections.put(targetId, new Selection(refKey, enabled));
	}

	/** Convenience overload used by the UI: stores an enabled selection. */
	public void setSelection(String targetId, com.kloberpacks.texture.TextureRef ref) {
		setSelection(targetId, ref == null ? com.kloberpacks.texture.TextureRef.NONE_KEY : ref.key(), true);
	}

	public void removeSelection(String targetId) {
		this.selections.remove(targetId);
	}

	public void setSelectionEnabled(String targetId, boolean enabled) {
		Selection selection = this.selections.get(targetId);
		if (selection != null) {
			this.selections.put(targetId, selection.withEnabled(enabled));
		}
	}

	/**
	 * The single place where the four enablement levels are combined. Callers must never re-derive it
	 * themselves, otherwise the preview and the generated pack can disagree.
	 */
	public boolean isTargetActive(String targetId, TextureCategory category) {
		if (!this.globalEnabled || !isCategoryEnabled(category)) {
			return false;
		}
		Selection selection = this.selections.get(targetId);
		return selection != null && selection.enabled()
				&& !selection.refKey().equals(com.kloberpacks.texture.TextureRef.NONE_KEY);
	}

	public boolean isTargetActive(String targetId) {
		return isTargetActive(targetId, categoryOf(targetId));
	}

	public static TextureCategory categoryOf(String targetId) {
		int dot = targetId == null ? -1 : targetId.indexOf('.');
		return dot <= 0 ? null : TextureCategory.byId(targetId.substring(0, dot));
	}

	public List<String> activeTargetIds() {
		List<String> ids = new ArrayList<>();
		for (Map.Entry<String, Selection> entry : this.selections.entrySet()) {
			if (isTargetActive(entry.getKey())) {
				ids.add(entry.getKey());
			}
		}
		ids.sort(null);
		return ids;
	}

	// ---------------------------------------------------------------- presets

	public Map<String, UserPreset> presets() {
		return this.presets;
	}

	public UserPreset preset(String name) {
		return this.presets.get(name);
	}

	public boolean hasPreset(String name) {
		return this.presets.containsKey(name);
	}

	/** @return false when the name is empty or already taken (case-insensitive) */
	public boolean addPreset(UserPreset preset) {
		String name = preset.name() == null ? "" : preset.name().trim();
		if (name.isEmpty() || name.length() > 32 || containsNameIgnoreCase(name)) {
			return false;
		}
		this.presets.put(name, new UserPreset(name, preset.scope(), preset.selections(), preset.basePreset()));
		return true;
	}

	public boolean renamePreset(String from, String to) {
		UserPreset existing = this.presets.get(from);
		String name = to == null ? "" : to.trim();
		if (existing == null || name.isEmpty() || name.length() > 32 || !name.equalsIgnoreCase(from)
				&& containsNameIgnoreCase(name)) {
			return false;
		}
		this.presets.remove(from);
		if (this.activePreset.equalsIgnoreCase(from)) {
			this.activePreset = name;
		}
		this.presets.put(name, new UserPreset(name, existing.scope(), existing.selections(), existing.basePreset()));
		return true;
	}

	public boolean deletePreset(String name) {
		if (this.presets.remove(name) == null) {
			return false;
		}
		if (name.equals(this.activePreset)) {
			this.activePreset = "";
		}
		return true;
	}

	private boolean containsNameIgnoreCase(String name) {
		for (String existing : this.presets.keySet()) {
			if (existing.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public String activePreset() {
		return this.activePreset;
	}

	public void setActivePreset(String id) {
		this.activePreset = id == null ? "" : id;
	}

	// ---------------------------------------------------------------- editor + baseline

	public EditorPreferences editor() {
		return this.editor;
	}

	public void setEditor(EditorPreferences editor) {
		this.editor = editor == null ? EditorPreferences.defaults() : editor;
	}

	/**
	 * The player's own enabled-pack list as it was before KloberPacks first touched it. Storing it is
	 * what makes "Reset to Default" able to hand their ordering back instead of guessing.
	 */
	public List<String> baselineResourcePacks() {
		return this.baselineResourcePacks;
	}

	public void setBaselineResourcePacks(List<String> ids) {
		this.baselineResourcePacks = ids == null ? new ArrayList<>() : new ArrayList<>(ids);
		this.baselineCaptured = true;
	}

	public boolean isBaselineCaptured() {
		return this.baselineCaptured;
	}

	public int configVersion() {
		return this.configVersion;
	}

	// ---------------------------------------------------------------- serialisation

	public Map<String, Object> toJson() {
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("version", this.configVersion);
		root.put("global_enabled", this.globalEnabled);
		root.put("active_preset", this.activePreset);

		Map<String, Object> categories = new LinkedHashMap<>();
		for (Map.Entry<String, Boolean> entry : this.categoryEnabled.entrySet()) {
			categories.put(entry.getKey(), entry.getValue());
		}
		root.put("categories", categories);

		Map<String, Object> selections = new LinkedHashMap<>();
		for (Map.Entry<String, Selection> entry : new TreeMap<>(this.selections).entrySet()) {
			selections.put(entry.getKey(), entry.getValue().toJson());
		}
		root.put("selections", selections);

		Map<String, Object> presets = new LinkedHashMap<>();
		for (Map.Entry<String, UserPreset> entry : this.presets.entrySet()) {
			presets.put(entry.getKey(), entry.getValue().toJson());
		}
		root.put("presets", presets);

		root.put("editor", this.editor.toJson());
		root.put("baseline_packs", new ArrayList<Object>(this.baselineResourcePacks));
		root.put("baseline_captured", this.baselineCaptured);
		return root;
	}

	public String toJsonString() {
		return Json.write(toJson());
	}

	/**
	 * Rebuild a config from parsed JSON. Unknown keys are ignored and missing keys fall back to
	 * defaults, so a hand-edited or older file still loads.
	 *
	 * @throws Json.MissingFieldsException when the document holds no usable data at all
	 */
	public static KloberConfig fromJson(Map<String, Object> raw) {
		Map<String, Object> migrated = ConfigMigration.migrate(raw);
		KloberConfig config = createDefault();
		config.configVersion = Json.integer(migrated, "version", CURRENT_VERSION);
		config.globalEnabled = Json.bool(migrated, "global_enabled", true);
		config.activePreset = Json.string(migrated, "active_preset", "");

		Map<String, Object> categories = Json.object(migrated, "categories");
		for (Map.Entry<String, Object> entry : categories.entrySet()) {
			if (TextureCategory.byId(entry.getKey()) != null) {
				config.categoryEnabled.put(entry.getKey(), Json.bool(categories, entry.getKey(), true));
			}
		}
		for (TextureCategory category : TextureCategory.values()) {
			config.categoryEnabled.putIfAbsent(category.id(), true);
		}

		Map<String, Object> selections = Json.object(migrated, "selections");
		for (Map.Entry<String, Object> entry : selections.entrySet()) {
			if (entry.getValue() instanceof Map<?, ?> map) {
				Selection selection = Selection.fromJson(cast(map));
				if (selection != null) {
					config.selections.put(entry.getKey(), selection);
				}
			}
		}

		Map<String, Object> presets = Json.object(migrated, "presets");
		for (Map.Entry<String, Object> entry : presets.entrySet()) {
			if (entry.getValue() instanceof Map<?, ?> map) {
				UserPreset preset = UserPreset.fromJson(entry.getKey(), cast(map));
				if (!preset.name().isEmpty()) {
					config.presets.put(preset.name(), preset);
				}
			}
		}

		config.editor = EditorPreferences.fromJson(Json.object(migrated, "editor"));
		config.baselineResourcePacks = Json.stringList(migrated, "baseline_packs");
		config.baselineCaptured = Json.bool(migrated, "baseline_captured", !config.baselineResourcePacks.isEmpty());
		return config;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> cast(Map<?, ?> map) {
		return (Map<String, Object>) map;
	}

	/** Snapshot of the current selections, used when creating a preset. */
	public Map<String, Selection> snapshotSelections(TextureCategory scope) {
		Map<String, Selection> copy = new LinkedHashMap<>();
		for (Map.Entry<String, Selection> entry : this.selections.entrySet()) {
			if (scope == null || scope == categoryOf(entry.getKey())) {
				copy.put(entry.getKey(), entry.getValue());
			}
		}
		return copy;
	}
}
