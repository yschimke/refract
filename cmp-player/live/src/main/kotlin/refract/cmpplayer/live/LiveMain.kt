package refract.cmpplayer.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ee.schimke.composeai.rccreation.bridge.ExperimentalRcCreationApi
import ee.schimke.composeai.rccreation.bridge.rcDocumentStream
import ee.schimke.composeai.rccreation.compose.capture.RemoteCreationDisplayInfo
import ee.schimke.composeai.rcplayer.compose.ExperimentalRcPlayerApi
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import ee.schimke.composeai.rcplayer.compose.RcStreamPlayer
import ee.schimke.composeai.rcplayer.compose.RcVersionTransition
import ee.schimke.composeai.rcplayer.editstream.RcStreamMessage
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext

/**
 * EXPERIMENTAL live mode: `./gradlew -Prefract.live :live:run --args="../examples/deck"`.
 *
 * The deck is one composition ([LiveSlide] of the slide shown), streamed by rc-players'
 * `rcDocumentStream` and played by `RcStreamPlayer` with an `RcVersionTransition`: a slide change
 * is a recomposition, sent as a changeset, and the player animates it, forwards or back. Rebuilding
 * the deck (`refract.py --json`) recomposes the slide shown, so an edit animates in too.
 *
 * `→` / space forward, `←` back, `Home` / `End`, `T` toggles the transition, `Q` quits.
 */
@OptIn(ExperimentalRcCreationApi::class, ExperimentalRcPlayerApi::class)
fun main(args: Array<String>) {
  val path = File(args.firstOrNull { !it.startsWith("--") } ?: ".")
  val start = args.indexOf("--start").takeIf { it >= 0 }?.let { args[it + 1].toInt() - 1 } ?: 0
  val first = LiveDeck.load(path)
  application {
    var deck by remember { mutableStateOf(first) }
    var slide by remember { mutableIntStateOf(start.coerceIn(0, first.slides.lastIndex)) }
    var animate by remember { mutableStateOf(true) }
    // Reload on a rebuild: the composition reads `deck`, so the shown slide recomposes.
    LaunchedEffect(Unit) {
      var seen = LiveDeck.revision(path)
      while (true) {
        delay(1000)
        val now = withContext(Dispatchers.IO) { LiveDeck.revision(path) }
        if (now != seen) {
          seen = now
          runCatching { withContext(Dispatchers.IO) { LiveDeck.load(path) } }
            .onSuccess {
              deck = it
              slide = slide.coerceIn(0, it.slides.lastIndex)
            }
        }
      }
    }
    val upstream = remember { Channel<RcStreamMessage.Upstream>(Channel.UNLIMITED) }
    val downstream = remember {
      rcDocumentStream(
        RemoteCreationDisplayInfo(first.width, first.height, 160),
        upstream.receiveAsFlow(),
        profile = LiveProfile,
        encodePng = LiveImages.encodePng,
      ) {
        deck.slides.getOrNull(slide)?.let { LiveSlide(it) }
      }
    }
    val last = deck.slides.lastIndex
    Window(
      onCloseRequest = ::exitApplication,
      title =
        "${deck.deck.name} — live — ${slide + 1}/${last + 1}" +
          "  ${deck.deck.slides.getOrNull(slide)?.title.orEmpty()}" +
          if (animate) "" else "  (no transition)",
      state = rememberWindowState(size = DpSize(1280.dp, 760.dp)),
      onKeyEvent = { event ->
        if (event.type != KeyEventType.KeyDown) return@Window false
        when (event.key) {
          Key.DirectionRight,
          Key.Spacebar,
          Key.PageDown -> slide = (slide + 1).coerceAtMost(last)
          Key.DirectionLeft,
          Key.Backspace,
          Key.PageUp -> slide = (slide - 1).coerceAtLeast(0)
          Key.MoveHome -> slide = 0
          Key.MoveEnd -> slide = last
          Key.T -> animate = !animate
          Key.Q,
          Key.Escape -> exitApplication()
          else -> return@Window false
        }
        true
      },
    ) {
      LiveFrame(deck.width, deck.height, Modifier.fillMaxSize()) {
        RcStreamPlayer(
          downstream,
          onUpstream = { upstream.trySend(it) },
          transition = if (animate) RcVersionTransition(durationMillis = 600) else RcVersionTransition.None,
          modifier = Modifier.fillMaxSize(),
          theme = RcPlayerTheme.Light,
        )
      }
    }
  }
}

/**
 * [content] laid out at the deck's design size, one document pixel per pixel, and scaled to fit,
 * letterboxed — as the main player's `SlideFrame` does for a slide's bytes.
 */
@Composable
fun LiveFrame(
  designWidth: Int,
  designHeight: Int,
  modifier: Modifier = Modifier,
  background: Color = Color(0xFF0B1220),
  content: @Composable () -> Unit,
) {
  Layout(
    modifier = modifier.background(Color.Black),
    content = {
      Box(Modifier.fillMaxSize().background(background)) {
        CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) { content() }
      }
    },
  ) { measurables, constraints ->
    val w = if (constraints.hasBoundedWidth) constraints.maxWidth else designWidth
    val h = if (constraints.hasBoundedHeight) constraints.maxHeight else designHeight
    val scale = min(w.toFloat() / designWidth, h.toFloat() / designHeight)
    val placeable = measurables.first().measure(Constraints.fixed(designWidth, designHeight))
    val x = ((w - designWidth * scale) / 2f).roundToInt()
    val y = ((h - designHeight * scale) / 2f).roundToInt()
    layout(w, h) {
      placeable.placeWithLayer(x, y) {
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(0f, 0f)
        clip = true
      }
    }
  }
}
