package principal;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * The view the engine talks to: drawing orders as the engine phrases them.
 * <p>
 * Turns bar positions into bars, flags and markers by reading the shared
 * {@link State}, which is where every fact about what is on screen lives, and
 * hands the resulting primitives to the {@link Renderer} it creates and owns.
 * The palette of the bars, the mapping from a bar state -- and, when the array
 * is read as a heap, from the bar's tree level and its place in the subtree
 * being evaluated -- to its color, the precedence between the markers and the
 * margins that bound the array are decided here; no pixel arithmetic.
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
    /** Gray of the root's level: nearly black, so the top of the tree reads first. */
    private static final double LEVEL_GRAY_ROOT = 0.08;
    /** Gray added per tree level: every level is lighter than the one above it. */
    private static final double LEVEL_GRAY_STEP = 0.12;
    /** Lightest gray the ramp reaches, however deep the tree goes. */
    private static final double LEVEL_GRAY_LIGHTEST = 0.92;
    /** Muted green pushed into a bar of the evaluated group, as far as the room
     * left in its level allows: enough to read green at the middle of the ramp. */
    private static final double GROUP_PUSH = 0.18;
    /** Luminance weights (Rec. 601): green holds 0.587 and red plus blue 0.413,
     * so red and blue pay back one over this for every point green gains. */
    private static final double GREEN_SHARE = (0.299 + 0.114) / 0.587;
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
        renderer.drawBar(index, state.values()[index], colorFor(index, barState));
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

    /**
     * The one place where a bar becomes a color. A mark wins: a bar marked
     * settled, pivot or candidate keeps its color even when the array is read as
     * a heap, so the sorted tail leaves the tree visibly and the sinking node
     * keeps its own. An unmarked bar takes the gray of its tree level when the
     * array is read as a heap -- in the muted green of the group when it belongs
     * to the node being evaluated -- and the color of its position otherwise.
     */
    private Color colorFor(int index, State.BarState barState) {
        if (state.heapLevels() && !state.marks().isMarked(index)) {
            double shade = shadeOf(index);
            return inEvaluatedGroup(index) ? groupColor(shade) : Color.gray(shade);
        }
        return switch (barState) {
            case ACTIVE -> activeColor;
            case PARKED -> parkedColor;
            case SETTLED -> barColor;
            case PIVOT -> PIVOT_COLOR;
            case CANDIDATE -> CANDIDATE_COLOR;
        };
    }

    /** @return the luminance of the tree level the given position sits on */
    private double shadeOf(int index) {
        double shade = LEVEL_GRAY_ROOT + LEVEL_GRAY_STEP * SortAlgorithm.Heap.level(index);
        return Math.min(LEVEL_GRAY_LIGHTEST, shade);
    }

    /**
     * Whether the position belongs to the node being evaluated: the node itself or
     * one of its two children. In a heap run the engine reports the window the
     * node heads, and that window starts at the node, so the group needs no mark
     * of its own. A position that fell out of the heap carries a mark, so it has a
     * mark of its own and never reaches this test.
     */
    private boolean inEvaluatedGroup(int index) {
        int node = state.marks().windowStart();
        return index == node || SortAlgorithm.Heap.isChild(node, index);
    }

    /**
     * The muted green of a bar in the evaluated group: the very luminance of the
     * gray of its level, gained in green and paid back by red and blue, so the
     * level still reads. The gain shrinks to the room left before a channel
     * clamps, so both ends of the ramp fade to gray instead of faking a level
     * they are not on.
     * <p>
     * It lives in the same family as the working colors, so the comparison tint
     * does not erase it: the tint is the pure, saturated green of the same patch.
     * </p>
     */
    private static Color groupColor(double shade) {
        double gain = Math.min(GROUP_PUSH, Math.min(1 - shade, shade * GREEN_SHARE));
        double paid = gain / GREEN_SHARE;
        return new Color(shade - paid, shade + gain, shade - paid, 1);
    }

    /** @return the color darkened by the given factor in [0, 1] */
    private static Color darken(Color color, double factor) {
        double scale = 1 - factor;
        return new Color(color.getRed() * scale, color.getGreen() * scale, color.getBlue() * scale,
                color.getOpacity());
    }
}
