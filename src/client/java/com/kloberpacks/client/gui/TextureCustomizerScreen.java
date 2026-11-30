package com.kloberpacks.client.gui;

import com.kloberpacks.client.KloberContext;
import com.kloberpacks.client.VersionScreenOpen;
import com.kloberpacks.client.KloberPacksClient;
import com.kloberpacks.client.OverrideApplier;
import com.kloberpacks.client.discovery.TextureDiscovery;
import com.kloberpacks.client.gui.components.ArmourRow;
import com.kloberpacks.client.gui.components.FlatButton;
import com.kloberpacks.client.gui.components.IconButton;
import com.kloberpacks.client.gui.components.PresetBar;
import com.kloberpacks.client.gui.components.SidebarButton;
import com.kloberpacks.client.gui.components.TextureCard;
import com.kloberpacks.client.gui.components.TextField;
import com.kloberpacks.client.gui.dialog.DialogScreen;
import com.kloberpacks.client.gui.dialog.PresetManagerScreen;
import com.kloberpacks.client.preview.PlayerModelRenderer;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TargetDefinition;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.ColourUtil;
import com.kloberpacks.util.Log;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The texture studio: category sidebar, per-piece armour rows, texture browser, live player preview and
 * the preset strip.
 *
 * <p>The layout follows the reference mock - dark sidebar on the left, one row per armour piece that
 * changes, presets as a horizontal thumbnail strip below them, the character doll on the right, and
 * Reset/Apply pinned to the bottom-right - and every control in it is wired: row arrows step through real
 * options, the row switch disables a single piece, the chevron focuses the browser, and the doll can be
 * dragged to rotate.
 *
 * <p>Selection changes update the model preview immediately without a resource reload; only Apply writes
 * files and reloads, which keeps experimenting cheap and the game responsive.
 */
public final class TextureCustomizerScreen extends Screen {
	private static final int HEADER_HEIGHT = 28;
	private static final int PADDING = 8;
	/**
	 * Largest logical area the studio is laid out for. At a small GUI scale the window reports a very
	 * large width, and stretching every panel to it leaves the model plate a thin strip next to a
	 * two-metre card grid - so the whole layout is clamped and centred instead.
	 */
	private static final int DESIGN_WIDTH = 1100;
	private static final int DESIGN_HEIGHT = 640;
	private static final int SIDEBAR_WIDTH = 128;
	private static final int ROW_HEIGHT = 48;
	private static final int ROW_GAP = 6;
	private static final int PRESET_HEIGHT = PresetBar.CHIP_HEIGHT + 14;
	private static final int FOOTER_HEIGHT = 26;
	private static final int CARD = 44;
	private static final int CARD_GAP = 6;
	private static final int CAPTION = 10;
	/** Height of one grid row: a card plus its caption line. Used by drawing, hit testing and scrolling. */
	private static final int ROW_PITCH = CARD + CAPTION + CARD_GAP;

	private KloberContext ctx;
	private KloberConfig config;
	private OverrideApplier applier;
	private PlayerModelRenderer model;

	private TextureCategory category = TextureCategory.ARMOUR;
	private TargetDefinition focused;
	private final List<TargetDefinition> targets = new ArrayList<>();
	private final List<ArmourRow> rows = new ArrayList<>();
	private final List<SidebarButton> sidebarButtons = new ArrayList<>();
	private final List<TextureDiscovery.TextureOption> options = new ArrayList<>();

	private Filter filter = Filter.ALL;
	private String search = "";
	private int listScroll;
	private int gridScroll;
	private int hoveredCard = -1;

	private boolean draggingDoll;
	private double lastMouseX;
	private double lastMouseY;

	private String statusKey = "kloberpacks.status.ready";
	private Object[] statusArgs = new Object[0];
	private long statusUntil;
	private boolean dirty;
	private boolean applyQueued;
	private boolean busy;

	// Geometry, recomputed in init().
	private int areaLeft;
	private int areaTop;
	private int areaRight;
	private int areaBottom;
	private int left;
	private int right;
	private int armourX;
	private int armourWidth;
	private int browserX;
	private int browserWidth;
	private int browserTop;
	private int browserBottom;
	private int gridTop;
	private int previewX;
	private int previewWidth;
	private int previewTop;
	private int previewBottom;
	private int presetY;
	private int footerY;
	private int contentBottom;

	private TextField searchField;
	private PresetBar presetBar;
	private FlatButton applyButton;
	private FlatButton resetButton;
	private FlatButton globalToggle;
	private FlatButton rescanButton;

	private enum Filter {
		ALL, STACK, PRESET, PACK, CUSTOM
	}

	public TextureCustomizerScreen() {
		super(Component.translatable("kloberpacks.title"));
	}

	@Override
	protected void init() {
		this.ctx = KloberContext.get();
		this.config = this.ctx.config().config();
		this.applier = KloberPacksClient.getInstance().applier();
		if (this.model == null) {
			this.model = new PlayerModelRenderer(this.minecraft);
		}
		computeGeometry();
		buildSidebar();
		buildRows();
		buildBrowser();
		buildPreviewControls();
		buildFooter();
		buildPresetBar();
		rebuildTargets();
	}

	// ------------------------------------------------------------------ geometry

	private void computeGeometry() {
		int designWidth = Math.min(this.width, DESIGN_WIDTH);
		int designHeight = Math.min(this.height, DESIGN_HEIGHT);
		this.areaLeft = (this.width - designWidth) / 2;
		this.areaRight = this.areaLeft + designWidth;
		this.areaTop = Math.max(4, (this.height - designHeight) / 2);
		this.areaBottom = this.areaTop + designHeight;
		this.left = this.areaLeft + PADDING;
		this.right = this.areaRight - PADDING;
		int contentTop = this.areaTop + HEADER_HEIGHT + 16;
		this.footerY = this.areaBottom - PADDING - FOOTER_HEIGHT;
		this.presetY = this.footerY - 10 - PRESET_HEIGHT;
		this.contentBottom = this.presetY - 10;
		this.previewWidth = Math.max(128, Math.min(216, (int) (designWidth * 0.21f)));
		this.previewX = this.right - this.previewWidth;
		this.armourX = this.left + SIDEBAR_WIDTH + 10;
		int space = this.previewX - PADDING - this.armourX;
		// Reserve ~250px for the browser; the armour column takes the rest, never below 200.
		this.armourWidth = Math.max(200, Math.min(304, space - 262));
		if (this.armourX + this.armourWidth + 262 > this.previewX) {
			this.armourWidth = Math.max(180, space - 240);
		}
		this.browserX = this.armourX + this.armourWidth + 12;
		this.browserWidth = Math.max(0, this.previewX - 12 - this.browserX);
		this.browserTop = contentTop;
		this.browserBottom = this.contentBottom;
		this.previewTop = contentTop;
		this.previewBottom = this.contentBottom;
		this.gridTop = this.browserTop + 62;
	}

