# Framework notes

Findings about VexelRay, vexelray-gui, Kronometer, tactroller and atchung that came out of building
**Vexelray mini** — things the framework does not have, does not document, or does in a way that cost time to
discover.

**Why this file exists.** An application built on a framework is the only place its gaps are visible, and they
are visible exactly once: at the moment they are worked around. A workaround with no note beside it becomes a
piece of application code nobody can tell from a design decision, and the framework never hears about it. So
the rule is to write the note *when the workaround is written*, not in a retrospective, and to write down what
was measured rather than what was assumed.

**Before writing a workaround, ask whether it is a component.** If the answer is "every project on this
framework will write these same four calls" — that is a finding, and the fix belongs upstream. Say so here
with that framing, so the [retrospective](retrospective.md) at the end of the milestone has a candidate rather than a
complaint.

## How to write one

    ## FN-1 · One line saying what is missing 🔬
    
    What was wanted, what the framework offers instead, and what was done about it.
    Then: what it costs, and what the framework could do about it.

The markers are a filter, not decoration:

| | |
| --- | --- |
| 🔬 | a framework gap — something upstream could fix |
| 💡 | an idea, not yet a finding |
| 📋 | carried over: needs re-verifying against a newer build before it is repeated |

## Findings

## FN-1 · An application cannot open the About window, or know when its intro runs 🔬

The benchmark (`Benchmark.java`) plays the About intro and times its frames. The framework declares the window, but
nothing public hands it out: `Windows.declared()` is package-private, `About` is package-private, and the title bar's
mark keeps its action in a private field. `windows().named("about", ...)` is refused as a second declaration.
`Gui` has no programmatic click. The intro's length (`AboutIntro.END`, 2.8 s) is not published, and neither is
when it starts. On a first opening it waits for its art to load, so it does not start when the window opens.

What was done: the benchmark clicks the main title bar's `titlebar-mark` landmark with vexelray-gui-automation's
`Cursor`, on the main `Gui`'s bus, as ottermate would. It then finds the intro in the loop's presented-frame starts as
the longest burst of frames after the click, and copies 2.8 s as a constant. It cannot close the window again either,
so it gets one, cold, opening.

What it costs: a visible pointer path across the window, a measurement window guessed from the frames rather than
told, and a constant that goes stale silently if the intro changes. What the framework could do: `Windows.find(key)`
(or `Shell.about()`), and a way to play the intro with a callback for its start and end, or the intro's span recorded
where `LoopCounters` can be read against it.

## FN-2 · An `onOpened` added after the main window is claimed never runs 🔬

`Benchmark` registered `windows.main().onOpened(...)` from its recipe and nothing ever happened. A recipe taking the
`GuiApp` is built in `ATTACH`, which comes after `Windows.claim` has already run the main window's open listeners.
The listener was added to a list nobody reads again, with no error or log line. It took a debugging round with log
lines to find. `onOpened`'s javadoc says the main window's listeners "run when it is claimed, at `ATTACH`", which is
true, but a recipe in that same phase cannot tell that it is too late.

What was done: `arm()` checks `isOpen()` and starts at once, falling back to the listener. What the framework could
do: run a listener added to an already-open window straight away (as a promise's `then` does), or refuse it.
