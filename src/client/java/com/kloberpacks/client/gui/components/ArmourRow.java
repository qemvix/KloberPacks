package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.KloberContext;
import com.kloberpacks.client.discovery.TextureDiscovery;
import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureRef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * One armour row, as in the reference mock: swatch, label, live source, per-slot switch, cycle arrows,
 * and a chevron into the browser.
 *
 * <p>The row body itself is drawn (not a widget) because a row hosts three controls whose geometry depends
 * on the panel width: the screen creates them through {@link #createControls()} once the layout is known.
 *
 * <p>The arrows step through the target's options immediately, so you can flip through helmet looks while
 * watching the doll instead of digging through a list.
 */
public final class ArmourRow {
	private static final int THUMB = 38;

	private final ArmourSlot slot;
	private final KloberConfig config;
	private final Runnable onOpenBrowser;
	private final Runnable onChanged;
	private int x;
	private int y;
	private int width;
	private int height;
	private boolean expanded;
	private AbstractWidget previous;
	private AbstractWidget next;
	private ToggleSwitch toggle;

	public ArmourRow(ArmourSlot slot, KloberConfig config, Runnable onOpenBrowser, Runnable onChanged) {
		this.slot = slot;
		this.config = config;
		this.onOpenBrowser = onOpenBrowser;
		this.onChanged = onChanged;
	}

	/** Controls the screen added as widgets, for hit testing that keeps the row body separate. */
	public List<AbstractWidget> controlsForHitTest() {
		List<AbstractWidget> out = new ArrayList<>(3);
		if (this.previous != null) {
			out.add(this.previous);
		}
		if (this.next != null) {
			out.add(this.next);
		}
		if (this.toggle != null) {
			out.add(this.toggle);
		}
		return out;
	}

	public int x() {
		return this.x;
	}

	public int right() {
		return this.x + this.width;
	}

	public int top() {
		return this.y;
	}

	public ArmourSlot slot() {
		return this.slot;
	}

	public String targetId() {
		return ArmourSlot.targetId(this.slot);
	}

	public void setBounds(int x, int y, int width, int height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		if (this.previous != null) {
			this.layoutControls();
		}
	}

	public void setExpanded(boolean value) {
		this.expanded = value;
	}

	/** Builds the row's controls; the screen adds them to its widget list. */
	public List<AbstractWidget> createControls() {
		List<AbstractWidget> out = new ArrayList<>();
		this.previous = new IconButton(0, 0, 20, 18, Icons.Glyph.ARROW_LEFT, () -> step(-1));
		this.previous.setMessage(Component.translatable("kloberpacks.row.previous"));
		this.previous.setTooltip(Tooltip.create(Component.translatable("kloberpacks.row.previous")));
		this.next = new IconButton(0, 0, 20, 18, Icons.Glyph.ARROW_RIGHT, () -> step(1));
		this.next.setMessage(Component.translatable("kloberpacks.row.next"));
		this.next.setTooltip(Tooltip.create(Component.translatable("kloberpacks.row.next")));
		this.toggle = new ToggleSwitch(0, 0, 26, 13, () -> this.config.isTargetActive(targetId()), value -> {
			// The row keeps its texture; the switch only decides whether that texture is used.
			this.config.setSelection(targetId(), this.config.selection(targetId()).refKey(), value);
			this.config.setSelectionEnabled(targetId(), value);
			KloberContext.get().config().markDirty();
			this.onChanged.run();
		}, () -> !this.config.isGlobalEnabled()
				|| !this.config.isCategoryEnabled(com.kloberpacks.texture.TextureCategory.ARMOUR));
		out.add(this.previous);
		out.add(this.next);
		out.add(this.toggle);
		layoutControls();
		return out;
	}

	private void layoutControls() {
		this.toggle.setX(this.x + this.width - 32);
		this.toggle.setY(this.y + 6);
		this.previous.setX(this.x + this.width - 60);
		this.previous.setY(this.y + this.height - 23);
		this.next.setX(this.x + this.width - 38);
		this.next.setY(this.y + this.height - 23);
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y
				&& mouseY <= this.y + this.height;
	}

	private List<TextureDiscovery.TextureOption> options() {
		return KloberContext.get().discovery().armourOptions(this.slot);
	}

	private void step(int direction) {
		List<TextureDiscovery.TextureOption> options = options();
		if (options.isEmpty()) {
			return;
		}
		TextureRef current = currentRef();
		int index = 0;
		for (int i = 0; i < options.size(); i++) {
			if (options.get(i).ref().equals(current)) {
				index = i;
				break;
			}
		}
		int target = Math.floorMod(index + direction, options.size());
		this.config.setSelection(targetId(), options.get(target).ref().key(), true);
		KloberContext.get().config().markDirty();
		this.onChanged.run();
	}

	public TextureRef currentRef() {
		return TextureRef.parse(this.config.selection(targetId()).refKey());
	}

	/** Hit test for the row body, used by the screen's click handler. */
	public boolean clickBody(double mouseX, double mouseY) {
		if (!contains(mouseX, mouseY) || mouseX > this.x + this.width - 66) {
			return false;
		}
		this.onOpenBrowser.run();
		return true;
	}

	public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		TextureRef ref = currentRef();
		if (this.toggle != null) {
			// Nothing to switch on until a texture is chosen for this piece.
			this.toggle.active = !ref.isNone();
		}
		boolean hovered = contains(mouseX, mouseY);

		if (this.expanded) {
			Draw.roundedRect(graphics, this.x - 1, this.y - 1, this.width + 2, this.height + 2,
					Theme.RADIUS_CARD + 1, Theme.PURPLE_GLOW);
		}
		Draw.roundedRect(graphics, this.x, this.y, this.width, this.height, Theme.RADIUS_CARD,
				this.expanded ? Theme.CARD_SELECTED : hovered ? Theme.CARD_HOVER : Theme.CARD);
		Draw.roundedOutline(graphics, this.x, this.y, this.width, this.height, Theme.RADIUS_CARD,
				this.expanded ? Theme.PURPLE : Theme.BORDER);

		int thumbX = this.x + 5;
		int thumbY = this.y + (this.height - THUMB) / 2;
		Draw.roundedRect(graphics, thumbX, thumbY, THUMB, THUMB, 4, Theme.PANEL_DEEP);
		int[] thumbSize = new int[2];
		Identifier gpu = ref.isNone() ? null
				: KloberContext.get().thumbnails().bakedThumbnail(ref, this.slot, THUMB - 4, THUMB - 4, thumbSize);
		if (gpu != null) {
			Draw.checker(graphics, thumbX + 2, thumbY + 2, THUMB - 4, THUMB - 4, 4);
			// Cropped to this row's piece and resampled for the box, so a helmet row shows a helmet rather
			// than a stretched 64x32 sheet.
			graphics.blit(gpu, thumbX + 2 + (THUMB - 4 - thumbSize[0]) / 2, thumbY + 2 + (THUMB - 4 - thumbSize[1]) / 2,
					thumbSize[0], thumbSize[1], 0.0f, 0.0f, 1.0f, 1.0f);
		} else {
			int size = 18;
			Icons.draw(graphics, Icons.Glyph.ARMOUR, thumbX + (THUMB - size) / 2, thumbY + (THUMB - size) / 2,
					size, ref.isNone() ? Theme.TEXT_DISABLED : Theme.PURPLE_LIGHT);
		}
		Draw.roundedOutline(graphics, thumbX, thumbY, THUMB, THUMB, 4,
				this.expanded ? Theme.PURPLE : Theme.BORDER);

		int textX = thumbX + THUMB + 8;
		int textRight = this.x + this.width - 70;
		boolean muted = !this.config.isTargetActive(targetId());
		Draw.text(graphics, font, Component.translatable(this.slot.translationKey()), textX, this.y + 7,
				muted ? Theme.TEXT_DISABLED : Theme.TEXT);

		String label = ref.isNone() ? Component.translatable("kloberpacks.row.vanilla").getString()
				: readableLabel(ref);
		int labelColor = muted ? Theme.TEXT_DISABLED : ref.isCustom() ? Theme.SUCCESS : Theme.TEXT_SECONDARY;
		Draw.text(graphics, font, TextureCard.shrink(font, label, Math.max(12, textRight - textX)), textX,
				this.y + 19, labelColor);

		if (!ref.isNone()) {
			Component tag = Component.translatable(switch (ref.kind()) {
				case STACK -> "kloberpacks.tag.vanilla";
				case CUSTOM -> "kloberpacks.tag.custom";
				case PRESET -> "kloberpacks.tag.preset";
				case PACK -> "kloberpacks.tag.pack";
			}, ownerName(ref));
			int tagWidth = Math.min(font.width(tag) + 8, this.width - (textX - this.x) - 74);
			if (tagWidth > 12) {
				Draw.roundedRect(graphics, textX, this.y + 30, tagWidth, 10, 3, Theme.PURPLE_SURFACE);
				Draw.text(graphics, font, tag, textX + 4, this.y + 31, Theme.PURPLE_LIGHT);
			}
		}

		Draw.chevron(graphics, this.x + this.width - 10, this.y + this.height / 2 + 8, false, 5,
				hovered ? Theme.TEXT : Theme.TEXT_DISABLED);
	}

	private String readableLabel(TextureRef ref) {
		String file = ref.fileName();
		int dot = file.lastIndexOf('.');
		String base = dot > 0 ? file.substring(0, dot) : file;
		return base.replace('_', ' ');
	}

	private String ownerName(TextureRef ref) {
		return switch (ref.kind()) {
			case PRESET -> {
				var definition = KloberContext.get().presets().byId(ref.source());
				yield definition == null ? ref.source() : definition.name();
			}
			case PACK -> ref.source();
			case CUSTOM -> Component.translatable("kloberpacks.tag.you").getString();
			case STACK -> "-";
		};
	}

	/** Control accessor for the screen's tooltip and enablement logic. */
	public AbstractWidget previousButton() {
		return this.previous;
	}

	public AbstractWidget nextButton() {
		return this.next;
	}

	public ToggleSwitch toggle() {
		return this.toggle;
	}

	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		clickBody(event.x(), event.y());
	}
}
