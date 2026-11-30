package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.KloberContext;
import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.presets.PresetDefinition;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.ColourUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The horizontal preset strip: the vanilla baseline, every bundled preset, and the player's own saved
 * presets.
 *
 * <p>A preset is a starting point, not a lock: picking one seeds the selections, and every row stays
 * individually changeable afterwards. Right-clicking a chip (or the manage button) opens the preset
 * manager, where user presets can be renamed, exported or deleted.
 */
public final class PresetBar extends AbstractWidget {
	public static final int CHIP_WIDTH = 58;
	public static final int CHIP_HEIGHT = 50;
	private static final int GAP = 5;

	private final KloberConfig config;
	private final Consumer<String> onChanged;
	private final Runnable onManage;
	private final List<Entry> entries = new ArrayList<>();
	private int scroll;
	private int hoveredIndex = -1;

	/** One chip. {@code installed} chips are read-only pointers into the vanilla pack list. */
	public record Entry(String id, String name, String note, int accent, TextureRef thumbnail, boolean removable) {
	}

	public PresetBar(int x, int y, int width, int height, KloberConfig config, Consumer<String> onChanged,
			Runnable onManage) {
		super(x, y, width, height, Component.translatable("kloberpacks.section.presets"));
		this.config = config;
		this.onChanged = onChanged;
		this.onManage = onManage;
		refresh();
	}

	public void refresh() {
		this.entries.clear();
		this.entries.add(new Entry("", translatable("kloberpacks.presets.vanilla"),
				translatable("kloberpacks.presets.vanilla.note"), Theme.PURPLE_DEEP, null, false));
		for (PresetDefinition preset : KloberContext.get().presets().presets()) {
			this.entries.add(new Entry(preset.id(), preset.name(), describe(preset),
					ColourUtil.alpha(preset.accentArgb()) == 0 ? Theme.PURPLE : preset.accentArgb(),
					thumbnailFor(preset), false));
		}
		for (String name : this.config.presets().keySet()) {
			KloberConfig.UserPreset preset = this.config.presets().get(name);
			if (preset == null) {
				continue;
			}
			this.entries.add(new Entry("user:" + name, name,
					translatable("kloberpacks.presets.user.note", preset.selections().size()),
					Theme.SUCCESS, null, true));
		}
		int max = Math.max(0, contentWidth() - this.getWidth());
		this.scroll = Math.min(this.scroll, max);
	}

	private String describe(PresetDefinition preset) {
		String note = preset.note() == null ? "" : preset.note();
		int count = KloberContext.get().presets().index(preset).textures().size();
		return note.isEmpty() ? count + " textures" : note;
	}

	private TextureRef thumbnailFor(PresetDefinition preset) {
		for (var entry : KloberContext.get().presets().index(preset).textures()) {
			if (entry.path().endsWith(".png")) {
				return TextureRef.preset(preset.id(), entry.path());
			}
		}
		return null;
	}

	private static String translatable(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	public int contentWidth() {
		return this.entries.size() * (CHIP_WIDTH + GAP) + GAP;
	}

	public List<Entry> entries() {
		return this.entries;
	}

	/** Index of the chip under the cursor, or -1. */
	public int indexAt(double mouseX, double mouseY) {
		if (!isMouseOver(mouseX, mouseY)) {
			return -1;
		}
		int localX = (int) Math.round(mouseX) - this.getX() + this.scroll;
		int localY = (int) Math.round(mouseY) - this.getY();
		if (localX < 0 || localY < 0 || localY > this.getHeight()) {
			return -1;
		}
		int index = (localX - GAP) / (CHIP_WIDTH + GAP);
		int within = (localX - GAP) % (CHIP_WIDTH + GAP);
		if (index < 0 || index >= this.entries.size() || within >= CHIP_WIDTH) {
			return -1;
		}
		return index;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Font font = Minecraft.getInstance().font;
		this.hoveredIndex = indexAt(mouseX, mouseY);
		Draw.withScissor(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), () -> {
			int x = this.getX() + GAP - this.scroll;
			for (int i = 0; i < this.entries.size(); i++) {
				Entry entry = this.entries.get(i);
				if (x + CHIP_WIDTH >= this.getX() && x <= this.getX() + this.getWidth()) {
					drawChip(graphics, font, entry, x, this.getY(), i == this.hoveredIndex);
				}
				x += CHIP_WIDTH + GAP;
			}
		});
		if (contentWidth() > this.getWidth()) {
			// Compact progress bar: shows how far through the strip you are and how long it is.
			int trackWidth = 26;
			int trackX = this.getRight() - trackWidth;
			int trackY = this.getBottom() - 3;
			float ratio = (float) this.getWidth() / contentWidth();
			int thumb = Math.max(6, Math.round(trackWidth * ratio));
			float progress = (float) this.scroll / Math.max(1, contentWidth() - this.getWidth());
			int offset = Math.round(progress * (trackWidth - thumb));
			Draw.roundedRect(graphics, trackX, trackY, trackWidth, 3, 1, Theme.PANEL_DEEP);
			Draw.roundedRect(graphics, trackX + offset, trackY, thumb, 3, 1, Theme.PURPLE_DEEP);
		}
	}

