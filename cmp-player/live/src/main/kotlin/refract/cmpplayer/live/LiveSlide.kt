package refract.cmpplayer.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import ee.schimke.composeai.rccreation.common.Profile
import ee.schimke.composeai.rccreation.common.RcPlatformProfiles
import ee.schimke.composeai.rccreation.common.RcProfiles
import ee.schimke.composeai.rccreation.compose.layout.RemoteAlignment
import ee.schimke.composeai.rccreation.compose.layout.RemoteArrangement
import ee.schimke.composeai.rccreation.compose.layout.RemoteBox
import ee.schimke.composeai.rccreation.compose.layout.RemoteCanvas
import ee.schimke.composeai.rccreation.compose.layout.RemoteColumn
import ee.schimke.composeai.rccreation.compose.layout.RemoteComposable
import ee.schimke.composeai.rccreation.compose.layout.RemoteDrawScope
import ee.schimke.composeai.rccreation.compose.layout.RemoteFlowRow
import ee.schimke.composeai.rccreation.compose.layout.RemoteOffset
import ee.schimke.composeai.rccreation.compose.layout.RemoteRow
import ee.schimke.composeai.rccreation.compose.layout.RemoteSize
import ee.schimke.composeai.rccreation.compose.layout.RemoteText
import ee.schimke.composeai.rccreation.compose.text.RemoteTextOverflow
import ee.schimke.composeai.rccreation.compose.modifier.MaxExplicitComponentId
import ee.schimke.composeai.rccreation.compose.modifier.RemoteModifier
import ee.schimke.composeai.rccreation.compose.modifier.alpha
import ee.schimke.composeai.rccreation.compose.modifier.background
import ee.schimke.composeai.rccreation.compose.modifier.clip
import ee.schimke.composeai.rccreation.compose.modifier.componentId
import ee.schimke.composeai.rccreation.compose.modifier.fillMaxHeight
import ee.schimke.composeai.rccreation.compose.modifier.fillMaxSize
import ee.schimke.composeai.rccreation.compose.modifier.fillMaxWidth
import ee.schimke.composeai.rccreation.compose.modifier.height
import ee.schimke.composeai.rccreation.compose.modifier.offset
import ee.schimke.composeai.rccreation.compose.modifier.padding
import ee.schimke.composeai.rccreation.compose.modifier.width
import ee.schimke.composeai.rccreation.compose.shapes.RemoteRoundedCornerShape
import ee.schimke.composeai.rccreation.compose.state.RemoteColor
import ee.schimke.composeai.rccreation.compose.state.RemotePaint
import ee.schimke.composeai.rccreation.compose.state.RemotePaintingStyle
import ee.schimke.composeai.rccreation.compose.state.rdp
import ee.schimke.composeai.rccreation.compose.state.rf
import ee.schimke.composeai.rccreation.compose.state.rs
import ee.schimke.composeai.rccreation.compose.state.rsp
import ee.schimke.composeai.rccreation.compose.text.RemoteFontFamily
import ee.schimke.composeai.rccreation.compose.text.RemoteFontWeight
import ee.schimke.composeai.rccreation.compose.text.RemoteTextAlign
import ee.schimke.composeai.rccreation.compose.modifier.RemoteBlurEffect
import ee.schimke.composeai.rccreation.compose.modifier.graphicsLayer
import ee.schimke.composeai.rccreation.compose.path.RemotePath
import ee.schimke.composeai.rccreation.compose.shaders.RemoteRuntimeShader
import ee.schimke.composeai.rccreation.compose.shaders.RemoteShader
import ee.schimke.composeai.rccreation.compose.state.RemoteFloat
import ee.schimke.composeai.rccreation.compose.state.RemoteTimeVariables
import ee.schimke.composeai.rccreation.compose.capture.addBitmap
import ee.schimke.composeai.rccreation.compose.layout.RemoteContentScale
import ee.schimke.composeai.rccreation.compose.state.RemoteImageBitmap
import ee.schimke.composeai.rccreation.compose.state.creationState
import ee.schimke.composeai.rccreation.compose.state.abs
import ee.schimke.composeai.rccreation.compose.state.ceil
import ee.schimke.composeai.rccreation.compose.state.cos
import ee.schimke.composeai.rccreation.compose.state.floor
import ee.schimke.composeai.rccreation.compose.state.max
import ee.schimke.composeai.rccreation.compose.state.min
import ee.schimke.composeai.rccreation.compose.state.pow
import ee.schimke.composeai.rccreation.compose.state.round
import ee.schimke.composeai.rccreation.compose.state.sin
import ee.schimke.composeai.rccreation.compose.state.sqrt
import ee.schimke.composeai.rccreation.compose.state.tan
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

/**
 * One slide of refract's component JSON, composed with the Compose creation API rather than
 * compiled by json2rc — so that a deck is one composition whose slides are states of it, and
 * moving between them is a recomposition the player can animate.
 *
 * What is composed is the JSON's own tree: boxes, rows, columns and flows, their modifiers, text,
 * and canvases' shapes, lines, paths, anchored text, AGSL shaders and pictures, which draw
 * refract's graphs, its animated backgrounds and its images cut to rounded corners.
 *
 * Identity is what makes a slide change a morph rather than a cut. A text is the same element on
 * two slides when its value is ("the third `Bullet` on both"), the slides' titles are one element
 * whatever their words, and a canvas is the same when it draws the same
 * commands (a bullet's dot); the n-th of equal elements on one slide is matched with the n-th on
 * the other. Each takes an explicit component id from that identity and a composition key, so the
 * id survives the element moving elsewhere in the tree. Containers are matched by their place.
 */
@Composable
@RemoteComposable
fun LiveSlide(document: JsonObject) {
  val root = slideTree(document) ?: return
  Node(root, RemoteModifier, Identities(graphNodeLabels(root), slideTitle(document)))
}

/**
 * The slide's title, as refract writes it in the document's header (`contentDescription`), or null
 * when it has none (refract then writes `Slide N`).
 */
internal fun slideTitle(document: JsonObject): String? =
  (document["header"] as? JsonObject)?.string("contentDescription")
    ?.takeUnless { Regex("Slide \\d+").matches(it) }
    ?.let(::titleText)

