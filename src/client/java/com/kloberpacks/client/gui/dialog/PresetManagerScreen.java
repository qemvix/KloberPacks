package com.kloberpacks.client.gui.dialog;

import com.kloberpacks.client.KloberContext;
import com.kloberpacks.client.VersionScreenOpen;
import com.kloberpacks.client.KloberPacksClient;
import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.client.gui.components.FlatButton;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.texture.TextureCategory;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Preset management: apply, rename, duplicate, export or delete the player's own presets, and browse the
 * bundled ones.
 *
 * <p>Bundled presets are read-only by design - they ship inside the jar - but each offers a "duplicate"
 * action that copies its selections into an editable user preset.
 */
public final class PresetManagerScreen extends Screen {
	private static final int ROW_HEIGHT = 46;

	private final Screen parent;
	private final KloberConfig config;
	private final List<Row> rows = new ArrayList<>();
	private int scroll;
	private int hovered = -1;

	private record Row(String key, String name, String detail, boolean userPreset, int accent) {
	}

	public PresetManagerScreen(Screen parent, KloberConfig config) {
		super(Component.translatable("kloberpacks.presets.title"));
		this.parent = parent;
		this.config = config;
	}

	@Override
	protected void init() {
		rebuildRows();
		int bottom = this.height - 32;
		this.addRenderableWidget(new FlatButton(8, bottom, 96, 20,
				Component.translatable("kloberpacks.action.new_from_current"), FlatButton.Style.PRIMARY,
				this::saveCurrentAsPreset));
		this.addRenderableWidget(new FlatButton(this.width - 104, bottom, 96, 20,
				Component.translatable("kloberpacks.action.close"), FlatButton.Style.SECONDARY,
				() -> VersionScreenOpen.open(this.minecraft, this.parent)));
	}

	private void rebuildRows() {
		this.rows.clear();
		for (PresetDefinition preset : KloberContext.get().presets().presets()) {
			var index = KloberContext.get().presets().index(preset);
			this.rows.add(new Row("bundled:" + preset.id(), preset.name(),
					(index == null ? 0 : index.textures().size()) + " textures - " + preset.author(), false,
					preset.accentArgb()));
		}
		for (String name : this.config.presets().keySet()) {
			KloberConfig.UserPreset preset = this.config.presets().get(name);
			if (preset == null) {
				continue;
			}
			String scope = translatable("kloberpacks.presets.scope." + preset.scope());
			this.rows.add(new Row("user:" + name, name,
					preset.selections().size() + " overrides - " + scope, true, Theme.SUCCESS));
		}
	}

