package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.util.ColourUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Pill switch. Three visual states: on, off, and "off because a parent toggle is off" (muted). */
public final class ToggleSwitch extends AbstractWidget {
	private final BooleanSupplier state;
	private final Consumer<Boolean> onChange;
	private final BooleanSupplier muted;

	public ToggleSwitch(int x, int y, int width, int height, BooleanSupplier state, Consumer<Boolean> onChange) {
		this(x, y, width, height, state, onChange, null);
	}

	public ToggleSwitch(int x, int y, int width, int height, BooleanSupplier state, Consumer<Boolean> onChange,
			BooleanSupplier muted) {
		super(x, y, width, height, Component.empty());
		this.state = state;
		this.onChange = onChange;
		this.muted = muted;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		boolean on = this.state.getAsBoolean();
		boolean dimmed = this.muted != null && this.muted.getAsBoolean();
		int radius = this.getHeight() / 2;
		int track = on && !dimmed ? Theme.PURPLE : on ? Theme.PURPLE_DEEP : Theme.PANEL_DEEP;
		if (!this.active) {
			track = ColourUtil.scale(track, 0.6f);
		}
		Draw.roundedRect(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), radius, track);
		Draw.roundedOutline(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), radius,
				on ? ColourUtil.withAlpha(Theme.PURPLE_LIGHT, 180) : Theme.BORDER);
		int knob = this.getHeight() - 4;
		int knobX = on ? this.getRight() - knob - 2 : this.getX() + 2;
		Draw.roundedRect(graphics, knobX, this.getY() + 2, knob, knob, radius - 2,
				on ? Theme.TEXT : dimmed ? Theme.TEXT_DISABLED : Theme.TEXT_SECONDARY);
		if (on && !dimmed) {
			Draw.circle(graphics, knobX + knob / 2, this.getY() + this.getHeight() / 2, Math.max(1, knob / 5),
					Theme.PURPLE_DEEP);
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (!this.active) {
			return;
		}
		this.onChange.accept(!this.state.getAsBoolean());
		playDownSound(Minecraft.getInstance().getSoundManager());
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
