package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Icons;
import com.kloberpacks.client.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The design system's text field.
 *
 * <p>Written from scratch rather than wrapping {@code EditBox} because the vanilla widget carries the
 * inventory texture, its own focus border and a fixed colour scheme; a dark purple studio needs the
 * field to look like the rest of the UI. Caret blinking, horizontal scroll, backspace/delete, word
 * navigation and input filtering are all implemented here.
 */
public final class TextField extends AbstractWidget {
	private static final int CARET_BLINK_TICKS = 12;

	private String value = "";
	private String placeholder = "";
	private int caret;
	private int scrollOffset;
	private int blinkCounter;
	private int maxLength = 48;
	private Consumer<String> responder;
	private Runnable onEnter;
	private Predicate<String> validator = ignored -> true;
	private boolean numbersOnly;
	private boolean invalidStyle;
	private Icons.Glyph leadingIcon;

	public TextField(int x, int y, int width, int height, Component message) {
		super(x, y, width, height, message);
	}

	public TextField placeholder(String text) {
		this.placeholder = text == null ? "" : text;
		return this;
	}

	public TextField maxLength(int length) {
		this.maxLength = Math.max(1, length);
		return this;
	}

	public TextField responder(Consumer<String> consumer) {
		this.responder = consumer;
		return this;
	}

	public TextField onEnter(Runnable action) {
		this.onEnter = action;
		return this;
	}

	public TextField validator(Predicate<String> predicate) {
		this.validator = predicate == null ? ignored -> true : predicate;
		return this;
	}

	public TextField leadingIcon(Icons.Glyph glyph) {
		this.leadingIcon = glyph;
		return this;
	}

	public String getValue() {
		return this.value;
	}

	public void setValue(String text) {
		String next = text == null ? "" : text;
		if (next.length() > this.maxLength) {
			next = next.substring(0, this.maxLength);
		}
		this.value = next;
		this.caret = Math.min(this.caret, next.length());
		this.invalidStyle = !this.validator.test(next);
		clampScroll();
		if (this.responder != null) {
			this.responder.accept(next);
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		this.blinkCounter++;
		Font font = Minecraft.getInstance().font;
		boolean focused = isFocused();
		Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
				Theme.RADIUS_BUTTON, focused ? Theme.PANEL_ELEVATED : Theme.PANEL_DEEP);
		Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
				Theme.RADIUS_BUTTON, this.invalidStyle ? Theme.ERROR : focused ? Theme.PURPLE : Theme.BORDER);

		int textLeft = this.getX() + 6;
		if (this.leadingIcon != null) {
			int size = Math.min(9, this.getHeight() - 6);
			Icons.draw(graphics, this.leadingIcon, textLeft, this.getY() + (this.getHeight() - size) / 2, size,
					this.invalidStyle ? Theme.ERROR : Theme.TEXT_SECONDARY);
			textLeft += size + 4;
		}