	// ------------------------------------------------------------------ construction

	private void buildSidebar() {
		this.sidebarButtons.clear();
		int y = this.areaTop + HEADER_HEIGHT + 26;
		for (TextureCategory entry : TextureCategory.values()) {
			SidebarButton button = this.addRenderableWidget(new SidebarButton(this.left - 3, y,
					SIDEBAR_WIDTH - 10, 26, entry, Icons.Glyph.valueOf(entry.name()),
					() -> selectCategory(entry), () -> this.category == entry,
					() -> this.config.hasAnyEnabledSelection(entry) ? countActive(entry) : 0));
			this.sidebarButtons.add(button);
			y += 30;
		}
	}

	private int countActive(TextureCategory entry) {
		int count = 0;
		for (String id : this.config.activeTargetIds()) {
			if (KloberConfig.categoryOf(id) == entry) {
				count++;
			}
		}
		return count;
	}

	private void buildRows() {
		this.rows.clear();
		int y = this.areaTop + HEADER_HEIGHT + 26;
		for (ArmourSlot slot : ArmourSlot.values()) {
			ArmourRow row = new ArmourRow(slot, this.config, () -> focusArmourSlot(slot),
					this::onSelectionChanged);
			row.setBounds(this.armourX, y, this.armourWidth, ROW_HEIGHT);
			for (AbstractWidget control : row.createControls()) {
				this.addRenderableWidget(control);
			}
			this.rows.add(row);
			y += ROW_HEIGHT + ROW_GAP;
		}
	}

	private void buildBrowser() {
		if (this.browserWidth < 96) {
			return;
		}
		int x = this.browserX;
		int width = this.browserWidth;
		int top = this.browserTop;
		this.searchField = this.addRenderableWidget(new TextField(x + 6, top + 40, width - 52, 16,
				Component.translatable("kloberpacks.search.placeholder")));
		this.searchField.placeholder(translatable("kloberpacks.search.placeholder"))
				.leadingIcon(Icons.Glyph.SEARCH)
				.responder(text -> {
					this.search = text.toLowerCase(Locale.ROOT);
					rebuildOptions();
				});
		this.addRenderableWidget(new IconButton(x + width - 44, top + 40, 16, 16, Icons.Glyph.ARROW_UP,
				this::unfocusTarget).subtle(true));
		this.addRenderableWidget(new IconButton(x + width - 26, top + 40, 16, 16, Icons.Glyph.CLOSE,
				() -> {
					this.searchField.setValue("");
					this.search = "";
					rebuildOptions();
				}).subtle(true));

		int chipY = top + 60;
		int chipX = x + 6;
		for (Filter value : Filter.values()) {
			String key = "kloberpacks.filter." + value.name().toLowerCase(Locale.ROOT);
			int chipWidth = Math.max(28, this.font.width(translatable(key)) + 10);
			this.addRenderableWidget(new FlatButton(chipX, chipY, chipWidth, 14,
					Component.translatable(key), FlatButton.Style.SECONDARY, () -> {
				this.filter = value;
				rebuildOptions();
			}, () -> this.filter == value));
			chipX += chipWidth + 4;
		}
		this.gridTop = chipY + 18;
	}

	private void buildPreviewControls() {
		int x = this.previewX;
		int width = this.previewWidth;
		int bottom = this.previewBottom;
		this.addRenderableWidget(new IconButton(x + width - 24, this.previewTop + 3, 16, 16, Icons.Glyph.BACK,
				() -> {
					this.model.resetView();
					status("kloberpacks.status.view_reset");
				}).subtle(true).tooltip("kloberpacks.preview.reset_view"));
		this.addRenderableWidget(new IconButton(x + 6, bottom - 20, 18, 16, Icons.Glyph.ARROW_LEFT,
				() -> cycleMaterial(-1)).subtle(true));
		this.addRenderableWidget(new IconButton(x + width - 24, bottom - 20, 18, 16, Icons.Glyph.ARROW_RIGHT,
				() -> cycleMaterial(1)).subtle(true));
		this.addRenderableWidget(new IconButton(x + width - 62, bottom - 44, 18, 16, Icons.Glyph.PENCIL,
				() -> openEditor(null)).subtle(true).tooltip("kloberpacks.preview.edit")
				.enabled(() -> this.focused != null));
		this.addRenderableWidget(new IconButton(x + width - 42, bottom - 44, 18, 16, Icons.Glyph.RESET,
				this::revertFocused).subtle(true).tooltip("kloberpacks.preview.revert")
				.enabled(() -> this.focused != null && this.config.hasSelection(this.focused.id())));
	}

