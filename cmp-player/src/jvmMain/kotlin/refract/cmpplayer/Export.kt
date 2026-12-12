package refract.cmpplayer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import java.io.File
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat

/**
 * Slides drawn off screen, without a window: the same [SlideFrame] the player shows, in an
 * [ImageComposeScene] driven by a clock of its own. A slide animates in from the one before it,
 * so it is stepped through [delaySeconds] of real frames before it is captured.
 */
object Export {
  private const val FRAME_NANOS = 1_000_000_000L / 60

  fun renderPng(
    document: ByteArray?,
    designWidth: Int,
    designHeight: Int,
    width: Int = designWidth,
    height: Int = designHeight,
    delaySeconds: Double = 2.0,
    slide: Slide? = null,
  ): ByteArray {
    val scene =
      ImageComposeScene(width, height, Density(1f)) {
        SlideFrame(document, designWidth, designHeight, Modifier.fillMaxSize(), slide = slide)
      }
    try {
      val end = (delaySeconds * 1_000_000_000L).toLong()
      var t = 0L
      while (t < end) {
        scene.render(t)
        t += FRAME_NANOS
      }
      val image = scene.render(end)
      return requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "PNG encode failed" }.bytes
    } finally {
      scene.close()
    }
  }

  /** Every slide of [source] as `NN_<name>.png` under [dir]. Returns the files written. */
  fun images(
    source: DeckSource,
    dir: File,
    width: Int? = null,
    delaySeconds: Double = 2.0,
    progress: (done: Int, total: Int, slide: Slide) -> Unit = { _, _, _ -> },
  ): List<File> = runBlocking {
    val deck = source.deck()
    dir.mkdirs()
    val w = width ?: deck.width
    val h = (w.toLong() * deck.height / deck.width).toInt()
    deck.slides.mapIndexed { i, slide ->
      // A video slide is exported as its card: its file is the movie, not a document.
      val document = if (slide.isDocument) source.slide(slide.file) else null
      val png = renderPng(document, deck.width, deck.height, w, h, delaySeconds, slide)
      val out = File(dir, slide.file.substringAfterLast('/').substringBeforeLast('.') + ".png")
      out.writeBytes(png)
      progress(i + 1, deck.slides.size, slide)
      out
    }
  }
}
