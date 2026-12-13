package refract.cmpplayer.live

import ee.schimke.composeai.rcplayer.protocol.RcDocumentCodec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** Code that changes between slides moves token by token ([CodeMorph]). */
class CodeMorphTest {
  @Test
  fun aLineInsertedAboveLeavesTheTokensBelowPaired() {
    val before = listOf("fun", " ", "greet", "(", ")", "{", "}")
    val after = listOf("val", " ", "x", "=", "1", "fun", " ", "greet", "(", ")", "{", "}")
    val match = heckelMatch(before, after)
    // `fun greet() {}` pairs with itself, shifted by the new line, its space with it (spread back
    // from `greet`); `val x = 1` and its space are new.
    assertContentEquals(intArrayOf(-1, -1, -1, -1, -1, 0, 1, 2, 3, 4, 5, 6), match)
  }

  @Test
  fun aBlockThatMovedIsPairedWhereItWent() {
    val before = listOf("a", "(", ")", "b", "(", ")")
    val after = listOf("b", "(", ")", "a", "(", ")")
    assertContentEquals(intArrayOf(3, 4, 5, 0, 1, 2), heckelMatch(before, after))
  }

  @Test
  fun repeatedTokensWithNothingUniqueStillPairInOrder() {
    val match = heckelMatch(listOf("{", "}", "{", "}"), listOf("{", "}"))
    assertContentEquals(intArrayOf(0, 1), match)
  }

  @Test
  fun aTokenBothSlidesShowKeepsItsKeyAlongTheDeck() {
    val slides =
      CodeMorph.keyed(
        listOf(
          slide(listOf(listOf("fun", " ", "greet", "()"))),
          slide(listOf(listOf("// hi"), listOf("fun", " ", "greet", "()"))),
          slide(listOf(listOf("// hi"))),
        )
      )
    val keys = slides.map(::keys)
    assertEquals(keys[0], keys[1].drop(1), "the function's tokens keep their keys: $keys")
    assertEquals(keys[1].first(), keys[2].single(), "and the comment its own: $keys")
    assertEquals(keys.flatten().toSet().size, 5, "five tokens in all: $keys")
  }

  @Test
  fun keyedTokensAreOneComponentOnBothSlides() {
    val slides =
      CodeMorph.keyed(
        listOf(
          slide(listOf(listOf("fun", " ", "greet", "()"))),
          slide(listOf(listOf("// new"), listOf("fun", " ", "greet", "()"))),
        )
      )
    val (a, b) = slides.map { keyedComponentIds(RcDocumentCodec.decode(runBlocking { captureSlide(it, 400, 200) })) }
    // Each of the four tokens is one component on both slides.
    assertTrue((a intersect b).size >= 4, "${a intersect b}")
  }

  @Test
  fun textThatIsNotCodeIsLeftAlone() {
    val prose =
      Json.parseToJsonElement(
          """{"root": {"type": "column", "children": [{"type": "row", "children": [
               {"type": "text", "value": "a"}, {"type": "text", "value": "b"}]}]}}"""
        )
        .jsonObject
    assertEquals(prose, CodeMorph.keyed(listOf(prose)).single())
  }

  @Test
  fun aBakedCrossfadeKeysTheSlideItShowsNotTheOneItLeaves() {
    // refract bakes a crossfade as a stateLayout of the outgoing tree, then the incoming one; live
    // mode composes the last. Its code pairs with the slide before, the outgoing copy goes unkeyed.
    val before = slide(listOf(listOf("fun", " ", "greet", "()")))
    val incoming = slide(listOf(listOf("// hi"), listOf("fun", " ", "greet", "()")))
    val outgoing = before["root"]!!
    val crossfade = buildJsonObject {
      put("header", before["header"]!!)
      put(
        "root",
        buildJsonObject {
          put("type", "stateLayout")
          put("children", buildJsonArray {
            add(outgoing)
            add(incoming["root"]!!)
          })
        },
      )
    }
    val (a, b) = CodeMorph.keyed(listOf(before, crossfade))
    val children = ((b["root"] as JsonObject)["children"] as JsonArray).map { it as JsonObject }
    assertEquals(outgoing, children[0], "the outgoing tree is left as it was")
    assertEquals(keys(a), keys(JsonObject(mapOf("root" to children[1]))).drop(1))
  }

  /** A slide holding one code block of [lines] of tokens. */
  private fun slide(lines: List<List<String>>): JsonObject = buildJsonObject {
    put("header", buildJsonObject {
      put("width", 400)
      put("height", 200)
    })
    put(
      "root",
      buildJsonObject {
        put("type", "column")
        put(
          "children",
          buildJsonArray {
            lines.forEach { line ->
              add(
                buildJsonObject {
                  put("type", "row")
                  put(
                    "children",
                    buildJsonArray {
                      line.forEach { token ->
                        add(
                          buildJsonObject {
                            put("type", "text")
                            put("value", token)
                            put("fontFamily", "monospace")
                            put("fontSize", 14)
                          }
                        )
                      }
                    },
                  )
                }
              )
            }
          },
        )
      },
    )
  }

  private fun keys(slide: JsonObject): List<String> =
    ((slide["root"] as JsonObject)["children"] as JsonArray).flatMap { row ->
      ((row as JsonObject)["children"] as JsonArray).map {
        ((it as JsonObject)[CodeMorph.LIVE_KEY] as JsonPrimitive).content
      }
    }
}
