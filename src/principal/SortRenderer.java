package principal;

/**
 * Drawing contract used by the {@link Engine}.
 * <p>
 * Implementations translate semantic drawing requests (bars, pivots,
 * comparison markers) into pixels. The engine never touches JavaFX types,
 * so it stays independent of the UI toolkit.
 * </p>
 * <p>
 * A command never repeats a fact the renderer could look up itself: what a bar
 * shows and how it is marked come from the shared {@link State}, and a bar the
 * state holds only one of does not even need to be named.
 * </p>
 */
public interface SortRenderer {

    /** Clears the whole drawing surface. */
    void clear();

    /**
     * Draws the complete array as plain bars, including the baseline: the plain
     * look of the array with no operation highlighted and no candidate arrow, used
     * for the first frame and for the end of a run.
     */
    void drawBars();

    /**
     * Redraws a single bar in the appearance the state it is in gives it. That
     * state says what the bar means; the colors belong to the implementation.
     *
     * @param index bar position
     */
    void drawBar(int index);

    /**
     * Paints the pivot bar in the darker variant of its highlight: the selection
     * flash alternates it with the state's normal appearance. Only one bar can be
     * the pivot, so the command names no position and cannot ask for another bar.
     */
    void drawPivotFlash();

    /**
     * Redraws a single bar taking part in the current operation, in the working
     * color. The intensity expresses how decided the operation is: dim while
     * the element is only being compared, full while it is being exchanged.
     *
     * @param index     bar position
     * @param intensity working intensity in {@code [0, 1]}
     */
    void drawWorkingBar(int index, double intensity);

    /**
     * Marks the two compared bars with a triangle on the baseline row. The cell
     * holding the pivot is marked with the pivot's own color. A cell carrying the
     * candidate arrow keeps it, and the markers last until one of the two bars is
     * painted again.
     *
     * @param first  the cell the scan is on
     * @param second the cell it was compared against
     */
    void drawComparisonMarkers(int first, int second);

    /** Paints the composed frame onto the screen. */
    void present();
}
