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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.jetbrains.skia.Bitmap

/** refract's shader paints (`render.shader_canvas`), composed live. */
class LiveShaderTest {
  @Test
  fun aShaderFillsWhatItPaints() {
    val frames = render(canvas("half4 main(float2 p) { return half4(1, 0, 0, 1); }"))
    assertTrue(red(frames.first().getColor(150, 50)))
  }

  @Test
  fun numberUniformsReachTheShader() {
    // The left half of iResolution red, the right blue: the uniform is the canvas's size.
    val frames =
      render(
        canvas(
          """
          uniform float2 iResolution;
          half4 main(float2 p) { return p.x < iResolution.x / 2 ? half4(1, 0, 0, 1) : half4(0, 0, 1, 1); }
          """
        )
      )
    assertTrue(red(frames.first().getColor(50, 50)), "left")
    assertEquals(0xFF0000FF.toInt(), frames.first().getColor(250, 50), "right")
  }

  @Test
  fun animTimeAnimatesTheShaderWithoutRecomposing() {
    val frames =
      render(
        canvas(
          """
          uniform float iTime;
          half4 main(float2 p) { return half4(fract(iTime), 0, 0, 1); }
          """
        )
      )
    assertNotEquals(frames[0].getColor(150, 50), frames[1].getColor(150, 50), "a later frame, another colour")
  }

  @Test
  fun aTransitionOverlaySettlesItsProgress() {
    // `with_transition_shader`: an overlay reads the transition's progress, which live mode
    // settles at its end, as it does the rest of a baked transition.
    val slide =
      json(
        """
        {"header": {"width": 300, "height": 100}, "root": [
          {"type": "variable", "name": "__gp"},
          ${canvas("uniform float iProgress; half4 main(float2 p) { return half4(iProgress, 0, 0, 1); }", "\"iProgress\": \"${'$'}__gp\"")}
        ]}
        """
      )
    assertTrue(red(render(slideTree(slide)!!.toString()).first().getColor(150, 50)), "progress 1")
  }

  @Test
  fun aUniformNamingAnythingElseIsLeftOut() {
    assertTrue(shader(json("""{"agsl": "half4 main(float2 p) { return half4(0); }", "uniforms": {"iFoo": "elsewhere"}}""")) != null)
    assertEquals(null, shader(json("""{"uniforms": {}}""")), "no source")
  }

  private fun canvas(source: String, extraUniforms: String? = null): String {
    val uniforms = listOfNotNull("\"iResolution\": [300.0, 100.0]", "\"iTime\": \"animTime\"", extraUniforms).joinToString()
    return """
      {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
        {"type": "paint", "shader": {"agsl": ${JsonPrimitive(source.trimIndent())}, "uniforms": {$uniforms}}},
        {"type": "drawrect", "left": 0.0, "top": 0.0, "right": 300.0, "bottom": 100.0}
      ]}
    """
  }

  private fun red(argb: Int) = (argb ushr 16 and 0xFF) > 200 && (argb ushr 8 and 0xFF) < 60 && (argb and 0xFF) < 60

  private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  /** Two frames of [canvas] played, 0.3 s apart. */
  private fun render(canvas: String): List<Bitmap> {
    val w = 300
    val h = 100
    val slide = JsonObject(mapOf("root" to json(canvas)))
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
      listOf(Bitmap.makeFromImage(scene.render(100_000_000L)), Bitmap.makeFromImage(scene.render(400_000_000L)))
    } finally {
      scene.close()
    }
  }
}
