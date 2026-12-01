package principal;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * The view the engine talks to: drawing orders as the engine phrases them.
 * <p>
 * Turns bar positions into bars, flags and markers by reading the shared
 * {@link State}, which is where every fact about what is on screen lives, and
 * hands the resulting primitives to the {@link Renderer} it creates and owns.
 * The palette of the bars, the mapping from a bar state to its color, the
 * precedence between the markers and the margins that bound the array are
 * decided here; no pixel arithmetic.
 * </p>
 */
class EngineRenderer implements SortRenderer {

    /** Persistent highlight color of the pivot bar. */
    private static final Color PIVOT_COLOR = Color.ORANGE;
    /** Dim end of the working ladder: bars that are only being compared. */
    private static final Color WORK_DIM_COLOR = Color.DARKGREEN;
    /** Full working color: the exchange itself is happening. */
    private static final Color WORK_COLOR = Color.LIMEGREEN;
    /** Baseline arrows of a compared pair, in the family of their bars. */
    private static final Color WORK_MARKER_COLOR = Color.FORESTGREEN;
    /** Baseline arrow of the pivot, in the orange family so it matches its bar. */
    private static final Color PIVOT_MARKER_COLOR = Color.GOLD;
    /** Bar color of a swap candidate parked while its counterpart is sought. */
    private static final Color CANDIDATE_COLOR = Color.MAROON;
    /** Baseline row color: slightly stronger than the settled bars, so the
     * floor stays visible under the markers. */
    private static final Color BASELINE_COLOR = Color.LIGHTSKYBLUE;
    /** One-pixel frame that outlines the bars and the baseline. */
    private static final Color BORDER_COLOR = Color.BLACK;
    /** Darkening applied to bars parked outside the active subarray. */
    private static final double PARKED_DARKNESS = 0.55;
    /** Horizontal margin, in cells, left empty on each side of the array. */
    private static final int SIDE_MARGIN = 2;
    /** Vertical margin, in cells, kept above the tallest bar. */
    private static final int TOP_MARGIN = 10;

    /** Where the pixels go; owned here, the rest of the app never sees it. */
    private final Renderer renderer;
    /** Bars settled or otherwise in no particular state: the array color. */
    private final Color barColor;
    /** Bars in play whose place is not guaranteed yet: the array color drained. */
    private final Color activeColor;
    /** Bars parked outside the active range: the array color darkened. */
    private final Color parkedColor;
    /** What the bars show and what they are marked with; owned by the application. */
    private final State state;

    /**
     * Creates the view for one run, along with the pixel surface it owns.
     *
     * @param gc              the graphics context to draw on
     * @param width           canvas width in pixels (must be positive)
     * @param height          canvas height in pixels (must be positive)
     * @param pixelSize       size of each cell in pixels
     * @param barColor        color of the array bars, from which the settled,
     *                        active and parked shades derive
     * @param backgroundColor color of the surface between and behind the cells
     * @param state           the screen state shared with the engine
     */
    EngineRenderer(GraphicsContext gc, int width, int height, int pixelSize, Color barColor,
            Color backgroundColor, State state) {
        this.renderer = new Renderer(gc, width, height, pixelSize, backgroundColor,
                BASELINE_COLOR, BORDER_COLOR);
        this.barColor = barColor;
        this.activeColor = barColor.grayscale();
        this.parkedColor = darken(barColor, PARKED_DARKNESS);
        this.state = state;
    }

    /** @return how many bars fit on screen, excluding the side margins */
    int barCount() {
        return renderer.columns() - SIDE_MARGIN;
    }

    /** @return the maximum bar value that fits below the top margin */
    int maxBarValue() {
        return renderer.rows() - TOP_MARGIN;
    }

    @Override
    public void clear() {
        renderer.clear();
    }

    @Override
    public void drawBars() {
        int[] values = state.values();
        for (int i = 0; i < values.length; i++) {
            renderer.drawBar(i, values[i], barColor);
        }
        renderer.drawBaseline(values.length);
    }

    /**
     * Repaints a bar in the color of the state it is in, flagging a parked
     * candidate on the baseline. That flag is the candidate's only permanent sign:
     * QuickSort parks a candidate it never compares again, so no comparison marker
     * ever crosses its cell, and a bar of value 0 paints nothing to be seen. The
     * pivot needs no flag of its own because it takes part in nearly every
     * comparison, which marks its cell in the pivot's color.
     */
    @Override
    public void drawBar(int index) {
        State.BarState barState = state.marks().stateAt(index);
        renderer.drawBar(index, state.values()[index], colorFor(barState));
        if (barState == State.BarState.CANDIDATE) {
            renderer.drawTriangleMarker(index, CANDIDATE_COLOR);
        }
    }

    @Override
    public void drawPivotFlash() {
        int index = state.marks().indexOf(State.BarState.PIVOT);
        if (index < 0) {
            throw new IllegalStateException("there is no pivot to flash");
        }
        renderer.drawBar(index, state.values()[index], PIVOT_COLOR.darker());
    }

    @Override
    public void drawWorkingBar(int index, double intensity) {
        renderer.drawBar(index, state.values()[index],
                WORK_DIM_COLOR.interpolate(WORK_COLOR, intensity));
    }

    @Override
    public void drawComparisonMarkers(int first, int second) {
        int pivotCell = state.marks().indexOf(State.BarState.PIVOT);
        drawBaselineMarker(first, first == pivotCell ? PIVOT_MARKER_COLOR : WORK_MARKER_COLOR);
        drawBaselineMarker(second, second == pivotCell ? PIVOT_MARKER_COLOR : WORK_MARKER_COLOR);
    }

    @Override
    public void present() {
        renderer.present();
    }

    /** Paints one comparison marker, unless a candidate arrow owns that cell. */
    private void drawBaselineMarker(int index, Color color) {
        if (index != state.marks().indexOf(State.BarState.CANDIDATE)) {
            renderer.drawTriangleMarker(index, color);
        }
    }

    /** The one place where a bar state becomes a color. */
    private Color colorFor(State.BarState barState) {
        return switch (barState) {
            case ACTIVE -> activeColor;
            case PARKED -> parkedColor;
            case SETTLED -> barColor;
            case PIVOT -> PIVOT_COLOR;
            case CANDIDATE -> CANDIDATE_COLOR;
        };
    }

    /** @return the color darkened by the given factor in [0, 1] */
    private static Color darken(Color color, double factor) {
        double scale = 1 - factor;
        return new Color(color.getRed() * scale, color.getGreen() * scale, color.getBlue() * scale,
                color.getOpacity());
    }
}
