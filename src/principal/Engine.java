package principal;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;

/**
 * Animation engine: owns the queue of sorting actions, the playback modes
 * (iterate / step / stop) and the audio feedback.
 * <p>
 * Plain Java: it draws through {@link SortRenderer} and sounds through
 * {@link Sound}. It is also the receiver of the operations the running algorithm
 * reports: each report only builds and queues one {@link Action}; the clock fed
 * by {@link Clock.FrameTimer} decides when each moment fires.
 * </p>
 * <p>
 * Each operation kind has its own {@code Action} subclass, which names its
 * durations: an initial moment at tick 0, {@code middleRepetitions} middle
 * moments every {@code middleTicks} ticks, and a final one once the last of them
 * has been held for {@code holdTicks}. Phases never overlap and only one action
 * plays at a time, so one shared counter times them all.
 * </p>
 * <p>
 * Key invariant: the values of {@link State} change only during playback, never
 * while enqueuing, so every visible effect runs from {@link Action#start()} and
 * {@link Action#tick()} and the screen follows the algorithm's step order.
 * </p>
 */
public class Engine {

    /**
     * The run of one operation: an initial moment at tick 0, {@code middle}
     * repeated {@code middleRepetitions} times every {@code middleTicks} ticks,
     * and a final one once the screen has held the last beat for
     * {@code holdTicks}. A run lasts
     * {@code middleTicks * middleRepetitions + holdTicks} ticks.
     * <p>
     * {@code middleRepetitions} is the declared duration and does not change
     * during a run; {@code repetition} is the 0-based index of the beat being
     * taken, which is what a middle moment needs to know which bar it shows. The
     * shared {@code period} counter times both delayed moments: the tick that ends
     * a beat reopens it for the next beat, or for the hold after the last one.
     * </p>
     * <p>
     * A subclass names its durations to this constructor, keeps the target it was
     * built with, and overrides the moments it has. The short constructor is for
     * kinds with no middle moment.
     * </p>
     */
    abstract class Action<T> {

        /** Ticks one middle beat waits for the next. */
        private final long middleTicks;
        /** Beats declared for the run: the total {@code repetition} counts up to. */
        private final int middleRepetitions;
        /** Ticks the last middle beat is held before the run closes. */
        private final long holdTicks;

        /** The indices, window or snapshot this operation works on. */
        protected final T target;
        /** 0-based index of the beat being taken right now. */
        protected int repetition;

        Action(long middleTicks, int middleRepetitions, long holdTicks, T target) {
            this.middleTicks = middleTicks;
            this.middleRepetitions = middleRepetitions;
            this.holdTicks = holdTicks;
            this.target = target;
        }

        /** Opens a run with no middle moment: {@code holdTicks} of screen, then close. */
        Action(long holdTicks, T target) {
            this(0, 0, holdTicks, target);
        }

        /** Opens the run: fires the initial moment and starts its first period. */
        void start() {
            initial();
            repetition = 0;
            // With no beats declared, the run is nothing but its hold.
            period.start(middleRepetitions == 0 ? holdTicks : middleTicks);
        }

        /** Moment at tick 0: what the operation declares on screen. */
        void initial() {
        }

        /** Moment that fires once per {@code middleTicks} ticks, a fixed number of times. */
        void middle() {
        }

        /** Moment that closes the run, once the hold has elapsed. */
        void finish() {
        }

        /** @return {@code true} when the final moment has run and the action is over */
        boolean tick() {
            if (!period.trigger()) {
                return false;             // this tick nothing was due
            }
            if (repetition < middleRepetitions) {
                middle();                 // one of the declared beats
                repetition++;
                // The last beat reopens the counter for the hold on the same tick
                // it lands, so the hold begins exactly where the beat ended.
                period.start(repetition == middleRepetitions ? holdTicks : middleTicks);
                return false;
            }
            finish();                     // what ran out was the hold
            return true;
        }
    }

    /** Indices touched by a swap, a comparison or a range. */
    private record Pair(int i, int j) {
    }

    /** A rewritten range and the array state right after the rewrite. */
    private record Refresh(int start, int end, int[] snapshot) {
    }

