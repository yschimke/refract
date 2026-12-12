package refract.cmpplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import kotlinx.coroutines.delay

private val Panel = Color(0xFF16181D)
private val Muted = Color(0xFF9AA0AA)
private val Accent = Color(0xFF4FB3E8)

/** A slide's bytes, read from [source] and read again when the deck is rebuilt. */
@Composable
fun rememberSlideBytes(source: DeckSource, file: String?, revision: Int): State<ByteArray?> =
  produceState<ByteArray?>(null, source, file, revision) {
    // A video slide's file is the movie: not a document, and not worth reading.
    value = file?.takeIf { it.endsWith(".rc") }?.let { runCatching { source.slide(it) }.getOrNull() }
  }

/**
 * The audience's view: the current slide filling the window, or the overview grid while it is
 * open. Slides animate their own way in — refract builds the transition into each one — so this
 * only swaps documents.
 */
@Composable
fun SlideShow(source: DeckSource, state: DeckState, modifier: Modifier = Modifier) {
  val deck = state.deck
  val slide = state.slide
  val bytes by rememberSlideBytes(source, slide?.file, state.revision)
  // Read the next slide ahead, so moving on is a decode, not a disk read.
  rememberSlideBytes(source, state.nextSlide?.file, state.revision)
  Box(modifier.background(Color.Black)) {
    if (state.overview) {
      Overview(source, state, Modifier.fillMaxSize())
    } else {
      SlideFrame(
        bytes,
        deck.width,
        deck.height,
        Modifier.fillMaxSize(),
        playKey = state.index to state.revision,
        slide = slide,
      )
    }
    // Over the overview too: a blanked screen shows the audience nothing until it is unblanked.
    when (state.blank) {
      Blank.Black -> Box(Modifier.fillMaxSize().background(Color.Black))
      Blank.White -> Box(Modifier.fillMaxSize().background(Color.White))
      Blank.None -> Unit
    }
    if (state.typed.isNotEmpty()) {
      BasicText(
        "→ ${state.typed}",
        Modifier.align(Alignment.BottomEnd)
          .padding(24.dp)
          .background(Panel.copy(alpha = 0.85f))
          .padding(horizontal = 14.dp, vertical = 8.dp),
        style = TextStyle(color = Color.White, fontSize = 22.sp),
      )
    }
    if (deck.slides.isEmpty()) {
      BasicText(
        "No slides in ${source.name}. Build the deck first: python3 refract.py <deck>",
        Modifier.align(Alignment.Center),
        style = TextStyle(color = Muted, fontSize = 18.sp),
      )
    }
  }
}

/** Every slide at once, live; click one to go there. */
@Composable
fun Overview(source: DeckSource, state: DeckState, modifier: Modifier = Modifier) {
  val grid = rememberLazyGridState(initialFirstVisibleItemIndex = state.index)
  LazyVerticalGrid(
    columns = GridCells.Adaptive(280.dp),
    modifier = modifier.background(Color(0xFF0D0F12)).padding(12.dp),
    state = grid,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    items(state.deck.slides, key = { it.file }) { slide ->
      val bytes by rememberSlideBytes(source, slide.file, state.revision)
      val current = slide.index == state.index
      Column(
        Modifier.clickable {
            state.goTo(slide.index)
            state.overview = false
          }
          .border(2.dp, if (current) Accent else Color.Transparent)
          .padding(4.dp)
      ) {
        SlideFrame(
          bytes,
          state.deck.width,
          state.deck.height,
          Modifier.fillMaxWidth().aspectRatio(state.deck.width.toFloat() / state.deck.height),
          slide = slide,
        )
        BasicText(
          "${slide.index + 1}. ${slide.title}",
          Modifier.padding(top = 4.dp),
          style =
            TextStyle(
              color = if (slide.isSection) Accent else Color.White,
              fontSize = 13.sp,
              fontWeight = if (slide.isSection) FontWeight.Bold else FontWeight.Normal,
            ),
          maxLines = 1,
        )
      }
    }
  }
}

/**
 * The person talking's view: the slide on screen, the one coming next, the speaker notes, how
 * far through the deck and the section they are, and a talk timer that starts when they leave
 * the first slide.
 */
