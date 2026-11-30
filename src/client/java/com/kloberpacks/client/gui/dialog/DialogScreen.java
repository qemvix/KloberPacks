package com.kloberpacks.client.gui.dialog;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.VersionScreenOpen;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.client.gui.components.FlatButton;
import com.kloberpacks.client.gui.components.TextField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A small centred prompt: title, body, optional text field, and up to two buttons.
 *
 * <p>Used for naming presets, confirming destructive actions and reporting failures. It keeps a
 * reference to the screen it came from so the customiser's live preview survives the round trip.
 */
public final class DialogScreen extends Screen {
	private final Screen parent;
	private final Component body;
	private final String initialValue;
	private final boolean hasField;
	private final Component confirmLabel;
	private final Component cancelLabel;
	private final Consumer<String> onConfirm;
	private final Predicate<String> validator;
	private TextField field;

	public DialogScreen(Screen parent, Component title, Component body, String initialValue,
			Component confirmLabel, Component cancelLabel, Consumer<String> onConfirm) {
		this(parent, title, body, initialValue, confirmLabel, cancelLabel, onConfirm, text -> true);
	}

	public DialogScreen(Screen parent, Component title, Component body, String initialValue,
			Component confirmLabel, Component cancelLabel, Consumer<String> onConfirm,
			Predicate<String> validator) {
		super(title);
		this.parent = parent;
		this.body = body;
		this.initialValue = initialValue == null ? "" : initialValue;
		this.hasField = initialValue != null;
		this.confirmLabel = confirmLabel;
		this.cancelLabel = cancelLabel;
		this.onConfirm = onConfirm;
		this.validator = validator;
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(280, this.width - 40);
		int panelHeight = this.hasField ? 122 : 100;
		int x = (this.width - panelWidth) / 2;
		int y = Math.max(24, (this.height - panelHeight) / 2);
		this.panelX = x;
		this.panelY = y;
		this.panelWidth = panelWidth;
		this.panelHeight = panelHeight;

		if (this.hasField) {
			this.field = new TextField(x + 14, y + panelHeight - 58, panelWidth - 28, 18,
					Component.translatable("kloberpacks.dialog.field"));
			this.field.setValue(this.initialValue);
			this.field.validator(this.validator);
			this.field.onEnter(this::confirm);
			this.addRenderableWidget(this.field);
		}
		int buttonY = y + panelHeight - 32;
		if (this.cancelLabel == null) {
			this.addRenderableWidget(new FlatButton(x + 14, buttonY, panelWidth - 28, 20,
					this.confirmLabel, FlatButton.Style.PRIMARY, this::confirm));
		} else {
			int buttonWidth = (panelWidth - 28 - 6) / 2;
			this.addRenderableWidget(new FlatButton(x + 14, buttonY, buttonWidth, 20,
					this.cancelLabel, FlatButton.Style.GHOST, () -> VersionScreenOpen.open(this.minecraft, this.parent)));
			this.addRenderableWidget(new FlatButton(x + 14 + buttonWidth + 6, buttonY, buttonWidth, 20,
					this.confirmLabel, FlatButton.Style.PRIMARY, this::confirm));
		}
		if (this.field != null) {
			this.setInitialFocus(this.field);
		}
	}

	private int panelX;
	private int panelY;
	private int panelWidth;
	private int panelHeight;

	private void confirm() {
		String value = this.field == null ? "" : this.field.getValue();
		if (this.validator.test(value)) {
			this.onConfirm.accept(value);
			VersionScreenOpen.open(this.minecraft, this.parent);
		} else if (this.field != null) {
			this.field.setValue(value);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		this.extractBackground(graphics, mouseX, mouseY, partialTick);
		graphics.fill(0, 0, this.width, this.height, Theme.withAlpha(Theme.BACKGROUND, 170));
		Draw.roundedRect(graphics, this.panelX - 1, this.panelY - 1, this.panelWidth + 2,
				this.panelHeight + 2, Theme.RADIUS_PANEL + 1, Theme.PURPLE_GLOW);
		Draw.roundedRect(graphics, this.panelX, this.panelY, this.panelWidth, this.panelHeight,
				Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, this.panelX, this.panelY, this.panelWidth, this.panelHeight,
				Theme.RADIUS_PANEL, Theme.BORDER);
		Draw.separator(graphics, this.panelX + Theme.RADIUS_PANEL, this.panelY,
				this.panelWidth - Theme.RADIUS_PANEL * 2, Theme.withAlpha(Theme.PURPLE, 200));
		Draw.text(graphics, this.font, this.title, this.panelX + 14, this.panelY + 12, Theme.TEXT);
		int bodyTop = this.panelY + 30;
		if (this.body != null) {
			Draw.wrapped(graphics, this.font, this.body.getString(), this.panelX + 14, bodyTop,
					this.panelWidth - 28, Theme.TEXT_SECONDARY, 10);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		// The world keeps running: you can watch the doll while typing a preset name.
		return false;
	}

	@Override
	public void removed() {
	}

	/** Convenience factories used across the studio. */
	public static DialogScreen prompt(Screen parent, Component title, Component body, String initial,
			Component confirm, Consumer<String> onConfirm) {
		return prompt(parent, title, body, initial, confirm,
				Component.translatable("kloberpacks.action.cancel"), onConfirm);
	}

	public static DialogScreen prompt(Screen parent, Component title, Component body, String initial,
			Component confirm, Component cancel, Consumer<String> onConfirm) {
		return new DialogScreen(parent, title, body, initial, confirm, cancel, onConfirm);
	}

	public static DialogScreen confirm(Screen parent, Component title, Component body, Component confirm,
			Runnable onConfirm) {
		return new DialogScreen(parent, title, body, null, confirm,
				Component.translatable("kloberpacks.action.cancel"), ignored -> onConfirm.run());
	}

	public static DialogScreen message(Screen parent, Component title, Component body) {
		return new DialogScreen(parent, title, body, null,
				Component.translatable("kloberpacks.action.close"), null, ignored -> {
				});
	}

}