    private final SortRenderer sortRenderer;
    private final Sound sound;
    /** Tells the actions' time; reset per run so a restart drops every period. */
    private final Clock clock = new Clock();
    /**
     * The engine's one counter, shared by every action: only one action plays at a
     * time and its phases follow one another, so a single period is ever open and
     * each action declares its length when it opens it.
     */
    private final Clock.Counter period = clock.newCounter();
    /** Actions reported and not played yet, in report order. */
    private final Queue<Action<?>> queue = new ArrayDeque<>();

    /** The action currently on screen, or {@code null} when none is playing. */
    private Action<?> currentAction;

    /** The values on screen, the marks on the bars and the run policies;
     * mutated only during playback. */
    private final State state;
    private boolean running = false;
    /** Auto-stop request: pause as soon as the action on screen closes. */
    private boolean autoStop = false;

    public Engine(SortRenderer sortRenderer, Sound sound, State state) {
        this.sortRenderer = Objects.requireNonNull(sortRenderer, "sortRenderer cannot be null");
        this.sound = Objects.requireNonNull(sound, "sound cannot be null");
        this.state = Objects.requireNonNull(state, "state cannot be null");
    }

    /**
     * Discards any pending animation and prepares a fresh run for the given
     * array. The engine keeps its own copy; the caller's array is not retained.
     *
     * @param tintComparisons whether comparisons tint the compared bars or
     *                        only show baseline markers
     * @param heapLevels      whether the array is read as a heap, so the look of
     *                        an unmarked bar follows its tree level
     */
    public void prepare(int[] values, boolean tintComparisons, boolean heapLevels) {
        queue.clear();
        currentAction = null;
        clock.reset();
        running = false;
        autoStop = false;
        state.begin(values, tintComparisons, heapLevels);
        sortRenderer.clear();
        sortRenderer.drawBars();
        sortRenderer.present();
    }

    /**
     * Pulls the next queued action, opens its run and hands it the screen.
     *
     * @return the action now playing, or {@code null} when nothing is pending
     */
    private Action<?> pullAndStart() {
        Action<?> next = queue.poll();
        if (next == null) {
            return null;
        }
        next.start();
        return next;
    }

    // ---- Reported operations: the running algorithm calls these; only an action is queued ----

    /**
     * Reports that the elements at indices {@code i} and {@code j} were swapped.
     */
    void onSwap(int i, int j) {
        queue.add(new SwapAction(new Pair(i, j)));
    }

    /**
     * Reports a comparison between the elements at indices {@code i} and {@code j}.
     */
    void onCompare(int i, int j) {
        queue.add(new CompareAction(new Pair(i, j)));
    }

    /**
     * Reports that the element at {@code index} is acting as pivot.
     */
    void onPivot(int index) {
        queue.add(new PivotAction(index));
    }

    /**
     * Reports that the bar at {@code index} is parked as the swap candidate: it is
     * known to need an exchange and waits for its counterpart. The mark persists
     * until the bar is swapped, surviving the operations reported in between.
     * <p>
     * There is only one candidate at a time: reporting a new one releases whichever
     * bar held the mark.
     * </p>
     *
     * @param index the parked bar
     */
    void onCandidate(int index) {
        queue.add(new CandidateAction(index));
    }

    /**
     * Reports that the element at {@code index} is in its final position: the
     * algorithm will never move it again, so it can be shown as settled.
     * <p>
     * Only algorithms with that invariant report it: InsertionSort keeps its sorted
     * prefix open, and MergeSort rewrites every merged block at the level above.
     * </p>
     *
     * @param index the position that is now final
     */
    void onSettled(int index) {
        queue.add(new SettledAction(index));
    }

    /**
     * Reports the subarray {@code [low, high]} the algorithm is about to work
     * on. Elements outside this range are inactive (already placed or not yet
     * reached) and may be shown dimmed.
     */
    void onRange(int low, int high) {
        queue.add(new RangeAction(new Pair(low, high)));
    }

