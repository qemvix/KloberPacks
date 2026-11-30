package com.kloberpacks.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * The pixel buffer behind the built-in editor.
 *
 * <p>Design notes that matter for correctness and memory:
 * <ul>
 *   <li>Pixels live in one {@code int[]} in ARGB order. Minecraft textures are square power-of-two
 *       PNGs, but any size is allowed so an upscaled 48x48 community texture can still be edited.</li>
 *   <li>Mutations are recorded as <em>changed cells</em> rather than image copies (see
 *       {@link History}). Undoing a 64x64 bucket fill costs 4096 integers instead of a second
 *       full-resolution snapshot per click.</li>
 *   <li>Mirror mode is applied inside the same recorded change, so one undo step reverses the original
 *       and the mirrored pixels together.</li>
 * </ul>
 */
public final class PixelCanvas {
	private final int width;
	private final int height;
	private final int[] pixels;
	private final History history;

	private boolean mirrorHorizontal;
	private boolean mirrorVertical;

	public PixelCanvas(int width, int height) {
		if (width <= 0 || height <= 0 || width > 1024 || height > 1024) {
			throw new IllegalArgumentException("Texture size must be between 1 and 1024, got "
					+ width + "x" + height);
		}
		this.width = width;
		this.height = height;
		this.pixels = new int[width * height];
		this.history = new History(this);
	}

	public int width() {
		return this.width;
	}

	public int height() {
		return this.height;
	}

	public History history() {
		return this.history;
	}

	public boolean mirrorHorizontal() {
		return this.mirrorHorizontal;
	}

	public boolean mirrorVertical() {
		return this.mirrorVertical;
	}

	public void setMirror(boolean horizontal, boolean vertical) {
		this.mirrorHorizontal = horizontal;
		this.mirrorVertical = vertical;
	}

	public int getPixel(int x, int y) {
		if (!contains(x, y)) {
			return 0;
		}
		return this.pixels[index(x, y)];
	}

	/** Single-cell edit that becomes one undo step. */
	public void setPixel(int x, int y, int argb) {
		if (!contains(x, y)) {
			return;
		}
		this.history.begin();
		apply(x, y, argb);
		this.history.commit();
	}

	/** Start batching mutations into one undo step. Safe to call repeatedly. */
	public void beginStroke() {
		this.history.begin();
	}

	/** Paint one cell inside the current stroke (or start a stroke if there is none). */
	public void paint(int x, int y, int argb) {
		if (!this.history.inTransaction()) {
			this.history.begin();
		}
		apply(x, y, argb);
	}

	public void endStroke() {
		this.history.commit();
	}

	private void apply(int x, int y, int argb) {
		for (int mx : mirroredX(x)) {
			for (int my : mirroredY(y)) {
				if (!contains(mx, my)) {
					continue;
				}
				int index = index(mx, my);
				this.history.record(index, this.pixels[index]);
				this.pixels[index] = argb;
			}
		}
	}

	private int[] mirroredX(int x) {
		if (!this.mirrorHorizontal) {
			return new int[]{x};
		}
		int mirrored = this.width - 1 - x;
		return mirrored == x ? new int[]{x} : new int[]{x, mirrored};
	}

	private int[] mirroredY(int y) {
		if (!this.mirrorVertical) {
			return new int[]{y};
		}
		int mirrored = this.height - 1 - y;
		return mirrored == y ? new int[]{mirrored} : new int[]{y, mirrored};
	}

