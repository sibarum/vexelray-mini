# Vexelray mini

A VexelRay desktop application.

A size probe, generated from the `vexel-desktop` template and then cut down to the smallest application the framework
will run: a title bar and one line of text, drawn at UI and display sizes, on fonts this build bakes for itself. It
asks two questions. How small can a release native image of a VexelRay application be? And is this machine fast
enough to keep animations on? The second is answered by `--benchmark=true`, which times the About window's intro and
prints a verdict for an installer to read. Beside it, `gl-spike-windows/` is a separate experiment: the canvas shader
drawn through OpenGL 3.3 core instead of Vulkan.

The template's text editor (tabs, a file navigator, Markdown) was taken out in the commit "Size probe".

## Run it

```
mvn compile exec:exec
```

`exec:exec` rather than `exec:java`, so native access can be enabled for Panama FFM. The window comes up where you
last left it, at 1180x720 the first time.

```
mvn compile exec:exec -Dapp.args=--benchmark=true         # time the About intro, print one benchmark: line, quit
mvn compile exec:exec -Dapp.args=120                      # 120 frames and quit
mvn compile exec:exec -Dautomation=0                      # a driving socket on a free port (see Taking a screenshot)
mvn compile exec:exec -Dfonts.type=msdf                   # bake the fonts as MSDF (three channels) instead of SDF
mvn test                                                  # the benchmark's arithmetic, and the installer's runner on stub children
```

## What it shows

Under the title bar, the same line four times: in the sans face at 1 rem, the size UI text is drawn at, in the mono
face at 1 rem, and in the sans face at 2.5 and 8 rem. At 8 rem a glyph is four times the atlas's 32 px em, which is
where a one-channel field's corners have rounded and three channels' have not. `docs/sdf-vs-msdf.png` compares the
two types.

The fonts are not vexelray-text's full Noto faces. The pom's `vexelray-msdf-maven-plugin` bakes NotoSans-Regular and
NotoSansMono-Regular from the `vexelray` checkout beside this one, with only ASCII, Latin-1, general punctuation and
the euro sign, as `fonts.type` says: `sdf` (the default, one channel) or `msdf`. The framework picks the canvas shader
for that type, so SDF text reads one channel and takes no median.

The title bar is the framework's, with all it carries: the mark, which opens the About window and plays its intro;
the camera, which takes a screenshot or records video (AV1 into Matroska, through `vexelray-codec-record`); and the
plug for the automation sockets.

## The benchmark

`--benchmark=true` asks whether this machine draws the About window's intro smoothly enough to keep animations on.
It waits for the title bar's mark to be laid out, clicks it the way automation does, waits six seconds, and reads
the intro's frames back afterwards from the starts the frame loop keeps of its last presented frames, so the loop
does nothing while it is being measured. Then it prints one line on stdout and closes the window:

```
benchmark: frames=<n> fps=<f> median=<ms>ms p95=<ms>ms dropped=<n> verdict=motion-on|motion-off|unmeasured
```

`bench/FrameRun` does the judging, against 60 Hz rather than the display's own rate, which the application cannot
read. Motion stays on (`motion-on`) from 57 fps with at most 5% of frames dropped; a gap of more than one and a half
60 Hz frames counts the frames that should have been drawn in it as dropped. Fewer than 10 frames is `unmeasured`.
The first three frames of the intro are left out, since they pay once for the window's pipelines. The benchmark itself
saves nothing.

An installer reads the line through `install/BenchmarkRunner`, which runs the benchmark as a child process with a
60-second timeout and kills it, and everything it started, if it runs over. A crash, a non-zero exit, a hang, no line
or a line it cannot read is "no verdict": logged with why, never thrown. `install/SuiteMotion` then saves `motion-off`
as `reducedMotion=true` in the suite's store, `~/.vexelray/settings.properties` (vexelray-gui's `SuiteGraphics`),
which every installed application reads at startup. It never speaks over a choice the user made there, marks what it
writes as its own (`reducedMotion.source=benchmark`) so a later `motion-on` can take it back, and writes nothing for
no verdict.

