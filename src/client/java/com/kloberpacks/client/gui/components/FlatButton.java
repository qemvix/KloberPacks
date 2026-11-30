package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.util.ColourUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** The design system's button: four visual weights, optional leading icon, rounded, hover-animated. */
public class FlatButton extends AbstractWidget {
	public enum Style {
		/** Filled purple gradient - the action the screen wants you to take. */
		PRIMARY,
		/** Elevated dark panel - secondary actions. */
		SECONDARY,
		/** No background until hovered - destructive or tertiary actions. */
		GHOST,
		/** Red-tinted - delete. */
		DANGER
	}

	private final Runnable action;
	private final BooleanSupplier selected;
	private final Style style;
	private Icons.Glyph icon;
	private int iconSize = 9;
	private boolean centered = true;

	public FlatButton(int x, int y, int width, int height, Component message, Style style, Runnable action) {
		this(x, y, width, height, message, style, action, () -> false);
	}

	public FlatButton(int x, int y, int width, int height, Component message, Style style, Runnable action,
			BooleanSupplier selected) {
		super(x, y, width, height, message);
		this.style = style;
		this.action = action;
		this.selected = selected;
	}

	public FlatButton withIcon(Icons.Glyph glyph) {
		this.icon = glyph;
		return this;
	}

	public FlatButton withIconSize(int size) {
		this.iconSize = size;
		return this;
	}

	public FlatButton leftAligned() {
		this.centered = false;
		return this;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean isSelected = this.selected != null && this.selected.getAsBoolean();
		int padding = Math.max(4, (this.getHeight() - 8) / 2);
		int contentStart = this.getX() + padding;

		switch (this.style) {
			case PRIMARY -> {
				Draw.roundedGradient(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON,
						isSelected ? Theme.PURPLE_LIGHT : Theme.accentTop(),
						isSelected ? Theme.PURPLE : Theme.accentBottom());
				Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON, Theme.withAlpha(0xFFFFFFFF, this.active ? 60 : 20));
			}
			case SECONDARY -> {
				Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON, isSelected ? Theme.PURPLE_SURFACE : Theme.PANEL_ELEVATED);
				Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON, isSelected ? Theme.PURPLE : Theme.BORDER);
			}
			case GHOST -> {
				if (isHovered() && this.active) {
					Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
							Theme.RADIUS_BUTTON, Theme.withAlpha(Theme.PURPLE, 40));
				}
			}
			case DANGER -> {
				Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON, isHovered() && this.active ? 0xFF5A2130 : Theme.PANEL_ELEVATED);
				Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
						Theme.RADIUS_BUTTON, Theme.ERROR);
			}
		}

		String text = this.getMessage() == null ? "" : this.getMessage().getString();
		int textColor = !this.active ? Theme.TEXT_DISABLED
				: this.style == Style.PRIMARY ? Theme.TEXT_ON_ACCENT
				: this.style == Style.DANGER ? Theme.ERROR : Theme.TEXT;
		int glyphSize = Math.min(this.iconSize, this.getHeight() - 6);
		if (this.icon != null && glyphSize > 2) {
			Draw.withScissor(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), () -> {
				int glyphY = this.getY() + (this.getHeight() - glyphSize) / 2;
				if (this.centered) {
					int textWidth = text.isEmpty() ? 0 : Minecraft.getInstance().font.width(text);
					int total = glyphSize + (text.isEmpty() ? 0 : 4 + textWidth);
					int startX = this.getX() + (this.getWidth() - total) / 2;
					Icons.draw(graphics, this.icon, startX, glyphY, glyphSize, textColor);
				} else {
					Icons.draw(graphics, this.icon, contentStart, glyphY, glyphSize, textColor);
				}
			});
		}
		if (!text.isEmpty()) {
			int textY = this.getY() + (this.getHeight() - 8) / 2;
			if (this.centered) {
				int textWidth = Minecraft.getInstance().font.width(text);
				int total = (this.icon != null ? glyphSize + 4 : 0) + textWidth;
				int startX = this.getX() + (this.getWidth() - total) / 2
						+ (this.icon != null ? glyphSize + 4 : 0);
				Draw.text(graphics, Minecraft.getInstance().font, text, startX, textY, textColor);
			} else {
				int startX = this.icon != null ? this.getX() + padding + glyphSize + 4 : contentStart;
				Draw.text(graphics, Minecraft.getInstance().font, text, startX, textY, textColor);
			}
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (this.active) {
			this.action.run();
			playDownSound(Minecraft.getInstance().getSoundManager());
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.active && isFocused() && event.isConfirmation()) {
			this.action.run();
			playDownSound(Minecraft.getInstance().getSoundManager());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