	/**
	 * Classic 4-neighbour flood fill. Matching is exact on the start colour, which is what texture
	 * artists expect: near-identical anti-aliased pixels stay separate regions.
	 *
	 * @return the number of cells written (0 when the fill would change nothing)
	 */
	public int floodFill(int x, int y, int argb) {
		if (!contains(x, y)) {
			return 0;
		}
		int target = getPixel(x, y);
		if (target == argb) {
			return 0;
		}
		this.history.begin();
		int filled = 0;
		// Mirroring can write more cells than the region itself, and a cell may be queued more than
		// once before it is visited, so the stack grows instead of assuming one slot per pixel.
		int[] stack = new int[Math.max(16, this.pixels.length)];
		int top = 0;
		stack[top++] = index(x, y);
		while (top > 0) {
			int index = stack[--top];
			int cx = index % this.width;
			int cy = index / this.width;
			if (this.pixels[index] != target) {
				continue;
			}
			apply(cx, cy, argb);
			filled++;
			if (cx > 0 && this.pixels[index - 1] == target) {
				if (top == stack.length) {
					stack = java.util.Arrays.copyOf(stack, stack.length * 2);
				}
				stack[top++] = index - 1;
			}
			if (cx < this.width - 1 && this.pixels[index + 1] == target) {
				if (top == stack.length) {
					stack = java.util.Arrays.copyOf(stack, stack.length * 2);
				}
				stack[top++] = index + 1;
			}
			if (cy > 0 && this.pixels[index - this.width] == target) {
				if (top == stack.length) {
					stack = java.util.Arrays.copyOf(stack, stack.length * 2);
				}
				stack[top++] = index - this.width;
			}
			if (cy < this.height - 1 && this.pixels[index + this.width] == target) {
				if (top == stack.length) {
					stack = java.util.Arrays.copyOf(stack, stack.length * 2);
				}
				stack[top++] = index + this.width;
			}
		}
		this.history.commit();
		return filled;
	}

	/** Bresenham line, one undo step. */
	public void drawLine(int x0, int y0, int x1, int y1, int argb) {
		this.history.begin();
		int dx = Math.abs(x1 - x0);
		int dy = -Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1;
		int sy = y0 < y1 ? 1 : -1;
		int err = dx + dy;
		int x = x0;
		int y = y0;
		while (true) {
			if (contains(x, y)) {
				apply(x, y, argb);
			}
			if (x == x1 && y == y1) {
				break;
			}
			int twice = 2 * err;
			if (twice >= dy) {
				err += dy;
				x += sx;
			}
			if (twice <= dx) {
				err += dx;
				y += sy;
			}
		}
		this.history.commit();
	}

	public void drawRectangle(int x0, int y0, int x1, int y1, int argb, boolean filled) {
		int left = Math.min(x0, x1);
		int right = Math.max(x0, x1);
		int top = Math.min(y0, y1);
		int bottom = Math.max(y0, y1);
		this.history.begin();
		for (int y = top; y <= bottom; y++) {
			for (int x = left; x <= right; x++) {
				if (!contains(x, y)) {
					continue;
				}
				boolean edge = x == left || x == right || y == top || y == bottom;
				if (filled || edge) {
					apply(x, y, argb);
				}
			}
		}
		this.history.commit();
	}

	/** Replace every cell. Used when loading a texture; the previous state stays undoable. */
	public void replaceAll(int[] source) {
		this.history.begin();
		for (int i = 0; i < this.pixels.length; i++) {
			int value = i < source.length ? source[i] : 0;
			if (this.pixels[i] != value) {
				this.history.record(i, this.pixels[i]);
				this.pixels[i] = value;
			}
		}
		this.history.commit();
	}

	/** Blank the canvas without touching history depth. */
	public void reset() {
		Arrays.fill(this.pixels, 0);
		this.history.clear();
	}

	public int[] copyPixels() {
		return Arrays.copyOf(this.pixels, this.pixels.length);
	}

	/**
	 * Cheap FNV-1a fingerprint of the pixel contents, used to tell whether an editing session holds work
	 * that was never saved. The dimensions are folded in so a resize always changes the value.
	 */
	public long contentHash() {
		long hash = 0xCBF43995437L ^ (this.width * 31L + this.height);
		for (int pixel : this.pixels) {
			hash = (hash ^ (pixel & 0xFFL)) * 0x100000001B3L;
			hash = (hash ^ ((pixel >> 8) & 0xFFL)) * 0x100000001B3L;
			hash = (hash ^ ((pixel >> 16) & 0xFFL)) * 0x100000001B3L;
			hash = (hash ^ ((pixel >> 24) & 0xFFL)) * 0x100000001B3L;
		}
		return hash;
	}

