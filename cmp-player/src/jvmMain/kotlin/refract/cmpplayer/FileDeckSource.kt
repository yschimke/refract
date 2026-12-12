package refract.cmpplayer

import ee.schimke.composeai.rcplayer.protocol.RcDocumentCodec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A deck on disk. [path] may be any of the things refractplayer accepts: the deck folder (the one
 * with `slides.md`, whose `out/` is played), the `out/` folder itself, or a single `.rc` file.
 */
class FileDeckSource(path: File) : DeckSource {
  private val single: File? = path.takeIf { it.isFile && it.name.endsWith(".rc") }
  val outDir: File = resolveOutDir(path)
  /** The folder with `slides.md`, when this deck was built by refract. */
  val deckDir: File? =
    if (File(path, "slides.md").isFile) path else outDir.parentFile?.takeIf { File(it, "slides.md").isFile }

  override val name: String = (deckDir ?: single ?: outDir).name.removeSuffix(".rc")

  override suspend fun deck(): Deck =
    withContext(Dispatchers.IO) {
      val manifest = File(outDir, "deck.json")
      if (single != null) {
        // One slide, at its deck's design size: the manifest beside it says, or else the document's
        // own header. Laid out at the default size, a slide of another shape reflows.
        val size =
          runCatching { Deck.parse(manifest.readText()).let { it.width to it.height } }.getOrNull()
            ?: runCatching { RcDocumentCodec.decode(single.readBytes()).header.let { it.width to it.height } }
              .getOrNull()
              ?.takeIf { (w, h) -> w > 0 && h > 0 }
        val deck = Deck.fromFiles(listOf(single.name), name)
        return@withContext if (size == null) deck else deck.copy(width = size.first, height = size.second)
      }
      if (manifest.isFile) {
        Deck.parse(manifest.readText(), name)
      } else {
        Deck.fromFiles(outDir.list()?.toList().orEmpty(), name)
      }
    }

  override suspend fun slide(file: String): ByteArray =
    withContext(Dispatchers.IO) { File(outDir, file).readBytes() }

  override suspend fun notes(file: String): String? =
    withContext(Dispatchers.IO) {
      File(outDir, "$file.notes").takeIf { it.isFile }?.readText()?.trimEnd()?.ifEmpty { null }
    }

  /** The newest modification time among the manifest and the slides. */
  override suspend fun revision(): Long =
    withContext(Dispatchers.IO) {
      if (single != null) return@withContext single.lastModified()
      val files = outDir.listFiles { f -> f.name == "deck.json" || f.name.endsWith(".rc") }
      files.orEmpty().maxOfOrNull { it.lastModified() } ?: 0L
    }

  companion object {
    fun resolveOutDir(path: File): File =
      when {
        path.isFile -> path.absoluteFile.parentFile
        File(path, "deck.json").isFile -> path
        File(path, "out").isDirectory -> File(path, "out")
        else -> path
      }.absoluteFile
  }
}
