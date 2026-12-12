package refract.cmpplayer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A built deck: the playlist of `.rc` slides refract wrote into `out/`, plus what a presenter
 * wants on top of it — titles, sections, which slides have notes.
 *
 * refract writes `out/deck.json` beside the slides, and when it is there the deck is exactly what
 * the author wrote. When it is not (a hand-assembled folder, an older build) the deck degrades to
 * filenames, the same way the C++ refractplayer does: `07_a_graph.rc` still reads as "A graph".
 */
data class Deck(
  val name: String,
  /** The design size every slide is laid out at, in document pixels. */
  val width: Int,
  val height: Int,
  val slides: List<Slide>,
) {
  val sections: List<Slide>
    get() = slides.filter { it.sectionNumber > 0 }

  companion object {
    const val DEFAULT_WIDTH = 1600
    const val DEFAULT_HEIGHT = 900

    private val json = Json { ignoreUnknownKeys = true }

    /** A deck from refract's `deck.json`. */
    fun parse(manifest: String, fallbackName: String = "deck"): Deck {
      val root = json.parseToJsonElement(manifest) as JsonObject
      val records = (root["slides"] as? JsonArray).orEmpty().map { it as JsonObject }
      val slides =
        records.mapIndexed { i, rec ->
          val file = rec.string("file").orEmpty()
          Slide(
            index = i,
            file = file,
            title = rec.string("title")?.takeIf { it.isNotBlank() } ?: titleFromFile(file),
            type = rec.string("type") ?: "content",
            sectionNumber = rec.int("section") ?: 0,
            hasNotes = rec.bool("notes") ?: false,
            sourceFile = rec.string("src"),
            sourceIndex = rec.int("src_index") ?: -1,
          )
        }
      return Deck(
        name = root.string("deck") ?: fallbackName,
        width = root.int("width") ?: DEFAULT_WIDTH,
        height = root.int("height") ?: DEFAULT_HEIGHT,
        slides = withSections(slides),
      )
    }

    /** A deck from nothing but the `.rc` files in a folder, in name order. */
    fun fromFiles(files: List<String>, name: String = "deck"): Deck =
      Deck(
        name = name,
        width = DEFAULT_WIDTH,
        height = DEFAULT_HEIGHT,
        slides =
          files
            .filter { it.endsWith(".rc") }
            .sorted()
            .mapIndexed { i, file ->
              Slide(index = i, file = file, title = titleFromFile(file), type = "content")
            },
      )

    /** `07_a_graph.rc` → "A graph": the number and extension dropped, underscores spaced. */
    fun titleFromFile(file: String): String {
      val stem = file.substringAfterLast('/').removeSuffix(".rc")
      val words = stem.replace(Regex("^\\d+_"), "").replace('_', ' ').trim()
      return words.replaceFirstChar { it.uppercase() }.ifEmpty { stem }
    }

    /** Each slide's [Slide.inSection]: the last section heading at or before it. */
    private fun withSections(slides: List<Slide>): List<Slide> {
      var current = 0
      return slides.map { slide ->
        if (slide.sectionNumber > 0) current = slide.sectionNumber
        slide.copy(inSection = current)
      }
    }

    private fun JsonObject.string(key: String): String? =
      (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? =
      (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
  }
}

data class Slide(
  /** Position in the deck, 0-based. */
  val index: Int,
  /**
   * The slide's file, relative to `out/`: an `.rc` document, or — for a slide that is nothing but
   * a video — the movie itself, which refract copies out for a viewer to play directly.
   */
  val file: String,
  val title: String,
  /** `title`, `section`, `content`, `split`, … as refract names the layout. */
  val type: String,
  /** Set when this slide *is* a section heading. */
  val sectionNumber: Int = 0,
  /** The section this slide falls under; 0 is front matter. */
  val inSection: Int = 0,
  val hasNotes: Boolean = false,
  /** The markdown the slide was written in, relative to the deck folder, when known. */
  val sourceFile: String? = null,
  val sourceIndex: Int = -1,
) {
  /** Whether [file] is a Remote Compose document; a video slide's is the movie (see [file]). */
  val isDocument: Boolean
    get() = file.endsWith(".rc")

  val isSection: Boolean
    get() = sectionNumber > 0
}
