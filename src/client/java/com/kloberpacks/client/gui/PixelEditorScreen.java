package com.kloberpacks.client.gui;

import com.kloberpacks.client.KloberContext;
import com.kloberpacks.client.VersionScreenOpen;
import com.kloberpacks.client.gui.components.FlatButton;
import com.kloberpacks.client.gui.components.IconButton;
import com.kloberpacks.client.gui.components.TextField;
import com.kloberpacks.client.gui.dialog.DialogScreen;
import com.kloberpacks.client.util.PixelBridge;
import com.kloberpacks.editor.ColourManager;
import com.kloberpacks.editor.DrawingTool;
import com.kloberpacks.editor.Palette;
import com.kloberpacks.editor.PixelCanvas;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.ColourUtil;
import com.kloberpacks.util.Log;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The pixel editor: draw a texture from scratch, or start from the one currently selected.
 *
 * <p>The canvas is uploaded to a GPU texture whenever it changes, so a 64x64 edit costs one blit per
 * frame instead of four thousand fill calls; the grid overlay is drawn as lines on top of it. Everything
 * the toolbar offers is real: pencil, eraser, flood fill, eyedropper, line, rectangle (filled or
 * outlined), horizontal/vertical mirroring, undo/redo, zoom, a compare hold that shows the source
 * texture, and a save that registers the result as your own override.
 */
public final class PixelEditorScreen extends Screen {
	private static final int RAIL = 26;
	private static final int PANEL = 134;
	private static final int BAR = 24;
	private static final int MIN_ZOOM = 2;
	private static final int MAX_ZOOM = 24;

	private final String targetId;
	private final TextureRef base;

	private KloberContext ctx;
	private Screen parent;
	private PixelCanvas canvas;
	private int[] sourcePixels;
	private int sourceWidth;
	private int sourceHeight;

	private DrawingTool tool = DrawingTool.PENCIL;
	private boolean filledRectangle = true;
	private final ColourManager colour = new ColourManager();
	private int zoom = 8;
	private boolean showGrid = true;
	private boolean compareHeld;
	/** Fingerprint of the canvas at the last load or save, used to detect unsaved work. */
	private long savedHash;

	private int canvasX;
	private int canvasY;
	private int stageTop;
	private int stageBottom;
	private int stageLeft;
	private int stageRight;
	private int cursorX = -1;
	private int cursorY = -1;

	private boolean painting;
	private int anchorX;
	private int anchorY;
	private Identifier canvasTexture;
	private SimpleTexture canvasGpu;

	private String message = "";
	private long messageUntil;
	private String suggestedName = "custom-texture";
	private TextField nameField;

	private int[] hueBox;
	private int[] saturationBox;
	private int[] alphaBox;
	private int paletteLeft;
	private int paletteTop;
	private int paletteCell;
	private int paletteColumns;
	private int paletteRows;
	private int recentTop = -1;

	public PixelEditorScreen(String targetId, TextureRef base) {
		super(Component.translatable("kloberpacks.editor.title"));
		this.targetId = targetId == null ? "custom" : targetId;
		this.base = base;
	}

	/** Screen to return to. The editor is usually opened from the customiser. */
	public PixelEditorScreen from(Screen parent) {
		this.parent = parent;
		return this;
	}

	@Override
	protected void init() {
		this.ctx = KloberContext.get();
		if (this.canvas == null) {
			loadBase();
		} else {
			// Resize: keep the artwork, recompute geometry only.
			this.zoom = clampZoom(this.zoom);
		}
		computeGeometry();
		buildRail();
		buildBottomBar();
	}

	// ------------------------------------------------------------------ setup

	private void loadBase() {
		int[] size = new int[2];
		int[] pixels = null;
		if (this.base != null && !this.base.isNone()) {
			byte[] bytes = this.ctx.generatedPack().resolve(this.base);
			pixels = PixelBridge.tryDecode(bytes, size);
			this.suggestedName = suggestFromFileName(this.base.fileName());
		}
		if (pixels == null || size[0] <= 0 || size[1] <= 0) {
			size[0] = 16;
			size[1] = 16;
			pixels = new int[size[0] * size[1]];
			this.suggestedName = this.targetId.replace('.', '_') + "-custom";
		}
		this.sourcePixels = pixels;
		this.sourceWidth = size[0];
		this.sourceHeight = size[1];
		this.canvas = new PixelCanvas(size[0], size[1]);
		this.canvas.replaceAll(pixels);
		this.canvas.history().clear();
		this.savedHash = this.canvas.contentHash();
		this.zoom = clampZoom(Math.max(4, 220 / Math.max(1, Math.max(size[0], size[1]))));
	}

