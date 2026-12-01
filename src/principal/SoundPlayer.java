package principal;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayDeque;

/**
 * {@link Sound} implementation based on the Java Sound API.
 * <p>
 * One daemon thread owns the output line: it negotiates the format, opens the
 * device once and then writes until the player closes. Between tones, it writes
 * silence, so the line is never left dry: a line that runs out of data restarts
 * with a click, which is exactly what a new tone would then sound like.
 * </p>
 * <p>
 * At most four tones wait for that thread. When it falls behind, new requests
 * are dropped instead of played late, so the sound stays with the animation.
 * </p>
 */
public class SoundPlayer implements Sound {

    /** Preferred audio formats, tried in order until one is supported. */
    private static final AudioFormat[] FORMATS = {
            new AudioFormat(44100f, 16, 1, true, false),
            new AudioFormat(22050f, 16, 1, true, false),
            new AudioFormat(8000f, 8, 1, true, false)
    };
    private static final int TONE_DURATION_MS = 75;
    private static final int MIN_FREQUENCY_HZ = 200;
    private static final int MAX_FREQUENCY_HZ = 800;
    /** Sample amplitude for 8-bit audio, kept well below 127 so the feedback stays quiet. */
    private static final int TONE_VOLUME = 60;
    /** Sample amplitude for 16-bit audio, scaled to match the 8-bit loudness. */
    private static final int TONE_VOLUME_16_BIT = 6000;
    /** Maximum tones waiting for the audio thread; extra requests are dropped. */
    private static final int MAX_PENDING_TONES = 4;

    /** Frequencies waiting for the audio thread, oldest first; guarded by itself. */
    private final ArrayDeque<Integer> pending = new ArrayDeque<>();
    /** The open output line, or {@code null} while it is not open yet. */
    private volatile SourceDataLine line;
    /** One tone of samples, rewritten by every tone; owned by the audio thread. */
    private byte[] buffer;
    /** Set when the player closes, or when the system has no audio: ends the audio thread. */
    private volatile boolean closed;

    /** Starts the audio thread, which opens the line on its first step. */
    public SoundPlayer() {
        Thread worker = new Thread(this::playLoop, "sound-player");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public void playTone(double pitch) {
        double clamped = Math.max(0, Math.min(1, pitch));
        int frequency = MIN_FREQUENCY_HZ + (int) ((MAX_FREQUENCY_HZ - MIN_FREQUENCY_HZ) * clamped);
        synchronized (pending) {
            if (closed || pending.size() >= MAX_PENDING_TONES) {
                return;
            }
            pending.add(frequency);
        }
    }

    @Override
    public void shutdown() {
        closed = true;
        SourceDataLine open = line;
        if (open != null) {
            open.stop();
            open.close();
        }
    }

    /**
     * Opens the line and then writes for the rest of the player's life: the next
     * queued tone, or silence when none is waiting. Runs on the audio thread.
     */
    private void playLoop() {
        SourceDataLine open = openLine();
        if (open == null) {
            return;
        }
        byte[] silence = new byte[buffer.length];
        try {
            while (!closed) {
                Integer frequency = poll();
                if (frequency == null) {
                    open.write(silence, 0, silence.length);
                    continue;
                }
                synthesize(open, frequency);
                open.write(buffer, 0, buffer.length);
            }
        } catch (IllegalStateException e) {
            // The line was closed under the loop: the player is shutting down
        }
    }

    /** @return the oldest queued frequency, or {@code null} when none is waiting */
    private Integer poll() {
        synchronized (pending) {
            return pending.poll();
        }
    }

    /**
     * Opens the first supported output line, once and on the audio thread.
     *
     * @return the open line, or {@code null} when this system has no usable audio
     */
    private SourceDataLine openLine() {
        for (AudioFormat candidate : FORMATS) {
            try {
                DataLine.Info info = new DataLine.Info(SourceDataLine.class, candidate);
                if (!AudioSystem.isLineSupported(info)) {
                    continue;
                }
                int toneBytes = sampleCount(candidate) * candidate.getFrameSize();
                SourceDataLine opened = (SourceDataLine) AudioSystem.getLine(info);
                opened.open(candidate, toneBytes * 2);
                opened.start();
                buffer = new byte[toneBytes];
                line = opened;
                return opened;
            } catch (LineUnavailableException e) {
                // Try the next format if the current one is unavailable
            }
        }
        closed = true;
        System.err.println(
                "Audio not available: no supported audio output format was found for this system.");
        return null;
    }

    /** @return how many samples one tone of the given format takes */
    private static int sampleCount(AudioFormat format) {
        return Math.max(1, (int) Math.ceil(TONE_DURATION_MS * format.getSampleRate() / 1000.0));
    }

    /**
     * Rewrites the tone buffer with a sine wave and a fade-in/fade-out envelope,
     * so the tone does not click at its ends. Runs on the audio thread.
     *
     * @param line      the open line, which fixes the sample format
     * @param frequency tone frequency in Hz
     */
    private void synthesize(SourceDataLine line, int frequency) {
        AudioFormat format = line.getFormat();
        int sampleCount = buffer.length / format.getFrameSize();
        int fadeLength = Math.min(sampleCount / 7, 20);
        boolean eightBit = format.getSampleSizeInBits() == 8;
        double samplesPerCycle = format.getSampleRate() / frequency;

        for (int i = 0; i < sampleCount; i++) {
            double angle = i / samplesPerCycle * 2.0 * Math.PI;

            double envelope;
            if (i < fadeLength) {
                envelope = (double) i / fadeLength;                 // fade in
            } else if (i > sampleCount - fadeLength) {
                envelope = (double) (sampleCount - i) / fadeLength;  // fade out
            } else {
                envelope = 1.0;
            }

            if (eightBit) {
                buffer[i] = (byte) (Math.sin(angle) * TONE_VOLUME * envelope);
            } else {
                short sample = (short) (Math.sin(angle) * TONE_VOLUME_16_BIT * envelope);
                buffer[i * 2] = (byte) (sample & 0xFF);
                buffer[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
            }
        }
    }
}