	private void buildFooter() {
		int y = this.footerY;
		int x = this.left + SIDEBAR_WIDTH + 10;
		int available = this.right - x - 160;
		int buttonWidth = Math.max(60, Math.min(94, (available - 12) / 4));
		this.addRenderableWidget(new FlatButton(x, y, buttonWidth, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.new"), FlatButton.Style.SECONDARY,
				() -> openEditor(null), () -> false).withIcon(Icons.Glyph.PLUS));
		this.addRenderableWidget(new FlatButton(x + buttonWidth + 4, y, buttonWidth, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.save_preset"), FlatButton.Style.SECONDARY,
				this::promptSavePreset, () -> !this.config.selections().isEmpty()).withIcon(Icons.Glyph.SAVE));
		this.addRenderableWidget(new FlatButton(x + (buttonWidth + 4) * 2, y, buttonWidth, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.export"), FlatButton.Style.SECONDARY,
				this::promptExport, () -> !this.config.selections().isEmpty()).withIcon(Icons.Glyph.EXPORT));
		this.addRenderableWidget(new FlatButton(x + (buttonWidth + 4) * 3, y, buttonWidth, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.pack_menu"), FlatButton.Style.GHOST,
				() -> {
					this.ctx.config().save();
					this.ctx.activator().openScreen(this);
				}, () -> true).withIcon(Icons.Glyph.FOLDER));

		int right = this.right;
		this.applyButton = this.addRenderableWidget(new FlatButton(right - 76, y, 76, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.apply"), FlatButton.Style.PRIMARY,
				this::requestApply, () -> false).withIcon(Icons.Glyph.APPLY));
		this.resetButton = this.addRenderableWidget(new FlatButton(right - 76 - 6 - 62, y, 62, FOOTER_HEIGHT,
				Component.translatable("kloberpacks.action.reset"), FlatButton.Style.DANGER,
				this::confirmReset, () -> false));
		this.globalToggle = this.addRenderableWidget(new FlatButton(this.left - 3,
				this.areaTop + HEADER_HEIGHT + 26 + TextureCategory.values().length * 30 + 8, SIDEBAR_WIDTH - 10, 18,
				Component.translatable("kloberpacks.toggle.custom_textures"), FlatButton.Style.SECONDARY,
				() -> {
					OverrideApplier.Report report = this.applier.setGlobalEnabled(!this.config.isGlobalEnabled());
					status("kloberpacks.status.global", report.message());
					refreshPreview();
					rebuildOptions();
				}, () -> this.config.isGlobalEnabled()));
	}

	private void buildPresetBar() {
		int x = this.armourX;
		int width = Math.max(120, this.previewX - 12 - x);
		this.presetBar = this.addRenderableWidget(new PresetBar(x, this.presetY + 12, width,
				PresetBar.CHIP_HEIGHT, this.config, this::applyPreset,
				() -> VersionScreenOpen.open(this.minecraft, new PresetManagerScreen(this, this.config))));
	}

	// ------------------------------------------------------------------ data

	private void selectCategory(TextureCategory next) {
		if (this.category == next) {
			return;
		}
		this.category = next;
		this.listScroll = 0;
		this.gridScroll = 0;
		rebuildTargets();
		AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
	}

	private void rebuildTargets() {
		this.targets.clear();
		this.targets.addAll(this.ctx.discovery().targets(this.category));
		if (this.category == TextureCategory.ARMOUR) {
			this.focused = this.targets.isEmpty() ? null : this.targets.get(0);
			for (ArmourRow row : this.rows) {
				row.setExpanded(this.focused != null && row.slot() == this.focused.armourSlot());
			}
		} else if (this.focused == null || this.focused.category() != this.category) {
			this.focused = this.targets.isEmpty() ? null : this.targets.get(0);
			for (ArmourRow row : this.rows) {
				row.setExpanded(false);
			}
		}
		rebuildOptions();
		if (this.presetBar != null) {
			this.presetBar.refresh();
		}
	}

	private void rebuildOptions() {
		refreshOptions();
	}

	private List<TextureDiscovery.TextureOption> rawOptions() {
		return this.focused == null ? List.of() : this.ctx.discovery().optionsForTarget(this.focused);
	}

	private void refreshOptions() {
		this.options.clear();
		String selectedKey = this.focused == null ? "none" : this.config.selection(this.focused.id()).refKey();
		for (TextureDiscovery.TextureOption option : rawOptions()) {
			if (matchesFilter(option) && matchesSearch(option)) {
				this.options.add(option);
			}
		}
		if (!"none".equals(selectedKey)) {
			boolean present = false;
			for (TextureDiscovery.TextureOption option : this.options) {
				if (option.ref().key().equals(selectedKey)) {
					present = true;
					break;
				}
			}
			if (!present) {
				// Never hide the player's current choice: it would look like the selection was lost.
				for (TextureDiscovery.TextureOption option : rawOptions()) {
					if (option.ref().key().equals(selectedKey)) {
						this.options.add(0, option);
						break;
					}
				}
			}
		}
		int contentHeight = totalRows() * ROW_PITCH;
		this.gridScroll = clamp(this.gridScroll, 0, Math.max(0, contentHeight - gridHeight()));
	}

	private int totalRows() {
		return (this.options.size() + columns() - 1) / Math.max(1, columns());
	}

	private boolean matchesFilter(TextureDiscovery.TextureOption option) {
		return switch (this.filter) {
			case ALL -> true;
			case STACK -> option.ref().kind() == TextureRef.Kind.STACK;
			case PRESET -> option.ref().kind() == TextureRef.Kind.PRESET;
			case PACK -> option.ref().kind() == TextureRef.Kind.PACK;
			case CUSTOM -> option.ref().isCustom();
		};
	}

	private boolean matchesSearch(TextureDiscovery.TextureOption option) {
		if (this.search.isEmpty()) {
			return true;
		}
		return option.label().toLowerCase(Locale.ROOT).contains(this.search)
				|| option.ref().key().toLowerCase(Locale.ROOT).contains(this.search)
				|| option.origin().toLowerCase(Locale.ROOT).contains(this.search);
	}

	private void onSelectionChanged() {
		this.dirty = true;
		refreshPreview();
		refreshOptions();
	}

	private void refreshPreview() {
		if (this.model != null) {
			// A disabled armour row should not still be wearing its piece in the preview.
			for (ArmourSlot slot : ArmourSlot.values()) {
				this.model.setSlotVisible(slot, this.config.isTargetActive(ArmourSlot.targetId(slot)));
			}
		}
		if (!this.config.isGlobalEnabled()) {
			this.ctx.previewTextures().restore();
			return;
		}
		try {
			this.ctx.previewTextures().update(this.applier.pendingArmour(this.config),
					this.applier.armourSheetMaterials());
		} catch (RuntimeException | StackOverflowError e) {
			Log.get().debug("Live preview skipped: {}", e.toString());
		}
	}

	private void focusArmourSlot(ArmourSlot slot) {
		TargetDefinition target = this.ctx.discovery().target(ArmourSlot.targetId(slot));
		if (target == null) {
			status("kloberpacks.status.no_target");
			return;
		}
		this.category = TextureCategory.ARMOUR;
		this.focused = target;
		for (ArmourRow row : this.rows) {
			row.setExpanded(row.slot() == slot);
		}
		refreshOptions();
		AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
	}

	private void unfocusTarget() {
		this.focused = null;
		for (ArmourRow row : this.rows) {
			row.setExpanded(false);
		}
		refreshOptions();
		status("kloberpacks.status.pick_target");
	}

