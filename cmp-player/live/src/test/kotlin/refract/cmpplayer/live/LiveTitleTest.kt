package refract.cmpplayer.live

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
