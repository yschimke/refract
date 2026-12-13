package refract.cmpplayer.live

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import ee.schimke.composeai.rccreation.compose.capture.RemoteCreationDisplayInfo
import ee.schimke.composeai.rccreation.compose.capture.captureCommonRemoteDocument
import ee.schimke.composeai.rccreation.compose.modifier.LocalKeyedComponentIds
import ee.schimke.composeai.rcplayer.compose.RcComposePlayer
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import ee.schimke.composeai.rcplayer.protocol.RcDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jetbrains.skia.Bitmap

/** A slide's title is one element across slides, whatever its words. */
class LiveTitleTest {
  @Test
  fun titlesWithDifferentWordsShareOneId() {
    val a = keyed(slide("Content types", "Some body text"))
    val b = keyed(slide("Code", "Other body text"))
    // The title pairs; the two bodies, with different words, do not.
    assertEquals(1, (a intersect b).size, "only the title is shared: $a, $b")
    // The same body on both pairs as before.
    assertEquals(2, (a intersect keyed(slide("Code", "Some body text"))).size)
  }

  @Test
  fun aTitleIsReadFromTheHeaderAsItShows() {
    assertEquals("Two\nlines", slideTitle(slide("Two<br>lines", "")))
    // refract's stand-in for a slide with no title is not one.
    assertNull(slideTitle(slide("Slide 3", "")))
  }

  @Test
  fun onlyTheFirstTextReadingTheTitleIsIt() {
    // A body text that repeats the title stays itself.
    val a = keyed(slide("Code", "Code"))
    val b = keyed(slide("JSON", "Code"))
    // The titles pair, and so does the body `Code` both slides show: it was not taken as a title.
    assertEquals(2, (a intersect b).size, "$a, $b")
  }

  @Test
  fun aLongTitleWrapsInItsColumn() {
    // refract lets a title too wide for its column wrap (`_title_group` reserves the lines), so a
    // live title with one source line still takes as many as the column needs.
    val title = "A title far too long to sit on one line of this slide"
    val slide = slide(title, "").let { s ->
      Json.parseToJsonElement(s.toString().replace("\"fontSize\":30", "\"fontSize\":30,\"color\":\"#FF0000\"")).jsonObject
    }
    val bitmap = render(slide, 400, 200)
    val rows = (0 until 200).filter { y -> (0 until 400).any { x -> red(bitmap.getColor(x, y)) } }
    assertTrue(rows.isNotEmpty(), "the title draws")
    assertTrue(rows.last() - rows.first() > 50, "the title takes a second line: rows ${rows.first()}..${rows.last()}")
  }

  private fun red(argb: Int) = (argb ushr 16 and 0xFF) > 200 && (argb ushr 8 and 0xFF) < 60 && (argb and 0xFF) < 60

  private fun render(slide: JsonObject, w: Int, h: Int): Bitmap {
    val document =
      runBlocking {
        captureCommonRemoteDocument(RemoteCreationDisplayInfo(w, h, 160), profile = LiveProfile) {
          CompositionLocalProvider(LocalKeyedComponentIds provides true) { LiveSlide(slide) }
        }
      }
    val scene =
      ImageComposeScene(w, h, Density(1f)) {
        LiveFrame(w, h, Modifier.fillMaxSize()) {
          RcComposePlayer(document, Modifier.fillMaxSize(), theme = RcPlayerTheme.Light)
        }
      }
    return try {
      scene.render(0)
      Bitmap.makeFromImage(scene.render(100_000_000L))
    } finally {
      scene.close()
    }
  }

  private fun keyed(slide: JsonObject): Set<Int> =
    keyedComponentIds(RcDocumentCodec.decode(runBlocking { captureSlide(slide, 400, 200) }))

  private fun slide(title: String, body: String): JsonObject =
    Json.parseToJsonElement(
      """
      {"header": {"width": 400, "height": 200, "contentDescription": ${Json.encodeToString(String.serializer(), title)}},
       "root": {"type": "column", "modifiers": ["fillMaxSize"], "children": [
         {"type": "text", "value": ${Json.encodeToString(String.serializer(), title.replace("<br>", "\n"))}, "fontSize": 30},
         {"type": "text", "value": ${Json.encodeToString(String.serializer(), body)}, "fontSize": 14}
       ]}}
      """
    ).jsonObject
}