	private void pickOption(TextureDiscovery.TextureOption option) {
		if (this.focused == null) {
			return;
		}
		this.config.setSelection(this.focused.id(), option.ref().key(), true);
		this.ctx.config().markDirty();
		onSelectionChanged();
		status("kloberpacks.status.selected", option.label());
	}

	private void revertFocused() {
		if (this.focused == null) {
			status("kloberpacks.status.pick_target");
			return;
		}
		this.config.removeSelection(this.focused.id());
		this.ctx.config().markDirty();
		onSelectionChanged();
		status("kloberpacks.status.reverted", this.focused.label());
	}

	private void cycleMaterial(int direction) {
		List<String> ids = new ArrayList<>(PlayerModelRenderer.PREVIEW_SETS.keySet());
		if (ids.isEmpty()) {
			return;
		}
		int index = Math.max(0, ids.indexOf(this.model.previewSet()));
		String next = ids.get(Math.floorMod(index + direction, ids.size()));
		this.model.setPreviewSet(next);
		status("kloberpacks.status.preview_set", PlayerModelRenderer.PREVIEW_SETS.get(next).label());
	}

	private void cycleTarget(int direction) {
		if (this.targets.isEmpty()) {
			return;
		}
		int index = 0;
		for (int i = 0; i < this.targets.size(); i++) {
			if (this.focused != null && this.targets.get(i).id().equals(this.focused.id())) {
				index = i;
				break;
			}
		}
		this.focused = this.targets.get(Math.floorMod(index + direction, this.targets.size()));
		if (this.category == TextureCategory.ARMOUR) {
			for (ArmourRow row : this.rows) {
				row.setExpanded(this.focused.armourSlot() == row.slot());
			}
		}
		this.gridScroll = 0;
		refreshOptions();
	}

	// ------------------------------------------------------------------ actions

