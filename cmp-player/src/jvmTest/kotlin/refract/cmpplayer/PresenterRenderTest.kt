package refract.cmpplayer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import java.io.File
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume.assumeTrue
import kotlin.test.Test

/** The presenter and overview views of the tutorial deck, drawn to `build/render/` to look at. */
class PresenterRenderTest {
  private val root = File(System.getProperty("refract.root") ?: "..")
  private val renderDir = File(System.getProperty("render.dir") ?: "build/render")

  @Test
  fun presenterAndOverview() {
    val deckDir = File(root, "examples/tutorial")
    assumeTrue(File(deckDir, "out/deck.json").isFile)
    val source = FileDeckSource(deckDir)
    val deck = runBlocking { source.deck() }
    val state = DeckState(deck, start = 4)
    render(File(renderDir, "presenter.png"), 1400, 900) {
      PresenterView(source, state, Modifier.fillMaxSize(), wallClock = { "10:42" })
    }
    val overview = DeckState(deck, start = 2).apply { overview = true }
    render(File(renderDir, "overview.png"), 1400, 900) {
      SlideShow(source, overview, Modifier.fillMaxSize())
    }
  }

  @Test
  fun blankingHidesTheOverviewToo() {
    val deckDir = File(root, "examples/tutorial")
    assumeTrue(File(deckDir, "out/deck.json").isFile)
    val source = FileDeckSource(deckDir)
    val deck = runBlocking { source.deck() }
    val state =
      DeckState(deck, start = 2).apply {
        overview = true
        blank = Blank.White
      }
    val out = File(renderDir, "overview-blanked.png")
    render(out, 700, 450) { SlideShow(source, state, Modifier.fillMaxSize()) }
    val image = org.jetbrains.skia.Image.makeFromEncoded(out.readBytes())
    val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
    for (y in 0 until bitmap.height step 7) for (x in 0 until bitmap.width step 7) {
      kotlin.test.assertEquals(0xFFFFFFFF.toInt(), bitmap.getColor(x, y), "($x, $y) shows through")
    }
  }

  private fun render(out: File, w: Int, h: Int, content: @androidx.compose.runtime.Composable () -> Unit) {
    val scene = ImageComposeScene(w, h, Density(1f), content = content)
    try {
      // Slide bytes load off the composition thread; give them a moment and keep frames coming.
      var t = 0L
      repeat(90) {
        scene.render(t)
        Thread.sleep(10)
        t += 16_666_667L
      }
      out.parentFile.mkdirs()
      out.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    } finally {
      scene.close()
    }
  }
}
