package refract.cmpplayer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * A slide that is nothing but a video: refract writes the movie itself into `deck.json`. It is
 * shown and exported as a card, never decoded as a Remote Compose document.
 */
class VideoSlideTest {
  private val root = File(System.getProperty("refract.root") ?: "..")

  private fun deck(): File {
    val first = File(root, "examples/tutorial/out/01_making_coffee.rc")
    assumeTrue(first.isFile)
    val dir = Files.createTempDirectory("video-deck").toFile()
    val out = File(dir, "out").apply { mkdirs() }
    first.copyTo(File(out, "01_making_coffee.rc"))
    // Not a document: what a decoder would choke on.
    File(out, "02_clip.mp4").writeBytes(ByteArray(4096) { (it * 31).toByte() })
    File(out, "deck.json")
      .writeText(
        """
        {"version": 1, "deck": "video", "width": 1600, "height": 900, "slides": [
          {"index": 0, "file": "01_making_coffee.rc", "type": "title", "title": "Making Coffee"},
          {"index": 1, "file": "02_clip.mp4", "type": "content", "title": ""}
        ]}
        """
      )
    return dir
  }

  @Test
  fun aVideoSlideIsNotADocument() {
    val slides = runBlocking { FileDeckSource(deck()).deck() }.slides
    assertTrue(slides[0].isDocument)
    assertFalse(slides[1].isDocument)
  }

  @Test
  fun aVideoSlideExportsAsACard() {
    val dir = deck()
    val files = Export.images(FileDeckSource(dir), File(dir, "png"), width = 400)
    assertEquals(listOf("01_making_coffee.png", "02_clip.png"), files.map { it.name })
    val card = Bitmap.makeFromImage(Image.makeFromEncoded(files[1].readBytes()))
    val colours = HashSet<Int>()
    for (y in 0 until card.height step 3) for (x in 0 until card.width step 3) colours += card.getColor(x, y)
    assertTrue(colours.size > 2, "the video card is blank")
  }

  @Test
  fun theShowAndThePresenterGetPastAVideoSlide() {
    val source = FileDeckSource(deck())
    val state = DeckState(runBlocking { source.deck() }, start = 1)
    for (content in
      listOf<@androidx.compose.runtime.Composable () -> Unit>(
        { SlideShow(source, state, Modifier.fillMaxSize()) },
        { PresenterView(source, DeckState(state.deck, start = 0), Modifier.fillMaxSize(), wallClock = { "10:42" }) },
        { SlideShow(source, DeckState(state.deck).apply { overview = true }, Modifier.fillMaxSize()) },
      )) {
      val scene = ImageComposeScene(800, 450, Density(1f), content = content)
      try {
        var t = 0L
        repeat(30) {
          scene.render(t)
          Thread.sleep(5)
          t += 16_666_667L
        }
      } finally {
        scene.close()
      }
    }
  }
}
