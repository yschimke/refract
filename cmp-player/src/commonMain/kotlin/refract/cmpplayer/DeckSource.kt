package refract.cmpplayer

/**
 * Where a deck's files come from: a folder on disk on the desktop, a web server in a browser.
 * Everything is addressed relative to the deck's `out/`.
 */
interface DeckSource {
  /** What to call the deck before its manifest has been read: usually the folder's name. */
  val name: String

  /** The deck's shape: `deck.json` when there is one, else the `.rc` files present. */
  suspend fun deck(): Deck

  /** A slide's Remote Compose document. */
  suspend fun slide(file: String): ByteArray

  /** A slide's speaker notes (`<file>.notes`), or null when it has none. */
  suspend fun notes(file: String): String?

  /**
   * A number that changes whenever the deck has been rebuilt, or null when this source cannot
   * tell. The player polls it and reloads, so a deck rebuilt by `refract.py` in a terminal shows
   * the new slides without being reopened.
   */
  suspend fun revision(): Long? = null
}
