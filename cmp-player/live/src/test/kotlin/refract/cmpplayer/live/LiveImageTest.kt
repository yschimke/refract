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
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface

/** refract's pictures (an image block, `render.py`), composed live. */
class LiveImageTest {
  /** A 40×40 PNG, solid red. */
  private val picture: File =
    File.createTempFile("live-image", ".png").apply {
      deleteOnExit()
      val surface = Surface.makeRasterN32Premul(40, 40)
      surface.canvas.drawPaint(Paint().apply { color = 0xFFFF0000.toInt() })
      writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

  @Test
  fun aPictureIsDrawnScaledToItsRectangleAndCutToItsClip() {
    // As refract writes an image: the picture, a clip with rounded (quadratic) corners, and the
    // picture drawn in a save that holds the clip.
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "addbitmap", "image": ${JsonPrimitive(picture.path)}, "varName": "__img1"},
          {"type": "pathcreate", "id": "clip", "x": 40.0, "y": 0.0},
          {"type": "pathappendlineto", "path": "clip", "x": 160.0, "y": 0.0},
          {"type": "pathappendquadto", "path": "clip", "x1": 200.0, "y1": 0.0, "x2": 200.0, "y2": 40.0},
          {"type": "pathappendlineto", "path": "clip", "x": 200.0, "y": 100.0},
          {"type": "pathappendlineto", "path": "clip", "x": 0.0, "y": 100.0},
          {"type": "pathappendlineto", "path": "clip", "x": 0.0, "y": 40.0},
          {"type": "pathappendquadto", "path": "clip", "x1": 0.0, "y1": 0.0, "x2": 40.0, "y2": 0.0},
          {"type": "pathappendclose", "path": "clip"},
          {"type": "save", "commands": [
            {"type": "clippath", "path": "clip"},
            {"type": "drawbitmap", "image": "${'$'}__img1", "left": 0.0, "top": 0.0, "right": 200.0, "bottom": 100.0}
          ]}
        ]}
        """
      )
    assertTrue(red(image.getColor(100, 50)), "the picture, stretched past its 40×40")
    assertTrue(red(image.getColor(190, 90)), "to the rectangle's corner")
    assertTrue(!red(image.getColor(250, 50)), "and no further")
    assertTrue(!red(image.getColor(2, 2)), "cut to the clip's rounded corner")
    assertTrue(!red(image.getColor(197, 3)), "both of them")
  }

  @Test
  fun aPictureIsCutToARectangularClip() {
    // As refract crops a cover image or a device frame's art: a save holding a cliprect, and in it
    // a nested save drawing the picture larger than the clip.
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "addbitmap", "image": ${JsonPrimitive(picture.path)}, "varName": "__img1"},
          {"type": "save", "commands": [
            {"type": "cliprect", "left": 50.0, "top": 20.0, "right": 150.0, "bottom": 80.0},
            {"type": "save", "commands": [
              {"type": "drawbitmap", "image": "${'$'}__img1", "left": 0.0, "top": 0.0, "right": 300.0, "bottom": 100.0}
            ]}
          ]}
        ]}
        """
      )
    assertTrue(red(image.getColor(100, 50)), "the picture inside the clip")
    assertTrue(!red(image.getColor(30, 50)) && !red(image.getColor(200, 50)), "none left or right of it")
    assertTrue(!red(image.getColor(100, 10)) && !red(image.getColor(100, 90)), "none above or below")
  }

  @Test
  fun aPictureThatIsMissingDrawsNothing() {
    val image =
      render(
        """
        {"type": "canvas", "modifiers": [{"width": 300.0}, {"height": 100.0}], "commands": [
          {"type": "addbitmap", "image": "/no/such/picture.png", "varName": "__img1"},
          {"type": "drawbitmap", "image": "${'$'}__img1", "left": 0.0, "top": 0.0, "right": 300.0, "bottom": 100.0}
        ]}
        """
      )
    assertTrue(!red(image.getColor(150, 50)))
  }

  @Test
  fun aPngIsWrittenAsItsOwnBytesAndLoadedOnce() {
    val loaded = LiveImages.load(picture.path)!!
    assertTrue(loaded === LiveImages.load(picture.path), "the same picture, so a slide change sees it stay")
    assertContentEquals(picture.readBytes(), LiveImages.encodePng(loaded))
    assertNull(LiveImages.load("/no/such/picture.png"))
  }

  @Test
  fun aPictureReplacedOnDiskIsReadAgain() {
    val file = File.createTempFile("live-image", ".png").apply { deleteOnExit() }
    fun write(color: Int, size: Int) {
      val surface = Surface.makeRasterN32Premul(size, size)
      surface.canvas.drawPaint(Paint().apply { this.color = color })
      file.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
    write(0xFFFF0000.toInt(), 40)
    val first = LiveImages.load(file.path)!!
    // A rebuild writes a new picture to the same path.
    write(0xFF0000FF.toInt(), 30)
    file.setLastModified(file.lastModified() + 2000)
    val second = LiveImages.load(file.path)!!
    assertTrue(first !== second, "a changed file is read again")
    assertEquals(30, second.width)
    assertContentEquals(file.readBytes(), LiveImages.encodePng(second))
    assertTrue(second === LiveImages.load(file.path), "and then kept")
  }

  @Test
  fun anotherFormatIsEncodedAsPng() {
    val jpeg =
      File.createTempFile("live-image", ".jpg").apply {
        deleteOnExit()
        writeBytes(Image.makeFromEncoded(picture.readBytes()).encodeToData(EncodedImageFormat.JPEG)!!.bytes)
      }
    val png = LiveImages.encodePng(LiveImages.load(jpeg.path)!!)!!
    assertEquals(0x89.toByte(), png[0])
    assertEquals(40, Image.makeFromEncoded(png).width)
  }

  private fun red(argb: Int) = (argb ushr 16 and 0xFF) > 200 && (argb ushr 8 and 0xFF) < 60 && (argb and 0xFF) < 60

  private fun render(canvas: String): Bitmap {
    val w = 300
    val h = 100
    val slide = JsonObject(mapOf("root" to Json.parseToJsonElement(canvas).jsonObject))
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
}