	private String translatable(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Draw.gradientVertical(graphics, 0, 0, this.width, this.height, Theme.BACKGROUND_SECONDARY,
				Theme.BACKGROUND);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		this.actionSlots.clear();
		Draw.text(graphics, this.font, this.title, 8, 8, Theme.TEXT);
		Draw.textRight(graphics, this.font, Component.translatable("kloberpacks.presets.hint"),
				this.width - 8, 9, Theme.TEXT_SECONDARY);
		Draw.separator(graphics, 8, 22, this.width - 16, Theme.BORDER);

		int listTop = 28;
		int listBottom = this.height - 36;
		int visible = Math.max(1, (listBottom - listTop) / (ROW_HEIGHT + 4));
		this.scroll = Math.max(0, Math.min(this.scroll, Math.max(0, this.rows.size() - visible)));
		this.hovered = -1;
		for (int i = this.scroll; i < Math.min(this.rows.size(), this.scroll + visible + 1); i++) {
			Row row = this.rows.get(i);
			int y = listTop + (i - this.scroll) * (ROW_HEIGHT + 4);
			if (y + ROW_HEIGHT > listBottom) {
				break;
			}
			boolean hoveredRow = mouseX >= 8 && mouseX <= this.width - 8 && mouseY >= y && mouseY <= y + ROW_HEIGHT;
			if (hoveredRow) {
				this.hovered = i;
			}
			drawRow(graphics, row, i, y, hoveredRow);
		}
		if (this.rows.isEmpty()) {
			Draw.centeredText(graphics, this.font, Component.translatable("kloberpacks.presets.none"),
					this.width / 2, listTop + 30, Theme.TEXT_DISABLED);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	private void drawRow(GuiGraphicsExtractor graphics, Row row, int index, int y, boolean hovered) {
		int x = 8;
		int width = this.width - 16;
		Draw.roundedRect(graphics, x, y, width, ROW_HEIGHT, Theme.RADIUS_CARD,
				hovered ? Theme.CARD_HOVER : Theme.CARD);
		Draw.roundedOutline(graphics, x, y, width, ROW_HEIGHT, Theme.RADIUS_CARD,
				hovered ? Theme.PURPLE : Theme.BORDER);
		Draw.roundedRect(graphics, x + 6, y + 6, 34, ROW_HEIGHT - 12, 4, Theme.PURPLE_SURFACE);
		Icons.draw(graphics, row.userPreset() ? Icons.Glyph.STAR : Icons.Glyph.LAYER, x + 13, y + 13, 20,
				row.accent());
		Draw.text(graphics, this.font, row.name(), x + 48, y + 8, Theme.TEXT);
		Draw.text(graphics, this.font, row.detail(), x + 48, y + 20, Theme.TEXT_SECONDARY);
		String badge = translatable(row.userPreset() ? "kloberpacks.presets.yours" : "kloberpacks.presets.bundled");
		Draw.textRight(graphics, this.font, badge, x + width - 8, y + 8, row.userPreset() ? Theme.SUCCESS
				: Theme.PURPLE_LIGHT);

		int actionY = y + ROW_HEIGHT - 18;
		FlatButton.Style style = FlatButton.Style.GHOST;
		int actionX = x + width - 8;
		actionX = drawAction(graphics, actionX, actionY, "kloberpacks.action.delete", style, index, true);
		drawAction(graphics, actionX, actionY, "kloberpacks.action.duplicate", style, index, false);
		drawAction(graphics, actionX - (this.font.width(translatable("kloberpacks.action.duplicate")) + 14),
				actionY, row.userPreset() ? "kloberpacks.action.rename" : "kloberpacks.apply", style, index,
				false);
	}

	private int drawAction(GuiGraphicsExtractor graphics, int right, int y, String key, FlatButton.Style style,
			int rowIndex, boolean danger) {
		String label = translatable(key);
		int width = this.font.width(label) + 10;
		int x = right - width;
		Draw.roundedRect(graphics, x, y, width, 14, 3, Theme.PANEL_DEEP);
		Draw.text(graphics, this.font, label, x + 5, y + 3, danger ? Theme.ERROR : Theme.TEXT_SECONDARY);
		this.actionSlots.add(new int[]{x, y, width, 14, rowIndex, actionIndex(key)});
		return x - 4;
	}

	private final List<int[]> actionSlots = new ArrayList<>();

	private static int actionIndex(String key) {
		return switch (key) {
			case "kloberpacks.action.delete" -> 2;
			case "kloberpacks.action.duplicate" -> 1;
			default -> 0;
		};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (int[] slot : this.actionSlots) {
			if (event.x() >= slot[0] && event.x() <= slot[0] + slot[2] && event.y() >= slot[1]
					&& event.y() <= slot[1] + slot[3]) {
				Row row = this.rows.get(slot[4]);
				switch (slot[5]) {
					case 0 -> {
						if (row.userPreset()) {
							rename(row);
						} else {
							applyBundled(row);
						}
					}
					case 1 -> duplicate(row);
					case 2 -> delete(row);
					default -> {
					}
				}
				return true;
			}
		}
		if (this.hovered >= 0) {
			Row row = this.rows.get(this.hovered);
			if (row.userPreset()) {
				applyUser(row);
			} else {
				applyBundled(row);
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		this.scroll = Math.max(0, Math.min(Math.max(0, this.rows.size() - 1), this.scroll - (int) Math.signum(vertical)));
		return true;
	}

	// ------------------------------------------------------------------ actions

	private void applyBundled(Row row) {
		String id = row.key().substring("bundled:".length());
		this.config.setActivePreset(id);
		KloberContext.get().config().markDirty();
		VersionScreenOpen.open(this.minecraft, this.parent);
	}

	private void applyUser(Row row) {
		this.config.setActivePreset(row.key());
		KloberConfig.UserPreset preset = this.config.preset(row.name());
		if (preset != null) {
			for (var entry : preset.selections().entrySet()) {
				this.config.setSelection(entry.getKey(), entry.getValue().refKey(), entry.getValue().enabled());
			}
		}
		KloberContext.get().config().markDirty();
		VersionScreenOpen.open(this.minecraft, this.parent);
	}

	private void rename(Row row) {
		VersionScreenOpen.open(this.minecraft, DialogScreen.prompt(this,
				Component.translatable("kloberpacks.presets.rename"),
				Component.translatable("kloberpacks.presets.rename.body", row.name()), row.name(),
				Component.translatable("kloberpacks.action.rename"),
				Component.translatable("kloberpacks.action.cancel"), text -> {
			if (this.config.renamePreset(row.name(), text.trim())) {
				KloberContext.get().config().markDirty();
				KloberContext.get().config().save();
				rebuildRows();
			}
		}));
	}

	private void duplicate(Row row) {
		if (row.userPreset()) {
			KloberConfig.UserPreset source = this.config.preset(row.name());
			if (source == null) {
				return;
			}
			String name = uniqueName(row.name());
			this.config.addPreset(new KloberConfig.UserPreset(name, source.scope(),
					new java.util.LinkedHashMap<>(source.selections()), source.basePreset()));
		} else {
			String name = uniqueName(row.name());
			this.config.addPreset(new KloberConfig.UserPreset(name, TextureCategory.ARMOUR.id(),
					java.util.Map.of(), row.key().substring("bundled:".length())));
		}
		KloberContext.get().config().markDirty();
		KloberContext.get().config().save();
		rebuildRows();
	}

	private void delete(Row row) {
		if (!row.userPreset()) {
			return;
		}
		VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
				Component.translatable("kloberpacks.presets.delete"),
				Component.translatable("kloberpacks.presets.delete.body", row.name()),
				Component.translatable("kloberpacks.action.delete"), () -> {
			this.config.deletePreset(row.name());
			KloberContext.get().config().markDirty();
			KloberContext.get().config().save();
			rebuildRows();
		}));
	}

	private void saveCurrentAsPreset() {
		if (this.config.selections().isEmpty()) {
			VersionScreenOpen.open(this.minecraft, DialogScreen.message(this,
					Component.translatable("kloberpacks.presets.empty_title"),
					Component.translatable("kloberpacks.presets.empty_body")));
			return;
		}
		VersionScreenOpen.open(this.minecraft, DialogScreen.prompt(this,
				Component.translatable("kloberpacks.preset.name.title"),
				Component.translatable("kloberpacks.preset.name.body", this.config.selections().size()),
				uniqueName("My preset"), Component.translatable("kloberpacks.action.save"),
				Component.translatable("kloberpacks.action.cancel"), text -> {
			this.config.addPreset(new KloberConfig.UserPreset(text.trim(), TextureCategory.ARMOUR.id(),
					this.config.snapshotSelections(null), this.config.activePreset()));
			KloberContext.get().config().markDirty();
			KloberContext.get().config().save();
			rebuildRows();
		}));
	}

	private String uniqueName(String base) {
		String candidate = base;
		int index = 2;
		while (this.config.hasPreset(candidate)) {
			candidate = base + " " + index++;
		}
		return candidate;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
