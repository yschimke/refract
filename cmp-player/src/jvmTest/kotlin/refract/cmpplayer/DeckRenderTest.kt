package refract.cmpplayer

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * Renders the example decks, when they have been built (`python3 refract.py examples/deck`), into
 * `build/render/<deck>/` to look at, and checks no slide came out as a single flat colour.
 */
class DeckRenderTest {
  private val root = File(System.getProperty("refract.root") ?: "..")
  private val renderDir = File(System.getProperty("render.dir") ?: "build/render")

  @Test fun exampleDeck() = renderDeck("deck")

  @Test fun tutorialDeck() = renderDeck("tutorial")

  private fun renderDeck(name: String) {
    val deckDir = File(root, "examples/$name")
    assumeTrue("examples/$name/out is not built", File(deckDir, "out/deck.json").isFile)
    val written = Export.images(FileDeckSource(deckDir), File(renderDir, name), width = 800)
    assertTrue(written.isNotEmpty())
    for (png in written) {
      val image = ImageIO.read(png)
      val colours = HashSet<Int>()
      for (y in 0 until image.height step 8) for (x in 0 until image.width step 8) {
        colours += image.getRGB(x, y)
      }
      assertTrue(colours.size > 1, "${png.name} is blank")
    }
  }
}
