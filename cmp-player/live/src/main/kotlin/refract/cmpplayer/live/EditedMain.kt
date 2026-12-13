package refract.cmpplayer.live

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ee.schimke.composeai.rcplayer.compose.RcComposePlayer
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import ee.schimke.composeai.rcplayer.runtime.RcNamedValue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * EXPERIMENTAL, the edited variant: `./gradlew -Prefract.live :live:runEdited --args="../examples/deck"`.
 *
 * Plays the deck's compiled slides (`refract.py <deck>`, no `--transitions`). Each slide change is
 * one document [editedTransition] writes from the slide shown and the slide to show; the player
 * opens it on the first and the host then switches it to the second, which the player animates.
 * Back is the same with the two slides the other way round.
 *
 * With `--live` the slides are composed live from the deck's JSON (`refract.py <deck> --json`)
 * instead ([captureSlide]): every element is keyed, so a graph node both slides show moves.
 *
 * `→` / space forward, `←` back, `Home` / `End`, `Q` quits.
 */
fun main(args: Array<String>) {
  val path = File(args.firstOrNull { !it.startsWith("--") } ?: ".")
  val out = if (File(path, "deck.json").isFile) path else File(path, "out")
  val manifest = Json.parseToJsonElement(File(out, "deck.json").readText()).jsonObject
  val width = manifest["width"]!!.jsonPrimitive.content.toInt()
  val height = manifest["height"]!!.jsonPrimitive.content.toInt()
  // A slide that is only a video has its movie for a file: not a document, so not played here.
  val compiled =
    manifest["slides"]!!.jsonArray
      .map { File(out, it.jsonObject["file"]!!.jsonPrimitive.content) }
      .filter { it.name.endsWith(".rc") }
  val live = if ("--live" in args) LiveDeck.load(path) else null
  val cache = HashMap<Int, ByteArray>()
  // A slide's document: its compile, or composed live once and kept.
  fun slideBytes(i: Int): ByteArray =
    synchronized(cache) {
      cache.getOrPut(i) {
        if (live == null) compiled[i].readBytes()
        else runBlocking { captureSlide(live.slides[i], width, height) }
      }
    }
  val count = live?.slides?.size ?: compiled.size
  application {
    var slide by remember { mutableIntStateOf(0) }
    // What is shown: a slide on its own, or a change written as one document.
    var shown by remember { mutableStateOf(Shown(slideBytes(0), switch = false)) }
    var previous by remember { mutableIntStateOf(0) }
    LaunchedEffect(slide) {
      if (slide == previous) return@LaunchedEffect
      val from = previous
      previous = slide
      shown =
        withContext(Dispatchers.IO) {
          runCatching { Shown(editedTransition(slideBytes(from), slideBytes(slide)), switch = true) }
            .getOrElse { Shown(slideBytes(slide), switch = false) }
        }
    }
    Window(
      onCloseRequest = ::exitApplication,
      title = "${path.name} — edited${if (live != null) " live" else ""} — ${slide + 1}/$count",
      state = rememberWindowState(size = DpSize(1280.dp, 760.dp)),
      onKeyEvent = { event ->
        if (event.type != KeyEventType.KeyDown) return@Window false
        when (event.key) {
          Key.DirectionRight,
          Key.Spacebar,
          Key.PageDown -> slide = (slide + 1).coerceAtMost((count - 1))
          Key.DirectionLeft,
          Key.Backspace,
          Key.PageUp -> slide = (slide - 1).coerceAtLeast(0)
          Key.MoveHome -> slide = 0
          Key.MoveEnd -> slide = (count - 1)
          Key.Q,
          Key.Escape -> exitApplication()
          else -> return@Window false
        }
        true
      },
    ) {
      LiveFrame(width, height, Modifier.fillMaxSize()) {
        key(shown) {
          val values = remember { mutableStateMapOf<String, RcNamedValue>(EDITED_STATE to RcNamedValue.Integer(0)) }
          if (shown.switch) {
            // One frame on the slide left, then to the slide reached.
            LaunchedEffect(Unit) {
              withFrameNanos {}
              withFrameNanos {}
              values[EDITED_STATE] = RcNamedValue.Integer(1)
            }
          }
          RcComposePlayer(shown.bytes, Modifier.fillMaxSize(), theme = RcPlayerTheme.Light, namedValues = values)
        }
      }
    }
  }
}

private class Shown(val bytes: ByteArray, val switch: Boolean)
