package principal;

import java.util.EnumMap;

/**
 * What is on screen: the values the bars show and the marks they carry, with the
 * vocabulary those marks are named in, plus the run policies that decide how a
 * position is painted.
 * <p>
 * One object, owned by the application and handed to the {@link Engine} and the
 * {@link SortRenderer}: the engine mutates it, the renderer reads what it needs
 * from it, and neither keeps a copy of either part. Policies are read from here
 * for the same reason: a flag one of them sets and the other obeys has a single
 * home.
 * </p>
 */
public final class State {

    /**
     * How a bar looks: the state it is in, never a color. Only the view turns a
     * state into pixels, so the engine stays free of the toolkit.
     */
    public enum BarState {

        /** In play: inside the subarray being worked on. */
        ACTIVE(false),
        /** Outside that subarray, still to be worked on later. */
        PARKED(false),
        /** Already in its final place: takes the plain array color again. */
        SETTLED(false),
        /** The element the partition is being decided against. */
        PIVOT(true),
        /**
         * Singled out to take the next exchange: a value parked out of place, or
         * the best found so far.
         */
        CANDIDATE(true);

        /** Whether at most one bar can be in this state at a time. */
        private final boolean unique;

        BarState(boolean unique) {
            this.unique = unique;
        }

        /** @return whether a second bar in this state displaces the first */
        boolean isUnique() {
            return unique;
        }
    }

    /** The values the bars show; replaced only when a run begins. */
    private int[] values;
    /** Which bars carry a mark (pivot, candidate, settled) and where the window is. */
    private final BarMarks marks = new BarMarks();
    /**
     * Run policy: when false, comparisons show their baseline markers only, with
     * no tint on the compared bars.
     */
    private boolean tintComparisons;
    /**
     * Whether the array is being read as a binary heap: an unmarked bar is then
     * shaded by its tree level instead of by the subarray being worked on.
     */
    private boolean heapLevels;

    /** @return the marks on the bars, mutated only by the engine */
    BarMarks marks() {
        return marks;
    }

    /** @return whether comparisons tint the compared bars */
    boolean tintComparisons() {
        return tintComparisons;
    }

    /** @return whether a position's level decides its look instead of the window */
    boolean heapLevels() {
        return heapLevels;
    }

    /** @return the values the bars show, mutated only by the engine */
    int[] values() {
        return values;
    }

    /**
     * Starts a fresh run on a copy of the given array: the caller's array is not
     * retained, and no mark from the previous run survives.
     *
     * @param values          the values the bars will show
     * @param tintComparisons whether comparisons tint the compared bars
     * @param heapLevels      whether positions are read as a heap, so their level
     *                        decides the look of an unmarked bar
     */
    void begin(int[] values, boolean tintComparisons, boolean heapLevels) {
        this.values = values.clone();
        this.tintComparisons = tintComparisons;
        this.heapLevels = heapLevels;
        marks.reset(this.values.length);
    }

    /** Drops every mark and keeps the values: the run that set them is over. */
    void clearMarks() {
        marks.reset(values.length);
    }

    /**
     * The marks on the bars: which one is the pivot, which one waits as the
     * candidate, which positions are already settled. A bar without a mark takes
     * the look its position gives it: in play inside the subarray being worked
     * on, parked outside it.
     * <p>
     * The two states that only one bar can hold displace their previous holder
     * instead of adding a second one, so the rule cannot be broken by a caller.
     * </p>
     */
    static final class BarMarks {

        /** Mark of each bar, {@code null} where the bar has none. */
        private BarState[] marks;
        /** Where the single-instance states are, so the new holder finds the old. */
        private final EnumMap<BarState, Integer> holders = new EnumMap<>(BarState.class);
        /** The subarray being worked on; bars outside it are parked. */
        private int low;
        private int high;

        /** Drops every mark and widens the subarray to the whole array. */
        void reset(int size) {
            marks = new BarState[size];
            holders.clear();
            low = 0;
            high = size - 1;
        }

        /** Sets the subarray being worked on, which decides how plain bars look. */
        void setWindow(int low, int high) {
            this.low = low;
            this.high = high;
        }

        /** @return the first position of the subarray being worked on */
        int windowStart() {
            return low;
        }

        /** @return how the given bar looks */
        BarState stateAt(int index) {
            BarState mark = marks[index];
            if (mark != null) {
                return mark;
            }
            return index >= low && index <= high ? BarState.ACTIVE : BarState.PARKED;
        }

        /** @return the bar holding the given single-instance state, or {@code -1} */
        int indexOf(BarState state) {
            return holders.getOrDefault(state, -1);
        }

        /** @return whether the bar already carries a mark of its own */
        boolean isMarked(int index) {
            return marks[index] != null;
        }

        /**
         * Marks a bar, dropping the mark it had and, for a single-instance state,
         * the mark of the bar that held it before.
         *
         * @return the bar left without a mark and due for a repaint, or {@code -1}
         *         when only the newly marked bar changed
         */
        int put(int index, BarState state) {
            // The bar's own mark goes first, so re-marking it displaces nobody; a
            // holder elsewhere is still in the map and is the one found below
            release(index);
            if (!state.isUnique()) {
                marks[index] = state;
                return -1;
            }
            int displaced = indexOf(state);
            if (displaced >= 0) {
                release(displaced);
            }
            holders.put(state, index);
            marks[index] = state;
            return displaced;
        }

        /**
         * Drops the mark of a bar, whatever it was: the bar takes again the look
         * its position gives it.
         */
        void release(int index) {
            BarState mark = marks[index];
            if (mark == null) {
                return;
            }
            marks[index] = null;
            if (mark.isUnique()) {
                holders.remove(mark);
            }
        }

        /**
         * Swaps the marks of two bars, as the exchange of their values does: the
         * pivot travels with its bar, while a parked candidate does not survive
         * the exchange that consumes it.
         */
        void swap(int i, int j) {
            BarState first = marks[i];
            BarState second = marks[j];
            release(i);
            release(j);
            if (second != null && second != BarState.CANDIDATE) {
                put(i, second);
            }
            if (first != null && first != BarState.CANDIDATE) {
                put(j, first);
            }
        }
    }
}
