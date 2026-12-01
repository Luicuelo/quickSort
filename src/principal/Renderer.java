package principal;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritablePixelFormat;
import javafx.scene.paint.Color;

import java.nio.ByteBuffer;

/**
 * Off-screen pixel surface for the bar grid: geometry and primitives only.
 * <p>
 * Knows nothing about bars, states or the engine. A caller names a column of
 * cells, the height of the bar it wants there and a color; this class owns the
 * cell size, the margins, the baseline row and the buffer where everything is
 * composed before {@link #present()} blits it onto the canvas. Deciding what
 * goes on screen is {@link EngineRenderer}'s job.
 * </p>
 */
class Renderer {

    /** Minimum allowed cell size in pixels: the smallest one that holds the frame. */
    static final int MIN_PIXEL_SIZE = 6;

    /** Pixel layout of the buffers handed to the writer. */
    private static final WritablePixelFormat<ByteBuffer> PIXEL_FORMAT =
            PixelFormat.getByteBgraInstance();

    private final GraphicsContext gc;
    private final int width;
    private final int height;
    /** Size of each cell in pixels. */
    private final int pixelSize;
    private final int cellWidth;
    private final int cellHeight;
    /** The row every bar stands on, where the markers are stamped. */
    private final int baselineRow;
    private final Color backgroundColor;
    /** Color of the baseline row, under the bars and their markers. */
    private final Color baselineColor;
    /** Frame of every painted region, which outlines the bars. */
    private final Color borderColor;
    /** The whole surface in BGRA, written by every primitive and blitted by {@link #present()}. */
    private final byte[] pixelBuffer;
    /** Whether the surface changed since the last blit; only {@link #present()} clears it. */
    private boolean dirty;

    /**
     * Creates a new drawing surface.
     *
     * @param gc              the graphics context to draw on (must not be null)
     * @param width           canvas width in pixels (must be positive)
     * @param height          canvas height in pixels (must be positive)
     * @param pixelSize       size of each cell in pixels (at least {@link #MIN_PIXEL_SIZE})
     * @param backgroundColor color of the surface between and behind the cells
     * @param baselineColor   color of the baseline row every bar stands on
     * @param borderColor     color of the one-pixel frame around every region
     * @throws IllegalArgumentException if gc is null or dimensions are invalid
     */
    Renderer(GraphicsContext gc, int width, int height, int pixelSize, Color backgroundColor,
            Color baselineColor, Color borderColor) {
        if (gc == null) {
            throw new IllegalArgumentException("GraphicsContext cannot be null");
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Width and height must be positive");
        }
        if (pixelSize < MIN_PIXEL_SIZE) {
            throw new IllegalArgumentException("Cell size must be at least " + MIN_PIXEL_SIZE + " pixels");
        }

        this.gc = gc;
        this.width = width;
        this.height = height;
        this.pixelSize = pixelSize;
        this.cellWidth = width / pixelSize;
        this.cellHeight = height / pixelSize;
        this.baselineRow = cellHeight - 1;
        this.backgroundColor = backgroundColor;
        this.baselineColor = baselineColor;
        this.borderColor = borderColor;

        this.pixelBuffer = new byte[width * height * 4];
    }

    /** @return how many cell columns the surface is wide */
    int columns() {
        return cellWidth;
    }

    /** @return how many cell rows the surface is tall */
    int rows() {
        return cellHeight;
    }

    /** Fills the whole surface with the background color and shows it. */
    void clear() {
        fillRectangle(0, 0, width, height, backgroundColor);
        present();
    }

    /**
     * Blits the whole surface buffer onto the canvas, unless nothing was painted
     * since the last blit: the engine presents on every tick and most of them
     * change no pixel.
     */
    void present() {
        if (!dirty) {
            return;
        }
        dirty = false;
        gc.getPixelWriter().setPixels(0, 0, width, height, PIXEL_FORMAT, pixelBuffer, 0,
                width * 4);
    }