	private void drawChip(GuiGraphicsExtractor graphics, Font font, Entry entry, int x, int y, boolean hovered) {
		boolean selected = entry.id().equals(this.config.activePreset());
		int accent = entry.accent();
		if (selected) {
			Draw.roundedRect(graphics, x - 1, y - 1, CHIP_WIDTH + 2, CHIP_HEIGHT + 2, Theme.RADIUS_CHIP + 1,
					ColourUtil.withAlpha(accent, 60));
		}
		Draw.roundedRect(graphics, x, y, CHIP_WIDTH, CHIP_HEIGHT, Theme.RADIUS_CHIP,
				selected ? Theme.CARD_SELECTED : hovered ? Theme.CARD_HOVER : Theme.CARD);

		int iconTop = y + 5;
		int box = 22;
		int iconX = x + (CHIP_WIDTH - box) / 2;
		int[] thumbSize = new int[2];
		Identifier gpu = entry.thumbnail() == null ? null
				: KloberContext.get().thumbnails().bakedThumbnail(entry.thumbnail(), null, box, box, thumbSize);
		if (gpu != null) {
			Draw.checker(graphics, iconX, iconTop, box, box, 4);
			graphics.blit(gpu, iconX + (box - thumbSize[0]) / 2, iconTop + (box - thumbSize[1]) / 2,
					thumbSize[0], thumbSize[1], 0.0f, 0.0f, 1.0f, 1.0f);
			Draw.roundedOutline(graphics, iconX - 1, iconTop - 1, box + 2, box + 2, 3, Theme.BORDER);
		} else {
			int size = 18;
			Icons.Glyph glyph = entry.id().isEmpty() ? Icons.Glyph.PLAYER
					: entry.removable() ? Icons.Glyph.STAR : Icons.Glyph.LAYER;
			Icons.draw(graphics, glyph, x + (CHIP_WIDTH - size) / 2, iconTop + 2, size,
					selected ? accent : Theme.TEXT_SECONDARY);
		}

		String name = TextureCard.shrink(font, entry.name(), CHIP_WIDTH - 4);
		Draw.centeredText(graphics, font, name, x + CHIP_WIDTH / 2, y + CHIP_HEIGHT - 14,
				selected ? Theme.TEXT : Theme.TEXT_SECONDARY);
		Draw.roundedOutline(graphics, x, y, CHIP_WIDTH, CHIP_HEIGHT, Theme.RADIUS_CHIP,
				selected ? accent : hovered ? ColourUtil.withAlpha(accent, 140) : Theme.BORDER);

		if (hovered) {
			graphics.setTooltipForNextFrame(font, tooltipFor(entry), (int) (x + CHIP_WIDTH / 2.0), y + 2);
			if (entry.removable() && this.onManage != null) {
				Icons.draw(graphics, Icons.Glyph.DOTS, x + CHIP_WIDTH - 10, y + 2, 8, Theme.TEXT);
			}
		}
	}

	private Component tooltipFor(Entry entry) {
		if (entry.note() == null || entry.note().isEmpty()) {
			return Component.literal(entry.name());
		}
		return Component.translatable("kloberpacks.preset.tooltip", entry.name(), entry.note());
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		int index = indexAt(event.x(), event.y());
		if (index < 0) {
			return;
		}
		Entry entry = this.entries.get(index);
		if (event.buttonInfo().button() == 1 && entry.removable() && this.onManage != null) {
			this.onManage.run();
			return;
		}
		boolean deselect = entry.id().equals(this.config.activePreset()) && !entry.id().isEmpty();
		String next = deselect ? "" : entry.id();
		this.config.setActivePreset(next);
		KloberContext.get().config().markDirty();
		this.onChanged.accept(next);
		playDownSound(Minecraft.getInstance().getSoundManager());
	}

	/** Name of the selected chip, for the section heading. */
	public String describeSelected() {
		String active = this.config.activePreset();
		for (Entry entry : this.entries) {
			if (entry.id().equals(active) && !entry.id().isEmpty()) {
				return entry.name();
			}
		}
		return null;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, contentWidth() - this.getWidth());
		this.scroll = (int) Math.max(0, Math.min(max, this.scroll - scrollY * (CHIP_WIDTH + GAP)));
		return true;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
