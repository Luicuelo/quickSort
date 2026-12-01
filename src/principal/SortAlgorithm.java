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
        int pivotIndex = high;
        int pivotValue = values[pivotIndex];
        engine.onPivot(pivotIndex);

        int i = low;        // left pointer
        int j = high - 1;   // right pointer (excluding the pivot)

        // Partition: elements <= pivot to the left, elements > pivot to the right
        while (i <= j) {
            // Advance the left pointer while elements belong on the left side
            while (i <= j) {
                engine.onCompare(i, pivotIndex);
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
                engine.onCompare(j, pivotIndex);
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
        if (i != pivotIndex && values[i] > pivotValue) {
            swap(i, pivotIndex);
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
 * The heap is the array read as a binary tree: the children of {@code k} are
 * {@code 2k+1} and {@code 2k+2}, so a sift-down is a cascade of swaps along a
 * root-to-leaf path.
 * </p>
 * <p>
 * Time complexity: O(n log n), worst case included. Space complexity: O(1).
 * Unstable.
 * </p>
 */
class HeapSortAlgorithm extends SortAlgorithm {

    @Override
    void sort() {
        int n = values.length;
        if (n > 1) {
            engine.onRange(0, n - 1);
            // Bottom-up build: every subtree below the root is already a heap
            for (int root = n / 2 - 1; root >= 0; root--) {
                siftDown(root, n - 1);
            }
            for (int end = n - 1; end >= 1; end--) {
                engine.onRange(0, end);
                swap(0, end);
                // The maximum sits at its final index, outside the heap now
                engine.onSettled(end);
                siftDown(0, end - 1);
            }
        }
        if (n > 0) {
            // The last swap placed the second smallest, which leaves index 0 final
            engine.onSettled(0);
        }
    }

    /**
     * Sinks the value at {@code root} until the subtree it heads is a heap again,
     * restricted to the range {@code [0, bound]}.
     * <p>
     * Each step reports the node with its children as the active window and parks
     * the node as the swap candidate, so the sinking value keeps its own colour
     * while the children take the working green.
     * </p>
     */
    private void siftDown(int root, int bound) {
        while (true) {
            int left = 2 * root + 1;
            if (left > bound) {
                return; // the root is a leaf: already a heap
            }
            int right = Math.min(left + 1, bound);
            engine.onRange(root, right);
            engine.onCandidate(root);
            int largest = left;
            if (left + 1 <= bound) {
                engine.onCompare(left + 1, left);
                if (values[left + 1] > values[left]) {
                    largest = left + 1;
                }
            }
            engine.onCompare(largest, root);
            if (values[largest] <= values[root]) {
                return; // the root dominates both children
            }
            swap(root, largest);
            root = largest;
        }
    }

    @Override
    public String toString() {
        return "HeapSort";
    }
}