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
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jetbrains.skia.Bitmap

/** The canvas commands refract's graphs (refractkit/graph.py) draw with, composed live. */
class LiveGraphTest {
  @Test
  fun dashesRunOnAcrossCornersAndStartAtTheirPhase() {
    val corner = listOf(floatArrayOf(0f, 0f), floatArrayOf(10f, 0f), floatArrayOf(10f, 10f))
    val cut = dashes(corner, floatArrayOf(6f, 4f))
    // 0–6 on, 6–10 off, then 10–16 on: split at the corner, so 10,0→10,6.
    assertEquals(listOf(listOf(0f, 0f, 6f, 0f), listOf(10f, 0f, 10f, 6f)), cut.map { (a, b) -> listOf(a[0], a[1], b[0], b[1]) })
    // Started 3 into the dash, the first is 3 long.
    val shifted = dashes(listOf(floatArrayOf(0f, 0f), floatArrayOf(20f, 0f)), floatArrayOf(6f, 4f), phase = 3f)
    assertEquals(listOf(0f, 3f), shifted.first().let { (a, b) -> listOf(a[0], b[0]) })
  }

  @Test
  fun aRoundRectOutlineIsClosedAndOnItsCorners() {
    val outline = roundRectOutline(0f, 0f, 100f, 50f, 10f, 10f)
    assertTrue(outline.first().contentEquals(outline.last()))
    // Every point lies on the box's edge or a corner's arc, inside the box.
    for (p in outline) assertTrue(p[0] in -0.01f..100.01f && p[1] in -0.01f..50.01f, p.toList().toString())
    val length = outline.zipWithNext { a, b -> hypot(b[0] - a[0], b[1] - a[1]) }.sum()
    // 2·(80 + 30) straight, plus a circle of radius 10.
    assertEquals(220f + 2f * Math.PI.toFloat() * 10f, length, 0.5f)
  }

