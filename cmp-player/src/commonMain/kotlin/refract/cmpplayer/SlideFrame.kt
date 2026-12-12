package refract.cmpplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import ee.schimke.composeai.rcplayer.compose.RcComposePlayer
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One slide, laid out at the deck's design size and scaled to fit whatever space it is given,
 * letterboxed in the middle.
 *
 * A refract slide is authored at a fixed size (1600×900 by default). Handed a bigger or smaller
 * canvas, the player would reflow it to that canvas — the chrome moves out to the new edges
 * while titles and figures keep their authored sizes. Laying it out at its own size, at a density
 * of one document pixel per pixel, and scaling the drawing is what the C++ and web players do too.
 */
@Composable
fun SlideFrame(
  document: ByteArray?,
  designWidth: Int,
  designHeight: Int,
  modifier: Modifier = Modifier,
  /** A key that restarts the slide's own animation when it changes, e.g. the slide index. */
  playKey: Any? = document,
  letterbox: Color = Color.Black,
  /**
   * The slide [document] is, when known. A slide that is only a video has its movie for a file,
   * not a document: it is shown as a card naming the video, never handed to the player.
   */
  slide: Slide? = null,
) {
  Layout(
    modifier = modifier.background(letterbox),
    content = {
      Box(Modifier.fillMaxSize()) {
        if (slide != null && !slide.isDocument) {
          VideoCard(slide)
        } else if (document != null) {
          CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
            key(playKey) {
              RcComposePlayer(
                document,
                modifier = Modifier.fillMaxSize(),
                // Slides carry their own colours; the platform's dark mode is not the deck's.
                theme = RcPlayerTheme.Light,
              )
            }
          }
        }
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

/**
 * A slide that is only a video, which refract hands a viewer to play directly. This player does
 * not play video: it names the slide and its movie where the slide would be.
 */
@Composable
private fun VideoCard(slide: Slide) {
  Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      BasicText("▶", style = TextStyle(color = Color(0xFF4FB3E8), fontSize = 160.sp))
      BasicText(
        slide.file.substringAfterLast('/'),
        style = TextStyle(color = Color.White, fontSize = 48.sp),
      )
      BasicText(
        "A video slide: refract's viewer plays it; this player does not yet.",
        style = TextStyle(color = Color(0xFF9AA0AA), fontSize = 32.sp),
      )
    }
  }
}
