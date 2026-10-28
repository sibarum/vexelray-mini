package dev.vexelray.vexelraymini.bench;

import java.util.Arrays;
import java.util.Locale;

/**
 * One measured run of an animation: when each of its frames began, and what that says about whether this machine
 * should animate at all.
 *
 * <p>Judged against 60 Hz, not the display's own rate, which the application cannot read: a frame every
 * {@link #FRAME_NANOS}, and a gap of more than {@link #DROP_GAP} of those between two frames counts the frames that
 * should have been drawn in it as dropped. Animations stay on when the run held at least {@link #MIN_FPS} and dropped
 * no more than {@link #MAX_DROPPED} of its frames.
 *
 * @param frames how many frames began inside the run
 * @param fps frames per second, first start to last
 * @param medianGapNanos the middle gap between one frame's start and the next
 * @param p95GapNanos the gap 95 in 100 are no longer than
 * @param dropped frames 60 Hz would have drawn in the long gaps
 * @param verdict what the run says to do
 */
public record FrameRun(int frames, double fps, long medianGapNanos, long p95GapNanos, int dropped, Verdict verdict) {

    /** A frame at 60 Hz. */
    public static final long FRAME_NANOS = 1_000_000_000L / 60;

    /** A gap longer than this many 60 Hz frames has dropped some. */
    public static final double DROP_GAP = 1.5;

    /** The slowest run that keeps animations on: a 60 Hz display, give or take a few frames of jitter. */
    public static final double MIN_FPS = 57;

    /** The largest share of a run's frames that may be dropped with animations kept on. */
    public static final double MAX_DROPPED = 0.05;

    /** Fewer frames than this is not a run, whatever drew them: motion was off, or the window never opened. */
    public static final int MIN_FRAMES = 10;

    /** What a run says to do. */
    public enum Verdict {
        /** Smooth enough: keep animations. */
        MOTION_ON("motion-on"),
        /** Too slow or too uneven: turn animations off. */
        MOTION_OFF("motion-off"),
        /** Too few frames to say. */
        UNMEASURED("unmeasured");

        private final String word;

        Verdict(String word) {
            this.word = word;
        }

        /** The verdict as the benchmark line writes it. */
        public String word() {
            return word;
        }
    }

    /** Judge the frames that began at {@code starts}, in {@link System#nanoTime()}, ascending. */
    public static FrameRun of(long[] starts) {
        int n = starts.length;
        if (n < MIN_FRAMES) {
            return new FrameRun(n, 0, 0, 0, 0, Verdict.UNMEASURED);
        }
        long[] gaps = new long[n - 1];
        int dropped = 0;
        for (int i = 1; i < n; i++) {
            long gap = starts[i] - starts[i - 1];
            gaps[i - 1] = gap;
            if (gap > DROP_GAP * FRAME_NANOS) {
                dropped += (int) Math.round((double) gap / FRAME_NANOS) - 1;
            }
        }
        double fps = (n - 1) * 1e9 / (starts[n - 1] - starts[0]);
        Arrays.sort(gaps);
        long median = gaps[gaps.length / 2];
        long p95 = gaps[Math.min(gaps.length - 1, (int) Math.ceil(gaps.length * 0.95) - 1)];
        boolean smooth = fps >= MIN_FPS && dropped <= MAX_DROPPED * (n + dropped);
        return new FrameRun(n, fps, median, p95, dropped, smooth ? Verdict.MOTION_ON : Verdict.MOTION_OFF);
    }

    /**
     * The animation among {@code starts}: the longest run of frames with no gap over {@code breakNanos} between them,
     * less its first {@code skip} frames, and no more than {@code spanNanos} of it from there. Ascending in, ascending
     * out, and empty when there is nothing left.
     */
    public static long[] burst(long[] starts, long breakNanos, int skip, long spanNanos) {
        int best = 0;
        int bestEnd = 0;
        long bestSpan = -1;
        for (int i = 0, from = 0; i <= starts.length; i++) {
            if (i == starts.length || (i > from && starts[i] - starts[i - 1] > breakNanos)) {
                if (i > from && starts[i - 1] - starts[from] > bestSpan) {
                    bestSpan = starts[i - 1] - starts[from];
                    best = from;
                    bestEnd = i;
                }
                from = i;
            }
        }
        int first = Math.min(best + skip, bestEnd);
        int last = first;
        while (last < bestEnd && starts[last] - starts[first] <= spanNanos) {
            last++;
        }
        return Arrays.copyOfRange(starts, first, last);
    }

    /** The one line the benchmark prints, for an installer to parse: {@code benchmark: frames=168 fps=59.8 ...}. */
    public String line() {
        return String.format(Locale.ROOT, "benchmark: frames=%d fps=%.1f median=%.1fms p95=%.1fms dropped=%d verdict=%s",
                frames, fps, medianGapNanos / 1e6, p95GapNanos / 1e6, dropped, verdict.word());
    }
}
