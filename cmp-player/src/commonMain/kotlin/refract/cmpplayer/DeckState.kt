package refract.cmpplayer

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlin.time.TimeSource

/** What the audience sees instead of the slide, `B` and `W` as in refractplayer. */
enum class Blank {
  None,
  Black,
  White,
}

/**
 * Where the talk is: the slide shown and how the person driving it got there. Shared by every
 * window, so the slide window and the presenter window move together and either takes the keys.
 */
@Stable
class DeckState(deck: Deck, start: Int = 0) {
  var deck: Deck by mutableStateOf(deck)
    private set

  private var shown: Int by
    mutableIntStateOf(start.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0)))

  var index: Int
    get() = shown
    private set(value) {
      shown = value
      if (value > 0) talk.start()
    }

  /**
   * The talk's timer, started when the first slide is left. It lives here rather than in a
   * presenter view, so closing and reopening the presenter window keeps the time, and a presenter
   * opened late counts from when the talk started.
   */
  val talk: TalkTimer = TalkTimer().apply { if (shown > 0) start() }

  /**
   * Which way the last move went: +1 forward, -1 back, 0 a jump. The player crossfades either
   * way; a host that animates slides itself can read it.
   */
  var direction: Int by mutableIntStateOf(0)
    private set

  var blank: Blank by mutableStateOf(Blank.None)
  var overview: Boolean by mutableStateOf(false)
  var showNotes: Boolean by mutableStateOf(true)

  /** Digits typed so far, for "type a slide number and press Enter". */
  var typed: String by mutableStateOf("")
    private set

  /** Bumped when the deck is rebuilt on disk, so slide bytes are read again. */
  var revision: Int by mutableIntStateOf(0)
    private set

  val slide: Slide?
    get() = deck.slides.getOrNull(index)

  val nextSlide: Slide?
    get() = deck.slides.getOrNull(index + 1)

  fun goTo(i: Int) {
    if (deck.slides.isEmpty()) return
    val target = i.coerceIn(0, deck.slides.size - 1)
    direction =
      when (target) {
        index + 1 -> 1
        index - 1 -> -1
        else -> 0
      }
    index = target
  }

  fun next() = goTo(index + 1)

  fun previous() = goTo(index - 1)

  /** The next section heading, or the end. */
  fun nextSection() {
    val target = deck.slides.firstOrNull { it.index > index && it.isSection }
    goTo(target?.index ?: deck.slides.lastIndex)
  }

  /**
   * Back a section. From inside a section that goes to its own heading first, the way the C++
   * player does; from a heading, to the one before.
   */
  fun previousSection() {
    val target = deck.slides.lastOrNull { it.index < index && it.isSection }
    goTo(target?.index ?: 0)
  }

  /** A rebuilt deck: keeps the slide number, clamped to the new length. */
  fun reload(newDeck: Deck) {
    deck = newDeck
    index = index.coerceIn(0, (newDeck.slides.size - 1).coerceAtLeast(0))
    revision += 1
  }

  /**
   * Handles one key; true when it was the deck's. [onHostKey] gets the keys a window acts on
   * itself (`F` fullscreen, `P` presenter, `Escape`, `Q`).
   */
  fun onKey(event: KeyEvent, onHostKey: (Key) -> Boolean = { false }): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val digit = digitOf(event.key)
    if (digit != null) {
      typed = (typed + digit).takeLast(4)
      return true
    }
    val handled =
      when (event.key) {
        Key.Enter,
        Key.NumPadEnter -> {
          if (typed.isNotEmpty()) {
            goTo(typed.toInt() - 1)
            overview = false
          } else if (overview) {
            overview = false
          } else {
            next()
          }
          true
        }
        Key.DirectionRight,
        Key.Spacebar,
        Key.PageDown,
        Key.DirectionDown -> {
          if (event.isShiftPressed) nextSection() else next()
          true
        }
        Key.DirectionLeft,
        Key.PageUp,
        Key.DirectionUp,
        Key.Backspace -> {
          if (event.isShiftPressed) previousSection() else previous()
          true
        }
        Key.MoveHome -> {
          goTo(0)
          true
        }
        Key.MoveEnd -> {
          goTo(deck.slides.lastIndex)
          true
        }
        Key.B -> {
          blank = if (blank == Blank.Black) Blank.None else Blank.Black
          true
        }
        Key.W -> {
          blank = if (blank == Blank.White) Blank.None else Blank.White
          true
        }
        Key.Tab,
        Key.G,
        Key.V -> {
          overview = !overview
          true
        }
        Key.N -> {
          showNotes = !showNotes
          true
        }
        Key.Escape ->
          if (overview) {
            overview = false
            true
          } else onHostKey(event.key)
        else -> onHostKey(event.key)
      }
    typed = ""
    return handled
  }

  private fun digitOf(key: Key): Int? =
    when (key) {
      Key.Zero, Key.NumPad0 -> 0
      Key.One, Key.NumPad1 -> 1
      Key.Two, Key.NumPad2 -> 2
      Key.Three, Key.NumPad3 -> 3
      Key.Four, Key.NumPad4 -> 4
      Key.Five, Key.NumPad5 -> 5
      Key.Six, Key.NumPad6 -> 6
      Key.Seven, Key.NumPad7 -> 7
      Key.Eight, Key.NumPad8 -> 8
      Key.Nine, Key.NumPad9 -> 9
      else -> null
    }
}

/** Elapsed time since [start], until [reset]. */
class TalkTimer {
  private var started: TimeSource.Monotonic.ValueTimeMark? = null

  fun start() {
    if (started == null) started = TimeSource.Monotonic.markNow()
  }

  fun reset() {
    started = null
  }

  fun elapsedSeconds(): Long = started?.elapsedNow()?.inWholeSeconds ?: 0
}
