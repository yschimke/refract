package refract.cmpplayer.live

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import ee.schimke.composeai.rcplayer.compose.RcComposePlayer
import ee.schimke.composeai.rcplayer.compose.RcPlayerTheme
import ee.schimke.composeai.rcplayer.edit.combineAsStates
import ee.schimke.composeai.rcplayer.runtime.RcNamedValue
import ee.schimke.composeai.rcplayer.protocol.RcDocumentCodec
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

/**
 * The second variant: each slide change as one document the edit library writes from the two
 * compiled slides ([editedTransition]), played by a plain `RcComposePlayer`, forwards and back.
 *
 * Each change is played from its first frame and switched by the host after 0.1 s; the strip
 * `NN-MM.png` (in `edited/`) shows it. It must open on the slide it leaves and settle on the slide
 * it reaches: each end is compared with
 * that slide played on its own at the same moment, so an animated background matches too.
 *
 * Needs the deck compiled without baked transitions: `python3 refract.py examples/deck`.
 */
class EditedTransitionRenderTest {
  private val root = File(System.getProperty("refract.root") ?: "../..")
  private val renderDir = File(System.getProperty("render.dir") ?: "build/live-render")

  @Test fun deck() = render("deck")

  @Test fun tutorial() = render("tutorial")

  private fun render(name: String) {
    val out = File(root, "examples/$name/out")
    val manifest = File(out, "deck.json").takeIf { it.isFile }
    if (manifest == null) {
      println("skipped: no $out/deck.json (python3 refract.py examples/$name)")
      return
    }
    val deck = Json.parseToJsonElement(manifest.readText()).jsonObject
    val w = deck["width"]!!.jsonPrimitive.content.toInt()
    val h = deck["height"]!!.jsonPrimitive.content.toInt()
    val slides =
      deck["slides"]!!.jsonArray.map { File(out, it.jsonObject["file"]!!.jsonPrimitive.content).readBytes() }
    val dir = File(renderDir, "$name/edited").apply { mkdirs() }

    val path = slides.indices.toList() + slides.indices.reversed().drop(1)
    var shared = 0
    var moved = 0
    val opens = ArrayList<String>()
    val settles = ArrayList<String>()
    val selfSettles = ArrayList<String>()
    for (step in 1 until path.size) {
      val from = path[step - 1]
      val to = path[step]
      val document = editedTransition(slides[from], slides[to])
      shared +=
        RcDocumentCodec.decode(slides[from])
          .combineAsStates(RcDocumentCodec.decode(slides[to]))
          .sharedElements
          .size
      val frames = play(document, w, h, 49, switchAt = 6)
      strip(frames, w, h, 0.2f, File(dir, "%02d-%02d.png".format(from + 1, to + 1)))
      // The same change switching itself on its own clock, with no host.
      val selfPlayed = play(editedTransition(slides[from], slides[to], selfPlaying = true), w, h, 49)
      strip(selfPlayed, w, h, 0.2f, File(dir, "self-%02d-%02d.png".format(from + 1, to + 1)))

      val first = frames.first()
      val last = frames.last()
      val fromAtFirst = play(slides[from], w, h, 1).last()
      val toAtFirst = play(slides[to], w, h, 1).last()
      val toAtLast = play(slides[to], w, h, 49).last()
      val fromAtLast = play(slides[from], w, h, 49).last()
      if (!same(frames[2], frames.last())) moved++
      if (difference(first, fromAtFirst) > difference(first, toAtFirst)) opens += "${from + 1}→${to + 1}"
      val settled = difference(last, toAtLast)
      if (settled >= 0.5 || settled > difference(last, fromAtLast)) {
        settles += "${from + 1}→${to + 1} (${"%.2f".format(settled)})"
      }
      if (difference(selfPlayed.last(), toAtLast) >= 0.5) selfSettles += "${from + 1}→${to + 1}"
    }
    println("$name: not opening on the slide left: $opens; not settling on the slide reached: $settles")
    assertTrue(moved > 0, "$name: no edited transition animated")
    assertTrue(opens.isEmpty(), "$name: $opens do not open on the slide they leave")
    assertTrue(settles.isEmpty(), "$name: $settles do not settle on the slide they reach")
    assertTrue(selfSettles.isEmpty(), "$name: $selfSettles do not settle when switching themselves")
    println("$name: ${path.size - 1} edited transitions, $moved animated, $shared shared elements; strips in $dir")
  }

  /**
   * [document] played from its first frame, one frame per 1/60 s, keeping every 6th and the last;
   * at frame [switchAt] the host moves it to its second branch ([EDITED_STATE] = 1).
   */
  private fun play(document: ByteArray, w: Int, h: Int, frames: Int, switchAt: Int? = null): List<Image> {
    val values = mutableStateMapOf<String, RcNamedValue>(EDITED_STATE to RcNamedValue.Integer(0))
    val scene =
      ImageComposeScene(w, h, Density(1f)) {
        LiveFrame(w, h, Modifier.fillMaxSize()) {
          RcComposePlayer(document, Modifier.fillMaxSize(), theme = RcPlayerTheme.Light, namedValues = values)
        }
      }
    return try {
      (0 until frames).mapNotNull { f ->
        if (f == switchAt) values[EDITED_STATE] = RcNamedValue.Integer(1)
        val image = scene.render(f * 16_666_667L)
        image.takeIf { f % 6 == 0 || f == frames - 1 }
      }
    } finally {
      scene.close()
    }
  }

  private fun same(a: Image, b: Image): Boolean = difference(a, b) == 0.0

  /** Mean absolute difference per channel, 0–255, sampled every 4th pixel. */
  private fun difference(a: Image, b: Image): Double {
    val x = Bitmap.makeFromImage(a)
    val y = Bitmap.makeFromImage(b)
    var sum = 0L
    var n = 0
    for (j in 0 until x.height step 4) for (i in 0 until x.width step 4) {
      val p = x.getColor(i, j)
      val q = y.getColor(i, j)
      for (s in intArrayOf(0, 8, 16)) sum += abs((p shr s and 0xff) - (q shr s and 0xff))
      n += 3
    }
    return sum.toDouble() / n
  }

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
