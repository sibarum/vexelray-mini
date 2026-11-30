package dev.vexelray.vexelraymini.install;

import dev.vexelray.gui.core.Gui;
import dev.vexelray.gui.core.app.AppHome;
import dev.vexelray.gui.core.app.Settings;
import dev.vexelray.gui.core.app.SuiteGraphics;
import dev.vexelray.vexelraymini.bench.FrameRun;
import sibarum.probe.Log;

import java.nio.file.Path;

/**
 * Saves the benchmark's verdict where every installed VexelRay application reads it: the suite's graphics store,
 * {@code ~/.vexelray/settings.properties} ({@link SuiteGraphics}), under {@link Gui#REDUCED_MOTION}. An application
 * reads that at startup as the suite's word, over the operating system's and under its own code and settings.
 *
 * <p>The benchmark only fills a gap. It never speaks over a choice the user made: when the store already says
 * anything about reduced motion (the key itself, or the simplified-graphics preset that covers it), that stands. What
 * it writes it marks as its own ({@link #SOURCE}), so a later install on a faster machine, or a faster card, can take
 * its own word back. An application's own settings still speak over the suite's, so a user who turns motion back on
 * in one application keeps it there.
 *
 * <p>No verdict ({@link BenchmarkResult#hasVerdict()} false) writes nothing: the applications keep their own defaults,
 * motion as the operating system says, and their slow-frames offer still catches a machine that struggles.
 */
public final class SuiteMotion {

    private static final Log LOG = Log.of("vexelray-mini.install");

    /** Says the benchmark, not the user, wrote {@link Gui#REDUCED_MOTION}; its value is {@value #BENCHMARK}. */
    public static final String SOURCE = Gui.REDUCED_MOTION + ".source";

    /** {@link #SOURCE}'s value. */
    public static final String BENCHMARK = "benchmark";

    /** What {@link #save} did. */
    public enum Saved {
        /** Reduced motion is now on for every application. */
        REDUCED,
        /** The benchmark's own earlier reduced motion was taken back. */
        CLEARED,
        /** Nothing was written: no verdict, nothing to change, the user's choice stands, or the write failed. */
        UNCHANGED
    }

    private final Path file;

    private SuiteMotion(Path file) {
        this.file = file;
    }

    /** The suite's own store, where installed applications look. */
    public static SuiteMotion suite() {
        return at(AppHome.of(SuiteGraphics.SUITE).file("settings.properties"));
    }

    /** A store at {@code file}: a test's. */
    public static SuiteMotion at(Path file) {
        return new SuiteMotion(file);
    }

    /** Save what {@code result} says. Never throws: a store that cannot be written leaves the settings as they were. */
    public Saved save(BenchmarkResult result) {
        try {
            return write(result);
        } catch (RuntimeException failed) {
            LOG.warn("could not save the benchmark's verdict to " + file, failed);
            return Saved.UNCHANGED;
        }
    }

    private Saved write(BenchmarkResult result) {
        if (!result.hasVerdict()) {
            return Saved.UNCHANGED;
        }
        Settings s = Settings.at(file);    // read afresh: running applications share the file
        boolean ours = s.has(Gui.REDUCED_MOTION) && BENCHMARK.equals(s.getString(SOURCE, ""));
        boolean usersOwn = s.has(Gui.SIMPLIFIED_GRAPHICS) || (s.has(Gui.REDUCED_MOTION) && !ours);
        if (usersOwn) {
            LOG.info("benchmark said {}, but the user's own reduced-motion choice stands", result.verdict().word());
            return Saved.UNCHANGED;
        }
        if (result.verdict() == FrameRun.Verdict.MOTION_OFF) {
            if (ours && s.getBoolean(Gui.REDUCED_MOTION, false)) {
                return Saved.UNCHANGED;
            }
            s.putBoolean(Gui.REDUCED_MOTION, true).putString(SOURCE, BENCHMARK).save();
            LOG.info("reduced motion is on for every application, from the benchmark, in {}", file);
            return Saved.REDUCED;
        }
        if (ours) {
            s.remove(Gui.REDUCED_MOTION).remove(SOURCE).save();
            LOG.info("the benchmark's earlier reduced motion is taken back in {}", file);
            return Saved.CLEARED;
        }
        return Saved.UNCHANGED;
    }
}
