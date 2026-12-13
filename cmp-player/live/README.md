# live — an experimental live mode (opt-in)

**An experiment, not part of the player.** Nothing else in `cmp-player` depends on it, and a plain
build leaves it out; it is included only with `-Prefract.live`. It may well not be how refract
should do this — it is here to try the idea out.

## The idea

refract bakes each slide transition into the slide's own document: the incoming slide carries the
previous one and a crossfade, a push, or a `:: same` identity morph between them. That is why its
decks only animate forwards.

Live mode builds no `.rc` files. It composes the deck itself with rc-players' **Compose creation
API**: the whole deck is one composition, and the slide shown is a state of it. Changing slides is
a recomposition. `rcDocumentStream` sends it to the player as a changeset, and `RcStreamPlayer`
animates it with an `RcVersionTransition`:

- elements both slides have **morph** from where they were to where they are;
- the rest **fade through** (the new slide fades in over the first half, the old one fades out
  under it over the second);
- going **back** animates as well as going forward, because a transition is worked out from the
  two versions alone and nothing is written per transition.

An element is the same on two slides when its identity matches: a text by its value, a canvas
(a bullet's dot) by what it draws, the n-th equal element on one slide with the n-th on the other.
Each takes an explicit component id from that identity (see `LiveSlide.kt`). Containers match by
their place in the tree.

What is composed is refract's own component JSON: the input `refract.py --json` writes to
`out/json/` and json2rc compiles. Rebuilding the deck while it plays recomposes the slide shown,
so an edit animates in too.

The animated background is the theme's AGSL shader, painted live as json2rc compiles it: its
`iResolution` the slide size and its `iTime` the player's clock, so it animates frame by frame
without recomposing, and it stays put while the slide in front of it changes.

Images are embedded as json2rc embeds them: each picture read from the file refract names (a PNG
as its own bytes) and drawn scaled to its rectangle, cut to its clip's rounded corners. A canvas
coordinate written as an expression (the embedded `.rc` demo's `110.0 + 55.0 * sin(animTime *
2.0)`) is one the player evaluates every frame, so that circle pulses live too.

![Each example-deck slide composed live (left) beside json2rc's compile of the same JSON (right)](docs/live-vs-compiled.png)

![Slide changes, 0–600 ms: deck 3→4, 4→5, 5→4 (back), tutorial 1→2, 3→4](docs/transitions.png)

Graphs draw as json2rc compiles them: rounded-rectangle nodes, edges as paths, arrowheads,
labels and the blurred glow behind the nodes. The creation API's paint has no path effect, so a
dashed edge or cluster (Graphviz `style=dashed`) is stroked a dash at a time, the dash running on
across its corners. Each node, and its glow, is a component of its own keyed by its label, so a
node that moves between two graph slides glides there while the edges cross-fade, and a node
that only one slide has fades in or out. A graph refract morphs itself (a magic move under
`--transitions`, or a `:: same` slide) settles on the slide it reaches.

A slide's title is one element on every slide, whatever its words: the text that reads the title
refract writes in the slide's header (`contentDescription`) takes the identity `title`, not its
words. So the title moves from the middle of a section slide to the top of the next and cross-fades
its words on the way, where it used to fade out in one place and in at another. A title wraps as its
column wraps it and draws past its box (`overflow` visible), and since rc-players 4.13.2 each copy
keeps its own size while the box morphs
([yschimke/rc-players#1159](https://github.com/yschimke/rc-players/pull/1159)), so it stays whole
in between; before that it was cut to each width the box passed.

![Deck 4→5, the title morphing: on rc-players 4.13.1 (top), and on 4.13.2 (bottom)](docs/title-morph.png)

A code block moves token by token, as a magic move does. `CodeMorph` diffs each block's tokens
against the same block on the slide before (Heckel's algorithm, as Rahul Ravikumar's
[warp](https://github.com/tikurahul/warp) does): a token both slides show keeps one identity and
glides to where it now sits, the rest fade. A line both slides show alike stays one element; a line
that changed fades as a line while its tokens move by themselves. Only refract's `components` code
renderer is read; a `canvas` block is one drawing and still fades whole.

![examples/code-morph 1→2 and 2→3 at 0, 0.1, 0.2 and 0.8 s](docs/code-morph.png)

![The deck's two graph slides and a dashed one, live (left) beside json2rc's compile (right)](docs/live-graphs.png)

![Deck 7→8 at 0, 0.2 and 0.3 s and settled: live mode (top), the edited variant with --live (bottom)](docs/graph-glide.png)

## Not yet

- A slide refract built with a transition of its own (`:: same`, `--transitions`) is played as its
  final state: live mode takes the slide's tree and leaves out the baked animation and the
  previous slide, since it animates the change itself. A push keeps only the incoming slide
  (before and after, on a deck built with `style = "push"` and footer chrome):

  ![Push transition and footer chrome: before, then after](docs/push-and-chrome.png)
- `alignByBaseline` and anything else in the JSON that `LiveSlide` does not recognise.
- Notes, the presenter view and the overview belong to the main player only.

## Variant: the transition written into the document

A second way to get there, also experimental and also opt-in: no composition, and no transition in
the player. `EditedTransition.kt` takes the two compiled slides of a change (`refract.py <deck>`,
no `--transitions`) and has rc-players' edit library (`rc-player-edit`, `combineAsStates`) write
one document holding both as the two branches of a `StateLayout`: the second slide's ids moved
clear of the first's, definitions both carry kept once, and every text or image the two show
exactly once given one animation id, so it moves rather than fades. The player opens that
document on the slide being left, the host sets its named state (`USER:refractSlide`) to 1, and
the player animates the `StateLayout` to the slide reached. Back is the same with the slides
swapped; nothing in it is specific to direction.

```bash
cd cmp-player && ./gradlew -Prefract.live :live:runEdited --args="../examples/deck"
```

Compiled slides share almost nothing to pair, so most changes cross-fade. With `--live` the
slides are composed as live mode composes them (`captureSlide`, from `refract.py <deck> --json`),
each element under its key's explicit id, and the combined document also pairs every component
both slides carry under the same id: a graph's nodes and their glow move between the two graph
slides as they do in live mode. Each lifted node is placed by padding on a box around it rather
than an offset, because an offset moves what a component draws but not its bounds, and a
`StateLayout`'s shared element animates its bounds (with an offset it shrank to nothing
mid-move). And each draws in proportion to its canvas's `width` and `height`: while it moves, the
copy it leaves and the copy it reaches are both laid out at the size in between, and drawn at
fixed points they showed as two boxes.

```bash
cd cmp-player && ./gradlew -Prefract.live :live:runEdited --args="../examples/deck --live"
```

`EditedTransitionRenderTest` plays every change of both example decks, forwards and back, to
`live/build/live-render/<deck>/edited/`, both host-switched (`NN-MM.png`) and self-playing
(`self-NN-MM.png`). Three of the deck's, each strip at 0.1 s steps: 12→13 and 2→1 host-switched,
9→10 switching itself:

![Edited transitions: 12→13, 9→10 self-playing, and 2→1](docs/edited-transitions.png)

What it shows, on rc-players 4.13.2:

- Every change opens on the slide it leaves and settles on the slide it reaches, images included:
  24 in the deck, 16 in the tutorial. (Before 4.12.0 the slide reached lost its bitmaps, and
  combining a slide with a large image took seconds and a gigabyte:
  [yschimke/rc-players#1150](https://github.com/yschimke/rc-players/pull/1150).)
- `selfPlaying()` rewrites the state into refract's own clock switch
  (`min(floor(animTime * 6), 1)`), so the document changes by itself in any player, with no host;
  RcComposePlayer advances it since 4.12.0
  ([yschimke/rc-players#1149](https://github.com/yschimke/rc-players/pull/1149), which also
  plays refract's own `--transitions` crossfades in the main player).
- From the compiled slides it cross-fades: `combineAsStates` matches only a text or image that
  appears exactly once on both slides, and refract's slides share almost none (titles differ,
  bullets are inline text runs). Composed live (`--live`), the graph slides' nodes move:
  `EditedTransitionRenderTest.graphNodesMoveWhenComposedLive` pairs them and writes
  `edited/live-07-08.png`.

## Running it

It uses rc-players from Maven Central: rc-player-compose 4.13.2, the main player's version, and
rc-creation-bridge and rc-player-edit 4.12.0, which has `RcVersionTransition`
([yschimke/rc-players#1148](https://github.com/yschimke/rc-players/pull/1148)). A release
publishes only the modules that changed, so those two stay at the release that last changed
them (`rc-live` in `gradle/libs.versions.toml`).

Build the deck's JSON, then play it:

```bash
python3 refract.py examples/deck --json
```

```bash
cd cmp-player && ./gradlew -Prefract.live :live:run --args="../examples/deck"
```

`→` / space forward, `←` back, `Home` / `End`, `T` switches the transition off and on, `Q` quits.
`-Prefract.rcPlayersVersion=…` picks another rc-players version, looking in mavenLocal too (for a
snapshot published from an rc-players checkout).

`./gradlew -Prefract.live :live:test` renders both example decks headlessly to
`live/build/live-render/<deck>/`: each slide beside its compiled `.rc`, and a strip of every slide
change, forward through the deck and back. `-Prefract.root=<dir>` renders the decks under
`<dir>/examples/` instead, for instance a copy built with another transition style.
