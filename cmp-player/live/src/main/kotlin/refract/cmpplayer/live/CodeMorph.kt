package refract.cmpplayer.live

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Code that changes from one slide to the next moves token by token, the way a "magic move" does:
 * a token both slides show glides from its place on one to its place on the next, and the rest
 * fade out or in.
 *
 * refract writes a code block as a column of rows, one per line, each token its own text
 * (`highlight.py`, the `components` renderer). Keyed by its words alone, as other text is, a
 * token pairs with the token of the same words at the same count on the next slide: one line
 * inserted above shifts every count after it, and tokens trade places. So the deck's code is
 * diffed instead ([heckelMatch], after Rahul Ravikumar's `warp`, which diffs code tokens to
 * animate between snippets): each block against the block in the same place on the slide before,
 * token for token. A token the diff pairs takes the earlier one's key; any other a key of its own.
 * The keys go into the slides' JSON ([LIVE_KEY]), where [LiveSlide] composes each token under its
 * key.
 *
 * The keys run along the deck in order, so going back pairs the same tokens as going forward.
 */
object CodeMorph {
  /** The property a code token's key is written to, read by [LiveSlide]. */
  const val LIVE_KEY = "liveKey"

  /** [slides], each code token given its key. A slide with no code block is returned as is. */
  fun keyed(slides: List<JsonObject>): List<JsonObject> {
    var fresh = 0
    var previous: List<List<String>> = emptyList()
    var previousKeys: List<List<String>> = emptyList()
    return slides.map { slide ->
      val blocks = codeBlocks(slide)
      val keys =
        blocks.mapIndexed { b, tokens ->
          val before = previous.getOrNull(b).orEmpty()
          val beforeKeys = previousKeys.getOrNull(b).orEmpty()
          val match = heckelMatch(before, tokens)
          tokens.indices.map { i -> match[i].takeIf { it >= 0 }?.let(beforeKeys::get) ?: "code:${fresh++}" }
        }
      previous = blocks
      previousKeys = keys
      if (blocks.isEmpty()) slide else withKeys(slide, keys)
    }
  }

  /** Each code block's tokens in [slide], in the order they are composed. */
  internal fun codeBlocks(slide: JsonObject): List<List<String>> {
    val blocks = mutableListOf<List<String>>()
    fun visit(element: JsonElement?) {
      when (element) {
        is JsonObject -> {
          val tokens = codeTokens(element)
          if (tokens != null) blocks += tokens.map { it.string("value").orEmpty() }
          else if (element.string("type") == "stateLayout") visit(shownChild(element)?.second)
          else element.values.forEach(::visit)
        }
        is JsonArray -> element.forEach(::visit)
        else -> {}
      }
    }
    visit(slide)
    return blocks
  }

  /**
   * The tokens of [node] when it is a code block — a column of rows whose children are all text in
   * one font family — or null.
   */
  private fun codeTokens(node: JsonObject): List<JsonObject>? {
    if (node.string("type") != "column") return null
    val rows = (node["children"] as? JsonArray)?.map { it as? JsonObject ?: return null }
    if (rows.isNullOrEmpty() || rows.any { it.string("type") != "row" }) return null
    val tokens =
      rows.flatMap { row ->
        (row["children"] as? JsonArray).orEmpty().map { it as? JsonObject ?: return null }
      }
    if (tokens.isEmpty() || tokens.any { it.string("type") != "text" }) return null
    val family = tokens.first().string("fontFamily") ?: return null
    return tokens.takeIf { tokens.all { it.string("fontFamily") == family } }
  }