    /**
     * Draws the baseline band under the bars: a border frame with the surface
     * color inside, one cell tall and one cell wider than the array, so the
     * markers of the last bar stay inside the frame. The count comes from the
     * engine's bar capacity, so the band always fits; everything below it stays
     * background.
     */
    void drawBaseline(int barCount) {
        int bandWidth = (barCount + 1) * pixelSize;
        int top = baselineRow * pixelSize;
        fillRectangle(0, top, bandWidth, pixelSize, borderColor);
        fillRectangle(1, top + 1, bandWidth - 2, pixelSize - 2, baselineColor);
    }

    /**
     * Makes a column show a bar of the given value and color: the column and the
     * marker it may carry are replaced, so nothing of what was there survives.
     * Values are bounded by {@link EngineRenderer#maxBarValue()}, so the bar
     * always fits the surface; a value of 0 paints nothing.
     */
    void drawBar(int index, int value, Color color) {
        eraseMarker(index);
        clearColumn(index);
        if (value <= 0) {
            return;
        }

        int left = index * pixelSize;
        int top = (baselineRow - value) * pixelSize;
        int height = value * pixelSize;
        // The outermost ring stays transparent, then the frame, then the color
        fillRectangle(left + 1, top + 1, pixelSize - 2, height - 2, borderColor);
        fillRectangle(left + 2, top + 2, pixelSize - 4, height - 4, color);
    }

    /**
     * Erases whatever marker sits under the bar being painted: a bar that is
     * painted is not taking part in a comparison, so its marker is stale.
     * Painting a bar is therefore all it takes to clear the cell.
     */
    private void eraseMarker(int index) {
        drawTriangleMarker(index, baselineColor);
    }

    /**
     * Stamps a small upward-pointing triangle in the baseline cell of a column,
     * one pixel below the frame line so the frame is never touched. Out-of-range
     * columns are ignored, so callers need not check.
     */
    void drawTriangleMarker(int index, Color color) {
        if (index < 0 || index >= cellWidth) {
            return;
        }

        dirty = true;
        byte red = getRed(color);
        byte green = getGreen(color);
        byte blue = getBlue(color);
        int screenX = index * pixelSize + pixelSize / 2;
        int screenY = baselineRow * pixelSize;

        int halfWidth = 0;
        int rows = pixelSize / 2 - 1;
        for (int row = 2; row <= rows + 1; row++) {
            halfWidth++;
            for (int col = -halfWidth; col <= halfWidth; col++) {
                setPixel(screenX + col, screenY + row, red, green, blue);
            }
        }
    }

    /** Clears a bar column, preserving the baseline row. */
    private void clearColumn(int index) {
        fillRectangle(index * pixelSize, 0, pixelSize, baselineRow * pixelSize, backgroundColor);
    }

    /** @return the red channel of {@code color}, as the byte the buffer takes */
    private static byte getRed(Color color) {
        return (byte) (color.getRed() * 255);
    }

    /** @return the green channel of {@code color}, as the byte the buffer takes */
    private static byte getGreen(Color color) {
        return (byte) (color.getGreen() * 255);
    }

    /** @return the blue channel of {@code color}, as the byte the buffer takes */
    private static byte getBlue(Color color) {
        return (byte) (color.getBlue() * 255);
    }

    /** Writes one opaque pixel of the surface buffer, at surface coordinates. */
    private void setPixel(int x, int y, byte red, byte green, byte blue) {
        int pos = (y * width + x) * 4;
        pixelBuffer[pos] = blue;
        pixelBuffer[pos + 1] = green;
        pixelBuffer[pos + 2] = red;
        pixelBuffer[pos + 3] = (byte) 255;
    }

    /** Fills a screen rectangle of the buffer with one opaque color. */
    private void fillRectangle(int screenX, int screenY, int screenWidth, int screenHeight,
            Color color) {
        dirty = true;
        byte red = getRed(color);
        byte green = getGreen(color);
        byte blue = getBlue(color);
        for (int y = screenY; y < screenY + screenHeight; y++) {
            for (int x = screenX; x < screenX + screenWidth; x++) {
                setPixel(x, y, red, green, blue);
            }
        }
    }
}