The framework gives an application no way to open the About window or to know when its intro runs, so the benchmark
clicks the mark and hard-codes the intro's 2.8 seconds (`docs/framework-notes.md`, FN-1 and FN-2).

## A native executable

Builds made with GraalVM native-image (a GraalVM JDK as `JAVA_HOME`, and Visual Studio with the "Desktop
development with C++" workload):

```
native-build.cmd -Pnative-release package -DskipTests              # target/vexelray-mini.exe        what ships: no console
native-build.cmd -Pnative package -DskipTests                      # target/vexelray-mini-debug.exe  a console: prints the automation port line
native-build.cmd -Pnative-release,native-min package -DskipTests   # target/vexelray-mini.exe        the size probe
```

`native-min` is `native-release` plus whatever the current size experiment adds: at present `-Os`,
`-march=compatibility`, no SBOM, a build report, this build's fonts included and vexelray-text's standard atlases
left out.

All of them carry the automation sockets, off until asked for ([Automation](#automation)), so ottermate can drive any
of them. The native profiles also unpack the recording encoder into `target/ffmpeg-record` beside the executable,
where a native image looks for it, and zip it for the installer; without it a native build offers "Record video to
file…" and fails when it is clicked.

On Linux there is one build, with no console subsystem or icon step to choose, and plain `mvn`:

```
mvn -Pnative-linux package -DskipTests                  # target-linux/vexelray-mini
```

`native-build.cmd` is `mvn` inside a Visual Studio developer environment: native-image needs the MSVC `link.exe` and
the icon step needs `rc.exe`, and neither is on `PATH` in a plain shell. Under Git Bash it is worse, since coreutils'
own `link.exe` comes first. The script finds `vcvars64.bat` with `vswhere`, loads it, and runs `mvn` with the
arguments it was given (`./native-build.cmd ...` from Git Bash). Plain `mvn` works too from a developer prompt; from
anywhere else the icon step stops and says to use the script.

This program's own native-image metadata is `src/main/resources/META-INF/native-image/.../reachability-metadata.json`,
and it is short because almost nothing is this program's: the libraries register their own, and the processor
registers the icon. If a native run fails on something the JVM run did not (a `Missing...RegistrationError`), run it
on a JVM under `-agentlib:native-image-agent=config-output-dir=...`, do the thing that failed, and add
only the entries that name this program.

## The icon

`src/main/rc/vexelray-mini.ico` is the application's mark, and it is one file read three ways: the window and its
taskbar button wear it (`@VexelApp(icon = VexelrayMini.ICON)`; the pom puts it on the class path), and so does the
title bar the framework draws; the `.exe` links it (`src/main/rc/vexelray-mini.rc`), and so Explorer, a shortcut and a
pinned button show it too. It starts as the framework's "new app" mark, whose source is `vexelray-mini.svg` beside it.
The pom also bakes that SVG into an art pair, `/vexelray-mini.pair` beside the `.ico`, which the About window condenses
out of its distance field as it opens.

To make it yours, draw a 64x64 SVG and render it at every size Windows asks for, 16 to 256 px, into that `.ico` —
`vex-suite-common`'s `tools/Ico.java` does exactly this, from each size's own rasterisation rather than shrinking the
largest. Replace the file, and the window and the executable change together. An `.ico` or `.png` that is missing is
a compile error; one that does not decode costs the window its mark, logged, and nothing else.

Run from `mvn exec:exec`, the process is `java.exe`, so the window and its taskbar button wear the mark but Windows
groups the button with other Java programs, and pinning it pins Java. The native executable has neither problem.

## How it is put together

| File | What belongs in it |
| --- | --- |
| `Recipes.java` | **what this application builds.** One `@Provides` method per part: the look, the fonts, the window's tree, and the benchmark. `VexelrayMiniAppWiring`, which builds them in order, is generated from it while the project compiles. A part's phase is the latest phase of anything it takes, so there is none to declare. |
| `VexelrayMini.java`, `VexelrayMiniApp.java` | the entry point and the constants, and the `@VexelApp` declaration, which names `AutomationStarter`. |
| `Look.java` | the palette, as Oklab anchors the framework's `Palette` derives the rest from. |
| `Benchmark.java` | `--benchmark=true`: clicks the mark, waits, reads the frame starts back and reports. Built in every run, armed only when asked. |
| `bench/FrameRun.java` | **code with no `Gui` in it**, in a sub-package with public types: one measured run of an animation, its numbers, its verdict and the line it prints. Tested in milliseconds by `FrameRunTest`. |

The application edge — input, the clipboard, window memory, the clock, the frame loop with its wakes and its pacing,
the title bar, the About window, the command line and the shutdown order — is `vexelray-framework`'s.

### Phases

A phase is a **correctness** constraint rather than a scheduling detail, and having them as a type is what makes the
constraints structural instead of remembered:

| phase | what exists by then |
| --- | --- |
| `CONFIG` | the settings store and the look — values, before there is a `Gui` to apply them to |
| `MODEL` | what the application knows, before there is anything to draw it with |
| `GUI` | the `Gui` and the clock; the theme applied and the zoom range set, before the first widget |
| `TREE` | the widgets: the first phase a part is handed the `Gui`, so anything taking it lands here. Buildable with no window |
| `WINDOW` | the device and the window handle. Main-thread from here on |
| `ATTACH` | anything that needed the handle: chrome controls, the close gate, the driving socket |

The benchmark takes the `GuiApp`, so it is built in `ATTACH`, after the main window is claimed. Open
`target/generated-sources/annotations/.../VexelrayMiniAppWiring.java` after a build to see which part landed where.

### Threading, in one paragraph

The GUI loop runs on the main thread, which owns Vulkan, the window and present. The benchmark does all its work on
the offload lane (the lanes are named in the framework's `docs/threading.md`), since most of it is waiting: it polls
the layout snapshot for the mark, clicks it through a `Cursor` on the ordinary input topic, sleeps, and then reads the
loop's presented-frame counters, which any thread may read. Nothing inside the frame loop knows it is being timed.

## The GL spike

`gl-spike-windows/` is a Maven project of its own, not a module of this one: its WGL code is Windows-only, which the
`-windows` name tells vexelray-build's `isolate` goal, and it shares nothing with the application but the stack. It
draws one canvas batch with an OpenGL 3.3 core context on a window `vexelray-os-windows` made, through the canvas
shader SupirVast compiled for Vulkan, translated to GLSL 330. The shadelet tables, a storage buffer under Vulkan, are
a buffer texture there, and each face is an R8 texture. It renders into a framebuffer, writes `target/gl-spike.png`,
and shows it in the window for three seconds:

```
cd gl-spike-windows
mvn compile exec:exec
```

The GLSL is committed. `tools/make-glsl.sh` regenerates it from the installed `vexelray-canvas` jar: spirv-cross,
then `tools/Gl330.java`.

## The stack

Everything below is installed locally rather than downloaded, so `mvn install` in each of those projects has to have
happened at least once. If the build cannot resolve them, that is why. The font baking also reads the TTFs out of the
`vexelray` checkout beside this one.

| what | why it is here |
| --- | --- |
| `vexelray-framework-shell`, `-automation`, `-processor` | the application edge, the driving socket, and the processor that writes the wiring |
| `vexelray-gui-widget` | the widgets: `TitleBar` |
| `vexelray-gui-krono` | the clock: the About intro's animation |
| `vexelray-gui-automation` | driving the running app the way a person does; the benchmark's `Cursor` |
| `vexelray-codec-record` | the title bar camera's video recording, found through `ServiceLoader` |
| `tactroller-atchung` | keyboard and pointer input onto an atchung bus (brings `atchung-core`) |
| `tactroller-clipboard` | the OS clipboard, with no input-subsystem coupling |
| `vexelray-os-*`, `tactroller-*` | picked by an OS-activated profile; exactly one activates |

## Automation

Vexelray mini can be driven and read from outside, by a script, a macro or an agent, through the framework's two loopback
sockets: **remote control** (the keys, clicks and reads a person has) and **diagnostics** (the flight recorder, the
log, the Inspector). Both are in every build, the release one too, and both start off.

- **Switched on by hand**: the plug in the title bar opens the switches, one per socket, each with a port (blank for
  a free one).
- **Switched on at launch**, for an agent that means to: `--automation=0` (both, on a free port),
  `--automation.control=<port>`, `--automation.diagnostics=<port>`, or `VEXELRAY_AUTOMATION=0` in the environment.
- **Not there at all**: `--automation.available=none` (or `control`, or `diagnostics`), or
  `VEXELRAY_AUTOMATION_AVAILABLE` in the environment. A socket that is not available cannot be switched on by
  anything, and with neither available the plug is gone.

Whatever turned it on, **the plug's lamps say what each socket is doing**, remote control's (red) left of the plug and
diagnostics' (blue) right:

| Lamp | Means |
| --- | --- |
| none | off, and nothing has connected to it this session |
| ring | open, and nothing has connected yet |
| filled ring | open, and something is connected now |
| ring with a grey dot | open; something was connected and has gone |
| grey dot | off, after something had connected to it this session |

The plug's tooltip and the switches' window say the same in words, with the port and how many are connected.

## Taking a screenshot

Screenshots are `ottermate`'s, and only its: it photographs the running window on the application's own device, so
the picture is right about content as well as chrome. There is no `--capture` flag in this project on purpose.

```
ottermate shot out.png --launch mvn compile exec:exec -Dautomation=0
```

Say what the picture is *of* with options, and `ottermate` sets it first and stops if it cannot. Everything before
`--launch` is ottermate's; everything after it is the application's command line (on Windows, `mvn.cmd`):

```
ottermate --zoom 1.5 --dpi 2 --size 1600x900 shot big.png --launch ...   # pixels
ottermate --size 36emx20em shot smallest.png --launch ...                # the minimum, in em
```

This application names no landmarks of its own; the framework's title bar has its own (the benchmark finds the mark
by `TitleBar.MARK`). `ottermate help` lists every verb.

## Logging

The framework configures logging for you, before anything else runs, and the defaults follow what kind of run it is:

| Run | Console | File |
| --- | --- | --- |
| a test | warnings | none |
| from your checkout (`mvn exec:exec`) | info | `target/logs/vexelray-mini.log`, debug |
| driven by `ottermate` or `-Dautomation` | debug | `…/vexelray-mini.log`, **trace**, with a probe trace beside it |
| a native image | warnings | `~/.vexelray-mini/logs/vexelray-mini.log`, info |

Write to it with a logger, not `System.out` — `Benchmark` does, as `vexelray-mini.benchmark`. Its one `System.out`
line is the `benchmark:` line, which is for another program to parse:

```java
private static final Log LOG = Log.of("vexelray-mini.benchmark");   // sibarum.probe.Log
LOG.error("the benchmark failed", failed);                          // the exception goes last; its stack reaches the file
```

`--log=debug` (or `off`) changes the level for one launch, and `-Dlog.level.vexelray-mini.benchmark=trace` raises one
logger. Levels, settings and the rules for what belongs at which level are in `atchung/docs/logging.md`.

## The three documents

`docs/framework-notes.md` and `docs/TODO.md` start nearly empty and are meant to be filled in as you go. See the note
at the top of the first one — it is the more important of the two. `docs/retrospective.md` is filled in at the end of
each milestone: the pass over the notes that looks for what they have in common, and the one the framework reads
first.