@Composable
fun PresenterView(
  source: DeckSource,
  state: DeckState,
  modifier: Modifier = Modifier,
  wallClock: () -> String = { "" },
) {
  val deck = state.deck
  val slide = state.slide
  val current by rememberSlideBytes(source, slide?.file, state.revision)
  val next by rememberSlideBytes(source, state.nextSlide?.file, state.revision)
  val notes by
    produceState<String?>(null, slide?.file, state.revision) {
      value = slide?.file?.let { runCatching { source.notes(it) }.getOrNull() }
    }
  val talk = state.talk
  var now by remember { mutableLongStateOf(talk.elapsedSeconds()) }
  // The wall clock is state of its own: before the talk starts, or after a reset, the elapsed time
  // does not change, and nothing else would redraw it.
  var clock by remember { mutableStateOf(wallClock()) }
  LaunchedEffect(Unit) {
    while (true) {
      now = talk.elapsedSeconds()
      clock = wallClock()
      delay(250)
    }
  }
  Column(modifier.background(Color(0xFF0D0F12)).padding(16.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      BasicText(
        "${state.index + 1} / ${deck.slides.size}",
        style = TextStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold),
      )
      Spacer(Modifier.width(16.dp))
      BasicText(
        sectionLabel(deck, slide),
        Modifier.weight(1f),
        style = TextStyle(color = Muted, fontSize = 16.sp),
        maxLines = 1,
      )
      BasicText(clock, style = TextStyle(color = Muted, fontSize = 18.sp))
      Spacer(Modifier.width(24.dp))
      BasicText(
        formatDuration(now),
        Modifier.clickable { talk.reset() },
        style =
          TextStyle(
            color = Accent,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
          ),
      )
    }
    Spacer(Modifier.height(8.dp))
    Progress(deck, state.index, Modifier.fillMaxWidth().height(6.dp))
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Column(Modifier.weight(3f).fillMaxHeight()) {
        Label("Now${if (state.blank != Blank.None) " — screen blanked" else ""}")
        SlideFrame(
          current,
          deck.width,
          deck.height,
          Modifier.fillMaxWidth().aspectRatio(deck.width.toFloat() / deck.height),
          playKey = state.index to state.revision,
          slide = state.slide,
        )
        Spacer(Modifier.height(12.dp))
        Label("Notes")
        Box(Modifier.fillMaxWidth().weight(1f).background(Panel).padding(12.dp)) {
          BasicText(
            if (state.showNotes) notes ?: "No notes." else "Notes hidden (N).",
            Modifier.verticalScroll(rememberScrollState()),
            style =
              TextStyle(
                color = if (notes != null) Color.White else Muted,
                fontSize = 20.sp,
                lineHeight = 28.sp,
              ),
          )
        }
      }
      Column(Modifier.weight(2f).fillMaxHeight()) {
        val upcoming = state.nextSlide
        Label(upcoming?.let { "Next: ${it.title}" } ?: "End of the deck")
        SlideFrame(
          if (upcoming != null) next else null,
          deck.width,
          deck.height,
          Modifier.fillMaxWidth().aspectRatio(deck.width.toFloat() / deck.height),
          playKey = state.index + 1 to state.revision,
          slide = upcoming,
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
          KEYS,
          style = TextStyle(color = Muted, fontSize = 13.sp, lineHeight = 19.sp),
        )
      }
    }
  }
}

@Composable
private fun Label(text: String) {
  BasicText(
    text,
    Modifier.padding(bottom = 6.dp),
    style = TextStyle(color = Muted, fontSize = 14.sp),
    maxLines = 1,
  )
}

/** The deck as a bar, a tick per section and the part already shown filled in. */
@Composable
private fun Progress(deck: Deck, index: Int, modifier: Modifier) {
  val total = deck.slides.size.coerceAtLeast(1)
  Row(modifier.background(Panel)) {
    deck.slides.forEach { slide ->
      Box(
        Modifier.weight(1f)
          .fillMaxHeight()
          .background(
            when {
              slide.isSection -> Color.White
              slide.index <= index -> Accent
              else -> Color.Transparent
            }
          )
      )
    }
    if (total == 0) Spacer(Modifier.weight(1f))
  }
}

private fun sectionLabel(deck: Deck, slide: Slide?): String {
  slide ?: return ""
  val section = deck.sections.lastOrNull { it.index <= slide.index }
  val prefix = section?.let { "§${it.sectionNumber} ${it.title} · " }.orEmpty()
  return prefix + slide.title
}

fun formatDuration(seconds: Long): String {
  val m = seconds / 60
  val s = seconds % 60
  return if (m >= 60) "${m / 60}:${(m % 60).pad()}:${s.pad()}" else "$m:${s.pad()}"
}

private fun Long.pad() = toString().padStart(2, '0')

const val KEYS =
  """→ space   next          ← backspace   previous
shift ← →   by section      home / end    first / last
12 enter    go to slide     tab / G       overview
B / W       blank           N             notes
F           fullscreen      P             presenter
Q           quit"""
