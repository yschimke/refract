package refract.cmpplayer.live

import ee.schimke.composeai.rccreation.compose.layout.RemoteAlignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class LiveSlideTest {
  private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  @Test
  fun boxesKeepEveryAlignment() {
    val expected =
      mapOf(
        ("start" to "top") to RemoteAlignment.TopStart,
        ("center" to "top") to RemoteAlignment.TopCenter,
        ("end" to "top") to RemoteAlignment.TopEnd,
        ("start" to "center") to RemoteAlignment.CenterStart,
        ("center" to "center") to RemoteAlignment.Center,
        ("end" to "center") to RemoteAlignment.CenterEnd,
        ("start" to "bottom") to RemoteAlignment.BottomStart,
        ("center" to "bottom") to RemoteAlignment.BottomCenter,
        ("end" to "bottom") to RemoteAlignment.BottomEnd,
      )
    for ((hv, alignment) in expected) {
      val (h, v) = hv
      val box = json("""{"type":"box","horizontalAlignment":"$h","verticalAlignment":"$v"}""")
      assertEquals(alignment, boxAlignment(box), "$h/$v")
    }
    assertEquals(RemoteAlignment.TopStart, boxAlignment(json("""{"type":"box"}""")))
  }

  @Test
  fun aBakedPushSettlesOnTheIncomingSlide() {
    // The shape of refract's build_push_doc: a shared background, then the outgoing and the
    // incoming slide, each in a box offset by an expression of the eased progress.
    val doc =
      json(
        """
        {"root": [
          {"type": "variable", "name": "__pp", "vtype": "float", "value": "animTime"},
          {"type": "variable", "name": "__pt", "vtype": "float", "value": "${'$'}__pp"},
          {"type": "box", "modifiers": ["fillMaxSize"], "children": [
            {"type": "box", "modifiers": ["fillMaxSize", {"background": "#000000"}], "children": []},
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"x": "(0.0) + ((-1920) - (0.0)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "outgoing"}]},
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"x": "(1920) + ((0.0) - (1920)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "incoming"}]}
          ]}
        ]}
        """
      )
    val stage = slideTree(doc)!!
    val children = stage["children"]!!.jsonArray.map { it.jsonObject }
    assertEquals(2, children.size)
    val texts = children.flatMap { child ->
      child["children"]!!.jsonArray.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
    }
    assertEquals(listOf("incoming"), texts)
  }

  @Test
  fun siblingsWithoutAnimatedOffsetsAreKept() {
    val tree =
      json(
        """
        {"type": "box", "children": [
          {"type": "text", "text": "a", "modifiers": [{"offset": {"x": 10}}]},
          {"type": "text", "text": "b", "modifiers": [{"offset": {"x": 20}}]}
        ]}
        """
      )
    assertEquals(tree, settled(tree))
  }
}
