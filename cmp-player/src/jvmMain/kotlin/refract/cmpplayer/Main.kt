package refract.cmpplayer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

private const val USAGE =
  """usage: refract-cmp-player <deck | out/ | slide.rc> [options]

  --presenter        open the presenter window as well
  --fullscreen       start the slide window fullscreen
  --start N          start on slide N (1-based)
  --images <dir>     write one PNG per slide into <dir> and exit
  --width W          width of --images output (default: the deck's design width)
  --export-delay S   seconds each slide animates before capture (default 2)
  --no-watch         do not reload when the deck is rebuilt

A deck is the folder with slides.md in it; its out/ is played. Build it first with
  python3 refract.py <deck>
"""

private class Options(
  val path: File,
  val presenter: Boolean,
  val fullscreen: Boolean,
  val start: Int,
  val images: File?,
  val width: Int?,
  val exportDelay: Double,
  val watch: Boolean,
)

private fun parse(args: Array<String>): Options {
  var path: File? = null
  var presenter = false
  var fullscreen = false
  var start = 1
  var images: File? = null
  var width: Int? = null
  var delay = 2.0
  var watch = true
  val it = args.iterator()
  fun value(flag: String): String =
    if (it.hasNext()) it.next() else fail("$flag needs a value")
  while (it.hasNext()) {
    when (val arg = it.next()) {
      "--presenter" -> presenter = true
      "--fullscreen" -> fullscreen = true
      "--start" -> start = value(arg).toInt()
      "--images" -> images = File(value(arg))
      "--width" -> width = value(arg).toInt()
      "--export-delay" -> delay = value(arg).toDouble()
      "--no-watch" -> watch = false
      "-h",
      "--help" -> {
        print(USAGE)
        exitProcess(0)
      }
      else -> if (arg.startsWith("-")) fail("unknown option $arg") else path = File(arg)
    }
  }
  return Options(
    path ?: fail("no deck given"),
    presenter,
    fullscreen,
    start,
    images,
    width,
    delay,
    watch,
  )
}

private fun fail(message: String): Nothing {
  System.err.println("refract-cmp-player: $message\n")
  System.err.print(USAGE)
  exitProcess(2)
}

fun main(args: Array<String>) {
  val options = parse(args)
  if (!options.path.exists()) fail("${options.path} does not exist")
  val source = FileDeckSource(options.path)
  val deck = runBlocking { source.deck() }
  if (deck.slides.isEmpty()) {
    val hint = source.deckDir?.let { "\n  python3 refract.py $it" }.orEmpty()
    fail("no slides in ${source.outDir}$hint")
  }

  options.images?.let { dir ->
    val files =
      Export.images(source, dir, options.width, options.exportDelay) { done, total, slide ->
        System.err.println("progress: $done/$total ${slide.file}")
      }
    println("wrote ${files.size} images to $dir")
    exitProcess(0)
  }

  val clock = DateTimeFormatter.ofPattern("HH:mm")
  application {
    val state = remember { DeckState(deck, options.start - 1) }
    var presenter by remember { mutableStateOf(options.presenter) }
    val slideWindow =
      rememberWindowState(
        size = DpSize(1280.dp, 720.dp),
        placement = if (options.fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating,
      )

    if (options.watch) {
      LaunchedEffect(source) {
        var seen = source.revision()
        while (true) {
          delay(1000)
          val now = source.revision()
          if (now != seen) {
            seen = now
            runCatching { source.deck() }.onSuccess(state::reload)
          }
        }
      }
    }

    val hostKeys: (Key) -> Boolean = { key ->
      when (key) {
        Key.F -> {
          slideWindow.placement =
            if (slideWindow.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating
            else WindowPlacement.Fullscreen
          true
        }
        Key.Escape -> {
          if (slideWindow.placement == WindowPlacement.Fullscreen) {
            slideWindow.placement = WindowPlacement.Floating
            true
          } else false
        }
        Key.P -> {
          presenter = !presenter
          true
        }
        Key.Q -> {
          exitApplication()
          true
        }
        else -> false
      }
    }

    Window(
      onCloseRequest = ::exitApplication,
      state = slideWindow,
      title = "${state.deck.name} — ${state.index + 1}/${state.deck.slides.size} ${state.slide?.title.orEmpty()}",
      onKeyEvent = { state.onKey(it, hostKeys) },
    ) {
      SlideShow(source, state, Modifier.fillMaxSize())
    }

    if (presenter) {
      Window(
        onCloseRequest = { presenter = false },
        state = rememberWindowState(size = DpSize(1200.dp, 800.dp)),
        title = "${state.deck.name} — presenter",
        onKeyEvent = { state.onKey(it, hostKeys) },
      ) {
        PresenterView(
          source,
          state,
          Modifier.fillMaxSize(),
          wallClock = { LocalTime.now().format(clock) },
        )
      }
    }
  }
}