	private void confirmReset() {
		VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
				Component.translatable("kloberpacks.reset.title"),
				Component.translatable("kloberpacks.reset.body"),
				Component.translatable("kloberpacks.action.reset"), this::doReset));
	}

	private void doReset() {
		this.lastReport = this.applier.resetToDefault(this.config, true);
		this.dirty = false;
		this.ctx.config().save();
		refreshPreview();
		rebuildTargets();
		status("kloberpacks.status.reset", this.lastReport.message());
	}

	private OverrideApplier.Report lastReport;

	/** Queue the apply so the working overlay can be drawn first. */
	private void requestApply() {
		this.applyQueued = true;
		this.applyCountdown = 2;
	}

	private void applyChanges() {
		this.applyQueued = false;
		this.busy = true;
		this.ctx.config().save(true);
		long start = System.nanoTime();
		try {
			this.lastReport = this.applier.apply(this.config, this.applier.presetFor(this.config), true);
		} finally {
			this.busy = false;
		}
		long ms = (System.nanoTime() - start) / 1_000_000L;
		this.busy = false;
		this.dirty = false;
		status(this.lastReport.applied() ? "kloberpacks.status.applied" : "kloberpacks.status.apply_failed",
				this.lastReport.message(), ms);
		if (this.lastReport.hasProblems()) {
			VersionScreenOpen.open(this.minecraft, DialogScreen.message(this,
					Component.translatable("kloberpacks.apply.problems"),
					Component.literal(String.join("\n", this.lastReport.problems()))));
		}
		refreshPreview();
		refreshOptions();
	}

	private void promptSavePreset() {
		if (this.config.selections().isEmpty()) {
			status("kloberpacks.status.nothing_to_save");
			return;
		}
		VersionScreenOpen.open(this.minecraft, DialogScreen.prompt(this,
				Component.translatable("kloberpacks.preset.name.title"),
				Component.translatable("kloberpacks.preset.name.body", this.config.selections().size()),
				suggestPresetName(), Component.translatable("kloberpacks.action.save"),
				Component.translatable("kloberpacks.action.cancel"), this::savePreset));
	}

	private String suggestPresetName() {
		String base = this.focused == null ? this.category.displayName() : this.focused.label();
		String candidate = base;
		int index = 2;
		while (this.config.hasPreset(candidate)) {
			candidate = base + " " + index++;
		}
		return candidate;
	}

	private void savePreset(String name) {
		if (name == null || name.isBlank()) {
			status("kloberpacks.status.name_needed");
			return;
		}
		String trimmed = name.trim();
		if (this.config.hasPreset(trimmed)) {
			VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
					Component.translatable("kloberpacks.preset.overwrite.title"),
					Component.translatable("kloberpacks.preset.overwrite.body", trimmed),
					Component.translatable("kloberpacks.action.overwrite"), () -> writePreset(trimmed)));
			return;
		}
		writePreset(trimmed);
	}

	private void writePreset(String name) {
		this.config.addPreset(new KloberConfig.UserPreset(name, this.category.id(),
				this.config.snapshotSelections(this.category), this.config.activePreset()));
		this.ctx.config().markDirty();
		this.ctx.config().save();
		this.presetBar.refresh();
		status("kloberpacks.status.preset_saved", name);
	}

	private void promptExport() {
		VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
				Component.translatable("kloberpacks.export.title"),
				Component.translatable("kloberpacks.export.body"),
				Component.translatable("kloberpacks.action.export"), () -> {
			OverrideApplier.ExportReport report = this.applier.export(false);
			status("kloberpacks.status.exported", report.message());
			if (!report.problems.isEmpty()) {
				VersionScreenOpen.open(this.minecraft, DialogScreen.message(this,
						Component.translatable("kloberpacks.export.problems"),
						Component.literal(String.join("\n", report.problems))));
			}
		}));
	}

	private void openEditor(TextureRef base) {
		if (this.focused == null && !this.targets.isEmpty()) {
			this.focused = this.targets.get(0);
		}
		if (this.focused == null) {
			status("kloberpacks.status.pick_target");
			return;
		}
		this.ctx.config().save();
		TextureRef source = base;
		if (source == null) {
			String key = this.config.selection(this.focused.id()).refKey();
			source = "none".equals(key) ? null : TextureRef.parse(key);
		}
		VersionScreenOpen.open(this.minecraft, new PixelEditorScreen(this.focused.id(), source).from(this));
	}

	/** Called by the editor after a custom texture is written: refresh the browser and the preview. */
	public void onCustomTextureSaved(String targetId, TextureRef ref) {
		this.dirty = true;
		if (this.focused == null || this.focused.id().equals(targetId)) {
			rebuildTargets();
		} else {
			refreshOptions();
		}
		refreshPreview();
		status("kloberpacks.status.custom_saved", ref.fileName());
	}

	private void applyPreset(String presetId) {
		if (presetId.isEmpty()) {
			this.config.selections().clear();
			this.config.setActivePreset("");
			this.ctx.config().markDirty();
			onSelectionChanged();
			status("kloberpacks.status.preset_cleared");
			return;
		}
		if (presetId.startsWith("user:")) {
			String name = presetId.substring(5);
			KloberConfig.UserPreset preset = this.config.preset(name);
			if (preset == null) {
				status("kloberpacks.status.preset_missing", name);
				return;
			}
			for (Map.Entry<String, KloberConfig.Selection> entry : preset.selections().entrySet()) {
				this.config.setSelection(entry.getKey(), entry.getValue().refKey(), entry.getValue().enabled());
			}
			this.config.setActivePreset(presetId);
			this.ctx.config().markDirty();
			onSelectionChanged();
			status("kloberpacks.status.preset_loaded", name, preset.selections().size());
			return;
		}
		PresetDefinition definition = this.ctx.presets().byId(presetId);
		if (definition == null) {
			status("kloberpacks.status.preset_missing", presetId);
			return;
		}
		this.config.setActivePreset(presetId);
		seedFromPreset(definition);
		this.ctx.config().markDirty();
		onSelectionChanged();
		status("kloberpacks.status.preset_applied", definition.name());
	}

	/**
	 * Fill empty targets from a preset so the whole look changes at once, while leaving anything the
	 * player already chose on purpose.
	 */
	private void seedFromPreset(PresetDefinition preset) {
		var index = this.ctx.presets().index(preset);
		if (index == null) {
			return;
		}
		for (TargetDefinition target : this.ctx.discovery().targets().values()) {
			if (this.config.hasSelection(target.id())) {
				continue;
			}
			for (String path : target.texturePaths()) {
				String wanted = path.substring(path.lastIndexOf('/') + 1);
				for (var entry : index.textures()) {
					if (entry.path().endsWith(wanted)) {
						this.config.setSelection(target.id(), TextureRef.preset(preset.id(), entry.path()).key(),
								true);
						break;
					}
				}
				if (this.config.hasSelection(target.id())) {
					break;
				}
			}
		}
		for (ArmourSlot slot : ArmourSlot.values()) {
			String targetId = ArmourSlot.targetId(slot);
			if (this.config.hasSelection(targetId)) {
				continue;
			}
			String folder = "minecraft:textures/entity/equipment/" + slot.layerType().folder() + "/";
			for (var entry : index.textures()) {
				if (entry.path().startsWith(folder) && entry.path().endsWith(".png")) {
					this.config.setSelection(targetId, TextureRef.preset(preset.id(), entry.path()).key(), true);
					break;
				}
			}
		}
	}

	private void status(String key, Object... args) {
		this.statusKey = key;
		this.statusArgs = args;
		this.statusUntil = System.currentTimeMillis() + 6000L;
	}

	private String translatable(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	private int columns() {
		return Math.max(1, (Math.max(1, this.browserWidth) - 16 + CARD_GAP) / (CARD + CARD_GAP));
	}

	private int gridHeight() {
		return Math.max(0, this.browserBottom - this.gridTop - 20);
	}

	// ------------------------------------------------------------------ rendering

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Draw.gradientVertical(graphics, 0, 0, this.width, this.height, Theme.BACKGROUND_SECONDARY,
				Theme.BACKGROUND);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		drawHeader(graphics);
		drawSidebar(graphics);
		if (this.category == TextureCategory.ARMOUR) {
			for (ArmourRow row : this.rows) {
				row.render(graphics, mouseX, mouseY);
			}
		} else {
			drawTargetList(graphics);
		}
		drawBrowser(graphics, mouseX, mouseY);
		drawPreview(graphics);
		drawPresetSection(graphics);
		Draw.separator(graphics, this.left, this.footerY - 6, this.right - this.left, Theme.BORDER);
		drawStatus(graphics);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		if (this.applyQueued || this.busy) {
			drawBusy(graphics);
		}
	}

	/**
	 * The apply runs here rather than in the render pass: it writes a resource pack, mounts archives and
	 * reloads, and doing that while a frame is being extracted re-enters the screen stack mid-draw.
	 * The countdown gives the working overlay at least one painted frame first.
	 */
	@Override
	public void tick() {
		super.tick();
		if (this.applyQueued && --this.applyCountdown <= 0) {
			this.applyQueued = false;
			applyChanges();
		}
	}

	private int applyCountdown;

	private void drawHeader(GuiGraphicsExtractor graphics) {
		if (this.rescanButton == null) {
			this.rescanButton = this.addRenderableWidget(new FlatButton(this.right - 74, this.areaTop + 5, 74, 18,
					Component.translatable("kloberpacks.action.refresh"), FlatButton.Style.GHOST, () -> {
				this.ctx.onReload();
				rebuildTargets();
				status("kloberpacks.status.refreshed");
			}, () -> true).withIcon(Icons.Glyph.RESET).withIconSize(8).leftAligned());
		}
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.title"), this.left + 4, this.areaTop + 6, Theme.TEXT);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.title.subtitle"),
				this.left + 8 + this.font.width(translatable("kloberpacks.title")), this.areaTop + 12,
				Theme.TEXT_SECONDARY);
		Draw.separator(graphics, this.left, this.areaTop + HEADER_HEIGHT, this.right - this.left, Theme.BORDER);
	}

	private void drawSidebar(GuiGraphicsExtractor graphics) {
		Draw.roundedRect(graphics, this.areaLeft + 2, this.areaTop + HEADER_HEIGHT + 4, SIDEBAR_WIDTH + 4,
				Math.max(40, this.previewBottom - HEADER_HEIGHT - 4), Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, this.areaLeft + 2, this.areaTop + HEADER_HEIGHT + 4, SIDEBAR_WIDTH + 4,
				Math.max(40, this.previewBottom - HEADER_HEIGHT - 4), Theme.RADIUS_PANEL, Theme.BORDER);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.section.categories"), this.left + 8,
				HEADER_HEIGHT + 12, Theme.TEXT_DISABLED);
	}

	/** Compact target list used by every non-armour category in the armour column's place. */
	private void drawTargetList(GuiGraphicsExtractor graphics) {
		int x = this.armourX;
		int width = this.armourWidth;
		int top = this.areaTop + HEADER_HEIGHT + 26;
		int height = Math.max(60, this.contentBottom - top);
		Draw.text(graphics, this.font, Component.translatable(this.category.translationKey()), x,
				HEADER_HEIGHT + 12, Theme.TEXT_DISABLED);
		Draw.text(graphics, this.font, this.category.subtitle(), x + width - this.font.width(this.category.subtitle()),
				HEADER_HEIGHT + 12, Theme.TEXT_DISABLED);
		Draw.roundedRect(graphics, x, top, width, height, Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, x, top, width, height, Theme.RADIUS_PANEL, Theme.BORDER);
		int itemHeight = 22;
		int visible = Math.max(1, (height - 8) / itemHeight);
		this.listScroll = clamp(this.listScroll, 0, Math.max(0, this.targets.size() - visible));
		Draw.withScissor(graphics, x + 4, top + 4, width - 8, height - 8, () -> {
			for (int i = this.listScroll; i < Math.min(this.targets.size(), this.listScroll + visible + 1); i++) {
				TargetDefinition target = this.targets.get(i);
				int y = top + 4 + (i - this.listScroll) * itemHeight;
				if (y + itemHeight > this.contentBottom) {
					break;
				}
				boolean selected = this.focused != null && this.focused.id().equals(target.id());
				Draw.roundedRect(graphics, x + 5, y, width - 10, itemHeight - 3, 4,
						selected ? Theme.CARD_SELECTED : Theme.CARD);
				Draw.roundedOutline(graphics, x + 5, y, width - 10, itemHeight - 3, 4,
						selected ? Theme.PURPLE : Theme.BORDER);
				Draw.text(graphics, this.font, TextureCard.shrink(this.font, target.label(), width - 54), x + 10,
						y + 4, selected ? Theme.TEXT : Theme.TEXT_SECONDARY);
				Draw.textRight(graphics, this.font, translatable("kloberpacks.browser.count",
						this.ctx.discovery().optionsForTarget(target).size()), x + width - 12, y + 4,
						Theme.TEXT_DISABLED);
				if (this.config.hasSelection(target.id())) {
					Draw.circle(graphics, x + width - 34, y + 8, 2, Theme.SUCCESS);
				}
			}
		});
	}

	private void drawBrowser(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (this.browserWidth < 96) {
			return;
		}
		int x = this.browserX;
		int width = this.browserWidth;
		int top = this.browserTop;
		int bottom = this.browserBottom;
		Draw.roundedRect(graphics, x, top, width, bottom - top, Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, x, top, width, bottom - top, Theme.RADIUS_PANEL, Theme.BORDER);
		Draw.text(graphics, this.font, this.focused == null
						? Component.translatable("kloberpacks.browser.pick")
						: Component.literal(this.focused.label()), x + 8, top + 6, Theme.TEXT);
		String detail = this.focused == null ? translatable("kloberpacks.browser.pick_hint")
				: translatable("kloberpacks.browser.count", this.options.size()) + " / "
						+ rawOptions().size() + translatable("kloberpacks.browser.options");
		Draw.text(graphics, this.font, detail,
				x + 8 + width - this.font.width(detail) - 12, top + 6, Theme.TEXT_DISABLED);
		if (this.focused != null && !this.focused.detail().isEmpty()) {
			Draw.text(graphics, this.font, this.focused.detail(), x + 8, top + 24, Theme.TEXT_DISABLED);
		}

		if (this.options.isEmpty()) {
			drawEmptyBrowser(graphics, x, top, width, bottom);
			return;
		}
		int areaWidth = width - 12;
		int[] grid = gridColumns(areaWidth);
		int columnCount = grid[0];
		int cellWidth = grid[1];
		int rowHeight = grid[2];
		int areaTop = this.gridTop;
		int areaBottom = bottom - 16;
		int first = Math.max(0, this.gridScroll / rowHeight);
		int last = first + (areaBottom - areaTop) / rowHeight + 2;
		this.hoveredCard = cardAt(mouseX, mouseY);
		Draw.withScissor(graphics, x + 6, areaTop, areaWidth, areaBottom - areaTop, () -> {
			for (int index = first; index < Math.min(last, this.options.size()); index++) {
				int column = index % columnCount;
				int row = index / columnCount;
				int cardX = x + 6 + column * (cellWidth + CARD_GAP);
				int cardY = areaTop + row * rowHeight - this.gridScroll;
				TextureDiscovery.TextureOption option = this.options.get(index);
				boolean hovered = index == this.hoveredCard;
				TextureCard.render(graphics, this.font, this.ctx.thumbnails(), cardX, cardY, CARD, option.ref(),
						option.label(), option.secondary(), option.ref().equals(currentRef()), hovered,
						this.config.isTargetActive(this.focused.id()), armourCrop(), (int) mouseX, (int) mouseY);
			}
		});

		Draw.text(graphics, this.font, Component.translatable("kloberpacks.browser.double_click"), x + 8,
				bottom - 12, Theme.TEXT_DISABLED);
		int contentHeight = totalRows() * rowHeight;
		if (contentHeight > areaBottom - areaTop) {
			int trackHeight = areaBottom - areaTop - 4;
			int thumb = Math.max(14, (int) ((long) trackHeight * (areaBottom - areaTop) / contentHeight));
			float progress = (float) this.gridScroll / Math.max(1, contentHeight - (areaBottom - areaTop));
			int thumbTop = areaTop + 2 + Math.round(progress * (trackHeight - thumb));
			Draw.roundedRect(graphics, x + width - 9, areaTop + 2, 3, trackHeight, 1, Theme.PANEL_DEEP);
			Draw.roundedRect(graphics, x + width - 9, thumbTop, 3, thumb, 1, Theme.PURPLE_DEEP);
		}
	}

	/**
	 * Which card sits under the cursor, from the same geometry the grid is drawn with. Hit testing lives
	 * here instead of in the render loop so a click never depends on the previous frame.
	 */
	private int[] gridColumns(int areaWidth) {
		int columns = Math.max(1, (areaWidth + CARD_GAP) / (CARD + CARD_GAP));
		int cellWidth = Math.min(CARD, (areaWidth - CARD_GAP * (columns - 1)) / columns);
		return new int[]{columns, cellWidth, ROW_PITCH};
	}

	/**
	 * Armour cards should show the piece they stand for, not the whole equipment sheet, so the preview is
	 * cropped to the focused row's region. Nothing else in the mod crops. This is what makes a helmet card
	 * look like a helmet instead of a 64x32 strip of unrelated armour.
	 */
	private ArmourSlot armourCrop() {
		return this.category == TextureCategory.ARMOUR && this.focused != null ? this.focused.armourSlot() : null;
	}

	private int cardAt(double mouseX, double mouseY) {
		if (this.focused == null || !isInsideGrid(mouseX, mouseY) || this.options.isEmpty()) {
			return -1;
		}
		int[] grid = gridColumns(this.browserWidth - 12);
		int columnCount = grid[0];
		int cellWidth = grid[1];
		int rowHeight = grid[2];
		int relativeX = (int) Math.floor(mouseX) - (this.browserX + 6);
		int relativeY = (int) Math.floor(mouseY) - (this.gridTop - this.gridScroll);
		if (relativeX < 0 || relativeY < 0) {
			return -1;
		}
		if (relativeX % (cellWidth + CARD_GAP) > cellWidth || relativeY % rowHeight > CARD) {
			return -1;
		}
		int column = relativeX / (cellWidth + CARD_GAP);
		int row = relativeY / rowHeight;
		if (column >= columnCount) {
			return -1;
		}
		int index = row * columnCount + column;
		return index >= 0 && index < this.options.size() ? index : -1;
	}

	private void drawEmptyBrowser(GuiGraphicsExtractor graphics, int x, int top, int width, int bottom) {
		int centerY = (this.gridTop + bottom) / 2;
		Icons.draw(graphics, Icons.Glyph.LAYER, x + width / 2 - 11, centerY - 26, 22, Theme.PURPLE_DEEP);
		List<FormattedCharSequence> lines = this.font.split(Component.translatable(this.focused == null
				? "kloberpacks.browser.empty.pick" : "kloberpacks.browser.empty.filter"),
				Math.max(60, width - 40));
		int y = centerY - (lines.size() * 10) / 2 + 4;
		for (FormattedCharSequence line : lines) {
			graphics.text(this.font, line, x + (width - this.font.width(line)) / 2, y, Theme.TEXT_SECONDARY);
			y += 10;
		}
	}

	private void drawPreview(GuiGraphicsExtractor graphics) {
		int x = this.previewX;
		int width = this.previewWidth;
		int top = this.previewTop;
		int bottom = this.previewBottom;
		Draw.roundedRect(graphics, x, top, width, bottom - top, Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, x, top, width, bottom - top, Theme.RADIUS_PANEL, Theme.BORDER);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.section.preview"), x + 8, top + 6,
				Theme.TEXT);

		int stageTop = top + 22;
		int stageBottom = bottom - 48;
		Draw.roundedRect(graphics, x + 5, stageTop, width - 10, stageBottom - stageTop, 5, Theme.PANEL_DEEP);
		for (int i = 0; i < 6; i++) {
			Draw.roundedOutline(graphics, x + 5 + i, stageTop + i, width - 10 - i * 2,
					(stageBottom - stageTop) - i * 2, 5, ColourUtil.withAlpha(Theme.PURPLE, 10 - i));
		}
		boolean rendered = false;
		if (this.model != null) {
			rendered = this.model.extract(graphics, x + 5, stageTop, x + width - 5, stageBottom);
			if (!rendered) {
				this.model.extractPlaceholder(graphics, x + 5, stageTop, x + width - 5, stageBottom);
			}
		} else {
			Draw.centeredText(graphics, this.font, Component.translatable("kloberpacks.preview.unavailable"),
					x + width / 2, (stageTop + stageBottom) / 2, Theme.TEXT_DISABLED);
		}

		TextureRef ref = currentRef();
		int infoY = stageBottom + 4;
		String label = this.focused == null ? translatable("kloberpacks.preview.none") : this.focused.label();
		Draw.text(graphics, this.font, TextureCard.shrink(this.font, label, width - 66), x + 8, infoY,
				Theme.TEXT_SECONDARY);
		Draw.textRight(graphics, this.font, ref.isNone() ? translatable("kloberpacks.preview.vanilla")
				: ref.fileName(), x + width - 8, infoY, ref.isNone() ? Theme.TEXT_DISABLED : Theme.TEXT);

		String material = PlayerModelRenderer.PREVIEW_SETS.getOrDefault(this.model.previewSet(),
				new PlayerModelRenderer.PreviewSet("?", null, null, null, null)).label();
		Draw.centeredText(graphics, this.font, material, x + width / 2, bottom - 16, Theme.TEXT_SECONDARY);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.preview.set"), x + 28, bottom - 16,
				Theme.TEXT_DISABLED);
	}

	private void drawPresetSection(GuiGraphicsExtractor graphics) {
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.section.presets"), this.armourX,
				this.presetY, Theme.TEXT_DISABLED);
		String selected = this.presetBar == null ? null : this.presetBar.describeSelected();
		if (selected != null) {
			Draw.text(graphics, this.font, Component.literal("· " + selected),
					this.armourX + 4 + this.font.width(translatable("kloberpacks.section.presets")),
					this.presetY, Theme.PURPLE_LIGHT);
		}
		PresetDefinition preset = this.applier == null ? null : this.applier.presetFor(this.config);
		if (preset != null && preset.author() != null && !preset.author().isEmpty()) {
			Draw.textRight(graphics, this.font, preset.author(), this.previewX - 12, this.presetY,
					Theme.TEXT_DISABLED);
		}
	}

	private void drawStatus(GuiGraphicsExtractor graphics) {
		boolean timedOut = System.currentTimeMillis() > this.statusUntil;
		if (timedOut) {
			if (!this.dirty) {
				return;
			}
			Draw.text(graphics, this.font, Component.translatable("kloberpacks.status.dirty"), this.left + 4,
					this.footerY - 20, Theme.WARNING);
			return;
		}
		String text = translatable(this.statusKey, this.statusArgs);
		if (this.lastReport != null && this.lastReport.hasProblems() && text.length() < this.width) {
			text += translatable("kloberpacks.status.warnings", this.lastReport.problems().size());
		}
		Draw.text(graphics, this.font, text, this.left + 4, this.footerY - 20, Theme.TEXT_SECONDARY);
	}

	private void drawBusy(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, this.width, this.height, Theme.DIM);
		int width = 180;
		int height = 34;
		int x = (this.width - width) / 2;
		int y = (this.height - height) / 2;
		Draw.roundedRect(graphics, x, y, width, height, Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, x, y, width, height, Theme.RADIUS_PANEL, Theme.PURPLE);
		Draw.centeredText(graphics, this.font, Component.translatable("kloberpacks.busy.applying"),
				x + width / 2, y + 8, Theme.TEXT);
		int phase = (int) (System.currentTimeMillis() / 120L) % 12;
		for (int i = 0; i < 12; i++) {
			int alpha = Math.abs(i - phase) < 3 ? 220 : 60;
			graphics.fill(x + 20 + i * 12, y + 22, x + 28 + i * 12, y + 25, Theme.withAlpha(Theme.PURPLE, alpha));
		}
	}

	private TextureRef currentRef() {
		return this.focused == null ? TextureRef.none()
				: TextureRef.parse(this.config.selection(this.focused.id()).refKey());
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mouseX = event.x();
		double mouseY = event.y();
		int card = cardAt(mouseX, mouseY);
		this.hoveredCard = card;
		if (card >= 0 && event.button() == 1) {
			// Right click a card: edit that exact texture.
			openEditor(this.options.get(card).ref());
			return true;
		}
		if (card >= 0) {
			pickOption(this.options.get(card));
			return true;
		}
		if (this.category != TextureCategory.ARMOUR && isInsideTargetList(mouseX, mouseY)) {
			TargetDefinition target = targetAt(mouseX, mouseY);
			if (target != null) {
				this.focused = target;
				this.gridScroll = 0;
				refreshOptions();
				return true;
			}
		}
		if (this.category == TextureCategory.ARMOUR) {
			for (ArmourRow row : this.rows) {
				if (row.contains(mouseX, mouseY)) {
					// Let the row's own controls win when the cursor is on one of them.
					if (!overControl(row, mouseX, mouseY)) {
						focusArmourSlot(row.slot());
						return true;
					}
					return super.mouseClicked(event, doubleClick);
				}
			}
		}
		if (isInsideStage(mouseX, mouseY)) {
			this.draggingDoll = true;
			this.lastMouseX = mouseX;
			this.lastMouseY = mouseY;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private boolean overControl(ArmourRow row, double mouseX, double mouseY) {
		for (AbstractWidget control : row.controlsForHitTest()) {
			if (control.isMouseOver(mouseX, mouseY)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.draggingDoll = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double scrollX, double scrollY) {
		if (this.draggingDoll) {
			this.model.dragBy(event.x() - this.lastMouseX, event.y() - this.lastMouseY);
			this.lastMouseX = event.x();
			this.lastMouseY = event.y();
			return true;
		}
		return super.mouseDragged(event, scrollX, scrollY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (this.category == TextureCategory.ARMOUR ? isInsideColumn(mouseX, mouseY)
				: isInsideTargetList(mouseX, mouseY)) {
			this.listScroll = clamp(this.listScroll - (int) Math.signum(vertical), 0,
					Math.max(0, this.targets.size() - 1));
			return true;
		}
		if (this.browserWidth >= 96 && isInsideGrid(mouseX, mouseY)) {
			int contentHeight = totalRows() * ROW_PITCH;
			this.gridScroll = clamp(this.gridScroll - (int) (vertical * (CARD + CARD_GAP)), 0,
					Math.max(0, contentHeight - gridHeight()));
			return true;
		}
		if (this.presetBar != null && this.presetBar.isMouseOver(mouseX, mouseY)) {
			return this.presetBar.mouseScrolled(mouseX, mouseY, horizontal, vertical);
		}
		return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
	}

	private boolean isInsideColumn(double mouseX, double mouseY) {
		return mouseX >= this.armourX && mouseX <= this.armourX + this.armourWidth
				&& mouseY >= HEADER_HEIGHT + 22 && mouseY <= this.contentBottom;
	}

	private boolean isInsideTargetList(double mouseX, double mouseY) {
		return this.browserWidth >= 96 && isInsideColumn(mouseX, mouseY);
	}

	private boolean isInsideStage(double mouseX, double mouseY) {
		return mouseX >= this.previewX + 5 && mouseX <= this.previewX + this.previewWidth - 5
				&& mouseY >= this.previewTop + 22 && mouseY <= this.previewBottom - 48;
	}

	private boolean isInsideGrid(double mouseX, double mouseY) {
		return this.browserWidth >= 96 && mouseX >= this.browserX && mouseX <= this.browserX + this.browserWidth
				&& mouseY >= this.gridTop && mouseY <= this.browserBottom - 16;
	}

	private TargetDefinition targetAt(double mouseX, double mouseY) {
		int top = this.areaTop + HEADER_HEIGHT + 26;
		int index = this.listScroll + (int) ((mouseY - (top + 4)) / 22);
		if (index < 0 || index >= this.targets.size()) {
			return null;
		}
		return this.targets.get(index);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.searchField != null && this.searchField.isFocused()) {
			if (event.isEscape()) {
				this.searchField.setFocused(false);
				return true;
			}
			return this.searchField.keyPressed(event) || super.keyPressed(event);
		}
		if (event.isEscape()) {
			if (this.focused != null) {
				unfocusTarget();
				return true;
			}
			this.onClose();
			return true;
		}
		if (event.hasControlDown() && event.key() == InputConstants.KEY_S) {
			requestApply();
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_F) {
			if (this.searchField != null) {
				this.searchField.setFocused(true);
			}
			return true;
		}
		if (key == InputConstants.KEY_N) {
			openEditor(null);
			return true;
		}
		if (event.isLeft()) {
			cycleTarget(-1);
			return true;
		}
		if (event.isRight()) {
			cycleTarget(1);
			return true;
		}
		if (key == InputConstants.KEY_UP) {
			cycleMaterial(-1);
			return true;
		}
		if (key == InputConstants.KEY_DOWN) {
			cycleMaterial(1);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (this.searchField != null && this.searchField.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		this.ctx.config().save();
		if (this.dirty && this.minecraft.player != null) {
			this.applier.notify(this.minecraft, "KloberPacks: changes are not applied yet", true);
		}
		VersionScreenOpen.open(this.minecraft, null);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
