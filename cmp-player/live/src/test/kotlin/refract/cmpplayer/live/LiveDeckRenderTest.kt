package refract.cmpplayer.live

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import ee.schimke.composeai.rccreation.compose.capture.RemoteCreationDisplayInfo
import ee.schimke.composeai.rccreation.compose.capture.captureCommonRemoteDocument
import ee.schimke.composeai.rccreation.compose.modifier.LocalKeyedComponentIds
import ee.schimke.composeai.rcplayer.compose.ExperimentalRcPlayerApi
import ee.schimke.composeai.rcplayer.compose.RcComposePlayer
import ee.schimke.composeai.rcplayer.compose.RcLiveDocument
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import ee.schimke.composeai.rcplayer.compose.RcVersionTransition
import ee.schimke.composeai.rcplayer.editstream.RcChangeset
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

/**
 * The example deck in live mode, without a window: each slide composed by [LiveSlide], the deck
 * played as one live document whose versions are the slides, forward through the deck and back.
 * Writes, under `build/live-render/<deck>/`, a strip of each slide change's frames (0–600 ms) and
 * each slide composed live beside json2rc's own `.rc` of it, to compare.
 *
 * Needs the deck's component JSON: `python3 refract.py examples/deck --json`.
 */
@OptIn(ExperimentalRcPlayerApi::class)
class LiveDeckRenderTest {
  private val root = File(System.getProperty("refract.root") ?: "../..")
  private val renderDir = File(System.getProperty("render.dir") ?: "build/live-render")

  @Test fun deck() = render("deck")

  @Test fun tutorial() = render("tutorial")

  /** Code that grows over three slides, moving token by token ([CodeMorph]). */
  @Test fun codeMorph() = render("code-morph")

  private fun render(name: String) {
    val dir = File(root, "examples/$name")
    if (!File(dir, "out/json").isDirectory) {
      println("skipped: no $dir/out/json (python3 refract.py examples/$name --json)")
      return
    }
    val deck = LiveDeck.load(dir)
    val w = deck.width
    val h = deck.height
    fun capture(slide: JsonObject): ByteArray = runBlocking {
      captureCommonRemoteDocument(RemoteCreationDisplayInfo(w, h, 160), profile = LiveProfile, encodePng = LiveImages.encodePng) {
        CompositionLocalProvider(LocalKeyedComponentIds provides true) { LiveSlide(slide) }
      }
    }
    val withBackground = deck.slides.map(::capture)
    // The slide changes play without the animated shader background, which changes every frame
    // by itself: what moves between a change's first and last frame is then the change.
    val versions = deck.slides.map { capture(withoutShaders(it) as JsonObject) }
    val out = File(renderDir, name).apply { mkdirs() }

    // Each slide, live beside json2rc's compile of the same JSON.
    withBackground.forEachIndexed { i, bytes ->
      val compiled = File(dir, "out/" + deck.deck.slides[i].file).takeIf { it.isFile }?.readBytes()
      val live = still(bytes, w, h)
      // A slide with text draws it live, whatever shape refract built its document in (a baked
      // transition's has an array root).
      if (hasText(deck.slides[i])) {
        assertTrue(colours(live) > 2, "$name slide ${i + 1} is blank live")
      }
      val pair = listOfNotNull(live, compiled?.let { still(it, w, h) })
      strip(pair, w, h, 0.4f, File(out, "slide-%02d.png".format(i + 1)))
    }

    val path = versions.indices.toList() + versions.indices.reversed().drop(1)
    val live = RcLiveDocument(versions[path.first()])
    val scene =
      ImageComposeScene(w, h, Density(1f)) {
        LiveFrame(w, h, Modifier.fillMaxSize()) {
          RcComposePlayer(
            live,
            RcVersionTransition(durationMillis = 600),
            Modifier.fillMaxSize(),
            theme = RcPlayerTheme.Light,
          )
        }
      }
    var t = 0L
    fun frame(): Image = scene.render(t).also { t += 16_666_667L }
    var moved = 0
    try {
      repeat(30) { frame() }
      for (step in 1 until path.size) {
        val from = path[step - 1]
        val to = path[step]
        live.applyChangeset(RcChangeset.derive(versions[from], versions[to]))
        val frames = ArrayList<Image>()
        for (f in 0..48) {
          val image = frame()
          if (f % 6 == 0) frames += image
        }
        if (!same(frames[1], frames.last())) moved++
        strip(frames, w, h, 0.2f, File(out, "%02d-%02d.png".format(from + 1, to + 1)))
      }
    } finally {
      scene.close()
    }
    assertTrue(moved > 0, "$name: no slide change animated")
    println("$name: ${path.size - 1} slide changes, $moved animated; strips in $out")
  }

  private fun still(document: ByteArray, w: Int, h: Int): Image {
    val scene =
      ImageComposeScene(w, h, Density(1f)) {
        LiveFrame(w, h, Modifier.fillMaxSize()) {
          RcComposePlayer(document, Modifier.fillMaxSize(), theme = RcPlayerTheme.Light)
        }
      }
    return try {
      var image = scene.render(0)
      for (i in 1..20) image = scene.render(i * 50_000_000L)
      image
    } finally {
      scene.close()
    }
  }

  /** [element] less the canvases that paint with a shader. */
  private fun withoutShaders(element: JsonElement): JsonElement =
    when (element) {
      is JsonObject ->
        JsonObject(element.mapValues { (k, v) -> if (k == "commands") v else withoutShaders(v) })
      is JsonArray ->
        JsonArray(element.filterNot { it is JsonObject && paintsWithShader(it) }.map(::withoutShaders))
      else -> element
    }

  private fun paintsWithShader(node: JsonObject): Boolean =
    (node["type"] as? JsonPrimitive)?.content == "canvas" &&
      (node["commands"] as? JsonArray).orEmpty().any { it is JsonObject && it["shader"] != null }

  private fun hasText(element: kotlinx.serialization.json.JsonElement): Boolean =
    when (element) {
      is kotlinx.serialization.json.JsonObject ->
        (element["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "text" ||
          element.values.any(::hasText)
      is kotlinx.serialization.json.JsonArray -> element.any(::hasText)
      else -> false
    }

  private fun colours(image: Image): Int {
    val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
    val seen = HashSet<Int>()
    for (y in 0 until bitmap.height step 5) for (x in 0 until bitmap.width step 5) seen += bitmap.getColor(x, y)
    return seen.size
  }

  private fun same(a: Image, b: Image): Boolean =
    a.encodeToData(EncodedImageFormat.PNG)!!.bytes.contentEquals(
      b.encodeToData(EncodedImageFormat.PNG)!!.bytes
    )

  private fun strip(frames: List<Image>, width: Int, height: Int, scale: Float, file: File) {
    val w = (width * scale).toInt()
    val h = (height * scale).toInt()
    val surface = Surface.makeRasterN32Premul(w * frames.size + 4 * (frames.size - 1), h)
    val canvas = surface.canvas
    canvas.clear(0xFFFFFFFF.toInt())
    frames.forEachIndexed { i, image ->
      canvas.save()
      canvas.translate(i * (w + 4f), 0f)
      canvas.scale(scale, scale)
      canvas.drawImage(image, 0f, 0f)
      canvas.restore()
    }
    file.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
  }
}
