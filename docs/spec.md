# refract: formats and the document chain

What refract reads, what it writes, and what a player of its output has to do. The README and
the player's README explain how to *use* each piece; this is the contract between them, for
anyone writing a second player, a tool over `out/`, or a change to the build.

Where the code is the definition, this says which code. "Must" is a rule a player or tool that
reads refract's output relies on; anything else is description of what refract does today.

```
<deck>/slides.md ─┐
<deck>/settings.toml ─┼─► refract.py ─► one component-JSON document per slide ─► json2rc ─► out/NN_slug.rc
<deck>/includes/ ─┘                    out/deck.json, out/*.rc.notes, out/media/
```

## 1. Input: a deck

A deck is a directory:

| Path | Required | What it is |
|---|---|---|
| `slides.md` | yes | the slides, in the grammar below |
| `settings.toml` | no | theme, fonts, authors/speakers, transitions, reveal, chrome, shaders — [`README.md` § settings.toml](../README.md#settingstoml) |
| `shader.sksl` (or any `.sksl` settings name) | no | a background or transition shader |
| `includes/` | no | images, sub-decks (`includes/<name>/slides.md`), `.rc` and `.json` documents, video |
| `voice/` | no | recorded narration, written by the player, not read by the build |

### 1.1 `slides.md`

The full grammar, with every block, is [`README.md` § Markdown grammar](../README.md#markdown-grammar).
The parts every tool must agree on:

- **Slides.** A line that is exactly `---` ends one `---`-separated *block* and starts the next.
  The split is a plain line split with **no awareness of code fences**; that is deliberate, and
  the block numbering (`src_index`, §2.2) counts these blocks, from 0. A tool that numbers blocks
  any other way edits the wrong slide. `refractkit/chunks.py` is the one implementation; tools
  call it rather than re-split.
- **The `::` line.** The first line of a block, if it starts with `::`, is its metadata:

  ```
  :: <type> [flags…] [@author] [: <speaker-or-param>] [[ratio]] [key=value…]
  ```

  The words allowed there (types, flags, keys, include options) are defined in
  `refractkit/meta.py` and `render.SLIDE_TYPES`; the editor's completion reads the same
  tables. Types: `title`, `section`, `content` (the default), `split`, `max`, `include`,
  `outline`, `agenda`, plus `same` (continue the previous slide, §4.1) and `as` (`:: as : <preset>`,
  a theme preset).
- **One block can become several slides.** `steps`/`fragment` (one slide per revealed bullet),
  `scroll=N` (scroll pages) and stagger steps expand a block into consecutive slides that share
  its `src_index`. `skip` removes a block before numbering. `include` splices another deck's
  slides in place. So the slide count is not the block count, and only `out/deck.json` (§2.2)
  maps one to the other.
- **Within a block**: the first `# heading` is the title; an `*italic*` line under it the
  subtitle; `+++` separates columns; `===` stacks bands; `???` starts speaker notes, which run to
  the end of the block. Everything else is content blocks, in order.

## 2. Output: `out/`

| Path | What it is |
|---|---|
| `NN_slug.rc` | one compiled RemoteCompose document per slide (§3) |
| `NN_slug.mp4` (or the video's own extension) | a *passthrough* slide: a slide that is only a video is copied, not compiled |
| `NN_slug.rc.notes` | that slide's speaker notes, plain text; present only when it has some |
| `media/` | documents and videos embedded in slides, loaded by name by the player's hosts. Never a slide |
| `deck.json` | the deck outline and provenance (§2.2) |
| `notes.md` | every slide's notes in one file, for reading |
| `json/NN_slug.json` | the component JSON each `.rc` was compiled from; kept only with `--json` |
| `.refract-cache.json`, `.refract-history.json`, `.refract-session.json`, `timing.json` | build cache, undo history, the player's window layout, a rehearsal trace. Private to the tools that write them |

At the end of a build, files of the kinds refract generates that this build did not produce
are removed (`buildcache.prune`), so a renamed or deleted slide's `.rc` does not linger: the
slide files in `out/` are exactly the deck. Files a user put there are left alone.

### 2.1 Slide file names

`NN_slug` (`refract.py:slug`): `NN` is the 1-based slide number, zero-padded to at least two
digits and to the width of the slide count; `slug` is the title (or the slide's type, or
`slide`) lower-cased, every run of other characters turned into `_`, at most 40 characters.
Sorting the names sorts the slides. The number is part of the name, so moving a slide renames
it and every slide after it.

### 2.2 `deck.json`

Written by `refract.py` after every build; read by `refractkit/manifest.py` and both players.

```jsonc
{
  "version": 1,
  "deck": "deck",                 // the deck directory's name
  "deck_dir": "..",               // the deck directory, relative to out/
  "width": 1600, "height": 900,   // the slide size every document is laid out at
  "build": {"transitions": true, "debug": false},  // the options to repeat on a rebuild
  "authors": {"Nico": "#FF7043"}, // optional: [authors] colours
  "default_font": "Inter",        // optional: [font] default_family
  "slides": [ /* one record per slide, in play order */ ]
}
```

A slide record:

| Key | Type | Always | Meaning |
|---|---|---|---|
| `index` | int | yes | 0-based position in the deck |
| `file` | string | yes | the file in `out/` that plays it: an `.rc`, or a passthrough video |
| `type` | string | yes | the slide type it was rendered as |
| `title` | string | yes | its title, or `""` |
| `notes` | bool | yes | whether a `.rc.notes` sidecar exists |
| `section` | int | no | the section number, on a slide that starts a section |
| `duration` | number | no | seconds planned for the section this slide starts (`:: section duration=`) |
| `plan` | `{duration, title}` | no | the same for an included sub-deck (`:: include … duration=`) |
| `author` | string | no | `@author` |
| `speaker` | string | no | the `: <speaker>` parameter |
| `theme` | string | no | the preset of an `:: as <preset>` slide (instead of `speaker`) |
| `src` | string | no | the markdown file the slide came from, relative to `deck_dir` |
| `src_index` | int | no | its `---` block within `src` (§1.1) |
| `src_via` | `[{src, src_index}]` | no | for an included slide, the `:: include` blocks that brought it in, outermost first |

**Play order is the order of `slides`.** A player must not need `deck.json` to play: without
it, the `.rc` and video files in `out/`, sorted by name, are the deck, with titles taken from
the slugs. It loses sections, notes flags and every kind of editing, not playback.

## 3. A slide document

Each slide is one component-JSON document, compiled by `json2rc` (the AndroidX
RemoteCompose JSON format; the compiler is `json2rc/`) into the `.rc`. Players play the `.rc`.
The JSON matters to tools that read `out/json/`, and to live mode (§5.1), which plays it directly.

### 3.1 Shape

```jsonc
{
  "header": {
    "width": 1600, "height": 900,
    "contentDescription": "the slide's title",   // or "Slide N"
    "profiles": 512                              // optional, see below
  },
  "root": { /* the tree */ }                     // a static slide
  // or, for a slide that animates in:
  "root": [
    {"type": "variable", "name": "__sp", "vtype": "float", "value": "<expression>"},
    {"type": "variable", "name": "__st", "vtype": "float", "value": "<expression>"},
    { /* the tree */ }
  ]
}
```

- **`root`** is an object (the tree) or an array: `variable` declarations, then one tree. The
  tree is the last element that is not a `variable`.
- **`profiles`** is a bitmask set only when needed (`render._finalize`): `512` (ANDROIDX) when the
  document draws a shader; `513` (ANDROIDX | EXPERIMENTAL) when it has a `flow` (wrapped
  inline-styled text) or a `custom` component.
- **Variables** are float expressions over `animTime` (seconds since the document started
  playing) and other variables (`$name`). Every entrance animation is a function of
  `animTime`, so a document animates by itself; the player supplies only the clock.
- **Nodes** refract writes: layouts `box`, `column`, `row`, `flow`, `spacer`, `stateLayout`,
  `text`, `canvas` (with draw commands: `drawrect`, `drawroundrect`, `drawline`, `drawcircle`,
  `drawsector`, `drawpath` with `pathcreate`/`pathappend*`, `drawbitmap`/`addbitmap`,
  `drawtextanchored`, `drawtextrun`, `cliprect`/`clippath`, `save`, `paint`), and `custom`.
  Modifier values (offset, alpha, size, …) may be expressions as well as numbers.
- **Code blocks** (the default `components` renderer in `highlight.py`) are a `column` of `row`s,
  one per line, each token a `text` with a monospace `fontFamily`. The `canvas` renderer draws the
  block as one canvas instead.
- **Images** are files in the JSON and bytes in the `.rc`. refract writes an image as an
  `addbitmap` command whose `image` is the file's absolute path (`images.render_image`), and
  `json2rc` embeds the file's bytes into the `.rc`. So a compiled `.rc` is self-contained (the
  C++ viewer only renders inline images), but a document in `out/json/` is not: it depends on
  the deck's files staying where they were, which is why the build cache fingerprints every file
  a document names (`buildcache.referenced_files`). Embedded documents and videos are the
  exception in both forms: they stay files under `out/media/` (§3.2).

### 3.2 Custom components

A `custom` node (op 93) is drawn by a native host in the player, chosen by its `config`
string:

```
<kind>:<src>[#key=value&key=value…]
```

| Kind | `src` | Host |
|---|---|---|
| `video` | `media/<file>` | plays the video in place |
| `rc` | `media/<file>.rc` | an embedded RemoteCompose document |
| `web` | a URL | a web view |
| `camera` | a device | the presenter's camera feed |

`src` is relative to the slide's directory. Options include `fit`, `crop` (`l,t,r,b`), `zooms`/`zoomdur`,
`gate=<s>` (do not paint until `animTime` passes it), and for embedded documents the
cross-slide options `persist`, `step`, `stepid`, `timeid` ([`README.md` § Slide-driven embedded
documents](../README.md#slide-driven-embedded-documents)). A host that does not know a kind
draws nothing.

## 4. The chain

The slides are separate documents, but every slide after the first is built *knowing the one
before it*: the entrance animation is baked into the incoming slide's document. A player only
swaps documents.

### 4.1 Which document a slide gets

`refract.py:render_slide` decides, in this order (`prev` is the previous slide, §4.2):

| Kind | When | Root variables | How it animates |
|---|---|---|---|
| stagger step | a stagger reveal step | none | static; the newly revealed embed fades in by itself |
| scroll page | a `scroll=N` page after the first | `__sp`, `__st` | the content window slides from the previous page's offset to this one's |
| `:: same` / reveal step | `:: same`, or a `steps` bullet after the first, and there is a `prev` | `__sp`, `__st` | content both slides show stays put; new content fades or slides in; removed content collapses out (`samematch.py`) |
| graph morph | `--transitions`, and this slide and `prev` are both a graph | `__gp`, `__gt` | nodes matched by dot id glide and resize; edges morph; the rest fade |
| push | `--transitions`, style `push`/`slide`, or `slide-up`/`push-up` | `__pp`, `__pt` | `prev`'s tree and this one's in two `box`es offset by expressions, one slide width (or height) apart |
| crossfade | `--transitions`, any other style except `none` | `__t` | a `stateLayout` of `[prev's tree, this tree]` whose index `__t` flips to 1 after ⅙ s; the state change crossfades |
| static | no `prev`, `--transitions` off, or `transition=none` | none | its own reveal only |

The progress expressions are in `render.py` (`TRANSITION_EXPR`, `PUSH_*`, `GRAPH_*`,
`_same_exprs`): each runs from 0 to 1 over the transition's duration after a short delay, and its
eased partner (`__pt`, `__gt`, `__st`) is a cubic ease-out of it.

### 4.2 `prev`

- `prev` is the slide just before this one **in the built deck** (after includes, steps and
  skips), with its own per-slide theme.
- The first slide has none. Neither does a slide after a passthrough (a lone video or a lone
  prebuilt `.rc`), which are copied rather than rendered.
- The copy of `prev` inside a document is a re-render of it, not its document: laid out as it
  settled (no reveal), with its own theme, without web pages or videos (`_no_web`), and with
  every `custom` node removed (`_strip_customs`), since a host paints its node whichever state is
  showing.
- A push between slides with the same background draws the background once, behind both, rather
  than sliding it.
- A `freeze` slide gates its embeds (`gate=`) and lays a still of itself over them that fades out,
  so the entrance moves a picture rather than live content.

### 4.3 Consequences

- **A slide's document depends on the one before it.** Editing slide N rebuilds N+1 with
  `--transitions`; moving a slide rebuilds everything from the move on (page numbers and the
  progress bar are drawn into each document too). The build cache fingerprints the generated
  JSON, so this falls out without tracking it.
- **Transitions run forwards only.** Going back from N+1 to N shows N's own document, which plays
  N's entrance from N−1, not N+1's in reverse.
- **The first frame of a document is `prev`'s last.** A transition document at `animTime = 0`
  draws the previous slide as it settled, so swapping documents is seamless.

## 5. What a player must do

1. **Order** the slides by `deck.json`'s `slides`, or by file name without it.
2. **Lay a slide out at the deck size** (`header.width × height`, one document pixel per
   pixel) and scale the drawing to the window, letterboxed. A slide never reflows to the window.
3. **Start each document's clock at 0 when it is shown**, forwards or backwards, so its entrance
   plays. `R` (reload) restarts it.
4. **Play a passthrough video** as the slide.
5. **Provide the hosts** for the `custom` kinds it supports (§3.2) and resolve `media/` against
   `out/`. Keep a `persist` document alive across consecutive slides that embed it, and write
   `step`/time into its `stepid`/`timeid` variables each frame.
6. **Show notes** from `NN_slug.rc.notes`.
7. **Pick up rebuilds**: when `out/` changes, read the deck again and keep the current slide
   number.

### 5.1 Live mode

`cmp-player`'s experimental live mode ([`cmp-player/live/README.md`](../cmp-player/live/README.md))
plays the same decks differently. It reads `out/json/` (build with `--json`) and composes each
slide itself, then animates between slides by matching elements across them instead of
playing the baked transitions:

- From an array root it takes the tree (the last non-variable element) and *settles* it: every
  expression that reads only the transition's variables takes its value at progress 1, and what
  that leaves invisible (alpha 0, no size, a slide-width away) is dropped.
- From a `stateLayout` it takes the last child: the incoming slide. The outgoing copy is never
  read, for matching or otherwise.
- Elements are matched across slides by identity: the title by `contentDescription`, other text
  by its words, graph nodes by dot id, and code tokens by a diff of each code block against the
  same block on the slide before (`CodeMorph.kt`).

So live mode depends on the baked documents settling to the same tree a static build of that
slide would give. That holds by construction (§4.1 builds both from `build_slide_root`).

## 6. Not specified

- The component JSON is whatever `refractkit/render.py` writes and `json2rc` accepts; there is no
  schema. §3.1 lists what is used today.
- Variable names beginning `__` are refract's; nothing reserves them in the format.
- Expression syntax and `animTime` semantics are RemoteCompose's, not refract's.
- The order in which a player loads, caches or pre-renders documents is its own business.