	private static String suggestFromFileName(String fileName) {
		if (fileName == null || fileName.isEmpty()) {
			return "custom-texture";
		}
		int dot = fileName.lastIndexOf('.');
		String base = dot > 0 ? fileName.substring(0, dot) : fileName;
		return base + "-edit";
	}

	private int clampZoom(int value) {
		int width = this.canvas == null ? 16 : this.canvas.width();
		int height = this.canvas == null ? 16 : this.canvas.height();
		int fit = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM,
				Math.min((this.width - RAIL - PANEL - 40) / Math.max(1, width),
						(this.height - BAR - 60) / Math.max(1, height))));
		return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, Math.min(value, Math.max(fit, MIN_ZOOM))));
	}

	private void computeGeometry() {
		this.stageTop = 26;
		this.stageBottom = this.height - BAR - 14;
		this.stageLeft = RAIL + 4;
		this.stageRight = this.width - PANEL - 8;
		int canvasWidth = this.canvas.width() * this.zoom;
		int canvasHeight = this.canvas.height() * this.zoom;
		this.canvasX = this.stageLeft + Math.max(0, (this.stageRight - this.stageLeft - canvasWidth) / 2);
		this.canvasY = this.stageTop + Math.max(0, (this.stageBottom - this.stageTop - canvasHeight) / 2);
	}

	private void buildRail() {
		int y = 30;
		for (DrawingTool value : DrawingTool.values()) {
			this.addRenderableWidget(new IconButton(4, y, RAIL - 8, 20, glyphFor(value), () -> {
				this.tool = value;
				tell(value.displayName() + " - " + value.hint());
			}, () -> this.tool == value, null));
			y += 22;
		}
		y += 4;
		this.addRenderableWidget(new IconButton(4, y, RAIL - 8, 20, Icons.Glyph.UNDO, this::undo,
				() -> false, () -> this.canvas.history().canUndo()));
		this.addRenderableWidget(new IconButton(4, y + 22, RAIL - 8, 20, Icons.Glyph.REDO, this::redo,
				() -> false, () -> this.canvas.history().canRedo()));
		y += 46;
		this.addRenderableWidget(new IconButton(4, y, RAIL - 8, 20, Icons.Glyph.GRID,
				() -> this.showGrid = !this.showGrid, () -> this.showGrid, null));
		this.addRenderableWidget(new IconButton(4, y + 22, RAIL - 8, 20, Icons.Glyph.MIRROR_H,
				() -> {
					this.canvas.setMirror(!this.canvas.mirrorHorizontal(), this.canvas.mirrorVertical());
					this.ctx.config().config().setEditor(this.ctx.config().config().editor()
							.withMirror(this.canvas.mirrorHorizontal(), this.canvas.mirrorVertical()));
					this.ctx.config().markDirty();
				}, this.canvas::mirrorHorizontal, null));
		this.addRenderableWidget(new IconButton(4, y + 44, RAIL - 8, 20, Icons.Glyph.MIRROR_V,
				() -> {
					this.canvas.setMirror(this.canvas.mirrorHorizontal(), !this.canvas.mirrorVertical());
					this.ctx.config().config().setEditor(this.ctx.config().config().editor()
							.withMirror(this.canvas.mirrorHorizontal(), this.canvas.mirrorVertical()));
					this.ctx.config().markDirty();
				}, this.canvas::mirrorVertical, null));
		this.addRenderableWidget(new IconButton(4, y + 66, RAIL - 8, 20, Icons.Glyph.RECTANGLE,
				() -> this.filledRectangle = !this.filledRectangle, () -> this.filledRectangle, null));
		this.addRenderableWidget(new IconButton(4, y + 88, RAIL - 8, 20, Icons.Glyph.ZOOM_IN,
				() -> setZoom(this.zoom + 2), () -> false, () -> this.zoom < MAX_ZOOM));
		this.addRenderableWidget(new IconButton(4, y + 110, RAIL - 8, 20, Icons.Glyph.ZOOM_OUT,
				() -> setZoom(this.zoom - 2), () -> false, () -> this.zoom > MIN_ZOOM));
		this.addRenderableWidget(new IconButton(4, y + 132, RAIL - 8, 20, Icons.Glyph.TRASH, this::confirmClear,
				() -> false, () -> !this.canvas.isBlank()));
	}

	private static Icons.Glyph glyphFor(DrawingTool tool) {
		return switch (tool) {
			case PENCIL -> Icons.Glyph.PENCIL;
			case ERASER -> Icons.Glyph.ERASER;
			case FILL -> Icons.Glyph.BUCKET;
			case EYEDROPPER -> Icons.Glyph.DROPPER;
			case LINE -> Icons.Glyph.LINE;
			case RECTANGLE -> Icons.Glyph.RECTANGLE;
		};
	}

	private void buildBottomBar() {
		int y = this.height - BAR - 6;
		int right = this.width - 6;
		this.addRenderableWidget(new FlatButton(right - 86, y, 86, BAR,
				Component.translatable("kloberpacks.editor.save_apply"), FlatButton.Style.PRIMARY,
				this::saveAndApply, () -> false).withIcon(Icons.Glyph.APPLY));
		this.addRenderableWidget(new FlatButton(right - 86 - 6 - 74, y, 74, BAR,
				Component.translatable("kloberpacks.editor.save_as"), FlatButton.Style.SECONDARY,
				this::promptName, () -> false).withIcon(Icons.Glyph.SAVE));
		this.addRenderableWidget(new FlatButton(right - 86 - 6 - 74 - 6 - 54, y, 54, BAR,
				Component.translatable("kloberpacks.action.cancel"), FlatButton.Style.GHOST,
				() -> VersionScreenOpen.open(this.minecraft, this.parent), () -> false));
		this.nameField = this.addRenderableWidget(new TextField(RAIL + 8, y, 150, BAR,
				Component.translatable("kloberpacks.editor.name")));
		this.nameField.placeholder(translatable("kloberpacks.editor.name_placeholder"))
				.maxLength(48)
				.leadingIcon(Icons.Glyph.SAVE)
				.validator(text -> !text.isBlank() && text.matches("[A-Za-z0-9 _.-]*"))
				.onEnter(this::saveAndApply);
		this.nameField.setValue(this.suggestedName);
	}

	private String translatable(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Draw.gradientVertical(graphics, 0, 0, this.width, this.height, Theme.BACKGROUND_SECONDARY,
				Theme.BACKGROUND);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.title"), 8, 8, Theme.TEXT);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.subtitle", this.targetId),
				10 + this.font.width(translatable("kloberpacks.editor.title")), 9, Theme.TEXT_SECONDARY);
		Draw.textRight(graphics, this.font, this.canvas.width() + "x" + this.canvas.height() + "  "
				+ this.zoom + "x", this.width - 8, 9, Theme.TEXT_DISABLED);
		Draw.separator(graphics, 4, 22, this.width - 8, Theme.BORDER);
		Draw.roundedRect(graphics, 2, 26, RAIL, this.stageBottom - 26, Theme.RADIUS_PANEL, Theme.PANEL);

		drawStage(graphics, mouseX, mouseY);
		drawColourPanel(graphics);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		drawHint(graphics);
	}

	private void drawStage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int width = this.canvas.width() * this.zoom;
		int height = this.canvas.height() * this.zoom;
		Draw.roundedRect(graphics, this.stageLeft, this.stageTop, this.stageRight - this.stageLeft,
				this.stageBottom - this.stageTop, 6, Theme.PANEL_DEEP);
		Draw.roundedOutline(graphics, this.stageLeft, this.stageTop, this.stageRight - this.stageLeft,
				this.stageBottom - this.stageTop, 6, Theme.BORDER);

		int[] shown = this.compareHeld && this.sourcePixels != null ? this.sourcePixels : this.canvas.copyPixels();
		int shownWidth = this.compareHeld && this.sourcePixels != null ? this.sourceWidth : this.canvas.width();
		int shownHeight = this.compareHeld && this.sourcePixels != null ? this.sourceHeight : this.canvas.height();
		uploadCanvas(shown, shownWidth, shownHeight);
		if (this.canvasTexture != null) {
			Draw.checker(graphics, this.canvasX, this.canvasY, width, height, Math.max(2, this.zoom));
			graphics.blit(this.canvasTexture, this.canvasX, this.canvasY, width, height, 0.0f, 0.0f, 1.0f, 1.0f);
		}
		if (this.showGrid && this.zoom >= 4) {
			int gridColour = Theme.withAlpha(0xFFFFFF, 26);
			for (int i = 0; i <= this.canvas.width(); i++) {
				graphics.fill(this.canvasX + i * this.zoom, this.canvasY, this.canvasX + i * this.zoom + 1,
						this.canvasY + height, gridColour);
			}
			for (int i = 0; i <= this.canvas.height(); i++) {
				graphics.fill(this.canvasX, this.canvasY + i * this.zoom, this.canvasX + width,
						this.canvasY + i * this.zoom + 1, gridColour);
			}
		}
		graphics.outline(this.canvasX, this.canvasY, width, height, Theme.BORDER);

		if (this.canvas.mirrorHorizontal()) {
			int guideX = this.canvasX + width / 2;
			graphics.fill(guideX, this.canvasY - 3, guideX + 1, this.canvasY + height + 3,
					Theme.withAlpha(Theme.PURPLE_LIGHT, 150));
		}
		if (this.canvas.mirrorVertical()) {
			int guideY = this.canvasY + height / 2;
			graphics.fill(this.canvasX - 3, guideY, this.canvasX + width + 3, guideY + 1,
					Theme.withAlpha(Theme.PURPLE_LIGHT, 150));
		}

		this.cursorX = pixelIndexX(mouseX);
		this.cursorY = pixelIndexY(mouseY);
		if (this.cursorX >= 0 && this.cursorY >= 0) {
			graphics.outline(this.canvasX + this.cursorX * this.zoom, this.canvasY + this.cursorY * this.zoom,
					this.zoom, this.zoom, Theme.TEXT);
			if (this.tool.needsSecondPoint() && this.painting) {
				graphics.outline(this.canvasX + this.anchorX * this.zoom, this.canvasY + this.anchorY * this.zoom,
						this.zoom, this.zoom, Theme.PURPLE_LIGHT);
			}
		} else {
			graphics.fill(this.canvasX, this.canvasY, this.canvasX + 1, this.canvasY + 1, 0x00000000);
		}
		if (this.compareHeld) {
			Draw.centeredText(graphics, this.font, Component.translatable("kloberpacks.editor.compare"),
					this.canvasX + width / 2, this.canvasY + height + 5, Theme.PURPLE_LIGHT);
		}
		// Coordinate readout keeps precise edits possible without counting squares.
		if (this.cursorX >= 0) {
			Draw.text(graphics, this.font, this.cursorX + "," + this.cursorY, this.stageLeft + 4,
					this.stageTop + 4, Theme.TEXT_DISABLED);
		}
	}

	private void drawColourPanel(GuiGraphicsExtractor graphics) {
		int x = this.width - PANEL - 4;
		int y = 28;
		int bottom = this.height - BAR - 14;
		Draw.roundedRect(graphics, x, y, PANEL, bottom - y, Theme.RADIUS_PANEL, Theme.PANEL);
		Draw.roundedOutline(graphics, x, y, PANEL, bottom - y, Theme.RADIUS_PANEL, Theme.BORDER);
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.colour"), x + 8, y + 6,
				Theme.TEXT);

		int swatchY = y + 18;
		Draw.checker(graphics, x + 8, swatchY, 26, 18, 3);
		graphics.fill(x + 8, swatchY, x + 34, swatchY + 18, this.colour.argb());
		graphics.outline(x + 8, swatchY, 26, 18, Theme.BORDER);
		Draw.text(graphics, this.font, ColourUtil.toHexWithAlpha(this.colour.argb()), x + 40, swatchY + 1,
				Theme.TEXT_SECONDARY);
		Draw.text(graphics, this.font, this.tool.displayName(), x + 40, swatchY + 10, Theme.PURPLE_LIGHT);

		int stripHeight = 60;
		int stripY = swatchY + 24;
		int hueX = x + 8;
		for (int i = 0; i < stripHeight; i++) {
			graphics.fill(hueX, stripY + i, hueX + 12, stripY + i + 1,
					ColourUtil.fromHsv(i / (float) stripHeight, 1.0f, 1.0f));
		}
		graphics.outline(hueX, stripY, 12, stripHeight, Theme.BORDER);
		float[] hsv = ColourUtil.toHsv(this.colour.baseRgb());
		graphics.fill(hueX - 1, stripY + Math.round(hsv[0] * (stripHeight - 1)) - 1, hueX + 13,
				stripY + Math.round(hsv[0] * (stripHeight - 1)) + 1, Theme.TEXT);
		this.hueBox = new int[]{hueX, stripY, 12, stripHeight};

		int boxX = hueX + 18;
		int boxWidth = PANEL - 34;
		for (int row = 0; row < stripHeight; row++) {
			float value = 1.0f - row / (float) stripHeight;
			for (int column = 0; column < boxWidth; column += 2) {
				graphics.fill(boxX + column, stripY + row, boxX + column + 2, stripY + row + 1,
						ColourUtil.fromHsv(hsv[0], column / (float) boxWidth, value));
			}
		}
		graphics.outline(boxX, stripY, boxWidth, stripHeight, Theme.BORDER);
		int markerX = boxX + Math.round(hsv[1] * (boxWidth - 1));
		int markerY = stripY + Math.round((1.0f - hsv[2]) * (stripHeight - 1));
		Draw.circle(graphics, markerX, markerY, 3, Theme.TEXT);
		Draw.circle(graphics, markerX, markerY, 2, this.colour.baseRgb());
		this.saturationBox = new int[]{boxX, stripY, boxWidth, stripHeight};

		int alphaY = stripY + stripHeight + 10;
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.alpha"), x + 8, alphaY,
				Theme.TEXT_SECONDARY);
		int sliderX = x + 8;
		int sliderY = alphaY + 10;
		int sliderWidth = PANEL - 16;
		Draw.checker(graphics, sliderX, sliderY, sliderWidth, 8, 3);
		Draw.gradientHorizontal(graphics, sliderX, sliderY, sliderWidth, 8, 0x00000000, this.colour.baseRgb());
		int knobX = sliderX + Math.round((sliderWidth - 2) * this.colour.alpha() / 255.0f);
		graphics.fill(knobX, sliderY - 2, knobX + 2, sliderY + 10, Theme.TEXT);
		graphics.outline(sliderX, sliderY, sliderWidth, 8, Theme.BORDER);
		this.alphaBox = new int[]{sliderX, sliderY - 2, sliderWidth, 12};

		int paletteY = sliderY + 16;
		Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.palette"), x + 8, paletteY,
				Theme.TEXT_SECONDARY);
		List<Integer> flat = Palette.flat();
		this.paletteCell = 10;
		this.paletteColumns = Math.max(1, (PANEL - 16 + 1) / (this.paletteCell + 1));
		this.paletteTop = paletteY + 10;
		this.paletteLeft = x + 8;
		for (int i = 0; i < flat.size(); i++) {
			int column = i % this.paletteColumns;
			int row = i / this.paletteColumns;
			int cellX = this.paletteLeft + column * (this.paletteCell + 1);
			int cellY = this.paletteTop + row * (this.paletteCell + 1);
			if (cellY + this.paletteCell > bottom - 16) {
				break;
			}
			int argb = flat.get(i);
			Draw.checker(graphics, cellX, cellY, this.paletteCell, this.paletteCell, 2);
			graphics.fill(cellX, cellY, cellX + this.paletteCell, cellY + this.paletteCell, argb);
			if (argb == this.colour.argb()) {
				graphics.outline(cellX - 1, cellY - 1, this.paletteCell + 2, this.paletteCell + 2,
						Theme.PURPLE_LIGHT);
			}
		}
		this.paletteRows = (flat.size() + this.paletteColumns - 1) / this.paletteColumns;

		List<Integer> recent = this.colour.recent();
		int recentY = this.paletteTop + this.paletteRows * (this.paletteCell + 1) + 10;
		if (!recent.isEmpty() && recentY + this.paletteCell < bottom - 8) {
			Draw.text(graphics, this.font, Component.translatable("kloberpacks.editor.recent"), x + 8,
					recentY - 9, Theme.TEXT_DISABLED);
			for (int i = 0; i < recent.size(); i++) {
				int cellX = this.paletteLeft + i * (this.paletteCell + 1);
				if (cellX + this.paletteCell > x + PANEL - 6) {
					break;
				}
				Draw.checker(graphics, cellX, recentY, this.paletteCell, this.paletteCell, 2);
				graphics.fill(cellX, recentY, cellX + this.paletteCell, recentY + this.paletteCell, recent.get(i));
				graphics.outline(cellX, recentY, this.paletteCell, this.paletteCell, Theme.BORDER);
			}
			this.recentTop = recentY;
		} else {
			this.recentTop = -1;
		}
	}

	private void drawHint(GuiGraphicsExtractor graphics) {
		boolean fresh = System.currentTimeMillis() < this.messageUntil;
		String hint = this.message.isEmpty()
				? translatable("kloberpacks.editor.hint", this.tool.hint())
				: this.message;
		Draw.text(graphics, this.font, hint, RAIL + 166, this.height - BAR + 1,
				fresh && !this.message.isEmpty() ? Theme.PURPLE_LIGHT : Theme.TEXT_DISABLED);
	}

	// ------------------------------------------------------------------ GPU upload

	/** Re-upload the canvas image; called whenever a stroke, undo or tool action changed it. */
	private void uploadCanvas(int[] pixels, int width, int height) {
		if (this.canvasTexture != null && this.uploadedSignature == signature(pixels, width, height)) {
			return;
		}
		NativeImage image = new NativeImage(width, height, true);
		try {
			PixelBridge.pixelsToImage(pixels, width, height, image);
			if (this.canvasGpu == null) {
				this.canvasTexture = Identifier.withDefaultNamespace(
						"textures/gui/kloberpacks/editor_" + System.nanoTime() + ".png");
				this.canvasGpu = new SimpleTexture(this.canvasTexture);
				this.minecraft.getTextureManager().register(this.canvasTexture, this.canvasGpu);
			}
			// apply() takes ownership of the image and closes it, exactly like vanilla's texture reload.
			this.canvasGpu.apply(new TextureContents(image, null));
			this.uploadedSignature = signature(pixels, width, height);
		} catch (RuntimeException e) {
			image.close();
			Log.get().warn("Could not upload the editor canvas: {}", e.toString());
		}
	}

	private long uploadedSignature = -1;

	/** Cheap change detection so holding the mouse still does not re-upload every frame. */
	private static long signature(int[] pixels, int width, int height) {
		long hash = 1125899906842597L * width + height;
		for (int i = 0; i < pixels.length; i += 7) {
			hash = hash * 31 + pixels[i];
		}
		return hash;
	}

	private void invalidateUpload() {
		this.uploadedSignature = -1;
	}

	// ------------------------------------------------------------------ editing

	private int pixelIndexX(double mouseX) {
		int index = (int) ((mouseX - this.canvasX) / this.zoom);
		return index < 0 || index >= this.canvas.width() ? -1 : index;
	}

	private int pixelIndexY(double mouseY) {
		int index = (int) ((mouseY - this.canvasY) / this.zoom);
		return index < 0 || index >= this.canvas.height() ? -1 : index;
	}

	private void setZoom(int value) {
		this.zoom = clampZoom(value);
		computeGeometry();
	}

	private void undo() {
		if (this.canvas.history().undo()) {
			invalidateUpload();
			tell(translatable("kloberpacks.editor.undone"));
		}
	}

	private void redo() {
		if (this.canvas.history().redo()) {
			invalidateUpload();
			tell(translatable("kloberpacks.editor.redone"));
		}
	}

	private void tell(String text) {
		this.message = text;
		this.messageUntil = System.currentTimeMillis() + 2800L;
	}

	private void applyTool(int x, int y, int x2, int y2) {
		int argb = this.colour.argb();
		switch (this.tool) {
			case PENCIL -> this.canvas.paint(x, y, argb);
			case ERASER -> this.canvas.paint(x, y, 0x00000000);
			case FILL -> {
				int changed = this.canvas.floodFill(x, y, argb);
				if (changed > 0) {
					invalidateUpload();
				}
			}
			case EYEDROPPER -> pickColour(x, y);
			case LINE -> this.canvas.drawLine(x, y, x2, y2, argb);
			case RECTANGLE -> this.canvas.drawRectangle(Math.min(x, x2), Math.min(y, y2), Math.max(x, x2),
					Math.max(y, y2), argb, this.filledRectangle);
		}
		invalidateUpload();
	}

	private void pickColour(int x, int y) {
		if (x < 0 || y < 0) {
			return;
		}
		int argb = this.canvas.getPixel(x, y);
		this.colour.setColor(argb);
		tell(translatable("kloberpacks.editor.picked", ColourUtil.toHex(argb)));
	}

	private void confirmClear() {
		VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
				Component.translatable("kloberpacks.editor.clear.title"),
				Component.translatable("kloberpacks.editor.clear.body"),
				Component.translatable("kloberpacks.action.clear"), () -> {
			this.canvas.clear();
			invalidateUpload();
			tell(translatable("kloberpacks.editor.cleared"));
		}));
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mouseX = event.x();
		double mouseY = event.y();
		if (isInsideCanvas(mouseX, mouseY)) {
			int x = pixelIndexX(mouseX);
			int y = pixelIndexY(mouseY);
			if (x < 0 || y < 0) {
				return true;
			}
			if (event.button() == 1) {
				pickColour(x, y);
				return true;
			}
			this.painting = true;
			this.anchorX = x;
			this.anchorY = y;
			this.canvas.beginStroke();
			applyTool(x, y, x, y);
			this.canvas.endStroke();
			return true;
		}
		if (hitHue(mouseX, mouseY) || hitSaturationValue(mouseX, mouseY) || hitAlpha(mouseX, mouseY)
				|| hitPalette(mouseX, mouseY) || hitRecent(mouseX, mouseY)) {
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private boolean isInsideCanvas(double mouseX, double mouseY) {
		return mouseX >= this.canvasX && mouseX < this.canvasX + this.canvas.width() * this.zoom
				&& mouseY >= this.canvasY && mouseY < this.canvasY + this.canvas.height() * this.zoom;
	}

	private boolean hitHue(double mouseX, double mouseY) {
		if (!inside(this.hueBox, mouseX, mouseY)) {
			return false;
		}
		float[] current = ColourUtil.toHsv(this.colour.baseRgb());
		setHsv(clamp01((float) (mouseY - this.hueBox[1]) / this.hueBox[3]), current[1], current[2]);
		return true;
	}

	private boolean hitSaturationValue(double mouseX, double mouseY) {
		if (!inside(this.saturationBox, mouseX, mouseY)) {
			return false;
		}
		float[] current = ColourUtil.toHsv(this.colour.baseRgb());
		setHsv(current[0], clamp01((float) (mouseX - this.saturationBox[0]) / this.saturationBox[2]),
				1.0f - clamp01((float) (mouseY - this.saturationBox[1]) / this.saturationBox[3]));
		return true;
	}

	private boolean hitAlpha(double mouseX, double mouseY) {
		if (!inside(this.alphaBox, mouseX, mouseY)) {
			return false;
		}
		this.colour.setAlpha(Math.round(clamp01((float) (mouseX - this.alphaBox[0]) / this.alphaBox[2]) * 255.0f));
		invalidateUpload();
		return true;
	}

	private void setHsv(float hue, float saturation, float value) {
		int rgb = ColourUtil.fromHsv(hue, saturation, value);
		this.colour.setColor(ColourUtil.argb(this.colour.alpha(), ColourUtil.red(rgb), ColourUtil.green(rgb),
				ColourUtil.blue(rgb)));
		invalidateUpload();
	}

	private boolean hitPalette(double mouseX, double mouseY) {
		int column = (int) ((mouseX - this.paletteLeft) / (this.paletteCell + 1));
		int row = (int) ((mouseY - this.paletteTop) / (this.paletteCell + 1));
		if (column < 0 || column >= this.paletteColumns || row < 0 || row >= this.paletteRows) {
			return false;
		}
		int index = row * this.paletteColumns + column;
		List<Integer> flat = Palette.flat();
		if (index >= flat.size()) {
			return false;
		}
		if (!insideRowBand(mouseY)) {
			return false;
		}
		int argb = flat.get(index);
		if (argb == 0) {
			// The first swatch is transparency: selecting it arms the eraser, which is what artists expect.
			this.tool = DrawingTool.ERASER;
			this.colour.setAlpha(0);
		} else {
			this.colour.setColor(ColourUtil.argb(Math.max(1, this.colour.alpha()), ColourUtil.red(argb),
					ColourUtil.green(argb), ColourUtil.blue(argb)));
		}
		invalidateUpload();
		return true;
	}

	private boolean insideRowBand(double mouseY) {
		return mouseY >= this.paletteTop && mouseY < this.paletteTop + this.paletteRows * (this.paletteCell + 1);
	}

	private boolean hitRecent(double mouseX, double mouseY) {
		if (this.recentTop < 0) {
			return false;
		}
		List<Integer> recent = this.colour.recent();
		for (int i = 0; i < recent.size(); i++) {
			int cellX = this.paletteLeft + i * (this.paletteCell + 1);
			if (mouseX >= cellX && mouseX < cellX + this.paletteCell && mouseY >= this.recentTop
					&& mouseY < this.recentTop + this.paletteCell) {
				this.colour.setColor(recent.get(i));
				invalidateUpload();
				return true;
			}
		}
		return false;
	}

	private static boolean inside(int[] box, double mouseX, double mouseY) {
		return box != null && mouseX >= box[0] && mouseX <= box[0] + box[2] && mouseY >= box[1]
				&& mouseY <= box[1] + box[3];
	}

	private static float clamp01(float value) {
		return Math.max(0.0f, Math.min(1.0f, value));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double scrollX, double scrollY) {
		double mouseX = event.x();
		double mouseY = event.y();
		if (this.painting && isInsideCanvas(mouseX, mouseY)) {
			int x = pixelIndexX(mouseX);
			int y = pixelIndexY(mouseY);
			if (x < 0 || y < 0) {
				return true;
			}
			this.canvas.beginStroke();
			if (this.tool.isDragTool()) {
				this.canvas.paint(x, y, this.tool == DrawingTool.ERASER ? 0x00000000 : this.colour.argb());
			} else {
				applyTool(this.anchorX, this.anchorY, x, y);
			}
			this.canvas.endStroke();
			invalidateUpload();
			return true;
		}
		if (hitHue(mouseX, mouseY) || hitSaturationValue(mouseX, mouseY) || hitAlpha(mouseX, mouseY)) {
			return true;
		}
		return super.mouseDragged(event, scrollX, scrollY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (this.painting) {
			this.painting = false;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (mouseX > this.stageLeft && mouseX < this.stageRight && mouseY > this.stageTop
				&& mouseY < this.stageBottom) {
			setZoom(this.zoom + (vertical > 0 ? 1 : -1));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.nameField != null && this.nameField.isFocused()) {
			if (event.isEscape()) {
				this.nameField.setFocused(false);
				return true;
			}
			return this.nameField.keyPressed(event) || super.keyPressed(event);
		}
		if (event.isEscape()) {
			this.onClose();
			return true;
		}
		if (event.hasControlDown()) {
			switch (event.key()) {
				case InputConstants.KEY_Z -> {
					if (event.hasShiftDown()) {
						redo();
					} else {
						undo();
					}
					return true;
				}
				case InputConstants.KEY_Y -> {
					redo();
					return true;
				}
				case InputConstants.KEY_S -> {
					saveAndApply();
					return true;
				}
				default -> {
					// fall through to the plain-key bindings below
				}
			}
		}
		if (event.key() == InputConstants.KEY_LALT && !this.compareHeld) {
			this.compareHeld = true;
			invalidateUpload();
			return true;
		}
		switch (event.key()) {
			case InputConstants.KEY_G -> {
				this.showGrid = !this.showGrid;
				return true;
			}
			case InputConstants.KEY_M -> {
				this.canvas.setMirror(!this.canvas.mirrorHorizontal(), this.canvas.mirrorVertical());
				return true;
			}
			case InputConstants.KEY_LBRACKET -> {
				this.tool = this.tool.previous();
				tell(this.tool.displayName() + " - " + this.tool.hint());
				return true;
			}
			case InputConstants.KEY_RBRACKET -> {
				this.tool = this.tool.next();
				tell(this.tool.displayName() + " - " + this.tool.hint());
				return true;
			}
			case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> {
				setZoom(this.zoom + 1);
				return true;
			}
			case InputConstants.KEY_MINUS -> {
				setZoom(this.zoom - 1);
				return true;
			}
			default -> {
				return super.keyPressed(event);
			}
		}
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (this.nameField != null && this.nameField.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	/** Hold left alt to compare against the texture the editor was opened from. */
	@Override
	public boolean keyReleased(KeyEvent event) {
		if (event.key() == InputConstants.KEY_LALT && this.compareHeld) {
			this.compareHeld = false;
			invalidateUpload();
		}
		return super.keyReleased(event);
	}

	// ------------------------------------------------------------------ saving

	private void promptName() {
		VersionScreenOpen.open(this.minecraft, DialogScreen.prompt(this,
				Component.translatable("kloberpacks.editor.save_as"),
				Component.translatable("kloberpacks.editor.save_as.body"),
				this.nameField == null ? this.suggestedName : this.nameField.getValue(),
				Component.translatable("kloberpacks.action.save"),
				Component.translatable("kloberpacks.action.cancel"), text -> {
			if (this.nameField != null) {
				this.nameField.setValue(text);
			}
			saveAndApply();
		}));
	}

	private void saveAndApply() {
		String name = this.nameField == null || this.nameField.getValue().isBlank() ? this.suggestedName
				: this.nameField.getValue().trim();
		int width = this.canvas.width();
		int height = this.canvas.height();
		int[] pixels = this.canvas.copyPixels();
		String identifier = this.ctx.generatedPack().saveCustomTexture(name, pixels, width, height);
		if (identifier == null) {
			VersionScreenOpen.open(this.minecraft, DialogScreen.message(this,
					Component.translatable("kloberpacks.editor.save_failed"),
					Component.translatable("kloberpacks.editor.save_failed.body", name)));
			return;
		}
		this.colour.pushRecent(this.colour.argb());
		this.savedHash = this.canvas.contentHash();
		this.ctx.config().config().setEditor(this.ctx.config().config().editor()
				.withSize(width, height)
				.withZoom(this.zoom)
				.withRecentColour(this.colour.argb()));
		this.ctx.config().markDirty();
		if (this.targetId != null && !"custom".equals(this.targetId)) {
			this.ctx.config().config().setSelection(this.targetId, TextureRef.custom(identifier).key(), true);
			this.ctx.config().save();
		} else {
			this.ctx.config().save();
		}
		// The browser caches option lists per target, so it has to forget them to offer the new texture.
		this.ctx.discovery().invalidate();
		if (this.parent instanceof TextureCustomizerScreen customizer) {
			customizer.onCustomTextureSaved(this.targetId, TextureRef.custom(identifier));
		}
		VersionScreenOpen.open(this.minecraft, this.parent);
	}

	@Override
	public void removed() {
		if (this.canvasTexture != null && this.canvasGpu != null) {
			try {
				this.minecraft.getTextureManager().release(this.canvasTexture);
			} catch (RuntimeException e) {
				Log.get().debug("Editor texture release skipped: {}", e.getMessage());
			}
			this.canvasTexture = null;
			this.canvasGpu = null;
		}
		super.removed();
	}

	@Override
	public void onClose() {
		if (hasUnsavedEdits()) {
			// Losing a drawing because a key was tapped is the worst possible failure in a creation tool.
			VersionScreenOpen.open(this.minecraft, DialogScreen.confirm(this,
					Component.translatable("kloberpacks.editor.unsaved_title"),
					Component.translatable("kloberpacks.editor.unsaved_body"),
					Component.translatable("kloberpacks.action.discard"),
					this::discardAndClose));
			return;
		}
		VersionScreenOpen.open(this.minecraft, this.parent);
	}

	/** Leaves the editor while deliberately dropping the edits. */
	private void discardAndClose() {
		this.savedHash = this.canvas.contentHash();
		VersionScreenOpen.open(this.minecraft, this.parent);
	}

	/** True when the canvas differs from the last loaded or saved state. */
	public boolean hasUnsavedEdits() {
		return this.canvas != null && this.canvas.contentHash() != this.savedHash;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
