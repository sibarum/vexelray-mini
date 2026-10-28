package dev.vexelray.vexelraymini;

import dev.vexelray.framework.api.Configuration;
import dev.vexelray.framework.api.MainThread;
import dev.vexelray.framework.api.Provides;
import dev.vexelray.framework.api.Setting;
import dev.vexelray.framework.shell.Appearance;
import dev.vexelray.framework.shell.Shell;
import dev.vexelray.framework.shell.Windows;
import dev.vexelray.gui.core.Gui;
import dev.vexelray.gui.core.app.GuiApp;
import dev.vexelray.gui.core.Node;
import dev.vexelray.gui.core.layout.LayoutEnums.Direction;
import dev.vexelray.gui.core.layout.Length;
import dev.vexelray.gui.core.style.Role;
import dev.vexelray.gui.widget.TitleBar;
import dev.vexelray.text.FontSet;

/** The smallest application the framework will run: a title bar and a line of text, at UI and display sizes. */
@Configuration
final class Recipes {

    @Provides
    Appearance look() {
        return Appearance.of(Look.THEME, Length.rem(VexelrayMini.MIN_W_EM), Length.rem(VexelrayMini.MIN_H_EM));
    }

    /**
     * Latin-1 and punctuation, baked by this build (see the pom), in place of vexelray-text's full Noto faces. Their
     * type, sdf or msdf, is the pom's {@code fonts.type}, and the framework draws with the canvas shader for it: for
     * sdf, one whose text reads one channel and takes no median.
     */
    @Provides
    FontSet fonts() {
        return FontSet.fromClassPath("/dev/vexelray/vexelraymini/fonts/fonts.json").withFallback("sans", "mono");
    }

    @Provides
    Started start(Gui gui, TitleBar titleBar) {
        gui.root().direction(Direction.COLUMN)
                .background(gui.theme().color(Role.PAGE))
                .children(titleBar.node(),
                        sample(gui, "sans", 1f), sample(gui, "mono", 1f),
                        sample(gui, "sans", 2.5f), sample(gui, "sans", 8f));
        return new Started();
    }

    /**
     * {@code --benchmark=true} times the About window's intro, prints the verdict and quits; see {@link Benchmark}.
     * Built either way, armed only when asked. Main-thread, since it takes the {@code GuiApp}; what its offload task
     * reads of it is the loop's counters, which any thread may.
     */
    @Provides
    @MainThread
    Benchmark benchmark(Gui gui, Windows windows, GuiApp app, Shell shell,
                        @Setting(value = "benchmark", def = "false") boolean on) {
        Benchmark benchmark = new Benchmark(gui, windows, app, shell.lanes().offload());
        if (on) {
            benchmark.arm();
        }
        return benchmark;
    }

    /**
     * The same line at {@code rem} times the root size: at 1 the size UI text is drawn at, at 8 four times the atlas's
     * 32 px em, where a one-channel field's corners have rounded and three channels' have not.
     */
    private static Node sample(Gui gui, String family, float rem) {
        return gui.text("AVWMK kwxz 0123 &@ " + family).font(family).textSize(Length.rem(rem))
                .width(Length.FILL).height(Length.rem(rem * 1.5f));
    }

    static final class Started {
    }
}
