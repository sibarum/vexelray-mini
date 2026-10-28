package dev.vexelray.vexelraymini;

import dev.vexelray.framework.shell.Windows;
import dev.vexelray.gui.automation.Cursor;
import dev.vexelray.gui.core.Gui;
import dev.vexelray.gui.core.app.LoopCounters;
import dev.vexelray.gui.core.layout.Rect;
import dev.vexelray.gui.core.model.SemanticNode;
import dev.vexelray.gui.widget.TitleBar;
import dev.vexelray.vexelraymini.bench.FrameRun;
import sibarum.probe.Log;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * {@code --benchmark=true}: play the About window's intro and say whether this machine draws it smoothly enough to
 * keep animations on, as one line on stdout ({@link FrameRun#line}) for an installer to read, then quit.
 *
 * <p>The intro is 2.8 seconds of animation and then nothing. The frames are not watched as they are drawn: the loop
 * keeps the start of its last {@value LoopCounters#STARTS} presented frames, so they are read afterwards, and the
 * frame loop does nothing it would not have done anyway. The intro is the longest burst among them
 * ({@link FrameRun#burst}), less its first {@link #WARM_FRAMES}, which pay once for the window's pipelines.
 *
 * <p>The framework gives an application no way to open the About window (FN-1), so this clicks the title bar's mark
 * with a {@link Cursor}, on the ordinary input topic, as automation does. All of it on the offload lane, since most
 * of it is waiting.
 */
final class Benchmark {

    private static final Log LOG = Log.of("vexelray-mini.benchmark");

    /** The intro's length, which the framework does not publish: {@code AboutIntro.END}. FN-1. */
    private static final long INTRO_NANOS = 2_800_000_000L;

    /** Waited for after the click: the art loads before the intro starts, then the intro, then its last frames. */
    private static final long WAIT_MILLIS = 6_000;

    /** A pause longer than this ends a burst of frames; an animation's frames are never this far apart. */
    private static final long BREAK_NANOS = 250_000_000L;

    /** How long the title bar's mark may take to be laid out, and how often to look. */
    private static final long LAID_OUT_NANOS = 10_000_000_000L;
    private static final long POLL_MILLIS = 50;

    /** Frames at the start of the intro that are not judged. */
    private static final int WARM_FRAMES = 3;

    private final Gui gui;
    private final Windows windows;
    private final LoopCounters loop;
    private final ExecutorService offload;

    Benchmark(Gui gui, Windows windows, LoopCounters loop, ExecutorService offload) {
        this.gui = gui;
        this.windows = windows;
        this.loop = loop;
        this.offload = offload;
    }

    /**
     * Start once the main window is up: now, since a part taking the {@code GuiApp} is built in {@code ATTACH}, after the
     * main window is claimed and its open listeners have run; on its opening, should that ever change.
     */
    void arm() {
        LOG.info("armed: timing the About intro");
        if (windows.main().isOpen()) {
            offload.execute(this::run);
        } else {
            windows.main().onOpened(() -> offload.execute(this::run));
        }
    }

    private void run() {
        try {
            measure();
        } catch (RuntimeException failed) {
            LOG.error("the benchmark failed", failed);
            report(FrameRun.of(new long[0]), "the benchmark failed: " + failed);
        }
    }

    private void measure() {
        try {
            // Armed before the first frame, so nothing is laid out yet: wait for the mark to be.
            long mark = -1;
            Rect r = null;
            for (long deadline = System.nanoTime() + LAID_OUT_NANOS; System.nanoTime() < deadline; ) {
                mark = markId();
                r = mark < 0 ? null : gui.layoutSnapshot().node(mark).visibleRect();
                if (r != null && r.w() > 0 && r.h() > 0) {
                    break;
                }
                r = null;
                TimeUnit.MILLISECONDS.sleep(POLL_MILLIS);
            }
            if (r == null) {
                report(FrameRun.of(new long[0]), "no title bar mark to open the About window with");
                return;
            }
            LOG.debug("clicking the title bar mark, node {} at {}", mark, r);
            long from = loop.presented();
            new Cursor(gui.bus(), gui::wakeForInput).click(Math.round(r.centreX()), Math.round(r.centreY()));
            TimeUnit.MILLISECONDS.sleep(WAIT_MILLIS);
            long[] intro = FrameRun.burst(starts(from), BREAK_NANOS, WARM_FRAMES, INTRO_NANOS);
            report(FrameRun.of(intro), gui.reducedMotion() ? "reduced motion is on, so nothing animates" : null);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** The node the title bar's mark is, from the semantic snapshot, which any thread may read; -1 if none. */
    private long markId() {
        for (SemanticNode n : gui.semanticSnapshot().nodes().values()) {
            if (n.landmark().equals(TitleBar.MARK)) {
                return n.id();
            }
        }
        return -1;
    }

    /** The starts of the frames presented after frame {@code from}, as far back as the loop keeps them. */
    private long[] starts(long from) {
        long to = loop.presented();
        long[] out = new long[(int) Math.min(LoopCounters.STARTS, Math.max(0, to - from))];
        int k = 0;
        for (long n = to - out.length + 1; n <= to; n++) {
            long s = loop.presentedStart(n);
            if (s >= 0) {
                out[k++] = s;
            }
        }
        return Arrays.copyOf(out, k);
    }

    private void report(FrameRun run, String why) {
        LOG.info("{} ({}; motion stays on from {} fps with at most {}% of frames dropped)", run.line(),
                why == null ? "measured" : why, FrameRun.MIN_FPS, Math.round(FrameRun.MAX_DROPPED * 100));
        System.out.println(run.line());
        System.out.flush();
        windows.main().close();
    }
}
