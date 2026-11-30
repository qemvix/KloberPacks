package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/** Square icon-only button: row arrows, the close X, add/remove, tool picker. */
public class IconButton extends AbstractWidget {
	private final Icons.Glyph glyph;
	private final Runnable action;
	private final BooleanSupplier selected;
	private BooleanSupplier enabled;
	private int accent = Theme.PURPLE;
	private boolean filled;
	private boolean subtle;

	public IconButton(int x, int y, int width, int height, Icons.Glyph glyph, Runnable action) {
		this(x, y, width, height, glyph, action, () -> false, null);
	}

	public IconButton(int x, int y, int width, int height, Icons.Glyph glyph, Runnable action,
			BooleanSupplier selected, BooleanSupplier enabled) {
		super(x, y, width, height, Component.empty());
		this.glyph = glyph;
		this.action = action;
		this.selected = selected;
		this.enabled = enabled;
	}

	public IconButton accent(int color) {
		this.accent = color;
		return this;
	}

	/** Nearly invisible until hovered, for controls that sit inside another widget. */
	public IconButton subtle(boolean value) {
		this.subtle = value;
		return this;
	}

	/** Translation-key tooltip. */
	public IconButton tooltip(String key) {
		setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(key)));
		return this;
	}

	/** Extra enablement condition evaluated every frame, on top of {@code active}. */
	public IconButton enabled(BooleanSupplier condition) {
		this.enabled = condition;
		return this;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean isSelected = this.selected != null && this.selected.getAsBoolean();
		boolean usable = this.active && (this.enabled == null || this.enabled.getAsBoolean());
		int background;
		if (this.subtle) {
			background = isHovered() && usable ? Theme.withAlpha(Theme.PURPLE, 60) : 0x00000000;
		} else if (isSelected && this.filled) {
			background = this.accent;
		} else if (isSelected) {
			background = Theme.PURPLE_SURFACE;
		} else if (isHovered() && usable) {
			background = Theme.CARD_HOVER;
		} else {
			background = Theme.CARD;
		}
		Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
				Theme.RADIUS_CARD, background);
		if (!this.subtle) {
			Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
					Theme.RADIUS_CARD, isSelected ? this.accent : Theme.BORDER);
		}
		int size = Math.min(this.getWidth(), this.getHeight()) - 6;
		size = Math.max(5, Math.min(size, 14));
		int color = !usable ? Theme.TEXT_DISABLED
				: isSelected && this.filled ? Theme.TEXT_ON_ACCENT : Theme.TEXT_SECONDARY;
		Icons.draw(graphics, this.glyph, this.getX() + (this.getWidth() - size) / 2,
				this.getY() + (this.getHeight() - size) / 2, size, color);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (this.active && (this.enabled == null || this.enabled.getAsBoolean())) {
			this.action.run();
			playDownSound(Minecraft.getInstance().getSoundManager());
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.active && isFocused() && event.isConfirmation()) {
			this.action.run();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
