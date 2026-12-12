# cmp-player

refract decks played by [rc-players](https://github.com/yschimke/rc-players)' Compose
Multiplatform player (`RcComposePlayer`), on the JVM desktop — Linux, Windows and Intel Macs as well
as the Apple Silicon Macs `prebuilt/refractplayer` targets.

It plays what refract already builds: the `.rc` slides in a deck's `out/`, in the order
`out/deck.json` gives, with that manifest's titles, sections and `<slide>.rc.notes`. Nothing about
the build changes.

```sh
python3 refract.py examples/deck                               # build the deck as usual
cd cmp-player
./gradlew run --args="../examples/deck"                        # present it
./gradlew run --args="../examples/deck --presenter"            # and the presenter window
./gradlew run --args="../examples/deck --images /tmp/slides"   # one PNG per slide, headless
./gradlew packageDistributionForCurrentOS                      # a native installer
```

Needs a JDK 21. The deck folder, its `out/`, or a single `.rc` all work as the argument.

## What it does

- **Slides at their design size.** Each slide is laid out at the deck's width × height (1600×900
  by default) at one document pixel per pixel, and the drawing is scaled to the window and
  letterboxed — what refractplayer and the web export do, so a slide never reflows to the window.
- **Keys** follow refractplayer: `→`/space/PageDown next, `←`/Backspace/PageUp back, `Shift` with
  an arrow moves by section (back goes to the current section's heading first), `Home`/`End`, a
  number then `Enter` jumps, `Tab`/`G` toggles a live overview grid, `B`/`W` blank the screen,
  `F` fullscreen, `P` the presenter window, `N` notes, `Q` quit.
- **Presenter window**: the slide on screen, the next one, speaker notes, slide and section, a
  progress bar with a tick per section, wall clock and a talk timer that starts when you leave the
  first slide (click it to reset). Both windows take the keys and move together.
- **Rebuilds show up live.** It polls `out/` once a second; when refract rewrites it, the deck is
  read again and the current slide number kept.
- **Headless export.** `--images` renders each slide off screen after `--export-delay` seconds of
  its opening animation (default 2), so transitions have finished.

## Layout

| | |
|---|---|
| `src/commonMain` | the deck model (`Deck`, `deck.json`), navigation (`DeckState`), `SlideFrame`, the slide, overview and presenter views — no platform code, ready for a Wasm or Android host |
| `src/jvmMain` | the desktop entry point, `FileDeckSource` and the PNG export |
| `src/jvmTest` | model and navigation tests, and renders of the example decks into `build/render/` (run `python3 refract.py examples/deck examples/tutorial` first) |

Slide transitions are refract's own: each slide is built with its entrance (`--transitions`,
`:: same`, push, graph morph) baked into its document, so this player only swaps documents.

## Experimental: live mode

[`live/`](live/README.md) tries another way to play a deck: composing it with rc-players' Compose
creation API, so that a slide change is a recomposition the player animates, forwards and back;
and a variant where rc-players' edit library writes each change into one document from the two
compiled slides.
It is opt-in (`-Prefract.live`), needs an unreleased rc-players, and nothing above depends on it.