/** A title as its text shows it: refract's `<br>` a line break, and no edge spaces. */
private fun titleText(value: String): String = value.replace(Regex("<br\\s*/?>"), "\n").trim()

/** Every graph node in [tree], its label by its box, to tell which node a glow outline is for. */
internal fun graphNodeLabels(tree: JsonElement): Map<List<Float>, String> = buildMap {
  fun walk(e: JsonElement) {
    when (e) {
      is JsonObject -> {
        if (e.string("type") == "canvas") {
          for (n in graphNodes(e["commands"] as? JsonArray ?: JsonArray(emptyList()))) {
            putIfAbsent(listOf(n.left, n.top, n.right, n.bottom), n.label)
          }
        }
        e.values.forEach(::walk)
      }
      is JsonArray -> e.forEach(::walk)
      else -> {}
    }
  }
  walk(tree)
}

/**
 * The slide's own tree. A slide refract builds with a transition (`:: same`, or `--transitions`)
 * has an array root: the variables that drive the baked animation, then the tree. Live mode
 * animates by itself, so it takes the tree, leaves the variables and [settles][settled] what the
 * baked animation moves.
 */
internal fun slideTree(document: JsonObject): JsonObject? {
  val root = document["root"]
  val tree =
    when (root) {
      is JsonObject -> root
      is JsonArray -> root.filterIsInstance<JsonObject>().lastOrNull { it.string("type") != "variable" }
      else -> null
    } ?: return null
  val progress =
    (root as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.takeIf { v -> v.string("type") == "variable" }?.string("name") }.toSet()
  if (progress.isEmpty()) return tree
  val header = document["header"] as? JsonObject
  return settled(tree, progress, header?.float("width") ?: Float.MAX_VALUE, header?.float("height") ?: Float.MAX_VALUE)
}

/**
 * A baked transition's tree as it ends. The variables a transition document declares are its
 * progress, which runs to 1; every modifier expression that reads only them is replaced by its
 * value there. What that leaves invisible goes: a node faded to alpha 0 (a `:: same` exit), one
 * collapsed to no width or height, or one moved a whole slide away (the outgoing slide of a
 * push). An entering bullet settles at offset 0 and full alpha, so it stays.
 */
internal fun settled(node: JsonObject, progress: Set<String>, width: Float, height: Float): JsonObject {
  val modifiers = (node["modifiers"] as? JsonArray)?.let { list -> JsonArray(list.map { settledModifier(it, progress) }) }
  val children =
    (node["children"] as? JsonArray)?.let { list ->
      JsonArray(
        list.filterIsInstance<JsonObject>().map { settled(it, progress, width, height) }.filterNot { gone(it, width, height) }
      )
    }
  // A graph that morphs between slides writes its coordinates and paint alphas as expressions.
  val commands = (node["commands"] as? JsonArray)?.let { list -> JsonArray(list.map { settledCommand(it, progress) }) }
  var out: Map<String, JsonElement> = node
  if (modifiers != null) out = out + ("modifiers" to modifiers)
  if (commands != null) out = out + ("commands" to commands)
  if (children != null) out = out + ("children" to children)
  return JsonObject(out)
}

private fun settledModifier(entry: JsonElement, progress: Set<String>): JsonElement {
  val obj = entry as? JsonObject ?: return entry
  return JsonObject(
    obj.mapValues { (_, value) ->
      when (value) {
        is JsonPrimitive -> settledValue(value, progress)
        is JsonObject -> JsonObject(value.mapValues { (_, v) -> if (v is JsonPrimitive) settledValue(v, progress) else v })
        else -> value
      }
    }
  )
}

private fun settledCommand(entry: JsonElement, progress: Set<String>): JsonElement {
  val obj = entry as? JsonObject ?: return entry
  return JsonObject(
    obj.mapValues { (_, value) ->
      when (value) {
        is JsonPrimitive -> settledValue(value, progress)
        is JsonArray -> JsonArray(value.map { settledModifier(it, progress) })
        // A shader's uniforms: a transition overlay reads the transition's progress.
        is JsonObject -> settledCommand(value, progress)
        else -> value
      }
    }
  )
}

private fun settledValue(value: JsonPrimitive, progress: Set<String>): JsonPrimitive {
  if (!value.isString || '$' !in value.content) return value
  return Expression.at(value.content) { name -> if (name in progress) 1.0 else null }?.let { JsonPrimitive(it + 0.0) } ?: value
}

/**
 * Whether a settled [node] would show nothing: faded out, collapsed, or moved a slide away. Only a
 * node that fills the slide along an axis is known to have left it when moved that far along it: a
 * push moves full-slide boxes, but a scrolling slide moves a column taller than the slide up by
 * more than its height and its lower part still shows.
 */
