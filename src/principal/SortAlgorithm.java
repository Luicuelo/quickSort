package principal;

import java.util.List;

/**
 * Base of every sorting algorithm: each subclass is a strategy the
 * {@link Engine} replays.
 * <p>
 * A subclass carries exactly one run: {@link #sort(int[], Engine)} fixes the
 * array and the engine as instance state, and the whole sort then manipulates
 * only them and reports every operation to the engine. No dependency on
 * JavaFX or on static state, so a subclass can be unit tested against a bare
 * engine. Adding a new algorithm only requires a new subclass here and
 * registering it in {@link #all()}.
 * </p>
 */
abstract class SortAlgorithm {

    /** The array being sorted: set when a run starts, used through it. */
    int[] values;
    /** The engine every operation is reported to: same lifetime as the array. */
    Engine engine;

    /**
     * Sorts {@code values} in place in ascending order, reporting every
     * operation to {@code engine} as it happens. The pair is fixed as the
     * state of the run, so the recursion only ever carries the indices it
     * actually varies.
     *
     * @param values the array to sort
     * @param engine receiver of the reported operations
     */
    final void sort(int[] values, Engine engine) {
        this.values = values;
        this.engine = engine;
        sort();
    }

    /** Sorts the array of the current run, working on the stored engine. */
    abstract void sort();

    /**
     * Whether comparisons should tint the compared bars. Algorithms whose
     * comparisons are fast and local (adjacent swaps, merging heads) read
     * better with baseline markers only; the default is to tint.
     */
    boolean tintsComparisons() {
        return true;
    }

    /**
     * Whether the array is read as a binary heap, so the look of a bar follows
     * its tree level instead of the subarray being worked on. Only the
     * algorithm whose structure is the heap itself declares it; the default
     * keeps the flat positional look.
     */
    boolean readsAsHeap() {
        return false;
    }

    /**
     * Swaps the elements at {@code i} and {@code j} and reports the operation.
     * Shared primitive so every subclass reports swaps consistently.
     */
    void swap(int i, int j) {
        int temp = values[i];
        values[i] = values[j];
        values[j] = temp;
        engine.onSwap(i, j);
    }

    /**
     * @return one instance of every available algorithm, in display order
     */
    static List<SortAlgorithm> all() {
        return List.of(
                new QuickSortAlgorithm(),
                new BubbleSortAlgorithm(),
                new SelectionSortAlgorithm(),
                new InsertionSortAlgorithm(),
                new MergeSortAlgorithm(),
                new HeapSortAlgorithm());
    }

    /**
     * The array read as a binary heap: the geometry of the tree, with no values,
     * no marks and no colors.
     * <p>
     * The position {@code k} holds a node whose children are {@code 2k+1} and
     * {@code 2k+2}, so level {@code d} covers the positions
     * {@code [2^d - 1, 2^(d+1) - 2]}. The mapping only depends on the position,
     * so it survives while the heap shrinks: a heap is always a prefix of the
     * array.
     * </p>
     * <p>
     * The initial size fixes the levels and the end fixes where the tree stops
     * at this moment of the run, so an instance is the heap of one run. The
     * renderer knows nothing of a run's progress, so it uses the static
     * arithmetic, which asks about a position alone.
     * </p>
     */
    static final class Heap {

        /** The position of the root, which heads the tree and holds its maximum. */
        static final int ROOT = 0;

        /**
         * Number of positions the heap covers when the run starts. Extraction
         * shrinks the heap but not this number, so the name says which of the
         * two sizes it is.
         */
        private final int initialSize;

        /** Last position that still belongs to the heap, inclusive. */
        private int end;

        /** @param initialSize number of positions the heap covers when the run starts */
        Heap(int initialSize) {
            this.initialSize = initialSize;
            this.end = initialSize - 1;
        }

        /**
         * Takes the last position out of the heap, once the value it held has left
         * for its final place. One call per extracted maximum.
         * <p>
         * The root never leaves: n positions hold n - 1 maxima to extract, and the
         * one left at the root is the minimum of the run.
         * </p>
         */
        void shrink() {
            assert end > 0 : "the root stays in the heap";
            end--;
        }

