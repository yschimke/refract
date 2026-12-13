package refract.cmpplayer.live

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * The pictures a deck's canvases draw (`addbitmap`), each loaded once from the file refract names
 * and kept as the same [ImageBitmap], so a capture writes its bytes once and a slide change does
 * not see a new picture where the same one stays. A file that changes (a rebuild replacing it) is
 * read again.
 */
object LiveImages {
  private class Loaded(val stamp: Pair<Long, Long>, val image: ImageBitmap?)

  private val loaded = HashMap<String, Loaded>()
  private val png = Collections.synchronizedMap(IdentityHashMap<ImageBitmap, ByteArray>())

  /** The picture at [path], or null when it is missing or not an image Skia reads. */
  @Synchronized
  fun load(path: String): ImageBitmap? {
    val file = File(path)
    val stamp = if (file.isFile) file.lastModified() to file.length() else -1L to -1L
    loaded[path]?.takeIf { it.stamp == stamp }?.let { return it.image }
    loaded[path]?.image?.let { png.remove(it) }
    val bytes = if (file.isFile) file.readBytes() else null
    val image =
      bytes?.let { b ->
        runCatching { Image.makeFromEncoded(b).toComposeImageBitmap() }.getOrNull()?.also {
          // A PNG goes into the document as it is; anything else is encoded as one.
          if (b.startsWith(PNG_MAGIC)) png[it] = b
        }
      }
    loaded[path] = Loaded(stamp, image)
    return image
  }

  /**
   * The captures' `encodePng`: a picture [load]ed from a PNG as its own bytes, any other encoded
   * by Skia. Without one a capture writes no bitmap at all.
   */
  val encodePng: (ImageBitmap) -> ByteArray? = { image ->
    png[image] ?: Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
  }

  private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

  private fun ByteArray.startsWith(prefix: ByteArray) =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
