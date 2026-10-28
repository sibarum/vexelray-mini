package dev.vexelray.vexelraymini.bench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameRunTest {

    private static final long F = FrameRun.FRAME_NANOS;

    /** {@code count} frames {@code gap} apart, from an arbitrary clock reading. */
    private static long[] steady(int count, long gap) {
        long[] starts = new long[count];
        for (int i = 0; i < count; i++) {
            starts[i] = 5_000_000_000L + i * gap;
        }
        return starts;
    }

    @Test
    void sixtyHertzKeepsMotion() {
        FrameRun run = FrameRun.of(steady(168, F));
        assertEquals(FrameRun.Verdict.MOTION_ON, run.verdict());
        assertEquals(60, run.fps(), 0.1);
        assertEquals(0, run.dropped());
    }

    @Test
    void fasterDisplaysKeepMotion() {
        assertEquals(FrameRun.Verdict.MOTION_ON, FrameRun.of(steady(400, 1_000_000_000L / 144)).verdict());
    }

    @Test
    void fifteenFramesASecondTurnsMotionOff() {
        FrameRun run = FrameRun.of(steady(42, 4 * F));
        assertEquals(FrameRun.Verdict.MOTION_OFF, run.verdict());
        assertEquals(15, run.fps(), 0.1);
        assertEquals(41 * 3, run.dropped());
    }

    @Test
    void hitchesCountTheFramesTheyMissed() {
        long[] starts = steady(120, F);
        // Every tenth frame takes three frames' time: two dropped each, the average still near 50 fps.
        long shift = 0;
        for (int i = 0; i < starts.length; i++) {
            if (i > 0 && i % 10 == 0) {
                shift += 2 * F;
            }
            starts[i] += shift;
        }
        FrameRun run = FrameRun.of(starts);
        assertEquals(22, run.dropped());
        assertEquals(FrameRun.Verdict.MOTION_OFF, run.verdict());
        assertEquals(3 * F, run.p95GapNanos(), F / 10);
        assertEquals(F, run.medianGapNanos(), F / 10);
    }

    @Test
    void aFewHitchesAreTolerated() {
        long[] starts = steady(168, F);
        for (int i = 100; i < starts.length; i++) {
            starts[i] += 2 * F;   // one gap of three frames: two dropped of 170, and 59 fps
        }
        FrameRun run = FrameRun.of(starts);
        assertEquals(2, run.dropped());
        assertEquals(FrameRun.Verdict.MOTION_ON, run.verdict());
    }

    @Test
    void tooFewFramesIsUnmeasured() {
        assertEquals(FrameRun.Verdict.UNMEASURED, FrameRun.of(steady(3, F)).verdict());
        assertEquals(FrameRun.Verdict.UNMEASURED, FrameRun.of(new long[0]).verdict());
    }

    @Test
    void theBurstIsTheLongestRunLessItsWarmUp() {
        long[] hover = steady(5, F);
        long[] intro = steady(200, F);
        long[] all = new long[hover.length + intro.length + 1];
        System.arraycopy(hover, 0, all, 0, hover.length);
        for (int i = 0; i < intro.length; i++) {
            all[hover.length + i] = intro[i] + 1_000_000_000L;
        }
        all[all.length - 1] = all[all.length - 2] + 2_000_000_000L;   // an idle refresh long after
        long[] burst = FrameRun.burst(all, 250_000_000L, 3, 2_800_000_000L);
        assertEquals(intro[3] + 1_000_000_000L, burst[0]);
        assertEquals(169, burst.length);   // 2.8 s of the 3.3 s after the skip, at 60 Hz
    }

    @Test
    void theBurstIsCutAtItsSpan() {
        long[] burst = FrameRun.burst(steady(300, F), 250_000_000L, 0, 1_000_000_000L);
        assertEquals(61, burst.length);
    }

    @Test
    void noFramesNoBurst() {
        assertEquals(0, FrameRun.burst(new long[0], 250_000_000L, 3, 2_800_000_000L).length);
        assertEquals(0, FrameRun.burst(steady(2, F), 250_000_000L, 3, 2_800_000_000L).length);
    }

    @Test
    void theLineSaysItAll() {
        String line = FrameRun.of(steady(168, F)).line();
        assertTrue(line.startsWith("benchmark: frames=168 fps=60.0 "), line);
        assertTrue(line.endsWith(" dropped=0 verdict=motion-on"), line);
    }
}
