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

  private fun texts(node: JsonObject): List<String> =
    listOfNotNull(node["text"]?.jsonPrimitive?.content) +
      (node["children"]?.jsonArray.orEmpty()).flatMap { texts(it.jsonObject) }

  private fun same(vararg children: String): JsonObject =
    json(
      """
      {"header": {"width": 1600, "height": 900}, "root": [
        {"type": "variable", "name": "__sp", "vtype": "float", "value": "animTime"},
        {"type": "variable", "name": "__st", "vtype": "float", "value": "${'$'}__sp"},
        {"type": "column", "children": [${children.joinToString(",")}]}
      ]}
      """
    )

  @Test
  fun aBakedPushSettlesOnTheIncomingSlide() {
    // The shape of refract's build_push_doc: a shared background, then the outgoing and the
    // incoming slide, each in a box offset by an expression of the eased progress.
    val doc =
      json(
        """
        {"header": {"width": 1600, "height": 900}, "root": [
          {"type": "variable", "name": "__pp", "vtype": "float", "value": "min(1.0, max(0.0, (animTime - 0.1) / 0.6))"},
          {"type": "variable", "name": "__pt", "vtype": "float", "value": "${'$'}__pp"},
          {"type": "box", "modifiers": ["fillMaxSize"], "children": [
            {"type": "box", "modifiers": ["fillMaxSize", {"background": "#000000"}], "children": []},
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"x": "(0.0) + ((-1600) - (0.0)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "outgoing"}]},
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"x": "(1600) + ((0.0) - (1600)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "incoming"}]}
          ]}
        ]}
        """
      )
    val stage = slideTree(doc)!!
    assertEquals(2, stage["children"]!!.jsonArray.size)
    assertEquals(listOf("incoming"), texts(stage))
  }

  @Test
  fun everyBulletASameSlideSlidesInStays() {
    // _enter_mods with same_enter = "slide-left": each new bullet fades and slides in on ${'$'}__st.
    val enter = """"modifiers": [{"graphicsLayer": {"alpha": "${'$'}__st"}}, {"offset": {"x": "(-160.0) * (1.0 - ${'$'}__st)", "y": 0.0}}]"""
    val doc =
      same(
        """{"type": "text", "text": "keep"}""",
        """{"type": "text", "text": "new one", $enter}""",
        """{"type": "text", "text": "new two", $enter}""",
      )
    val tree = slideTree(doc)!!
    assertEquals(listOf("keep", "new one", "new two"), texts(tree))
    val settledOffset = tree["children"]!!.jsonArray[1].jsonObject["modifiers"]!!.jsonArray[1].jsonObject["offset"]!!.jsonObject
    assertEquals(0.0, settledOffset["x"]!!.jsonPrimitive.content.toDouble())
  }

  @Test
  fun aBulletASameSlideRemovesIsGone() {
    // _apply_exit: the removed bullet collapses its height and fades out on ${'$'}__st.
    val doc =
      same(
        """{"type": "text", "text": "keep"}""",
        """{"type": "box", "modifiers": [{"height": "(48.0) * (1.0 - ${'$'}__st)"}, {"clip": 0.0},
             {"graphicsLayer": {"alpha": "1.0 - ${'$'}__st"}}], "children": [{"type": "text", "text": "removed"}]}""",
      )
    assertEquals(listOf("keep"), texts(slideTree(doc)!!))
  }

  @Test
  fun anExpressionOfAnUndeclaredVariableIsLeftAlone() {
    val doc =
      same("""{"type": "text", "text": "pulse", "modifiers": [{"graphicsLayer": {"alpha": "1.0 - ${'$'}pulse"}}]}""")
    val tree = slideTree(doc)!!
    assertEquals(listOf("pulse"), texts(tree))
    val alpha = tree["children"]!!.jsonArray[0].jsonObject["modifiers"]!!.jsonArray[0].jsonObject["graphicsLayer"]!!.jsonObject["alpha"]!!
    assertEquals("1.0 - ${'$'}pulse", alpha.jsonPrimitive.content)
  }

  @Test
  fun expressionsEvaluate() {
    val one = { name: String -> if (name == "t") 1.0 else null }
    assertEquals(-1600.0, Expression.at("(0.0) + ((-1600) - (0.0)) * ${'$'}t", one))
    assertEquals(0.0, Expression.at("(48.0) * (1.0 - ${'$'}t)", one))
    assertEquals(0.5, Expression.at("min(1.0, max(0.0, (2 - 1.5) / 1))", one))
    assertEquals(null, Expression.at("animTime * 2", one))
    assertEquals(null, Expression.at("${'$'}u + 1", one))
  }

  @Test
  fun aSlideWithoutATransitionIsUntouched() {
    val tree = json("""{"type": "box", "children": [{"type": "text", "text": "a", "modifiers": [{"offset": {"x": 10}}]}]}""")
    assertEquals(tree, slideTree(json("""{"root": $tree}""")))
  }

  @Test
  fun aScrolledColumnTallerThanTheSlideStays() {
    // _scroll_viewport: the whole body in a fillMaxWidth column, moved up past the slide's height.
    val doc =
      json(
        """
        {"header": {"width": 1600, "height": 900}, "root": [
          {"type": "variable", "name": "__sc", "vtype": "float", "value": "animTime"},
          {"type": "box", "modifiers": ["fillMaxWidth", {"height": 900.0}, {"clip": 0.0}], "children": [
            {"type": "column", "modifiers": ["fillMaxWidth", {"offset": {"x": 0.0, "y": "(-1120.0) * ${'$'}__sc"}}],
             "children": [{"type": "text", "text": "page one"}, {"type": "text", "text": "page two"}]}
          ]}
        ]}
        """
      )
    val tree = slideTree(doc)!!
    assertEquals(listOf("page one", "page two"), texts(tree))
  }

  @Test
  fun aVerticalPushLeavesOnlyTheIncomingSlide() {
    val doc =
      json(
        """
        {"header": {"width": 1600, "height": 900}, "root": [
          {"type": "variable", "name": "__pt", "vtype": "float", "value": "animTime"},
          {"type": "box", "modifiers": ["fillMaxSize"], "children": [
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"y": "(0.0) + ((-900) - (0.0)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "outgoing"}]},
            {"type": "box", "modifiers": ["fillMaxSize", {"offset": {"y": "(900) + ((0.0) - (900)) * ${'$'}__pt"}}],
             "children": [{"type": "text", "text": "incoming"}]}
          ]}
        ]}
        """
      )
    assertEquals(listOf("incoming"), texts(slideTree(doc)!!))
  }
}