private fun gone(node: JsonObject, width: Float, height: Float): Boolean {
  val fills = (node["modifiers"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
  val fillsWidth = "fillMaxSize" in fills || "fillMaxWidth" in fills
  val fillsHeight = "fillMaxSize" in fills || "fillMaxHeight" in fills
  for (entry in (node["modifiers"] as? JsonArray).orEmpty()) {
    val m = entry as? JsonObject ?: continue
    val alpha = m.float("alpha") ?: (m["graphicsLayer"] as? JsonObject)?.float("alpha")
    if (alpha != null && alpha <= 0f) return true
    if (m.float("height") == 0f || m.float("width") == 0f) return true
    val offset = m["offset"] as? JsonObject ?: continue
    if (fillsWidth && abs(offset.float("x") ?: 0f) >= width) return true
    if (fillsHeight && abs(offset.float("y") ?: 0f) >= height) return true
  }
  return false
}

/**
 * An expression in a canvas command (`"110.0 + 55.0 * sin(animTime * 2.0)"`) as a [RemoteFloat],
 * which the player evaluates every frame, as json2rc compiles one: numbers, `+ - * /`, unary minus,
 * parentheses, the canvas's `width` and `height`, the clocks `animTime` and `continuousSec`, and
 * the functions `sin cos tan abs sqrt floor ceil round min max pow`. Null for anything else, a
 * `$variable` among them.
 */
internal class RemoteExpression private constructor(private val text: String, private val canvas: RemoteSize) {
  private var i = 0

  companion object {
    fun of(text: String, canvas: RemoteSize): RemoteFloat? =
      runCatching { RemoteExpression(text, canvas).run { sum().also { skip(); check(i == text.length) } } }.getOrNull()
  }

  private fun skip() {
    while (i < text.length && text[i].isWhitespace()) i++
  }

  private fun sum(): RemoteFloat {
    var v = product()
    while (true) {
      skip()
      when (text.getOrNull(i)) {
        '+' -> { i++; v += product() }
        '-' -> { i++; v -= product() }
        else -> return v
      }
    }
  }

  private fun product(): RemoteFloat {
    var v = unary()
    while (true) {
      skip()
      when (text.getOrNull(i)) {
        '*' -> { i++; v *= unary() }
        '/' -> { i++; v /= unary() }
        else -> return v
      }
    }
  }

  private fun unary(): RemoteFloat {
    skip()
    if (text.getOrNull(i) == '-') { i++; return -unary() }
    return atom()
  }

  private fun atom(): RemoteFloat {
    skip()
    val c = text[i]
    return when {
      c == '(' -> { i++; sum().also { expect(')') } }
      c.isDigit() || c == '.' -> {
        val start = i
        while (i < text.length && (text[i].isDigit() || text[i] == '.')) i++
        text.substring(start, i).toFloat().rf
      }
      c.isLetter() -> {
        val n = name()
        skip()
        if (text.getOrNull(i) != '(') {
          return when (n) {
            "width" -> canvas.width
            "height" -> canvas.height
            "animTime" -> RemoteTimeVariables.animationTime
            "continuousSec" -> RemoteTimeVariables.continuousSeconds
            else -> error("unknown name $n")
          }
        }
        i++
        val args = mutableListOf(sum())
        while (true) {
          skip()
          if (text.getOrNull(i) == ',') { i++; args += sum() } else break
        }
        expect(')')
        fun one() = args.single()
        when (n) {
          "sin" -> sin(one())
          "cos" -> cos(one())
          "tan" -> tan(one())
          "abs" -> abs(one())
          "sqrt" -> sqrt(one())
          "floor" -> floor(one())
          "ceil" -> ceil(one())
          "round" -> round(one())
          "min" -> min(args[0], args[1])
          "max" -> max(args[0], args[1])
          "pow" -> pow(args[0], args[1])
          else -> error("unknown function $n")
        }
      }
      else -> error("unexpected $c")
    }
  }

  private fun name(): String {
    val start = i
    while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
    return text.substring(start, i)
  }

  private fun expect(c: Char) {
    skip()
    check(text.getOrNull(i) == c)
    i++
  }
}

/**
 * The arithmetic refract writes in an expression (numbers, `$variables`, `+ - * /`, parentheses,
 * `min`, `max`), evaluated; null when it reads anything [variable] has no value for.
 */
internal class Expression private constructor(private val text: String, private val variable: (String) -> Double?) {
  private var i = 0

  companion object {
    fun at(text: String, variable: (String) -> Double?): Double? =
      runCatching { Expression(text, variable).run { sum().also { skip(); check(i == text.length) } } }.getOrNull()
  }

  private fun skip() {
    while (i < text.length && text[i].isWhitespace()) i++
  }

  private fun sum(): Double {
    var v = product()
    while (true) {
      skip()
      when (text.getOrNull(i)) {
        '+' -> { i++; v += product() }
        '-' -> { i++; v -= product() }
        else -> return v
      }
    }
  }

  private fun product(): Double {
    var v = unary()
    while (true) {
      skip()
      when (text.getOrNull(i)) {
        '*' -> { i++; v *= unary() }
        '/' -> { i++; v /= unary() }
        else -> return v
      }
    }
  }

  private fun unary(): Double {
    skip()
    if (text.getOrNull(i) == '-') { i++; return -unary() }
    return atom()
  }

  private fun atom(): Double {
    skip()
    val c = text[i]
    return when {
      c == '(' -> { i++; sum().also { expect(')') } }
      c == '$' -> { i++; variable(name()) ?: error("unknown variable") }
      c.isDigit() || c == '.' -> {
        val start = i
        while (i < text.length && (text[i].isDigit() || text[i] == '.')) i++
        text.substring(start, i).toDouble()
      }
      c.isLetter() -> {
        val f = name()
        expect('(')
        val a = sum()
        expect(',')
        val b = sum()
        expect(')')
        when (f) {
          "min" -> min(a, b)
          "max" -> max(a, b)
          else -> error("unknown function")
        }
      }
      else -> error("unexpected $c")
    }
  }

  private fun name(): String {
    val start = i
    while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
    return text.substring(start, i)
  }

  private fun expect(c: Char) {
    skip()
    check(text.getOrNull(i) == c)
    i++
  }
}

/**
 * What the live documents are written for: the AndroidX player's operations and the experimental
 * ones, which hold the flow layout refract's inline text uses (json2rc writes it unchecked).
 */
val LiveProfile: Profile =
  RcPlatformProfiles.ANDROIDX.let {
    Profile(it.apiLevel, RcProfiles.PROFILE_ANDROIDX or RcProfiles.PROFILE_EXPERIMENTAL, it.profileFactory)
  }

/** The occurrences of each identity on one slide, counted in composition order. */
private class Identities(
  val nodeLabels: Map<List<Float>, String> = emptyMap(),
  private val title: String? = null,
) {
  private var titled = false

  /**
   * The identity of a text with [value]: the slide's title is `title` whatever its words, so the
   * title of one slide and of the next are one element that morphs (the first text that reads
   * it); any other text is its words.
   */
  fun text(value: String): String {
    if (!titled && title != null && titleText(value) == title) {
      titled = true
      return next("title")
    }
    return next("text:$value")
  }

  private val seen = HashMap<String, Int>()

  fun next(identity: String): String {
    val n = seen[identity] ?: 0
    seen[identity] = n + 1
    return "$identity#$n"
  }
}

/**
 * The identity of a code line ([CodeMorph]): its tokens' keys, so a line both slides show alike is
 * one element and any other line one of its own. A line that changed cross-fades as a line while
 * its tokens move by themselves; shared as the same row, it was laid out at every width in between
 * and squeezed the tokens leaving it.
 */
private fun codeLine(node: JsonObject): String? {
  val keys =
    (node["children"] as? JsonArray).orEmpty().map {
      (it as? JsonObject)?.string(CodeMorph.LIVE_KEY) ?: return null
    }
  return if (keys.isEmpty()) null else "line:" + keys.joinToString(",")
}

/** An explicit component id for [identity]: below every id the creator assigns itself. */
internal fun stableId(identity: String): Int =
  MaxExplicitComponentId - 1 - Math.floorMod(identity.hashCode(), 100_000_000)

@Composable
@RemoteComposable
private fun Node(node: JsonObject, scoped: RemoteModifier, ids: Identities) {
  val modifier = modifiers(node["modifiers"], scoped)
  when (node.string("type")) {
    "box" ->
      RemoteBox(modifier, contentAlignment = boxAlignment(node)) {
        Children(node, ids) { RemoteModifier }
      }
    "column" ->
      RemoteColumn(
        modifier,
        verticalArrangement =
          when (node.string("verticalArrangement") ?: node.string("verticalAlignment")) {
            "center" -> RemoteArrangement.Center
            "bottom" -> RemoteArrangement.Bottom
            else -> RemoteArrangement.Top
          },
        horizontalAlignment =
          when (node.string("horizontalAlignment")) {
            "center" -> RemoteAlignment.CenterHorizontally
            "end" -> RemoteAlignment.End
            else -> RemoteAlignment.Start
          },
      ) {
        Children(node, ids) { weight -> RemoteModifier.weight(weight.rf) }
      }
    "row" ->
      RemoteRow(
        codeLine(node)?.let { key -> modifier.componentId(stableId(ids.next(key))) } ?: modifier,
        horizontalArrangement =
          when (node.string("horizontalAlignment")) {
            "center" -> RemoteArrangement.Center
            "end" -> RemoteArrangement.End
            else -> RemoteArrangement.Start
          },
        verticalAlignment =
          when (node.string("verticalAlignment")) {
            "center" -> RemoteAlignment.CenterVertically
            "bottom" -> RemoteAlignment.Bottom
            else -> RemoteAlignment.Top
          },
      ) {
        Children(node, ids) { weight -> RemoteModifier.weight(weight.rf) }
      }
    "flow" -> RemoteFlowRow(modifier) { Children(node, ids) { RemoteModifier } }
    // A baked crossfade (`--transitions`): the previous slide, then this one. Only this one.
    "stateLayout" ->
      (node["children"] as? JsonArray)?.filterIsInstance<JsonObject>()?.lastOrNull()?.let {
        RemoteBox(modifier) { Node(it, RemoteModifier, ids) }
      } ?: RemoteBox(modifier)
    "text" -> {
      val value = node.string("value").orEmpty()
      // A code token takes the key [CodeMorph] gave it along the deck; other text its words.
      val id = node.string(CodeMorph.LIVE_KEY)?.let(ids::next) ?: ids.text(value)
      // The title morphs into the next slide's, other words at another width: its box takes every
      // width in between, and a title cut to it read as a third title. It draws past the box
      // instead, and wraps as its column wraps it (the player keeps a moving text at its own size).
      val title = id.startsWith("title#")
      // A code token's spaces are no-break spaces, as wide in a monospace face: the player sizes a
      // text from its first glyph to its last, and a token of spaces (an indent, the gap between
      // `fun` and its name) measured nothing and closed up.
      val shown =
        if (node.string(CodeMorph.LIVE_KEY) != null) value.replace(' ', '\u00A0') else value
      key(id) {
        RemoteText(
          shown.rs,
          modifier.componentId(stableId(id)),
          color = color(node.string("color")) ?: RemoteColor(0xFF000000.toInt()),
          fontSize = (node.float("fontSize") ?: 14f).rsp,
          fontWeight = node.float("fontWeight")?.let { RemoteFontWeight(it.rf) },
          fontFamily =
            when (node.string("fontFamily")) {
              "monospace" -> RemoteFontFamily.Monospace
              "serif" -> RemoteFontFamily.Serif
              "sans-serif" -> RemoteFontFamily.SansSerif
              else -> null
            },
          textAlign = if (node.string("textAlign") == "center") RemoteTextAlign.Center else null,
          overflow = if (title) RemoteTextOverflow.Visible else RemoteTextOverflow.Clip,
        )
      }
    }
    "canvas" -> {
      val commands = node["commands"] as? JsonArray ?: JsonArray(emptyList())
      val graph = graphNodes(commands).ifEmpty { graphGlows(commands, ids.nodeLabels) }
      if (graph.isEmpty()) {
        val id = ids.next("canvas:$commands")
        key(id) { RemoteCanvas(modifier.componentId(stableId(id))) { draw(commands) } }
      } else {
        Graph(commands, graph, modifier, ids)
      }
    }
    // An element this does not compose yet keeps its space.
    else -> RemoteBox(modifier)
  }
}

/**
 * A graph's canvas with each node its own component, keyed by its label, so a node that moves
 * between two slides (a magic move) glides there rather than fading out in one place and in at
 * another. The edges and clusters drawn before the first node stay one canvas behind the nodes,
 * and what is drawn after the last (the arrowheads) one canvas in front, as refract layers them.
 */
@Composable
@RemoteComposable
private fun Graph(commands: JsonArray, nodes: List<GraphNode>, modifier: RemoteModifier, ids: Identities) {
  val inNode = nodes.flatMap { it.commands }.toSet()
  val last = nodes.last().commands.last
  val behind = JsonArray(commands.filterIndexed { i, _ -> i !in inNode && i < last })
  val front = JsonArray(commands.filterIndexed { i, _ -> i > last })
  RemoteBox(modifier) {
    if (behind.isNotEmpty()) {
      val back = ids.next("canvas:$behind")
      key(back) { RemoteCanvas(RemoteModifier.fillMaxSize().componentId(stableId(back))) { draw(behind) } }
    }
    for (n in nodes) {
      val id = ids.next("graphnode:${n.label}")
      // Room around the box for its stroke, which straddles the edge.
      val left = (n.left - NODE_MARGIN).coerceAtLeast(0f)
      val top = (n.top - NODE_MARGIN).coerceAtLeast(0f)
      val w = n.right + NODE_MARGIN - left
      val h = n.bottom + NODE_MARGIN - top
      val own = JsonArray(commands.slice(n.commands).map { relative(it, left, top, w, h) })
      // Placed by a box's padding, not an offset: an offset moves what the canvas draws but not
      // its bounds, and a shared element (a `StateLayout` switch's) moves its bounds. The box is
      // keyed by where it puts the node, so only the node itself is paired across slides: a box
      // paired too moves the node twice over.
      key(id) {
        RemoteBox(RemoteModifier.padding(start = left.rdp, top = top.rdp).componentId(stableId("$id@$left,$top"))) {
          RemoteCanvas(
            RemoteModifier.width(w.rdp).height(h.rdp)
              .componentId(stableId(id))
          ) {
            draw(own)
          }
        }
      }
    }
    if (front.isNotEmpty()) {
      val ahead = ids.next("canvas:$front")
      key(ahead) { RemoteCanvas(RemoteModifier.fillMaxSize().componentId(stableId(ahead))) { draw(front) } }
    }
  }
}

private const val NODE_MARGIN = 8f

/** A graph node refract drew in a canvas, by the commands that draw it. */
internal class GraphNode(val label: String, val commands: IntRange, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The nodes refract's graphs (`refractkit/graph.py`, `_node_cmds`) draw: a fill paint and a rounded
 * rectangle, a stroke paint and the same rectangle, a text paint and the label anchored in it.
 */
internal fun graphNodes(commands: JsonArray): List<GraphNode> {
  val c = commands.map { it as? JsonObject }
  fun type(i: Int) = c.getOrNull(i)?.string("type")
  fun style(i: Int) = (c.getOrNull(i)?.get("ops") as? JsonArray).orEmpty().firstNotNullOfOrNull { (it as? JsonObject)?.string("style") }
  fun hasTextSize(i: Int) = (c.getOrNull(i)?.get("ops") as? JsonArray).orEmpty().any { (it as? JsonObject)?.float("textSize") != null }
  val out = ArrayList<GraphNode>()
  var i = 0
  while (i + 5 < c.size) {
    val rect = c[i + 1]
    val box = rect?.let { r -> listOf("left", "top", "right", "bottom").map { r.float(it) } }
    val label = (c[i + 5]?.get("text") as? JsonPrimitive)?.contentOrNull
    val matches =
      type(i) == "paint" && style(i) == "fill" && !hasTextSize(i) && c[i]?.get("shader") == null &&
        type(i + 1) == "drawroundrect" && box != null && box.all { it != null } &&
        type(i + 2) == "paint" && style(i + 2) == "stroke" &&
        type(i + 3) == "drawroundrect" && listOf("left", "top", "right", "bottom").map { c[i + 3]?.float(it) } == box &&
        type(i + 4) == "paint" && hasTextSize(i + 4) &&
        type(i + 5) == "drawtextanchored" && label != null
    if (matches) {
      out += GraphNode(label!!, i..i + 5, box!![0]!!, box[1]!!, box[2]!!, box[3]!!)
      i += 6
    } else {
      i++
    }
  }
  return out
}

/**
 * A command of a node's canvas at ([left], [top]), [w]×[h], drawn in proportion to the canvas's
 * size (`width`, `height`) rather than at fixed points: a node moving between slides is drawn twice
 * while it moves, the copy it leaves and the one it reaches, each laid out at the size in between,
 * and drawn so they coincide.
 */
private fun relative(command: JsonElement, left: Float, top: Float, w: Float, h: Float): JsonElement {
  val obj = command as? JsonObject ?: return command
  return JsonObject(
    obj.mapValues { (k, v) ->
      val f = (v as? JsonPrimitive)?.takeUnless { it.isString }?.floatOrNull
      when {
        f == null -> v
        k in setOf("left", "right", "x", "cx", "x1", "x2") -> JsonPrimitive("width * " + "%.6f".format(java.util.Locale.ROOT, (f - left) / w))
        k in setOf("top", "bottom", "y", "cy", "y1", "y2") -> JsonPrimitive("height * " + "%.6f".format(java.util.Locale.ROOT, (f - top) / h))
        else -> v
      }
    }
  )
}

/**
 * The glow refract draws behind a graph's nodes (`_node_glow_cmds`): a canvas of only stroke paints and
 * rounded rectangles, one pair a node, blurred. Each is keyed by the label of the node with the
 * same box ([labels], the slide's nodes), so it glides with its node; one with no such node, by its
 * place.
 */
internal fun graphGlows(commands: JsonArray, labels: Map<List<Float>, String> = emptyMap()): List<GraphNode> {
  if (commands.isEmpty() || commands.size % 2 != 0) return emptyList()
  return commands.chunked(2).mapIndexed { n, (paint, rect) ->
    val p = paint as? JsonObject ?: return emptyList()
    val r = rect as? JsonObject ?: return emptyList()
    val stroke = (p["ops"] as? JsonArray).orEmpty().any { (it as? JsonObject)?.string("style") == "stroke" }
    val box = listOf("left", "top", "right", "bottom").map { r.float(it) ?: return emptyList() }
    if (p.string("type") != "paint" || !stroke || p["shader"] != null || r.string("type") != "drawroundrect") return emptyList()
    GraphNode(labels[box]?.let { "glow:$it" } ?: "glow#$n", 2 * n..2 * n + 1, box[0], box[1], box[2], box[3])
  }
}

@Composable
@RemoteComposable
private fun Children(
  node: JsonObject,
  ids: Identities,
  weight: (Float) -> RemoteModifier,
) {
  for (child in (node["children"] as? JsonArray).orEmpty()) {
    val obj = child as? JsonObject ?: continue
    val w = (obj["modifiers"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.float("weight") }
    Node(obj, if (w != null) weight(w) else RemoteModifier, ids)
  }
}

internal fun boxAlignment(node: JsonObject): RemoteAlignment {
  val h = node.string("horizontalAlignment")
  val v = node.string("verticalAlignment")
  return when (v) {
    "center" ->
      when (h) {
        "center" -> RemoteAlignment.Center
        "end" -> RemoteAlignment.CenterEnd
        else -> RemoteAlignment.CenterStart
      }
    "bottom" ->
      when (h) {
        "center" -> RemoteAlignment.BottomCenter
        "end" -> RemoteAlignment.BottomEnd
        else -> RemoteAlignment.BottomStart
      }
    else ->
      when (h) {
        "center" -> RemoteAlignment.TopCenter
        "end" -> RemoteAlignment.TopEnd
        else -> RemoteAlignment.TopStart
      }
  }
}

/** refract's modifier list, after [scoped] (a weight, which only its parent can make). */
private fun modifiers(list: JsonElement?, scoped: RemoteModifier): RemoteModifier {
  var m = scoped
  for (entry in (list as? JsonArray).orEmpty()) {
    when (entry) {
      is JsonPrimitive ->
        when (entry.contentOrNull) {
          "fillMaxSize" -> m = m.fillMaxSize()
          "fillMaxWidth" -> m = m.fillMaxWidth()
          "fillMaxHeight" -> m = m.fillMaxHeight()
        // `alignByBaseline` and anything else: not yet.
        }
      is JsonObject -> {
        entry.float("width")?.let { m = m.width(it.rf) }
        entry.float("height")?.let { m = m.height(it.rf) }
        entry.float("padding")?.let { m = m.padding(it.rf) }
        (entry["padding"] as? JsonArray)?.let { p ->
          val v = p.map { (it as? JsonPrimitive)?.floatOrNull ?: 0f }
          if (v.size == 4) m = m.padding(start = v[0].rf, top = v[1].rf, end = v[2].rf, bottom = v[3].rf)
        }
        entry.float("clip")?.let { m = m.clip(RemoteRoundedCornerShape(it.rdp)) }
        color(entry.string("background"))?.let { m = m.background(it) }
        entry.float("alpha")?.let { m = m.alpha(it.rf) }
        (entry["graphicsLayer"] as? JsonObject)?.float("alpha")?.let { m = m.alpha(it.rf) }
        (entry["graphicsLayer"] as? JsonObject)?.let { layer ->
          val x = layer.float("blurX") ?: layer.float("blur")
          val y = layer.float("blurY") ?: layer.float("blur")
          if (x != null || y != null) m = m.graphicsLayer(renderEffect = RemoteBlurEffect(x ?: 0f, y ?: 0f))
        }
        (entry["offset"] as? JsonObject)?.let { o ->
          val x = o.float("x") ?: 0f
          val y = o.float("y") ?: 0f
          if ((x != 0f || y != 0f) && o.values.all { (it as? JsonPrimitive)?.floatOrNull != null }) m = m.offset(x.rdp, y.rdp)
        }
      }
      else -> {}
    }
  }
  return m
}

/**
 * The paint a canvas's `paint` commands build up. As json2rc compiles them, each changes only the
 * values it names, so a text paint after a stroke keeps the stroke's width.
 */
private class PaintState {
  var color = 0xFF000000.toInt()
  var stroke = false
  var strokeWidth = 0f
  var textSize = 12f
  /** A dash's on/off lengths and phase; null strokes solid. */
  var dash: FloatArray? = null
  var dashPhase = 0f
  /**
   * An AGSL shader, which fills in place of the colour. As in json2rc's paint, it stays until
   * another shader replaces it.
   */
  var shader: RemoteShader? = null

  fun apply(op: JsonObject) {
    // Android's `setColor` and `setAlpha`, which json2rc writes, in order: a colour replaces
    // the alpha with its own, and an alpha replaces the colour's.
    argb(op.string("color"))?.let { color = it }
    op.float("alpha")?.let { color = (color and 0xFFFFFF) or ((it.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24) }
    when (op.string("style")) {
      "stroke" -> stroke = true
      "fill" -> stroke = false
    }
    (op.float("strokeWidth") ?: op.float("width"))?.let { strokeWidth = it }
    op.float("textSize")?.let { textSize = it }
    if ("patheffect" in op || "pathEffect" in op) {
      val effect = op["patheffect"] ?: op["pathEffect"]
      val intervals = ((effect as? JsonObject)?.get("intervals") ?: effect) as? JsonArray
      dash = intervals?.mapNotNull { (it as? JsonPrimitive)?.floatOrNull }?.takeIf { it.size >= 2 && it.size % 2 == 0 && it.all { v -> v >= 0f } && it.sum() > 0f }?.toFloatArray()
      dashPhase = (effect as? JsonObject)?.float("phase") ?: 0f
    }
  }

  /** The paint to draw with. */
  fun paint(): RemotePaint? {
    return RemotePaint {
      color = RemoteColor(this@PaintState.color)
      shader = this@PaintState.shader
      style = if (stroke) RemotePaintingStyle.Stroke else RemotePaintingStyle.Fill
      strokeWidth = this@PaintState.strokeWidth.rf
      textSize = this@PaintState.textSize.rf
    }
  }

  /** Whether a stroke is dashed, which the creation API's paint cannot say: drawn a dash at a time. */
  val dashed: Boolean
    get() = stroke && dash != null
}

/**
 * A canvas's commands: paints (AGSL shaders among them), rectangles, rounded rectangles, circles,
 * lines, paths, anchored text and pictures, so refract's graphs, backgrounds and images draw.
 */
private fun RemoteDrawScope.draw(commands: JsonArray) = draw(commands, CanvasState())

/** What a canvas's commands build up and later ones read: its paint, paths and pictures. */
private class CanvasState {
  val paint = PaintState()
  /** Each path as its points, a curve sampled, for a dashed stroke. */
  val points = HashMap<String, MutableList<FloatArray>>()
  /** Each path as moves, lines and quadratic curves, for the rest. */
  val segments = HashMap<String, MutableList<FloatArray>>()
  val closed = HashSet<String>()
  val images = HashMap<String, RemoteImageBitmap>()

  fun path(id: String): RemotePath? {
    val segs = segments[id] ?: return null
    val path = RemotePath()
    for (s in segs) {
      when (s.size) {
        2 -> if (s === segs.first()) path.moveTo(s[0], s[1]) else path.lineTo(s[0], s[1])
        4 -> path.quadTo(s[0], s[1], s[2], s[3])
      }
    }
    if (id in closed) path.close()
    return path
  }
}

private fun RemoteDrawScope.draw(commands: JsonArray, canvas: CanvasState) {
  val state = canvas.paint
  val points = canvas.points
  val closed = canvas.closed
  for (command in commands) {
    val c = command as? JsonObject ?: continue
    when (c.string("type")) {
      "paint" -> {
        (c["shader"] as? JsonObject)?.let { state.shader = shader(it) }
        for (op in (c["ops"] as? JsonArray).orEmpty()) (op as? JsonObject)?.let(state::apply)
      }
      "drawrect" -> {
        val p = state.paint() ?: continue
        val l = c.float("left") ?: 0f
        val t = c.float("top") ?: 0f
        val r = c.float("right") ?: l
        val b = c.float("bottom") ?: t
        if (state.dashed) dashed(state, listOf(floatArrayOf(l, t), floatArrayOf(r, t), floatArrayOf(r, b), floatArrayOf(l, b), floatArrayOf(l, t)), p)
        else drawRect(p, RemoteOffset(value(c, "left"), value(c, "top")), RemoteSize(span(c, "left", "right"), span(c, "top", "bottom")))
      }
      "drawroundrect" -> {
        val p = state.paint() ?: continue
        val l = c.float("left") ?: 0f
        val t = c.float("top") ?: 0f
        val r = c.float("right") ?: l
        val b = c.float("bottom") ?: t
        val rx = c.float("rx") ?: 0f
        val ry = c.float("ry") ?: rx
        if (state.dashed) dashed(state, roundRectOutline(l, t, r, b, rx, ry), p)
        else
          drawRoundRect(
            p,
            RemoteOffset(value(c, "left"), value(c, "top")),
            RemoteSize(span(c, "left", "right"), span(c, "top", "bottom")),
            RemoteOffset(value(c, "rx"), if (c["ry"] != null) value(c, "ry") else value(c, "rx")),
          )
      }
      "drawcircle" -> {
        val p = state.paint() ?: continue
        drawCircle(p, value(c, "radius"), RemoteOffset(value(c, "cx"), value(c, "cy")))
      }
      "drawline" -> {
        val p = state.paint() ?: continue
        val a = floatArrayOf(c.float("x1") ?: 0f, c.float("y1") ?: 0f)
        val b = floatArrayOf(c.float("x2") ?: 0f, c.float("y2") ?: 0f)
        if (state.dashed) dashed(state, listOf(a, b), p)
        else drawLine(p, RemoteOffset(value(c, "x1"), value(c, "y1")), RemoteOffset(value(c, "x2"), value(c, "y2")))
      }
      "pathcreate" -> {
        val id = c.string("id") ?: continue
        points[id] = mutableListOf(floatArrayOf(c.float("x") ?: 0f, c.float("y") ?: 0f))
        canvas.segments[id] = mutableListOf(floatArrayOf(c.float("x") ?: 0f, c.float("y") ?: 0f))
        closed -= id
      }
      "pathappendlineto" -> {
        val id = c.string("path") ?: continue
        val to = floatArrayOf(c.float("x") ?: 0f, c.float("y") ?: 0f)
        points[id]?.add(to)
        canvas.segments[id]?.add(to)
      }
      // The rounded corners of an image's clip.
      "pathappendquadto" -> {
        val id = c.string("path") ?: continue
        val from = points[id]?.lastOrNull() ?: continue
        val x1 = c.float("x1") ?: 0f
        val y1 = c.float("y1") ?: 0f
        val x2 = c.float("x2") ?: 0f
        val y2 = c.float("y2") ?: 0f
        for (i in 1..8) {
          val t = i / 8f
          val u = 1 - t
          points[id]?.add(floatArrayOf(u * u * from[0] + 2 * u * t * x1 + t * t * x2, u * u * from[1] + 2 * u * t * y1 + t * t * y2))
        }
        canvas.segments[id]?.add(floatArrayOf(x1, y1, x2, y2))
      }
      "pathappendclose" -> c.string("path")?.let { closed += it }
      "drawpath" -> {
        val p = state.paint() ?: continue
        val id = c.string("path") ?: continue
        val pts = points[id] ?: continue
        if (state.dashed) dashed(state, if (id in closed) pts + listOf(pts.first()) else pts, p)
        else drawPath(canvas.path(id) ?: continue, p)
      }
      // A picture refract embeds: loaded from its file and written into the document once.
      "addbitmap" -> {
        val name = c.string("varName") ?: continue
        val image = LiveImages.load(c.string("image") ?: continue) ?: continue
        val id = creationState.addBitmap(image)
        if (id >= 0) canvas.images[name] = RemoteImageBitmap.createForId(id)
      }
      "drawbitmap" -> {
        val image = canvas.images[c.string("image")?.removePrefix("$") ?: continue] ?: continue
        val l = c.float("left") ?: 0f
        val t = c.float("top") ?: 0f
        drawScaledBitmap(
          image,
          dstOffset = RemoteOffset(l.rf, t.rf),
          dstSize = RemoteSize(((c.float("right") ?: l) - l).rf, ((c.float("bottom") ?: t) - t).rf),
          scaleType = RemoteContentScale.FillBounds,
        )
      }
      // A save keeps a clip to the commands it holds: an image cut to rounded corners.
      "save" -> saved((c["commands"] as? JsonArray).orEmpty(), canvas)
      "drawtextanchored" -> {
        val p = state.paint() ?: continue
        val text = (c["text"] as? JsonPrimitive)?.contentOrNull ?: continue
        // A text reference (`$name`, `@id`) is a value json2rc does not compile either.
        if (text.startsWith("$") || text.startsWith("@")) continue
        drawAnchoredText(
          text.rs,
          value(c, "x"),
          value(c, "y"),
          p,
          (c.float("panX") ?: 0f).rf,
          (c.float("panY") ?: 0f).rf,
          (c.float("flags") ?: 0f).toInt(),
        )
      }
    }
  }
}

/**
 * refract's shader paint (`render.shader_canvas`): AGSL [source][JsonObject] and its float
 * uniforms, each a number, a list of them, or `animTime`, the player's clock, which animates the
 * shader frame by frame without recomposing. A uniform naming anything else is left out, as
 * json2rc cannot resolve one either; null when there is no source.
 */
internal fun shader(spec: JsonObject): RemoteShader? {
  val source = spec.string("agsl") ?: spec.string("sksl") ?: return null
  val uniforms = LinkedHashMap<String, List<RemoteFloat>>()
  for ((name, value) in (spec["uniforms"] as? JsonObject).orEmpty()) {
    val values =
      when (value) {
        is JsonArray -> value.map { uniform(it) ?: return@map null }
        else -> listOf(uniform(value))
      }
    if (values.isNotEmpty() && values.all { it != null }) uniforms[name] = values.filterNotNull()
  }
  return RemoteRuntimeShader(source, uniforms, emptyMap())
}

private fun uniform(value: JsonElement): RemoteFloat? {
  val p = value as? JsonPrimitive ?: return null
  p.floatOrNull?.let { return it.rf }
  return when (p.contentOrNull?.removePrefix("$")) {
    "animTime" -> RemoteTimeVariables.animationTime
    else -> null
  }
}

/**
 * [c]'s [key]: a number, or an expression the player evaluates every frame ([RemoteExpression]:
 * the canvas's `width` and `height`, `animTime`), so a shape can follow its canvas or move by
 * itself. 0 when absent or when it reads something live mode cannot.
 */
private fun RemoteDrawScope.value(c: JsonObject, key: String): RemoteFloat {
  c.float(key)?.let { return it.rf }
  val text = c.string(key) ?: return 0f.rf
  return RemoteExpression.of(text, size) ?: 0f.rf
}

/** From [c]'s [from] to its [to]: a width or a height. */
private fun RemoteDrawScope.span(c: JsonObject, from: String, to: String): RemoteFloat {
  val a = c.float(from)
  val b = c.float(to)
  if (a != null && b != null) return (b - a).rf
  if (c[to] == null) return 0f.rf
  return value(c, to) - value(c, from)
}

/**
 * A `save`'s [commands], each clip (`clippath`, `cliprect`) clipping those after it, until the save
 * ends.
 */
private fun RemoteDrawScope.saved(commands: List<JsonElement>, canvas: CanvasState) {
  val clip = commands.indexOfFirst { (it as? JsonObject)?.string("type") in setOf("clippath", "cliprect") }
  if (clip < 0) return draw(JsonArray(commands), canvas)
  draw(JsonArray(commands.subList(0, clip)), canvas)
  val c = commands[clip] as JsonObject
  val rest = commands.subList(clip + 1, commands.size)
  if (c.string("type") == "cliprect") {
    return clipRect(value(c, "left"), value(c, "top"), value(c, "right"), value(c, "bottom")) { saved(rest, canvas) }
  }
  val path = canvas.path(c.string("path") ?: return)
  if (path == null) saved(rest, canvas) else clipPath(path) { saved(rest, canvas) }
}

/** A dashed stroke along [points], a line per dash: the dash runs on across corners. */
private fun RemoteDrawScope.dashed(state: PaintState, points: List<FloatArray>, paint: RemotePaint) {
  for ((a, b) in dashes(points, state.dash ?: return, state.dashPhase)) {
    drawLine(paint, RemoteOffset(a[0].rf, a[1].rf), RemoteOffset(b[0].rf, b[1].rf))
  }
}

/**
 * The dashes [intervals] (on, off, on, off, …, starting [phase] into them) cut from the polyline
 * through [points], each as its ends, as Android's `DashPathEffect` strokes a path. A dash that
 * turns a corner is split there.
 */
internal fun dashes(points: List<FloatArray>, intervals: FloatArray, phase: Float = 0f): List<Pair<FloatArray, FloatArray>> {
  val total = intervals.sum()
  if (points.size < 2 || total <= 0f) return emptyList()
  var index = 0
  var left = ((phase % total) + total) % total
  while (left >= intervals[index]) {
    left -= intervals[index]
    index = (index + 1) % intervals.size
  }
  left = intervals[index] - left
  val out = ArrayList<Pair<FloatArray, FloatArray>>()
  for (i in 1 until points.size) {
    val a = points[i - 1]
    val b = points[i]
    val length = hypot(b[0] - a[0], b[1] - a[1])
    var at = 0f
    while (at < length) {
      val step = min(left, length - at)
      if (index % 2 == 0 && step > 0f) {
        val f0 = at / length
        val f1 = (at + step) / length
        out += floatArrayOf(a[0] + (b[0] - a[0]) * f0, a[1] + (b[1] - a[1]) * f0) to
          floatArrayOf(a[0] + (b[0] - a[0]) * f1, a[1] + (b[1] - a[1]) * f1)
      }
      at += step
      left -= step
      if (left <= 0f) {
        index = (index + 1) % intervals.size
        left = intervals[index]
      }
    }
  }
  return out
}

/** A rounded rectangle's outline as a closed polyline, its corners as quarter arcs. */
internal fun roundRectOutline(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, steps: Int = 8): List<FloatArray> {
  val x = min(rx, (r - l) / 2)
  val y = min(ry, (b - t) / 2)
  val out = ArrayList<FloatArray>()
  // Corners clockwise from the top right: each arc's centre and the angle it starts at.
  val corners = listOf(Triple(r - x, t + y, -90.0), Triple(r - x, b - y, 0.0), Triple(l + x, b - y, 90.0), Triple(l + x, t + y, 180.0))
  for ((cx, cy, from) in corners) {
    for (s in 0..steps) {
      val a = Math.toRadians(from + 90.0 * s / steps)
      out += floatArrayOf(cx + x * cos(a).toFloat(), cy + y * sin(a).toFloat())
    }
  }
  out += out.first()
  return out
}

/** `#AARRGGBB` or `#RRGGBB`. */
private fun color(hex: String?): RemoteColor? = argb(hex)?.let(::RemoteColor)

/** `#AARRGGBB` or `#RRGGBB`, as an ARGB int. */
private fun argb(hex: String?): Int? {
  val digits = hex?.removePrefix("#") ?: return null
  return when (digits.length) {
    8 -> digits.toLongOrNull(16)
    6 -> digits.toLongOrNull(16)?.or(0xFF000000L)
    else -> null
  }?.toInt()
}

private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.float(name: String): Float? = (this[name] as? JsonPrimitive)?.floatOrNull