    /**
     * Reports that the range {@code [start, end]} was rewritten without swaps
     * (for example, the merge step of MergeSort).
     *
     * @param start    first index of the rewritten range
     * @param end      last index of the rewritten range (inclusive)
     * @param snapshot the full array state right after the rewrite; it is copied
     *                 here because the algorithm keeps mutating its array
     *                 afterwards
     */
    void onRangeRefresh(int start, int end, int[] snapshot) {
        // Defensive copy: the algorithm keeps mutating its array afterwards
        queue.add(new RefreshAction(new Refresh(start, end, snapshot.clone())));
    }

    // ---- Playback modes ----

    /** Activates continuous playback until {@link #stopIteration()}. */
    public void iterate() {
        running = true;
        autoStop = false;
    }

    /** Pauses continuous playback; the queue is preserved. */
    public void stopIteration() {
        running = false;
        autoStop = false;
    }

    /**
     * Plays one action and pauses by itself: playback runs with its normal
     * animation, and {@link #tick()} stops it as soon as the action on screen
     * closes. When nothing is playing the next queued action is taken instead.
     */
    public void step() {
        running = true;
        autoStop = true;
    }

    /**
     * Advances the animation by one tick when a playback mode is active, driven
     * by the application's loop through {@link Clock.FrameTimer}. While paused the
     * clock does not advance either, so a pause freezes the actions mid-animation.
     */
    public void tick() {
        if (!running) return;

        clock.tick();
        if (currentAction == null) currentAction = pullAndStart();
        if (currentAction == null) {
            // Nothing on screen and nothing queued: there is nothing left to play
            running = false;
            return;
        }

        boolean actionFinished = currentAction.tick();
        if (actionFinished) {
            currentAction = null;
            if (autoStop) {
                autoStop = false;
                running = false;
            }
            // Nothing queued behind it: the run is over
            if (queue.isEmpty()) finishRun();
        }
        sortRenderer.present();
    }

    // ---- The kinds of action: one class each, with its target and its moments ----

    /** Exchanges two bars: a dim pair first, the exchange, then the semantic colors. */
    private final class SwapAction extends Action<Pair> {

        /** Working intensity while the pair is still being weighed. */
        private static final double DIM_INTENSITY = 0.45;
        /** Working intensity while the exchange itself is being shown. */
        private static final double SWAP_INTENSITY = 1;

        /** The exchange lands on tick 6 and holds 6 more ticks before settling back. */
        SwapAction(Pair swap) {
            super(6, 1, 6, swap);
        }

        /** Paints the pair dim, so the swap reads as a decision still being weighed. */
        @Override
        void initial() {
            sortRenderer.drawWorkingBar(target.i(), DIM_INTENSITY);
            sortRenderer.drawWorkingBar(target.j(), DIM_INTENSITY);
        }

        /** The exchange lands and the pair lights up fully. */
        @Override
        void middle() {
            int i = target.i();
            int j = target.j();
            int temp = state.values()[i];
            state.values()[i] = state.values()[j];
            state.values()[j] = temp;
            // The marks are bars too: they travel with their value, a
            // consumed candidate excepted; the distance sets the tone
            state.marks().swap(i, j);
            sound.playTone(normalizedPitch(Math.abs(j - i)));
            sortRenderer.drawWorkingBar(i, SWAP_INTENSITY);
            sortRenderer.drawWorkingBar(j, SWAP_INTENSITY);
        }

        /** Restores the semantic appearance (pivot / candidate / settled / range). */
        @Override
        void finish() {
            sortRenderer.drawBar(target.i());
            sortRenderer.drawBar(target.j());
        }
    }

    /**
     * Shows a comparison: the markers under the two bars and, when the run policy
     * asks for it, their tint. The pivot keeps its highlight and a waiting
     * candidate its flag. The closing repaint of the two bars erases the markers,
     * because painting a bar clears the marker under it.
     */
    private final class CompareAction extends Action<Pair> {

        /** Working intensity while an element is only being compared. */
        private static final double COMPARE_INTENSITY = 0.45;

        /** No middle moment: the markers hold for 6 ticks. */
        CompareAction(Pair comparison) {
            super(6, comparison);
        }

        @Override
        void initial() {
            int first = target.i();
            int second = target.j();
            // The tint comes first: painting a bar clears the marker under it
            if (state.tintComparisons()) {
                if (!state.marks().isMarked(first)) {
                    sortRenderer.drawWorkingBar(first, COMPARE_INTENSITY);
                }
                if (!state.marks().isMarked(second)) {
                    sortRenderer.drawWorkingBar(second, COMPARE_INTENSITY);
                }
            }
            sortRenderer.drawComparisonMarkers(first, second);
        }

