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

![Each example-deck slide composed live (left) beside json2rc's compile of the same JSON (right)](docs/live-vs-compiled.png)

![Slide changes, 0–600 ms: deck 3→4, 4→5, 5→4 (back), tutorial 1→2, 3→4](docs/transitions.png)

## Not yet

- Shaders (the animated background), bitmaps (images and the paths that clip them) and graphs:
  each keeps its space but draws nothing.
- A slide refract built with a transition of its own (`:: same`, `--transitions`) is played as its
  final state: live mode takes the slide's tree and leaves out the baked animation and the
  previous slide, since it animates the change itself. A push keeps only the incoming slide
  (before and after, on a deck built with `style = "push"` and footer chrome):

  ![Push transition and footer chrome: before, then after](docs/push-and-chrome.png)
- `alignByBaseline` and anything else in the JSON that `LiveSlide` does not recognise.
- Titles that change wording fade rather than morph. Identity is by value; refract's `:: same`
  would be the authored way to say two elements are one.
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

`EditedTransitionRenderTest` plays every change of both example decks, forwards and back, to
`live/build/live-render/<deck>/edited/`. Three of the deck's, each strip at 0.1 s steps (the host
switches after the first):

![Edited transitions: 3→4, 5→4 and 12→13](docs/edited-transitions.png)

What it shows so far:

- Every change opens on the slide it leaves and animates: 24 in the deck, 16 in the tutorial.
- It cross-fades. No element moved in either deck: `combineAsStates` matches only a text or image
  that appears exactly once on both slides, and refract's slides share none (titles differ,
  bullets are inline text runs).
- The slide reached loses its bitmaps (12→13 above: the logo's frame stays, the image doesn't
  draw; the title slide's text is a bitmap and goes too). Six of the deck's 24 changes end without
  them. That looks like `combineAsStates` and the second document's bitmaps; to be fixed there.
- Combining is heavy for a slide with a large bitmap: about 4 s and 1 GB of heap for the
  1.4 MB title slide (the render test runs with a 2 GB heap).
- `selfPlaying()` rewrites the state into refract's own clock switch
  (`min(floor(animTime * 6), 1)`), so the document would change by itself in any player, with no
  host. RcComposePlayer does not advance that yet — a `StateLayout` whose index is a float
  expression over the animation clock is not re-evaluated frame by frame, and refract's own
  `--transitions` crossfades stall the same way there — so the host-driven form is the default.

## Running it

It needs an rc-players build with `RcVersionTransition`
([yschimke/rc-players#1148](https://github.com/yschimke/rc-players/pull/1148), not yet released).
Publish a snapshot from an rc-players checkout of that branch:

```bash
cd rc-players && ./gradlew :rc-player-trace:publishToMavenLocal :rc-player-protocol:publishToMavenLocal \
  :rc-player-runtime:publishToMavenLocal :rc-player-edit:publishToMavenLocal \
  :rc-player-edit-stream:publishToMavenLocal :rc-player-compose:publishToMavenLocal \
  :rc-creation-writer:publishToMavenLocal :rc-creation-expression:publishToMavenLocal \
  :rc-creation-compose:publishToMavenLocal :rc-creation-bridge:publishToMavenLocal
```

Build the deck's JSON, then play it:

```bash
python3 refract.py examples/deck --json
```

```bash
cd cmp-player && ./gradlew -Prefract.live :live:run --args="../examples/deck"
```

`→` / space forward, `←` back, `Home` / `End`, `T` switches the transition off and on, `Q` quits.
`-Prefract.rcPlayersVersion=…` picks another rc-players version (default `4.11.1-SNAPSHOT`).

`./gradlew -Prefract.live :live:test` renders both example decks headlessly to
`live/build/live-render/<deck>/`: each slide beside its compiled `.rc`, and a strip of every slide
change, forward through the deck and back. `-Prefract.root=<dir>` renders the decks under
`<dir>/examples/` instead, for instance a copy built with another transition style.
