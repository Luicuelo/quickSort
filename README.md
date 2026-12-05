# QuickSort Visualization

A JavaFX application that visualizes sorting algorithms in real-time with interactive graphical elements and audio feedback.

## Features

- **Interactive Visualization**: Watch sorting algorithms in action with colorful bar representations
- **Algorithm Selection**: Choose between six sorting algorithms: QuickSort, BubbleSort, SelectionSort, InsertionSort, MergeSort and HeapSort
- **Step-by-Step Execution**: Control the sorting process with step-by-step visualization
- **Real-time Animation**: Smooth animations for swap operations and pivot highlighting
- **Audio Feedback**: Hear tones during swap operations that correspond to the distance between elements
- **Multiple Control Options**:
  - Restart: Generate a new random array and restart the sorting
  - Iterate: Run the sorting continuously
  - Stop: Pause the ongoing animation
  - Step: Execute one operation at a time
- **Configurable Canvas Size**: Set custom width and height via command line arguments

## Getting Started

### Prerequisites

- JDK 17 or higher
- JavaFX SDK 17 or higher (it has not shipped with the JDK since Java 11)

`$PATH_TO_FX` below stands for the SDK's `lib` directory. On Windows, for
example, `"C:\path\to\javafx-sdk\lib"`.

Audio needs no extra module: it uses Java Sound (`javax.sound.sampled`), part of
the JDK.

### Installation

1. Clone the repository:
   ```bash
   git clone https://github.com/Luicuelo/quickSort.git
   ```

2. Navigate to the project directory:
   ```bash
   cd quickSort
   ```

3. Compile the project:
   ```bash
   javac --module-path $PATH_TO_FX --add-modules javafx.controls -d out src/principal/*.java
   ```

4. Run the application:
   ```bash
   java --module-path $PATH_TO_FX --add-modules javafx.controls -cp out principal.QuickSort
   ```

### Command Line Arguments

You can customize the canvas size by providing width and height parameters:

```bash
java --module-path $PATH_TO_FX --add-modules javafx.controls -cp out principal.QuickSort --width=1000 --height=700
```

Default size is 800x600 pixels.

## How It Works

The application visualizes sorting algorithms using the following visual elements:

- **Colored Bars**: Each bar represents an element in the array with its height proportional to the value
- **Black Frames**: Each bar is outlined with a black frame for better visibility
- **Pivot Highlighting**: The pivot element flashes during partitioning (QuickSort only)
- **Swap Animation**: Elements being swapped blink before changing positions
- **Audio Feedback**: During swap operations, a tone is played:
  - **Low frequency (bass)**: For elements that are close to each other
  - **High frequency**: For elements that are far apart

### Controls

- **Algorithm Selection**: Dropdown menu to choose among the six algorithms
- **Restart**: Generates a new random array and restarts the visualization with the selected algorithm
- **Iterate**: Runs the sorting algorithm continuously until completion
- **Stop**: Pauses the ongoing sorting animation
- **Step**: Executes a single step of the algorithm

## Algorithm Implementation

The project implements multiple sorting algorithms:

### QuickSort
- Last element as pivot selection
- Two-pointer partitioning scheme
- Proper recursion on subarrays
- Average time complexity of O(n log n)

### BubbleSort
- Simple comparison-based algorithm
- Repeatedly steps through the list, compares adjacent elements and swaps them if they are in the wrong order
- Time complexity of O(n²)

### SelectionSort
- Selects the minimum of the unsorted suffix and swaps it into place
- Time complexity of O(n²)

### InsertionSort
- Grows a sorted prefix by inserting each new element where it belongs
- Time complexity of O(n²), O(n) on a nearly sorted array

### MergeSort
- Splits the array in halves, sorts them and merges the two sorted runs
- Time complexity of O(n log n); O(n) extra space; stable

### HeapSort
- Reads the array as a binary heap, builds it bottom-up and extracts the maximum repeatedly
- Time complexity of O(n log n); O(1) extra space; unstable

## Code Structure

```
src/principal/
├── QuickSort.java       # JavaFX application: window, canvas, controls, animation timer
├── Engine.java          # Replay: queues the reported actions and owns the playback modes
├── SortRenderer.java    # Drawing contract the engine reports to
├── EngineRenderer.java  # The view: turns bar positions into bars, flags and markers
├── Renderer.java        # Off-screen pixel surface: geometry and primitives only
├── State.java           # Values, marks and run policies: what is on screen
├── SortAlgorithm.java   # Base of the sorts, their run state, the six algorithms and Heap
├── Clock.java           # Ticks since the start, and periods measured in ticks
├── Sound.java           # Audio contract, plus a silent implementation
└── SoundPlayer.java     # Sound on the Java Sound API
```

### Key Classes

#### QuickSort.java
- Main JavaFX application class
- Handles UI components and user interactions
- Manages the animation timer
- Offers every algorithm registered in `SortAlgorithm.all()` and starts the runs

#### Engine.java
- Owns the queue of sorting actions and the playback modes (iterate / step / stop)
- Reports drawing orders to `SortRenderer`, so it never touches JavaFX types
- Requests the audio feedback on swaps

#### SortAlgorithm.java
- Base of the sorting strategies: one instance carries one run
- Holds the six algorithms and the nested `Heap` geometry
- Reports every comparison, swap and settled position to the engine

#### State.java
- What is on screen: the values, the bar marks and the policies that decide how a bar is painted
- Shared by the engine, the algorithms and the renderer

#### Renderer.java
- Off-screen pixel surface: bars, frames and baseline
- Draws into a single buffer and uploads it on `present()`

## Audio Implementation

The audio feature generates tones based on the distance between swapped elements:

- **Nearby elements** (distance small): Low frequency tones (bass)
- **Distant elements** (distance large): High frequency tones
- Audio is generated using Java's Sound API with sine wave generation
- Sounds are played in separate threads to avoid blocking the UI

## Contributing

Contributions are welcome! Feel free to submit issues or pull requests for:

- Bug fixes
- Performance improvements
- New visualization features
- UI enhancements
- Additional audio effects

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## Acknowledgments

- Built with JavaFX for rich client applications
- Uses Java Sound API for audio generation
- Inspired by algorithm visualization techniques for educational purposes