        /** Leaves the two bars in their semantic color, which clears their markers. */
        @Override
        void finish() {
            sortRenderer.drawBar(target.i());
            sortRenderer.drawBar(target.j());
        }
    }

    /** Highlights the element the current partition is being decided against. */
    private final class PivotAction extends Action<Integer> {

        /** Flashes three times, once per tick. */
        PivotAction(Integer index) {
            super(1, 3, 1, index);
        }

        /** Marks the new pivot, releasing the bar that held the mark before. */
        @Override
        void initial() {
            int released = state.marks().put(target, State.BarState.PIVOT);
            if (released >= 0) {
                sortRenderer.drawBar(released);
            }
            sortRenderer.drawBar(target);
        }

        /** Flashes the pivot on alternating ticks: darker on even beats. */
        @Override
        void middle() {
            if (repetition % 2 == 0) {
                // The renderer finds the bar: only one can be the pivot
                sortRenderer.drawPivotFlash();
            } else {
                sortRenderer.drawBar(target);
            }
        }
    }

    /** Parks a bar as the swap candidate waiting for its counterpart. */
    private final class CandidateAction extends Action<Integer> {

        /** One tick: the candidate flag persists on its own afterwards. */
        CandidateAction(Integer index) {
            super(1, index);
        }

        /** The mark lives on the model, so later comparisons cannot erase it. */
        @Override
        void initial() {
            int released = state.marks().put(target, State.BarState.CANDIDATE);
            if (released >= 0) {
                sortRenderer.drawBar(released);
            }
            sortRenderer.drawBar(target);
        }
    }

    /** Declares a position final. */
    private final class SettledAction extends Action<Integer> {

        /** One tick: the settled flag persists on its own afterwards. */
        SettledAction(Integer index) {
            super(1, index);
        }

        /** A final position cannot be waiting for an exchange, nor be the element
         * being partitioned, so the mark it had gives way. */
        @Override
        void initial() {
            state.marks().put(target, State.BarState.SETTLED);
            sortRenderer.drawBar(target);
        }
    }

    /** Narrows the screen to the subarray the algorithm is about to work on. */
    private final class RangeAction extends Action<Pair> {

        /** Two ticks, so the new window is visible before it is worked on. */
        RangeAction(Pair range) {
            super(2, range);
        }

        /** Bars inside the window keep their color, bars outside are dimmed. */
        @Override
        void initial() {
            state.marks().setWindow(target.i(), target.j());
            for (int i = 0; i < state.values().length; i++) {
                sortRenderer.drawBar(i);
            }
        }
    }

    /**
     * Redraws a range that was rewritten without swaps, one bar per tick from the
     * snapshot taken after the rewrite. The only action whose run length follows
     * from its target: one beat per rewritten bar.
     */
    private final class RefreshAction extends Action<Refresh> {

        /** One beat per rewritten bar, plus one tick of hold before it closes. */
        RefreshAction(Refresh rewrite) {
            super(1, rewrite.end() - rewrite.start() + 1, 1, rewrite);
        }

        /** Brings one more bar up to the state the rewrite left it in. */
        @Override
        void middle() {
            int index = target.start() + repetition;
            state.values()[index] = target.snapshot()[index];
            // The rewrite replaced the bar's value, so no mark on it can still hold
            state.marks().release(index);
            sortRenderer.drawBar(index);
            if (target.end() - target.start() > 2) {
                sound.playTone(normalizedPitch(index - target.start()));
            }
        }
    }

    // ---- Shared state helpers ----

    /** Restores the plain array frame once the whole run has been played back. */
    private void finishRun() {
        state.clearMarks();
        // The run is over, so the array goes back to its plain colors
        sortRenderer.drawBars();
    }

    /** Maps a distance to a pitch in [0, 1]: nearby elements sound bass,
     * distant elements sound high. */
    private double normalizedPitch(int distance) {
        return distance / (double) Math.max(1, state.values().length);
    }
}
