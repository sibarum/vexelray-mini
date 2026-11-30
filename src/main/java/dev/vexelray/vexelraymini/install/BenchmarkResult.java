package dev.vexelray.vexelraymini.install;

import dev.vexelray.vexelraymini.bench.FrameRun;

/**
 * What a run of the benchmark came to, as {@link BenchmarkRunner} saw it from outside.
 *
 * @param verdict {@link FrameRun.Verdict#MOTION_ON} or {@link FrameRun.Verdict#MOTION_OFF} when the run gave one;
 *                {@link FrameRun.Verdict#UNMEASURED} for "no verdict", whatever the cause
 * @param reason  why there is no verdict, in words for the log; for a verdict, {@code "measured"}
 * @param line    the {@code benchmark:} line as printed, or null when none was read
 */
public record BenchmarkResult(FrameRun.Verdict verdict, String reason, String line) {

    /** A run that said what to do. */
    static BenchmarkResult measured(FrameRun.Verdict verdict, String line) {
        return new BenchmarkResult(verdict, "measured", line);
    }

    /** A run that gave no verdict, for {@code reason}. */
    static BenchmarkResult none(String reason, String line) {
        return new BenchmarkResult(FrameRun.Verdict.UNMEASURED, reason, line);
    }

    /** Whether the run said what to do: motion on or motion off. */
    public boolean hasVerdict() {
        return verdict != FrameRun.Verdict.UNMEASURED;
    }
}