  @Test
  fun aGraphDrawsItsNodesEdgesAndLabels() {
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "paint", "ops": [{"color": "#FF1B2A3D"}, {"style": "fill"}]},
          {"type": "drawroundrect", "left": 10, "top": 10, "right": 110, "bottom": 90, "rx": 12, "ry": 12},
          {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "stroke"}, {"strokeWidth": 4.0}, {"patheffect": null}]},
          {"type": "pathcreate", "id": "e", "x": 110, "y": 50},
          {"type": "pathappendlineto", "path": "e", "x": 290, "y": 50},
          {"type": "drawpath", "path": "e"},
          {"type": "paint", "ops": [{"color": "#FF00FF00"}, {"style": "fill"}]},
          {"type": "pathcreate", "id": "a", "x": 280, "y": 70},
          {"type": "pathappendlineto", "path": "a", "x": 300, "y": 80},
          {"type": "pathappendlineto", "path": "a", "x": 280, "y": 90},
          {"type": "pathappendclose", "path": "a"},
          {"type": "drawpath", "path": "a"},
          {"type": "paint", "ops": [{"color": "#FFFFFFFF"}, {"style": "fill"}, {"textSize": 30.0}]},
          {"type": "drawtextanchored", "text": "API", "x": 60, "y": 50, "panX": 0.0, "panY": 0.0}
        ]}
        """
      )
    assertEquals(0xFF1B2A3D.toInt(), image.getColor(20, 50), "the node's fill")
    assertTrue(red(image.getColor(200, 50)), "the edge, solid")
    assertEquals(0xFF00FF00.toInt(), image.getColor(286, 80), "the arrowhead, a closed path filled")
    // The label is white on the node, centred on its anchor.
    val label = (40..80).count { x -> (40..60).any { y -> image.getColor(x, y) == -1 } }
    assertTrue(label > 5, "the label")
  }

  @Test
  fun aDashedEdgeLeavesGaps() {
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "stroke"}, {"strokeWidth": 4.0},
            {"patheffect": {"intervals": [10.0, 10.0], "phase": 0.0}}]},
          {"type": "pathcreate", "id": "e", "x": 0, "y": 50},
          {"type": "pathappendlineto", "path": "e", "x": 300, "y": 50},
          {"type": "drawpath", "path": "e"},
          {"type": "paint", "ops": [{"patheffect": null}]},
          {"type": "drawline", "x1": 0, "y1": 80, "x2": 300, "y2": 80}
        ]}
        """
      )
    assertTrue(red(image.getColor(5, 50)) && !red(image.getColor(15, 50)) && red(image.getColor(25, 50)), "dash, gap, dash")
    assertTrue((0 until 300).all { red(image.getColor(it, 80)) }, "a cleared effect strokes solid")
  }

  @Test
  fun aMorphingGraphSettlesOnTheSlideItReaches() {
    val slide =
      json(
        """
        {"header": {"width": 300, "height": 100}, "root": [
          {"type": "variable", "name": "t"},
          {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
            {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "fill"}, {"alpha": "(0.0) + ((1.0) - (0.0)) * ${'$'}t"}]},
            {"type": "drawrect", "left": "(0) + ((200) - (0)) * ${'$'}t", "top": 0, "right": "(100) + ((300) - (100)) * ${'$'}t", "bottom": 100}
          ]}
        ]}
        """
      )
    val canvas = slideTree(slide)!!
    val image = render(canvas)
    assertTrue(red(image.getColor(250, 50)), "the rectangle where it ends, opaque")
    assertTrue(!red(image.getColor(50, 50)), "not where it starts")
  }

  @Test
  fun aNodeAMorphRemovesLeavesTheNextOneVisible() {
    // render_graph_morph fades a removed node out (alpha 1 - t) before the nodes that stay, whose
    // paints set a colour and no alpha: settled, the colour brings its own alpha back.
    val slide =
      json(
        """
        {"header": {"width": 300, "height": 100}, "root": [
          {"type": "variable", "name": "t"},
          {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
            {"type": "paint", "ops": [{"color": "#FF0000FF"}, {"style": "fill"}, {"alpha": "1 - ${'$'}t"}]},
            {"type": "drawrect", "left": 0, "top": 0, "right": 100, "bottom": 100},
            {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "fill"}]},
            {"type": "drawrect", "left": 200, "top": 0, "right": 300, "bottom": 100}
          ]}
        ]}
        """
      )
    val image = render(slideTree(slide)!!)
    assertTrue(red(image.getColor(250, 50)), "the node that stays")
    assertTrue((image.getColor(50, 50) and 0xFF) < 200, "not the one removed")
  }

  @Test
  fun aShapeFollowsItsCanvasThroughExpressions() {
    // As refract's embedded `.rc` demo writes a circle: centred on its canvas, sized by arithmetic
    // the player evaluates. A `$variable` live mode has no value for draws at 0.
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "fill"}]},
          {"type": "drawcircle", "cx": "width / 2.0", "cy": "height / 2.0", "radius": "max(10.0, 15.0 * 2.0) + sin(0.0)"},
          {"type": "drawcircle", "cx": 20.0, "cy": 20.0, "radius": "${'$'}unknown * 10.0"}
        ]}
        """
      )
    assertTrue(red(image.getColor(150, 50)) && red(image.getColor(176, 50)), "centred, radius 30")
    assertTrue(!red(image.getColor(184, 50)), "and no larger")
    assertTrue(!red(image.getColor(20, 20)), "an unknown variable draws nothing")
  }

  @Test
  fun aGraphsNodesAndTheirGlowAreFoundByTheirLabels() {
    val graph = json(NODES)["commands"] as kotlinx.serialization.json.JsonArray
    val nodes = graphNodes(graph)
    assertEquals(listOf("Client", "API"), nodes.map { it.label })
    assertEquals(listOf(0..5, 9..14), nodes.map { it.commands })
    assertEquals(listOf(160f, 10f, 260f, 90f), nodes[1].let { listOf(it.left, it.top, it.right, it.bottom) })
    val glow =
      json(
        """
        {"commands": [
          {"type": "paint", "ops": [{"color": "#FF4FC3F7"}, {"style": "stroke"}, {"strokeWidth": 5.0}]},
          {"type": "drawroundrect", "left": 10, "top": 10, "right": 110, "bottom": 90, "rx": 12, "ry": 12},
          {"type": "paint", "ops": [{"color": "#FF4FC3F7"}, {"style": "stroke"}, {"strokeWidth": 5.0}]},
          {"type": "drawroundrect", "left": 160, "top": 10, "right": 260, "bottom": 90, "rx": 12, "ry": 12}
        ]}
        """
      )["commands"] as kotlinx.serialization.json.JsonArray
    assertEquals(listOf(0..1, 2..3), graphGlows(glow).map { it.commands })
    // A canvas that is not only outlines is not a glow.
    assertTrue(graphGlows(graph).isEmpty())
  }

  @Test
  fun aGlowOutlineIsKeyedByItsNodesLabelWhateverItsPlace() {
    // The glow lists API before Client, and has an outline no node has.
    val slide =
      json(
        """
        {"type": "box", "children": [
          {"type": "canvas", "commands": [
            {"type": "paint", "ops": [{"color": "#FF4FC3F7"}, {"style": "stroke"}, {"strokeWidth": 5.0}]},
            {"type": "drawroundrect", "left": 160, "top": 10, "right": 260, "bottom": 90, "rx": 12, "ry": 12},
            {"type": "paint", "ops": [{"color": "#FF4FC3F7"}, {"style": "stroke"}, {"strokeWidth": 5.0}]},
            {"type": "drawroundrect", "left": 10, "top": 10, "right": 110, "bottom": 90, "rx": 12, "ry": 12},
            {"type": "paint", "ops": [{"color": "#FF4FC3F7"}, {"style": "stroke"}, {"strokeWidth": 5.0}]},
            {"type": "drawroundrect", "left": 0, "top": 0, "right": 5, "bottom": 5, "rx": 1, "ry": 1}
          ]},
          $NODES
        ]}
        """
      )
    val glow = (slide["children"] as kotlinx.serialization.json.JsonArray)[0] as JsonObject
    val labels = graphNodeLabels(slide)
    assertEquals(
      listOf("glow:API", "glow:Client", "glow#2"),
      graphGlows(glow["commands"] as kotlinx.serialization.json.JsonArray, labels).map { it.label },
    )
  }

  @Test
  fun aGraphsNodesDrawWhereTheyWereWhenLiftedOut() {
    val image = render(NODES)
    assertEquals(0xFF1B2A3D.toInt(), image.getColor(30, 50), "the first node's fill")
    assertEquals(0xFF1B2A3D.toInt(), image.getColor(240, 80), "the second node's fill")
    assertTrue(red(image.getColor(160, 50)), "its stroke, on its edge")
    assertTrue(red(image.getColor(135, 50)), "the edge between, behind them")
    assertTrue(!red(image.getColor(135, 95)), "and nothing outside")
  }

  private fun red(argb: Int) = (argb ushr 16 and 0xFF) > 200 && (argb ushr 8 and 0xFF) < 60 && (argb and 0xFF) < 60

  private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  private fun render(canvas: String): Bitmap = render(json(canvas))

  private fun render(canvas: JsonObject): Bitmap {
    val w = 300
    val h = 100
    val slide = JsonObject(mapOf("root" to canvas))
    val document =
      runBlocking {
        captureCommonRemoteDocument(RemoteCreationDisplayInfo(w, h, 160), profile = LiveProfile, encodePng = LiveImages.encodePng) {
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

  private companion object {
    /** Two nodes as refract's `_node_cmds` draws them, with an edge between. */
    const val NODES =
      """
      {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
        {"type": "paint", "ops": [{"color": "#FF1B2A3D"}, {"style": "fill"}]},
        {"type": "drawroundrect", "left": 10, "top": 10, "right": 110, "bottom": 90, "rx": 12, "ry": 12},
        {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "stroke"}, {"strokeWidth": 4.0}]},
        {"type": "drawroundrect", "left": 10, "top": 10, "right": 110, "bottom": 90, "rx": 12, "ry": 12},
        {"type": "paint", "ops": [{"color": "#FFFFFFFF"}, {"style": "fill"}, {"textSize": 20.0}]},
        {"type": "drawtextanchored", "text": "Client", "x": 60, "y": 50, "panX": 0.0, "panY": 0.0},
        {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "stroke"}, {"strokeWidth": 4.0}]},
        {"type": "drawline", "x1": 110, "y1": 50, "x2": 160, "y2": 50},
        {"type": "paint", "ops": [{"color": "#FF1B2A3D"}, {"style": "fill"}]},
        {"type": "paint", "ops": [{"color": "#FF1B2A3D"}, {"style": "fill"}]},
        {"type": "drawroundrect", "left": 160, "top": 10, "right": 260, "bottom": 90, "rx": 12, "ry": 12},
        {"type": "paint", "ops": [{"color": "#FFFF0000"}, {"style": "stroke"}, {"strokeWidth": 4.0}]},
        {"type": "drawroundrect", "left": 160, "top": 10, "right": 260, "bottom": 90, "rx": 12, "ry": 12},
        {"type": "paint", "ops": [{"color": "#FFFFFFFF"}, {"style": "fill"}, {"textSize": 20.0}]},
        {"type": "drawtextanchored", "text": "API", "x": 210, "y": 50, "panX": 0.0, "panY": 0.0}
      ]}
      """
  }
}