		int textTop = this.getY() + (this.getHeight() - font.lineHeight) / 2;
		int available = this.getRight() - 6 - textLeft;
		String shown = this.value;
		if (shown.isEmpty() && !focused) {
			Draw.text(graphics, font, this.placeholder, textLeft, textTop, Theme.TEXT_DISABLED);
			return;
		}
		// Scroll the visible window so the caret is always on screen.
		int windowStart = Math.min(this.scrollOffset, shown.length());
		while (font.width(shown.substring(windowStart)) > available && windowStart < shown.length() - 1) {
			windowStart++;
		}
		if (this.caret >= windowStart) {
			// Keep the caret inside the window from the right as well.
			while (windowStart < this.caret
					&& font.width(shown.substring(windowStart, Math.min(shown.length(), this.caret + 1))) > available) {
				windowStart++;
			}
		}
		this.scrollOffset = windowStart;
		final String visible = shown.substring(Math.min(windowStart, shown.length()));
		final int textStart = textLeft;
		final int windowStartFinal = windowStart;
		Draw.withScissor(graphics, textLeft, this.getY(), available, this.getHeight(), () -> {
			Draw.text(graphics, font, visible, textStart, textTop,
					this.invalidStyle ? Theme.ERROR : Theme.TEXT);
			if (focused && (this.blinkCounter / CARET_BLINK_TICKS) % 2 == 0) {
				int index = Math.max(0, Math.min(this.caret - windowStartFinal, visible.length()));
				int caretX = textStart + Math.min(available, font.width(visible.substring(0, index)));
				graphics.fill(caretX, this.getY() + 3, caretX + 1, this.getBottom() - 3, Theme.PURPLE_LIGHT);
			}
		});
	}

	private void clampScroll() {
		if (this.caret < this.scrollOffset) {
			this.scrollOffset = this.caret;
		}
		Font font = Minecraft.getInstance().font;
		int available = Math.max(8, this.getWidth() - 14);
		while (this.caret > this.scrollOffset
				&& font.width(this.value.substring(this.scrollOffset, Math.min(this.value.length(),
				this.caret + 1))) > available) {
			this.scrollOffset++;
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		setFocused(true);
		int textLeft = this.getX() + 6 + (this.leadingIcon != null ? 13 : 0);
		Font font = Minecraft.getInstance().font;
		String visible = this.value.substring(Math.min(this.scrollOffset, this.value.length()));
		int best = 0;
		int bestDistance = Integer.MAX_VALUE;
		for (int i = 0; i <= visible.length(); i++) {
			int distance = (int) Math.abs(font.width(visible.substring(0, i)) + textLeft - event.x());
			if (distance < bestDistance) {
				bestDistance = distance;
				best = i;
			}
		}
		this.caret = best + this.scrollOffset;
		this.blinkCounter = 0;
		if (doubleClick) {
			selectWord();
		}
	}

	private void selectWord() {
		// Simple word targeting: jump the caret to the end of the word under it.
		int index = Math.min(this.caret, this.value.length() - 1);
		if (index < 0) {
			return;
		}
		int end = this.value.length();
		while (end > index && this.value.charAt(end - 1) != ' ' && this.value.charAt(end - 1) != '_') {
			end--;
		}
		this.caret = end;
		clampScroll();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!isFocused()) {
			return false;
		}
		this.blinkCounter = 0;
		int key = event.key();
		switch (key) {
			case com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE -> { // Backspace
				if (this.caret > 0) {
					this.value = this.value.substring(0, this.caret - 1) + this.value.substring(this.caret);
					this.caret--;
					changed();
				}
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_DELETE -> {
				if (this.caret < this.value.length()) {
					this.value = this.value.substring(0, this.caret) + this.value.substring(this.caret + 1);
					changed();
				}
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT -> {
				this.caret = Math.min(this.value.length(), this.caret + 1);
				clampScroll();
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_LEFT -> {
				this.caret = Math.max(0, this.caret - 1);
				clampScroll();
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_HOME -> {
				this.caret = 0;
				this.scrollOffset = 0;
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_END -> {
				this.caret = this.value.length();
				clampScroll();
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_RETURN,
					com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER -> {
				if (this.onEnter != null) {
					this.onEnter.run();
				}
				return true;
			}
			case com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE -> {
				setFocused(false);
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!isFocused()) {
			return false;
		}
		String text = event.codepointAsString();
		if (text == null || text.isEmpty() || text.charAt(0) < 32) {
			return false;
		}
		if (this.numbersOnly && !text.matches("\\d")) {
			return true;
		}
		if (this.value.length() >= this.maxLength) {
			return true;
		}
		this.value = this.value.substring(0, this.caret) + text + this.value.substring(this.caret);
		this.caret += text.length();
		this.blinkCounter = 0;
		changed();
		return true;
	}

	private void changed() {
		this.invalidStyle = !this.validator.test(this.value);
		clampScroll();
		if (this.responder != null) {
			this.responder.accept(this.value);
		}
	}

	@Override
	public boolean isMouseOver(double mouseX, double mouseY) {
		return mouseX >= this.getX() && mouseX <= this.getRight()
				&& mouseY >= this.getY() && mouseY <= this.getBottom();
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE,
				Component.translatable("kloberpacks.field.narration", this.getMessage().getString(),
						this.value));
	}
}