  /** [slide] with each code block's tokens given [keys], block by block, in order. */
  private fun withKeys(slide: JsonObject, keys: List<List<String>>): JsonObject {
    var block = 0
    fun rewrite(element: JsonElement): JsonElement =
      when (element) {
        is JsonObject -> {
          if (codeTokens(element) != null) {
            val blockKeys = keys[block++]
            var t = 0
            fun key(node: JsonElement): JsonElement {
              val token = node as JsonObject
              return JsonObject(token + (LIVE_KEY to JsonPrimitive(blockKeys[t++])))
            }
            JsonObject(
              element +
                ("children" to
                  JsonArray(
                    (element["children"] as JsonArray).map { row ->
                      row as JsonObject
                      JsonObject(row + ("children" to JsonArray((row["children"] as JsonArray).map(::key))))
                    }
                  ))
            )
          } else if (element.string("type") == "stateLayout") {
            val (index, shown) = shownChild(element) ?: return element
            val children = (element["children"] as JsonArray).toMutableList()
            children[index] = rewrite(shown)
            JsonObject(element + ("children" to JsonArray(children)))
          } else JsonObject(element.mapValues { rewrite(it.value) })
        }
        is JsonArray -> JsonArray(element.map(::rewrite))
        else -> element
      }
    return rewrite(slide) as JsonObject
  }

  /**
   * The child of a `stateLayout` that [LiveSlide] composes, the last, with its index. refract bakes
   * a crossfade as a stateLayout of the outgoing tree and then the incoming one, and the outgoing
   * copy is never shown: keyed, it would take the slide before's keys from the code that is.
   */
  private fun shownChild(stateLayout: JsonObject): Pair<Int, JsonObject>? =
    (stateLayout["children"] as? JsonArray)?.withIndex()?.lastOrNull { it.value is JsonObject }?.let {
      it.index to it.value as JsonObject
    }

  private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.content
}

/**
 * Which token of [before] each token of [after] is, or -1 for one that is new: P. Heckel, "A
 * technique for isolating differences between files" (CACM 21(4), 1978), over tokens.
 *
 * A token that appears exactly once on each side pairs with itself wherever it has gone; pairs then
 * spread to equal neighbours, forward and back, so the brackets, keywords and punctuation around a
 * unique name follow it. Then what is left pairs in order with a free token of the same words. A
 * token none of that reaches is new (or, on the [before] side, gone). Unlike a longest common
 * subsequence it pairs a block that moved, not only what kept its order.
 */
internal fun heckelMatch(before: List<String>, after: List<String>): IntArray {
  val match = IntArray(after.size) { -1 }
  val taken = BooleanArray(before.size)
  val countBefore = before.groupingBy { it }.eachCount()
  val countAfter = after.groupingBy { it }.eachCount()
  val firstBefore = HashMap<String, Int>()
  before.forEachIndexed { i, token -> firstBefore.putIfAbsent(token, i) }
  // 1. Tokens unique on both sides anchor.
  after.forEachIndexed { j, token ->
    if (countAfter[token] == 1 && countBefore[token] == 1) {
      val i = firstBefore.getValue(token)
      match[j] = i
      taken[i] = true
    }
  }
  // 2. Forward: the token after a pair pairs with the token after its partner when they read the
  // same. 3. Backward, the same from the end.
  for (j in 0 until after.size - 1) {
    val i = match[j]
    if (i >= 0 && i + 1 < before.size && match[j + 1] < 0 && !taken[i + 1] &&
      before[i + 1] == after[j + 1]) {
      match[j + 1] = i + 1
      taken[i + 1] = true
    }
  }
  for (j in after.size - 1 downTo 1) {
    val i = match[j]
    if (i > 0 && match[j - 1] < 0 && !taken[i - 1] && before[i - 1] == after[j - 1]) {
      match[j - 1] = i - 1
      taken[i - 1] = true
    }
  }
  // 4. What is left pairs in order with a free token of the same words, so a token repeated on both
  // sides (a brace, an indent) still moves rather than fading.
  val free = HashMap<String, ArrayDeque<Int>>()
  before.forEachIndexed { i, token -> if (!taken[i]) free.getOrPut(token) { ArrayDeque() }.addLast(i) }
  after.forEachIndexed { j, token ->
    if (match[j] < 0) free[token]?.removeFirstOrNull()?.let { match[j] = it }
  }
  return match
}
