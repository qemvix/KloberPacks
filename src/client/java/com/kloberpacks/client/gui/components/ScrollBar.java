package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Thin rounded scrollbar. The widget owns no state: the screen supplies the current offset and a
 * setter, so the same bar works for the category list, the browser grid and the editor palette.
 */
public final class ScrollBar extends AbstractWidget {
	private final IntSupplier contentHeight;
	private final IntSupplier viewportHeight;
	private final IntSupplier scrollValue;
	private final IntConsumer scrollSetter;
	private boolean dragging;

	public ScrollBar(int x, int y, int width, int height, IntSupplier contentHeight, IntSupplier viewportHeight,
			IntSupplier scrollValue, IntConsumer scrollSetter) {
		super(x, y, width, height, Component.empty());
		this.contentHeight = contentHeight;
		this.viewportHeight = viewportHeight;
		this.scrollValue = scrollValue;
		this.scrollSetter = scrollSetter;
	}

	private int maxScroll() {
		return Math.max(0, this.contentHeight.getAsInt() - this.viewportHeight.getAsInt());
	}

	private int thumbHeight() {
		int content = Math.max(1, this.contentHeight.getAsInt());
		int viewport = Math.max(1, this.viewportHeight.getAsInt());
		if (content <= viewport) {
			return this.getHeight();
		}
		return Math.max(16, (int) ((long) viewport * this.getHeight() / content));
	}

	private int thumbTop(int scroll) {
		int max = maxScroll();
		if (max <= 0) {
			return this.getY();
		}
		int travel = this.getHeight() - thumbHeight();
		return this.getY() + (int) ((long) clamp(scroll, 0, max) * travel / max);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (maxScroll() <= 0) {
			return;
		}
		Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
				this.getWidth() / 2, Theme.withAlpha(Theme.PANEL_DEEP, 170));
		int height = thumbHeight();
		int top = thumbTop(this.scrollValue.getAsInt());
		Draw.roundedRect(graphics, this.getX(), top, this.getWidth(), height, this.getWidth() / 2,
				this.dragging || isHovered() ? Theme.PURPLE_LIGHT : Theme.PURPLE_DEEP);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		double relative = event.y() - this.getY();
		int top = thumbTop(this.scrollValue.getAsInt()) - this.getY();
		int height = thumbHeight();
		if (relative < top) {
			this.scrollSetter.accept(Math.max(0, this.scrollValue.getAsInt() - this.viewportHeight.getAsInt() / 2));
		} else if (relative > top + height) {
			this.scrollSetter.accept(Math.min(maxScroll(), this.scrollValue.getAsInt() + this.viewportHeight.getAsInt() / 2));
		} else {
			// Grabbed the thumb itself: start dragging from here.
			this.dragging = true;
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double scrollX, double scrollY) {
		if (!this.dragging) {
			return false;
		}
		int max = maxScroll();
		int travel = Math.max(1, this.getHeight() - thumbHeight());
		int offset = (int) Math.round((event.y() - this.getY() - thumbHeight() / 2.0) * max / travel);
		this.scrollSetter.accept(clamp(offset, 0, max));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
