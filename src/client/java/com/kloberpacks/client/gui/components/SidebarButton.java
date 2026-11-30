package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.util.ColourUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/** One sidebar row: icon, label, active indicator and a badge for "has active overrides". */
public final class SidebarButton extends AbstractWidget {
	private final TextureCategory category;
	private final Icons.Glyph glyph;
	private final Runnable action;
	private final BooleanSupplier selected;
	private final IntSupplier badge;
	private int glow;

	public SidebarButton(int x, int y, int width, int height, TextureCategory category, Icons.Glyph glyph,
			Runnable action, BooleanSupplier selected, IntSupplier badge) {
		super(x, y, width, height, Component.translatable(category.translationKey()));
		this.category = category;
		this.glyph = glyph;
		this.action = action;
		this.selected = selected;
		this.badge = badge;
	}

	public TextureCategory category() {
		return this.category;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean isSelected = this.selected.getAsBoolean();
		Font font = Minecraft.getInstance().font;

		if (isSelected) {
			// Soft outer glow, then the gradient body: reads as "raised" without any texture.
			this.glow = 255;
			Draw.roundedRect(graphics, this.getX() - 1, this.getY() - 1, this.getWidth() + 2,
					this.getHeight() + 2, Theme.RADIUS_CHIP + 1, Theme.PURPLE_GLOW);
			Draw.roundedGradient(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
					Theme.RADIUS_CHIP, Theme.accentTop(), Theme.accentBottom());
			Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
					Theme.RADIUS_CHIP, ColourUtil.withAlpha(Theme.PURPLE_LIGHT, 200));
		} else if (isHovered()) {
			Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
					Theme.RADIUS_CHIP, Theme.withAlpha(Theme.PANEL_ELEVATED, 220));
			this.glow = 0;
		} else {
			this.glow = 0;
		}

		int iconSize = Math.min(12, this.getHeight() - 8);
		int iconColor = isSelected ? Theme.TEXT_ON_ACCENT : Theme.TEXT_SECONDARY;
		Icons.draw(graphics, this.glyph, this.getX() + 8, this.getY() + (this.getHeight() - iconSize) / 2,
				iconSize, iconColor);

		int textColor = isSelected ? Theme.TEXT_ON_ACCENT : isHovered() ? Theme.TEXT : Theme.TEXT_SECONDARY;
		Draw.text(graphics, font, this.category.displayName(), this.getX() + 8 + iconSize + 7,
				this.getY() + (this.getHeight() - font.lineHeight) / 2, textColor);

		int count = this.badge == null ? 0 : this.badge.getAsInt();
		if (count > 0) {
			String label = String.valueOf(count);
			int width = font.width(label) + 6;
			int badgeX = this.getRight() - width - 6;
			int badgeY = this.getY() + (this.getHeight() - 9) / 2;
			Draw.roundedRect(graphics, badgeX, badgeY, width, 9, 4,
					isSelected ? Theme.withAlpha(0x000000, 70) : Theme.PURPLE_SURFACE);
			Draw.text(graphics, font, label, badgeX + 3, badgeY + 1,
					isSelected ? Theme.TEXT_ON_ACCENT : Theme.PURPLE_LIGHT);
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		this.action.run();
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