	public void clear() {
		this.history.begin();
		for (int i = 0; i < this.pixels.length; i++) {
			if (this.pixels[i] != 0) {
				this.history.record(i, this.pixels[i]);
				this.pixels[i] = 0;
			}
		}
		this.history.commit();
	}

	public boolean isBlank() {
		for (int pixel : this.pixels) {
			if (pixel != 0) {
				return false;
			}
		}
		return true;
	}

	public boolean contains(int x, int y) {
		return x >= 0 && y >= 0 && x < this.width && y < this.height;
	}

	private int index(int x, int y) {
		return y * this.width + x;
	}

	/**
	 * Bounded, cell-level undo/redo log.
	 *
	 * <p>Each step stores (cell index, previous value) pairs, so memory scales with the number of
	 * pixels actually touched instead of with the canvas size times the history depth.
	 */
	public static final class History {
		/** Generous for texture work: about 64 strokes or fills before the oldest step drops out. */
		private static final int LIMIT = 64;

		private record Change(int index, int before) {
		}

		private final PixelCanvas canvas;
		private final Deque<List<Change>> undoSteps = new ArrayDeque<>();
		private final Deque<List<Change>> redoSteps = new ArrayDeque<>();
		private List<Change> pending;

		History(PixelCanvas canvas) {
			this.canvas = canvas;
		}

		boolean inTransaction() {
			return this.pending != null;
		}

		public void begin() {
			if (this.pending == null) {
				this.pending = new ArrayList<>();
			}
		}

		void record(int index, int before) {
			if (this.pending != null) {
				this.pending.add(new Change(index, before));
			}
		}

		public void commit() {
			if (this.pending == null) {
				return;
			}
			if (!this.pending.isEmpty()) {
				this.undoSteps.addLast(this.pending);
				this.redoSteps.clear();
				while (this.undoSteps.size() > LIMIT) {
					this.undoSteps.removeFirst();
				}
			}
			this.pending = null;
		}

		/** Abort an in-progress stroke, restoring whatever it had already touched. */
		public void abort() {
			if (this.pending != null) {
				for (int i = this.pending.size() - 1; i >= 0; i--) {
					Change change = this.pending.get(i);
					this.canvas.pixels[change.index()] = change.before();
				}
				this.pending = null;
			}
		}

		public boolean canUndo() {
			return !this.undoSteps.isEmpty();
		}

		public boolean canRedo() {
			return !this.redoSteps.isEmpty();
		}

		public int depth() {
			return this.undoSteps.size();
		}

		public int redoDepth() {
			return this.redoSteps.size();
		}

		public boolean undo() {
			List<Change> step = this.undoSteps.pollLast();
			if (step == null) {
				return false;
			}
			List<Change> inverse = new ArrayList<>(step.size());
			for (int i = step.size() - 1; i >= 0; i--) {
				Change change = step.get(i);
				inverse.add(new Change(change.index(), this.canvas.pixels[change.index()]));
				this.canvas.pixels[change.index()] = change.before();
			}
			this.redoSteps.addLast(inverse);
			return true;
		}

		public boolean redo() {
			List<Change> step = this.redoSteps.pollLast();
			if (step == null) {
				return false;
			}
			List<Change> inverse = new ArrayList<>(step.size());
			for (int i = step.size() - 1; i >= 0; i--) {
				Change change = step.get(i);
				inverse.add(new Change(change.index(), this.canvas.pixels[change.index()]));
				this.canvas.pixels[change.index()] = change.before();
			}
			this.undoSteps.addLast(inverse);
			return true;
		}

		public void clear() {
			this.undoSteps.clear();
			this.redoSteps.clear();
			this.pending = null;
		}
	}
}
