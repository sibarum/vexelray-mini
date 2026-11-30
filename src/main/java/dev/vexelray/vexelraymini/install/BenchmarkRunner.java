package dev.vexelray.vexelraymini.install;

import dev.vexelray.vexelraymini.bench.FrameRun;
import sibarum.probe.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs {@code --benchmark=true} as a child process and reads its verdict, for an installer.
 *
 * <p>The benchmark is always a process of its own, so nothing it does can take the installer with it. Whatever
 * becomes of it, {@link #run} returns: a crash, a non-zero exit, a hang past the timeout, no {@code benchmark:} line,
 * or a line it cannot read are each "no verdict" ({@link BenchmarkResult#hasVerdict()} false), logged with why. A
 * run that outlives the timeout is killed, with every process it started.
 *
 * <p>A verdict counts only from a run that printed its line and then quit cleanly: a line followed by a crash or a
 * hang is not trusted.
 *
 * <p>stdout is read for the line and otherwise drained; stderr is drained and its last lines kept for the log. Both on
 * daemon threads of their own, so a child that writes a lot never blocks on a full pipe.
 */
public final class BenchmarkRunner {

    private static final Log LOG = Log.of("vexelray-mini.install");

    /** The benchmark waits up to 10 s for the window, then about 6 s for the intro: this leaves room for a slow start. */
    public static final Duration TIMEOUT = Duration.ofSeconds(60);

    /** What the line starts with ({@link FrameRun#line}). */
    static final String PREFIX = "benchmark:";

    /** After the child has quit, how long its output may still take to be read to the end. */
    private static final long DRAIN_MILLIS = 2_000;

    /** How long a killed process may take to go. */
    private static final long KILL_MILLIS = 5_000;

    /** Lines of stderr kept for the log. */
    private static final int TAIL = 12;

    private final List<String> command;
    private final Duration timeout;

    /** A runner for {@code command}, which prints a benchmark line, given {@code timeout} to finish in. */
    public BenchmarkRunner(List<String> command, Duration timeout) {
        this.command = List.copyOf(command);
        this.timeout = timeout;
    }

    /** A runner for an installed Vexelray mini executable, with the default {@link #TIMEOUT}. */
    public static BenchmarkRunner forExecutable(Path exe) {
        return new BenchmarkRunner(List.of(exe.toString(), "--benchmark=true"), TIMEOUT);
    }

    /** Run the benchmark and say what it came to. Never throws. */
    public BenchmarkResult run() {
        BenchmarkResult result;
        try {
            result = runChild();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            result = BenchmarkResult.none("the installer stopped waiting for it", null);
        } catch (Exception failed) {
            result = BenchmarkResult.none("the benchmark could not be run: " + failed, null);
        }
        if (result.hasVerdict()) {
            LOG.info("benchmark verdict {}: {}", result.verdict().word(), result.line());
        } else {
            LOG.warn("no benchmark verdict, so graphics settings stay as they are: {}", result.reason());
        }
        return result;
    }

    private BenchmarkResult runChild() throws InterruptedException {
        Process p;
        try {
            p = new ProcessBuilder(command).start();
        } catch (IOException | RuntimeException failed) {
            return BenchmarkResult.none("could not start " + command + ": " + failed.getMessage(), null);
        }
        LOG.debug("benchmark started as pid {}: {}", p.pid(), command);
        Tail stderr = new Tail(TAIL);
        CompletableFuture<String> line = new CompletableFuture<>();
        try {
            p.getOutputStream().close();     // it reads nothing; closing stdin keeps it from waiting for any
        } catch (IOException ignored) {
            // the child has already gone; its exit will say so
        }
        daemon("benchmark-stdout", () -> readStdout(p.getInputStream(), line));
        daemon("benchmark-stderr", () -> stderr.drain(p.getErrorStream()));
        try {
            return await(p, line, stderr);
        } finally {
            if (p.isAlive()) {
                kill(p);
            }
        }
    }

    private BenchmarkResult await(Process p, CompletableFuture<String> line, Tail stderr) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        // The line, or the child quitting without one: whichever comes first.
        try {
            CompletableFuture.anyOf(line, p.onExit()).get(left(deadline), TimeUnit.NANOSECONDS);
        } catch (TimeoutException late) {
            kill(p);
            return BenchmarkResult.none("no benchmark line within " + timeout.toSeconds() + " s, so it was stopped"
                    + stderr.said(), null);
        } catch (ExecutionException impossible) {
            // neither future completes exceptionally
        }
        String got = lineWithin(line, Math.min(left(deadline), TimeUnit.MILLISECONDS.toNanos(DRAIN_MILLIS)));
        if (got == null) {
            // Its output ends as it goes: give the exit a moment to be seen.
            p.waitFor(Math.min(left(deadline), TimeUnit.MILLISECONDS.toNanos(DRAIN_MILLIS)), TimeUnit.NANOSECONDS);
            return p.isAlive()
                    ? BenchmarkResult.none("it closed its output without a benchmark line" + stderr.said(), null)
                    : BenchmarkResult.none(exited(p) + " without a benchmark line" + stderr.said(), null);
        }
        if (!p.waitFor(left(deadline), TimeUnit.NANOSECONDS)) {
            kill(p);
            return BenchmarkResult.none("it printed its line but did not quit within " + timeout.toSeconds()
                    + " s, so it was stopped", got);
        }
        if (p.exitValue() != 0) {
            return BenchmarkResult.none(exited(p) + " after its line" + stderr.said(), got);
        }
        return parse(got);
    }

    /** Read a {@code benchmark:} line: a verdict, or why it gives none. */
    static BenchmarkResult parse(String line) {
        if (!line.startsWith(PREFIX)) {
            return BenchmarkResult.none("not a benchmark line: " + line, line);
        }
        Map<String, String> fields = new HashMap<>();
        for (String word : line.substring(PREFIX.length()).trim().split("\\s+")) {
            int eq = word.indexOf('=');
            if (eq > 0) {
                fields.put(word.substring(0, eq), word.substring(eq + 1));
            }
        }
        for (String key : List.of("frames", "fps", "median", "p95", "dropped", "verdict")) {
            if (!fields.containsKey(key)) {
                return BenchmarkResult.none("the benchmark line has no " + key + ": " + line, line);
            }
        }
        try {
            Integer.parseInt(fields.get("frames"));
            Integer.parseInt(fields.get("dropped"));
            Double.parseDouble(fields.get("fps"));
        } catch (NumberFormatException garbled) {
            return BenchmarkResult.none("the benchmark line's numbers do not read: " + line, line);
        }
        String said = fields.get("verdict");
        for (FrameRun.Verdict v : FrameRun.Verdict.values()) {
            if (v.word().equals(said)) {
                return v == FrameRun.Verdict.UNMEASURED
                        ? BenchmarkResult.none("the benchmark could not measure this machine: " + line, line)
                        : BenchmarkResult.measured(v, line);
            }
        }
        return BenchmarkResult.none("the benchmark line's verdict is not one this installer knows: " + line, line);
    }

    /** Read stdout until the first {@code benchmark:} line, then on to the end, so the child never blocks on it. */
    private static void readStdout(InputStream out, CompletableFuture<String> line) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(out, StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (!line.isDone() && s.startsWith(PREFIX)) {
                    line.complete(s.strip());
                }
            }
        } catch (IOException | RuntimeException gone) {
            // the pipe broke as the child went: whatever was read is all there is
        } finally {
            line.complete(null);
        }
    }

    private static String lineWithin(CompletableFuture<String> line, long nanos) throws InterruptedException {
        try {
            return line.get(Math.max(0, nanos), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | ExecutionException none) {
            return null;
        }
    }

    /** Kill {@code p} and every process under it: the benchmark is an application, and may have started others. */
    static void kill(Process p) {
        List<ProcessHandle> under = p.descendants().toList();   // before it goes, while they can still be found
        p.destroyForcibly();
        under.forEach(ProcessHandle::destroyForcibly);
        try {
            p.onExit().get(KILL_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException stuck) {
            LOG.warn("the benchmark, pid {}, did not go when killed", p.pid());
        }
    }

    private static String exited(Process p) {
        return "it exited with code " + p.exitValue();
    }

    private static long left(long deadline) {
        return Math.max(0, deadline - System.nanoTime());
    }

    private static void daemon(String name, Runnable r) {
        Thread.ofPlatform().daemon().name(name).start(r);
    }

    /** The last lines a stream wrote. */
    private static final class Tail {

        private final int keep;
        private final ArrayDeque<String> lines = new ArrayDeque<>();

        Tail(int keep) {
            this.keep = keep;
        }

        void drain(InputStream in) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String s; (s = r.readLine()) != null; ) {
                    synchronized (this) {
                        if (lines.size() == keep) {
                            lines.removeFirst();
                        }
                        lines.addLast(s);
                    }
                }
            } catch (IOException | RuntimeException gone) {
                // the pipe broke as the child went
            }
        }

        /** What it wrote last, as a clause for the log; empty when it wrote nothing. */
        synchronized String said() {
            return lines.isEmpty() ? "" : "; its stderr ended: " + String.join(" | ", lines);
        }
    }
}
