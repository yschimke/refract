package refract.cmpplayer.live

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import refract.cmpplayer.Deck

/**
 * A deck as refract's component JSON: what `refract.py --json` writes to `out/json/` and json2rc
 * compiles, one document per slide. The live mode composes these trees itself instead of playing
 * the compiled `.rc` files.
 */
class LiveDeck(val deck: Deck, val slides: List<JsonObject>) {
  val width: Int
    get() = deck.width

  val height: Int
    get() = deck.height

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The deck in [path]: a deck directory, its `out/`, or `out/json/`. Each slide in
     * `out/deck.json` is read from the JSON document of the same name.
     */
    fun load(path: File): LiveDeck {
      val out =
        when {
          File(path, "out/deck.json").isFile -> File(path, "out")
          File(path, "deck.json").isFile -> path
          File(path.parentFile ?: path, "deck.json").isFile -> path.parentFile
          else -> error("no out/deck.json under $path: build the deck first")
        }
      val jsonDir = File(out, "json")
      require(jsonDir.isDirectory) {
        "no $jsonDir: the live mode reads refract's component JSON; build with " +
          "`python3 refract.py <deck> --json`"
      }
      val deck = Deck.parse(File(out, "deck.json").readText(), out.parentFile?.name ?: "deck")
      val slides =
        deck.slides.map { slide ->
          val file = File(jsonDir, slide.file.substringAfterLast('/').removeSuffix(".rc") + ".json")
          if (file.isFile) json.parseToJsonElement(file.readText()).jsonObject
          else JsonObject(emptyMap())
        }
      // Code that changes between slides moves token by token: each token keyed along the deck.
      return LiveDeck(deck, CodeMorph.keyed(slides))
    }

    /** The newest modification time under the deck's JSON, to notice a rebuild by. */
    fun revision(path: File): Long =
      path.walkTopDown().filter { it.extension == "json" }.maxOfOrNull { it.lastModified() } ?: 0L
  }
}
