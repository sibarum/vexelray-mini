package dev.vexelray.vexelraymini.install;

import dev.vexelray.gui.core.Gui;
import dev.vexelray.gui.core.app.Settings;
import dev.vexelray.gui.core.app.SuiteGraphics;
import dev.vexelray.vexelraymini.bench.FrameRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The verdict in the suite's store, read back the way an installed application reads it ({@link SuiteGraphics}). */
class SuiteMotionTest {

    private static final BenchmarkResult OFF = BenchmarkResult.measured(FrameRun.Verdict.MOTION_OFF, StubBenchmark.OFF);
    private static final BenchmarkResult ON = BenchmarkResult.measured(FrameRun.Verdict.MOTION_ON, StubBenchmark.ON);
    private static final BenchmarkResult NONE = BenchmarkResult.none("it crashed", null);

    @Test
    void motionOffIsReducedMotionForEveryApplication(@TempDir Path dir) {
        Path file = dir.resolve("settings.properties");
        assertEquals(SuiteMotion.Saved.REDUCED, SuiteMotion.at(file).save(OFF));
        assertEquals(Boolean.TRUE, SuiteGraphics.at(file).reducedMotion());
        assertNull(SuiteGraphics.at(file).flatShading(), "only motion: flat shading is not the benchmark's to say");
    }

    @Test
    void motionOnAndNoVerdictWriteNothing(@TempDir Path dir) {
        Path file = dir.resolve("settings.properties");
        assertEquals(SuiteMotion.Saved.UNCHANGED, SuiteMotion.at(file).save(ON));
        assertEquals(SuiteMotion.Saved.UNCHANGED, SuiteMotion.at(file).save(NONE));
        assertFalse(Files.exists(file));
        assertNull(SuiteGraphics.at(file).reducedMotion());
    }

    @Test
    void aLaterMotionOnTakesBackOnlyTheBenchmarksOwnWord(@TempDir Path dir) {
        Path file = dir.resolve("settings.properties");
        Settings.at(file).putString("other.key", "kept").save();
        SuiteMotion.at(file).save(OFF);
        assertEquals(SuiteMotion.Saved.CLEARED, SuiteMotion.at(file).save(ON));
        assertNull(SuiteGraphics.at(file).reducedMotion());
        assertEquals("kept", Settings.at(file).getString("other.key", ""));
    }

    @Test
    void theUsersOwnChoiceStands(@TempDir Path dir) {
        Path chose = dir.resolve("chose.properties");
        Settings.at(chose).putBoolean(Gui.REDUCED_MOTION, false).save();
        assertEquals(SuiteMotion.Saved.UNCHANGED, SuiteMotion.at(chose).save(OFF));
        assertEquals(Boolean.FALSE, SuiteGraphics.at(chose).reducedMotion());

        Path preset = dir.resolve("preset.properties");
        Settings.at(preset).putBoolean(Gui.REDUCED_MOTION, true).save();
        assertEquals(SuiteMotion.Saved.UNCHANGED, SuiteMotion.at(preset).save(ON),
                "the user's own reduced motion is not the benchmark's to take back");
        assertEquals(Boolean.TRUE, SuiteGraphics.at(preset).reducedMotion());
    }

    @Test
    void aStoreThatCannotBeWrittenDoesNotThrow(@TempDir Path dir) throws Exception {
        Path notAFile = Files.createDirectories(dir.resolve("settings.properties"));
        assertDoesNotThrow(() -> SuiteMotion.at(notAFile).save(OFF));
    }
}