        /**
         * @param node parent position
         * @return the position of its first child, or -1 when it fell out of the
         *         heap
         */
        int leftChild(int node) {
            int child = 2 * node + 1;
            return child <= end ? child : -1;
        }

        /**
         * @param node parent position
         * @return the position of its second child, or -1 when it fell out of the
         *         heap
         */
        int rightChild(int node) {
            int child = 2 * node + 2;
            return child <= end ? child : -1;
        }

        /**
         * Whether a position hangs from a node as one of its two children: pure
         * arithmetic of the tree, with no heap behind it.
         * <p>
         * It ignores the boundary of the run, because a static method of a nested
         * type cannot see {@link #end}. The caller has to cross that boundary
         * himself: the algorithm compares against its own heap, and the renderer --
         * which knows nothing of a run's progress -- leans on the marks instead,
         * since every position is settled before the {@link #shrink()} that drops
         * it. Outside the boundary there is therefore nothing unmarked left to
         * paint, and the group test never has to ask where the tree stops.
         * </p>
         *
         * @param node parent position
         * @param index position to test
         * @return whether the position is one of its two children
         */
        static boolean isChild(int node, int index) {
            return index == 2 * node + 1 || index == 2 * node + 2;
        }

        /**
         * @param node position
         * @return the level it sits on, 0 for the root
         */
        static int level(int node) {
            return 31 - Integer.numberOfLeadingZeros(node + 1);
        }

        /**
         * @return the last position that heads a subtree, of the heap as built:
         *         it answers for the build pass, before any extraction
         */
        int lastInternal() {
            return initialSize / 2 - 1;
        }
    }
}

/**
 * QuickSort with the last element as pivot and a two-pointer (Hoare-style)
 * partitioning scheme.
 * <p>
 * Time complexity: O(n log n) average, O(n²) worst case.
 * Space complexity: O(log n) for the recursion stack.
 * </p>
 */
class QuickSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        quickSort(0, values.length - 1);
    }

    private void quickSort(int low, int high) {
        if (high < low) {
            return;
        }
        if (high == low) {
            // A lone element between two partitions is final in its position
            engine.onSettled(high);
            return;
        }

        engine.onRange(low, high);
        int pivotValue = values[high];
        engine.onPivot(high);

        int i = low;        // left pointer
        int j = high - 1;   // right pointer (excluding the pivot)

        // Partition: elements <= pivot to the left, elements > pivot to the right
        while (i <= j) {
            // Advance the left pointer while elements belong on the left side
            while (i <= j) {
                engine.onCompare(i, high);
                if (values[i] > pivotValue) {
                    // Parked: it stays flagged while the right pointer searches
                    // for the counterpart it will be exchanged with
                    engine.onCandidate(i);
                    break;
                }
                i++;
            }
            // Move the right pointer back while elements belong on the right side
            while (i <= j) {
                engine.onCompare(j, high);
                if (values[j] <= pivotValue) {
                    break;
                }
                j--;
            }
            // Both pointers stopped on misplaced elements: exchange them
            if (i < j) {
                swap(i, j);
                i++;
                j--;
            }
        }

        // Place the pivot between the two partitions (only if necessary)
        if (i != high && values[i] > pivotValue) {
            swap(i, high);
        }
        // Smaller elements to its left, greater to its right: it is home
        engine.onSettled(i);

        quickSort(low, i - 1);
        quickSort(i + 1, high);
    }

    @Override
    public String toString() {
        return "QuickSort";
    }
}

/**
 * BubbleSort with early exit: repeatedly compares adjacent elements and swaps
 * them if they are in the wrong order; stops as soon as a full pass makes no
 * swaps.
 * <p>
 * Time complexity: O(n²), O(n) on an already sorted array.
 * Space complexity: O(1).
 * </p>
 */
class BubbleSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        // After each pass, the element at position i is in its final place
        for (int i = values.length - 1; i > 0; i--) {
            boolean swapped = false;
            engine.onRange(0, i);
            for (int j = 0; j < i; j++) {
                engine.onCompare(j, j + 1);
                if (values[j] > values[j + 1]) {
                    swap(j, j + 1);
                    swapped = true;
                }
            }
            // No swaps in a full pass means the whole active range is ordered
            if (!swapped) {
                for (int k = 0; k <= i; k++) {
                    engine.onSettled(k);
                }
                return;
            }
            // The pass bubbled the greatest remaining element into position i
            engine.onSettled(i);
        }
        if (values.length > 0) {
            // Position 1 was the last one placed, which leaves position 0 final
            engine.onSettled(0);
        }
    }

    @Override
    boolean tintsComparisons() {
        return false; // fast adjacent comparisons: markers only, less visual noise
    }

    @Override
    public String toString() {
        return "BubbleSort";
    }
}

/**
 * SelectionSort: repeatedly selects the minimum of the unsorted suffix and
 * swaps it into its final position at the front.
 * <p>
 * Time complexity: O(n²).
 * Space complexity: O(1).
 * </p>
 */
class SelectionSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        // One by one, move the boundary of the unsorted suffix
        for (int i = 0; i < values.length - 1; i++) {
            int minIndex = i;
            engine.onRange(i, values.length - 1);
            // Nothing has been tested yet, so the slot itself is the minimum
            engine.onCandidate(i);
            for (int j = i + 1; j < values.length; j++) {
                engine.onCompare(j, minIndex);
                if (values[j] < values[minIndex]) {
                    // The best so far improves: the flag hops to the new minimum
                    engine.onCandidate(j);
                    minIndex = j;
                }
            }
            if (minIndex != i) {
                swap(i, minIndex);
            }
            // The smallest of the suffix is now at i and will not move again
            engine.onSettled(i);
        }
        if (values.length > 0) {
            // The suffix has one element left when the loop ends: it is final
            engine.onSettled(values.length - 1);
        }
    }

    @Override
    public String toString() {
        return "SelectionSort";
    }
}

/**
 * InsertionSort: grows a sorted prefix one element at a time, bubbling each
 * new element down to its place with adjacent swaps.
 * <p>
 * Time complexity: O(n²), O(n) on an already sorted array.
 * Space complexity: O(1).
 * </p>
 */
class InsertionSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        // The first element is considered sorted; start from the second
        for (int i = 1; i < values.length; i++) {
            engine.onRange(0, i);
            int j = i;
            while (j > 0) {
                engine.onCompare(j, j - 1);
                if (values[j] >= values[j - 1]) {
                    break;
                }
                swap(j, j - 1);
                j--;
            }
        }
    }

    @Override
    boolean tintsComparisons() {
        return false; // fast adjacent comparisons: markers only, less visual noise
    }

    @Override
    public String toString() {
        return "InsertionSort";
    }
}

/**
 * MergeSort: recursively splits the array in halves, sorts them and merges
 * the sorted halves through a temporary buffer.
 * <p>
 * The merge rewrites a range without swaps, so it is reported as a range
 * refresh with a snapshot of the array state after the merge.
 * </p>
 * <p>
 * Time complexity: O(n log n).
 * Space complexity: O(n).
 * </p>
 */
class MergeSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        mergeSort(0, values.length - 1);
    }

    private void mergeSort(int low, int high) {
        if (low >= high) {
            return;
        }
        engine.onRange(low, high);

        // Base case: two elements are sorted with a single comparison
        if (high - low == 1) {
            engine.onCompare(low, high);
            if (values[low] > values[high]) {
                swap(low, high);
            }
            return;
        }

        int mid = low + (high - low) / 2;
        mergeSort(low, mid);
        mergeSort(mid + 1, high);
        merge(low, mid, high);
    }

    private void merge(int low, int mid, int high) {
        // The recursion left the active range narrowed to its last leaf: the
        // merge works on both halves again, so the whole range is active
        engine.onRange(low, high);
        int[] temp = new int[high - low + 1];
        int i = low;
        int j = mid + 1;
        int k = 0;

        while (i <= mid && j <= high) {
            engine.onCompare(i, j);
            if (values[i] <= values[j]) {
                temp[k++] = values[i++];
            } else {
                temp[k++] = values[j++];
            }
        }
        while (i <= mid) {
            temp[k++] = values[i++];
        }
        while (j <= high) {
            temp[k++] = values[j++];
        }

        System.arraycopy(temp, 0, values, low, temp.length);
        engine.onRangeRefresh(low, high, values);
    }

    @Override
    boolean tintsComparisons() {
        return false; // merging heads advance quickly: markers only
    }

    @Override
    public String toString() {
        return "MergeSort";
    }
}

/**
 * HeapSort: turns the array into a max-heap in place, then repeatedly swaps the
 * root -- the largest element of the heap -- into the slot before the sorted
 * tail and restores the heap property over the shortened range.
 * <p>
 * The heap is the array read as a binary tree (see {@link Heap}), so a sift-down
 * is a cascade of swaps along a root-to-leaf path and the build runs one level
 * at a time, from the level above the leaves up to the root.
 * </p>
 * <p>
 * Time complexity: O(n log n), worst case included. Space complexity: O(1).
 * Unstable.
 * </p>
 */
class HeapSortAlgorithm extends SortAlgorithm {

    /** The heap of the current run: the array read as a tree. */
    private Heap heap;

    @Override
    void sort() {
        int size = values.length;
        if (size > 1) {
            heap = new Heap(size);
            engine.onRange(Heap.ROOT, size - 1);
            // Bottom-up build: a node's children always sit further right, so
            // walking back from the last parent leaves every subtree a heap
            for (int node = heap.lastInternal(); node >= Heap.ROOT; node--) {
                siftDown(node);
            }
            for (int last = size - 1; last >= 1; last--) {

                engine.onRange(Heap.ROOT, last);
                swap(Heap.ROOT, last);
                engine.onCandidate(Heap.ROOT);
                // The maximum sits at its final position, outside the heap now
                engine.onSettled(last);
                heap.shrink();
                siftDown(Heap.ROOT);
            }
        }
        if (size > 0) {
            // The last swap placed the second smallest, which leaves the root final
            engine.onSettled(Heap.ROOT);
        }
    }

    /**
     * Sinks the value at {@code node} until the subtree it heads is a heap again,
     * inside the heap of the run.
     * <p>
     * Children are asked for by node and come back as {@code -1} once they have
     * fallen out of the heap, so this loop never compares a position against the
     * end: the deepest node of the shrinking heap is simply a leaf, and a parent
     * with a single child simply gets no second one.
     * </p>
     * <p>
     * Each step reports the window the node heads, and that window starts at the
     * node itself: the screen paints the node and its two children as the group
     * being evaluated. Nothing is parked here, because nothing is known yet: the
     * value has not been found out of place, and the exchange, if it comes, will
     * report itself.
     * </p>
     *
     * The heap is the one of the run, so it already knows how far it reaches.
     *
     * @param node position of the value that has to sink
     */
    private void siftDown(int node) {
        while (true) {
            int left = heap.leftChild(node);
            if (left < 0) {
                return; // no child inside the heap: the node is a leaf of it
            }
            int right = heap.rightChild(node);
            engine.onRange(node, right < 0 ? left : right);
            int largest = left;
            if (right >= 0) {
                engine.onCompare(right, left);
                if (values[right] > values[left]) {
                    largest = right;
                }
            }
            engine.onCompare(largest, node);
            if (values[largest] <= values[node]) {
                return; // the node dominates both children
            }
            swap(node, largest);
            node = largest;
        }
    }

    @Override
    boolean readsAsHeap() {
        return true; // here the array and the tree are the same thing
    }

    @Override
    public String toString() {
        return "HeapSort";
    }
}