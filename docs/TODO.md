# TODO

Work on **Vexelray mini** that is known about and not done. Distinct from
[framework-notes.md](framework-notes.md), which is about the framework rather than about this application —
if the fix belongs upstream, it goes there instead.

Keep an entry short enough that it does not need editing, and delete it when it is done rather than ticking it.

## Next

- [ ] The graphical installer calls `install/BenchmarkRunner` and `SuiteMotion` once the applications are in place.
      Both exist and are tested with stub children; nothing calls them yet.
- [ ] Run the benchmark once with the window visible: an agent's runs are cloaked, so their numbers prove the
      plumbing, not this machine.
- [ ] Replace the palette anchors in `Look.java` with the design's, measured in Oklab. See the note in that file
      about which authored colours the construction can reproduce and which have to be declared.

## Later

- [ ] Automation coverage: `--automation=0` (or `-Dautomation=0`) opens a driving socket on a free port and prints it, and the title bar's landmarks
      are the names a script would use. One scripted run through the main path is worth more than several
      unit tests of the view.
