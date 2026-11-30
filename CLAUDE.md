# Working in Vexelray mini

Vexelray mini is a VexelRay desktop application, generated from `vexelray-framework`'s `vexel-desktop` template. It
started as the template's reference application, a small tabbed text editor, and is now a size probe: a title bar
and one line of text on fonts the build bakes itself, a `--benchmark=true` that times the About window's intro and
says whether to keep motion on, and a separate OpenGL experiment in `gl-spike-windows/`. [README.md](README.md) is
the tour: read its *How it is put together* section before changing anything, and `Recipes.java` before adding a
part.

## Where things are

- **`Recipes.java`** is what the application is made of: one `@Provides` method per part. `VexelrayMiniAppWiring`
  is generated from it by an annotation processor while the project compiles. Nobody writes it, so never create
  or edit a file of that name. After a build it is in `target/generated-sources/annotations/`, and it shows what is
  built in which phase.
- **`Benchmark.java`** is `--benchmark=true`, built in every run and armed only when asked. It works on the offload
  lane and reads the frame loop's counters afterwards; nothing of it runs inside the frame loop.
- **Code with no `Gui` in it** goes in a sub-package with public types (as `bench/` does with `FrameRun`), so it can
  be unit tested without a window.
- **`install/`** is the installer's side of the benchmark: `BenchmarkRunner` runs `--benchmark=true` as a child
  process and never throws, and `SuiteMotion` saves `motion-off` in the suite's graphics store.
- **Landmarks**: this application names none of its own yet. A control a test needs to reach gets a named landmark
  constant, not a string literal; the benchmark finds the title bar's mark by `TitleBar.MARK`.
- **`gl-spike-windows/`** is a Maven project of its own, not a module: build and run it from inside that folder.
- **Icons** come from the suite's set, `dev.vexelray.gui.icons.Icon`, first. An icon it does not have, and only this
  application draws, goes in `src/main/icons/small` or `large` (SVG, or a black-on-white or transparent PNG), and the
  build bakes it into `VexelrayMiniIcon`, which goes anywhere an `Icon` does. Never draw an icon in code or load an
  image for one. The pom's `app-icons` profile says how.
- **The stack** (vexelray, vexelray-gui, vexelray-framework, tactroller, atchung, kronometer, ...) is usually checked
  out in the folder above this one. **Treat it as read-only.** Its source and javadoc are the documentation; read
  them instead of guessing an API. If something you need is missing there, do not patch the stack. Write it up in
  `docs/framework-notes.md` (below) and say so.

## Rules the code does not show

Breaking one of these rarely fails a build. It shows up as a hang, a stutter or a broken native image, so hold to
them even when a shortcut looks harmless:

- **Nothing reflects.** No `Class.forName`, no runtime annotation reads, no reflective serialization. This compiles to
  a GraalVM native image, and the framework's wiring is generated at compile time so that nothing needs reflection.
- **Nothing in the frame loop allocates, logs or blocks.** No disk, no network, no locks there.
- **Vulkan, the window and present stay on the main thread.** Handlers run on the handler lane, and disk work and waiting go to
  the offload lane. README's *Threading, in one paragraph* says how the benchmark uses it.
- **All input comes through tactroller.** No polling the OS keyboard, and no native listener of your own.
- **Log through `sibarum.probe.Log`**, as `Log.of("vexelray-mini.<area>")`. stdout is for lines another program parses
  (`automation: localhost:<port>`), and for nothing else, including diagnostics.
- **Nothing appears, moves or grows on hover**, and only command keys auto-repeat.
- **A compile error beats a startup error beats a runtime error.** Prefer the check that fails earliest.
- **No sealed `switch` and no `default` that throws.** Turn it into a method on the type, or a sink.
- **Every build carries the automation sockets**, the release one too: `VexelrayMiniApp` names `AutomationStarter`.
  They start off, and the title bar's plug shows whether they are open and whether anything is or was connected.

## Building and checking

```
mvn compile exec:exec                       # run it
mvn test                                    # unit tests: FrameRun, the benchmark's arithmetic
native-build.cmd -Pnative package -DskipTests   # the native debug build, target/vexelray-mini-debug.exe
```

**Native builds go through `native-build.cmd`**, not plain `mvn -Pnative...` (`./native-build.cmd` from Git Bash).
It loads the Visual Studio environment that `rc.exe` and the MSVC `link.exe` need, which a plain shell lacks; under
Git Bash, coreutils' `link.exe` would otherwise be found instead of the linker. README's *A native executable* has
both builds.

**A change to the window is not done until it has been seen.** "It compiles" and "the tests pass" are not evidence
that it looks or behaves right. Drive it with `ottermate`, the stack's automation client (see the stack's
`vexelray-gui/docs/guides/ottermate.md`), and look at the screenshot before saying it works:

```
ottermate --script check.txt --launch mvn.cmd compile exec:exec -Dautomation=0
```

A script is one command per line: `settle`, `tree`, `click <landmark>`, `type <text>`, `key CTRL+S`,
`await <landmark> <text>`, `shot <file.png>`. It stops at the first failure. Screenshots come only from `ottermate`.
Never add a `--capture` flag, a robot or a screen grab to the application.

When a run fails, read `target/logs/vexelray-mini.log` (`target-linux/logs/` on Linux) before changing code. Under automation it is at trace level.

## The three documents

- **`docs/framework-notes.md`**: when you work around something the framework does not do, add an FN entry **at the
  moment you write the workaround**, in the format at the top of that file. That is how the gap gets fixed upstream
  instead of copied into every application.
- **`docs/retrospective.md`**: **when a milestone is done, before starting the next**, read the milestone back and
  add its section, in the format at the top of that file: the shapes in the notes since the last one, what would stop
  each, your own mistakes, and what to keep. Write it while this conversation still remembers what each finding
  cost, and put your own mistakes in as plainly as the framework's. Never delete a section.
- **`docs/TODO.md`**: work on this application that is known about and not done. Delete an entry when it is done.

## How to work here

- **One slice at a time**: a change from the model to the screen, with its test and its `ottermate` check. Not
  several features at once.
- **Copy a precedent.** The template's own files, and the applications generated from it (Vex, Calculator,
  MainFrame, Scheduler), have solved most problems once. Find how they did it before inventing a way. Scheduler
  is the one to read for motion: it keeps its nodes and changes them, so nothing on screen changes in one frame.
- **For anything that touches `Recipes.java`, threads or the model's shape, propose the change before making it.**
