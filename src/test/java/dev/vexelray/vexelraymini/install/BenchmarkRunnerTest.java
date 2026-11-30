package dev.vexelray.vexelraymini.install;

import dev.vexelray.vexelraymini.bench.FrameRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Each way a benchmark child can end, from {@link StubBenchmark}, and what the runner makes of it. */
class BenchmarkRunnerTest {

    /** Long enough for a JVM to start on a loaded build machine; a hang is cut off at {@link #HANG}. */
    private static final Duration ENOUGH = Duration.ofSeconds(30);
    private static final Duration HANG = Duration.ofSeconds(6);

    private static BenchmarkResult run(Duration timeout, String... mode) {
        return new BenchmarkRunner(StubBenchmark.command(mode), timeout).run();
    }

    @Test
    void aGoodLineIsTheVerdict() {
        BenchmarkResult r = run(ENOUGH, "off");
        assertEquals(FrameRun.Verdict.MOTION_OFF, r.verdict(), r.reason());
        assertTrue(r.hasVerdict());
        assertEquals(StubBenchmark.OFF, r.line());

        assertEquals(FrameRun.Verdict.MOTION_ON, run(ENOUGH, "on").verdict());
    }

    @Test
    void aCrashIsNoVerdict() {
        BenchmarkResult r = run(ENOUGH, "crash");
        assertFalse(r.hasVerdict());
        assertTrue(r.reason().contains("exited with code 1"), r.reason());
        assertTrue(r.reason().contains("Vulkan: no device"), "stderr's last lines go to the log: " + r.reason());
    }

    @Test
    void aCrashAfterTheLineIsNoVerdict() {
        BenchmarkResult r = run(ENOUGH, "abort");
        assertFalse(r.hasVerdict(), "a line followed by a crash is not trusted");
        assertTrue(r.reason().contains("code 134"), r.reason());
        assertEquals(StubBenchmark.OFF, r.line());
    }

    @Test
    void silenceIsNoVerdict() {
        BenchmarkResult r = run(ENOUGH, "silent");
        assertFalse(r.hasVerdict());
        assertTrue(r.reason().contains("without a benchmark line"), r.reason());
        assertNull(r.line());
    }

    @Test
    void garbageIsNoVerdict() {
        BenchmarkResult r = run(ENOUGH, "garbage");
        assertFalse(r.hasVerdict());
        assertTrue(r.line().startsWith("benchmark:"), r.reason());
    }

    @Test
    void anUnmeasuredRunIsNoVerdict() {
        assertFalse(run(ENOUGH, "unmeasured").hasVerdict());
    }

    @Test
    void aHangIsCutOffAndItsWholeTreeKilled(@TempDir Path dir) throws Exception {
        Path pidFile = dir.resolve("grandchild.pid");
        long started = System.nanoTime();
        BenchmarkResult r = assertTimeoutPreemptively(HANG.plusSeconds(20), () -> run(HANG, "hang", pidFile.toString()));
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertFalse(r.hasVerdict());
        assertTrue(r.reason().contains("within 6 s"), r.reason());
        assertTrue(took < HANG.toMillis() + 10_000, "returned " + took + " ms in, not stuck on the child's output");

        assertTrue(Files.exists(pidFile), "the stub's grandchild started");
        long pid = Long.parseLong(Files.readString(pidFile).strip());
        ProcessHandle.of(pid).ifPresent(h -> h.onExit().orTimeout(5, TimeUnit.SECONDS).join());
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false), "the grandchild was killed too");
    }

    @Test
    void aLineAndThenAHangIsNoVerdict() {
        BenchmarkResult r = assertTimeoutPreemptively(HANG.plusSeconds(20), () -> run(HANG, "hang-after-line"));
        assertFalse(r.hasVerdict());
        assertTrue(r.reason().contains("did not quit"), r.reason());
    }

    @Test
    void aMissingExecutableIsNoVerdict(@TempDir Path dir) {
        BenchmarkResult r = new BenchmarkRunner(List.of(dir.resolve("no-such-benchmark.exe").toString()), ENOUGH)
                .run();
        assertFalse(r.hasVerdict());
        assertTrue(r.reason().startsWith("could not start"), r.reason());
    }

    @Test
    void theLineFrameRunPrintsParses() {
        long[] starts = new long[120];
        for (int i = 0; i < starts.length; i++) {
            starts[i] = i * FrameRun.FRAME_NANOS * 2;      // 30 fps
        }
        FrameRun run = FrameRun.of(starts);
        BenchmarkResult r = BenchmarkRunner.parse(run.line());
        assertEquals(FrameRun.Verdict.MOTION_OFF, r.verdict(), r.reason());
    }

    @Test
    void aLineMissingAFieldOrWithAnUnknownVerdictIsNoVerdict() {
        assertFalse(BenchmarkRunner.parse("benchmark: verdict=motion-off").hasVerdict());
        assertFalse(BenchmarkRunner.parse(StubBenchmark.ON.replace("motion-on", "motion-maybe")).hasVerdict());
        assertFalse(BenchmarkRunner.parse(StubBenchmark.ON.replace("frames=165", "frames=lots")).hasVerdict());
        assertFalse(BenchmarkRunner.parse("hello").hasVerdict());
    }
}
