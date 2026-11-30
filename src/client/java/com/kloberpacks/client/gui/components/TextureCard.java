package com.kloberpacks.client.gui.components;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.client.gui.ThumbnailCache;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureRef;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * The texture swatch card, drawn by whoever owns the grid.
 *
 * <p>Deliberately a stateless renderer rather than a widget: an armour category can list a few hundred
 * options and the blocks category can list thousands, and a screen with one widget per cell slows down
 * every mouse move. The browser draws only the visible cells and hit-tests clicks against the same
 * geometry helper.
 */
public final class TextureCard {
	private TextureCard() {
	}

	public static void render(GuiGraphicsExtractor graphics, Font font, ThumbnailCache thumbnails,
			int x, int y, int size, TextureRef ref, String caption, String secondary,
			boolean selected, boolean hovered, boolean enabled, ArmourSlot crop, int mouseX, int mouseY) {
		int boxHeight = size;

		if (selected) {
			Draw.roundedRect(graphics, x - 1, y - 1, size + 2, boxHeight + 2, Theme.RADIUS_CARD + 1,
					Theme.PURPLE_GLOW);
		}
		Draw.roundedRect(graphics, x, y, size, boxHeight, Theme.RADIUS_CARD,
				selected ? Theme.CARD_SELECTED : hovered ? Theme.CARD_HOVER : Theme.CARD);

		int inset = 3;
		int inner = size - inset * 2;
		int[] bakedSize = new int[2];
		Identifier gpu = thumbnails.bakedThumbnail(ref, crop, inner, inner, bakedSize);
		if (gpu != null) {
			Draw.checker(graphics, x + inset, y + inset, inner, inner, 4);
			// The preview is already resampled for this box, so it is pasted 1:1 and centred: no dropped
			// rows, no stretching, no half pixels.
			graphics.blit(gpu, x + inset + (inner - bakedSize[0]) / 2, y + inset + (inner - bakedSize[1]) / 2,
					bakedSize[0], bakedSize[1], 0.0f, 0.0f, 1.0f, 1.0f);
		} else if (thumbnails.isDecoding(ref)) {
			// Spinner: three cells, one lit, cycling.
			for (int i = 0; i < 3; i++) {
				int phase = (int) (System.currentTimeMillis() / 150L) % 3;
				graphics.fill(x + inset + 2 + i * 5, y + boxHeight / 2 - 1,
						x + inset + 6 + i * 5, y + boxHeight / 2 + 1,
						Theme.withAlpha(Theme.PURPLE_LIGHT, i == phase ? 200 : 55));
			}
		} else {
			// A source that failed to decode still gets a deliberate tile, not a hole.
			Draw.roundedRect(graphics, x + inset + 2, y + inset + 2, inner - 4, inner - 4, 3, Theme.PANEL_DEEP);
			graphics.fill(x + inset + 4, y + boxHeight / 2 - 1, x + size - inset - 4, y + boxHeight / 2 + 1,
					Theme.ERROR);
		}

		Draw.roundedOutline(graphics, x, y, size, boxHeight, Theme.RADIUS_CARD,
				selected ? Theme.PURPLE : hovered ? Theme.PURPLE_DEEP : Theme.BORDER);

		if (!enabled) {
			Draw.roundedRect(graphics, x, y, size, boxHeight, Theme.RADIUS_CARD,
					Theme.withAlpha(Theme.BACKGROUND, 150));
			Draw.circle(graphics, x + size - 6, y + 6, 2, Theme.ERROR);
		}

		if (caption != null) {
			String shown = shrink(font, caption, size + 6);
			Draw.centeredText(graphics, font, shown, x + size / 2, y + boxHeight + 2,
					selected ? Theme.TEXT : Theme.TEXT_SECONDARY);
		}

		if (hovered) {
			graphics.setTooltipForNextFrame(font, secondary == null || secondary.isEmpty()
					? net.minecraft.network.chat.Component.literal(ref.key())
					: net.minecraft.network.chat.Component.translatable("kloberpacks.card.tooltip",
							secondary, ref.key()), mouseX, mouseY);
		}
	}

	public static String shrink(Font font, String text, int maxWidth) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		if (font.width(text) <= maxWidth) {
			return text;
		}
		for (int i = text.length() - 1; i > 1; i--) {
			String candidate = text.substring(0, i) + "..";
			if (font.width(candidate) <= maxWidth) {
				return candidate;
			}
		}
		return "..";
	}
}
