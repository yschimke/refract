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
import kotlin.math.abs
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
 * and canvases' rectangles and circles. **Not yet**: shaders, bitmaps (images and their clip
 * paths), graphs drawn as paths — each leaves its own space empty, so the slide keeps its layout.
 *
 * Identity is what makes a slide change a morph rather than a cut. A text is the same element on
 * two slides when its value is ("the third `Bullet` on both"), and a canvas when it draws the same
 * commands (a bullet's dot); the n-th of equal elements on one slide is matched with the n-th on
 * the other. Each takes an explicit component id from that identity and a composition key, so the
 * id survives the element moving elsewhere in the tree. Containers are matched by their place.
 */
@Composable
@RemoteComposable
fun LiveSlide(document: JsonObject) {
  val root = slideTree(document) ?: return
  Node(root, RemoteModifier, Identities())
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
  var out: Map<String, JsonElement> = node
  if (modifiers != null) out = out + ("modifiers" to modifiers)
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
private class Identities {
  private val seen = HashMap<String, Int>()

  fun next(identity: String): String {
    val n = seen[identity] ?: 0
    seen[identity] = n + 1
    return "$identity#$n"
  }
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
        modifier,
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
      val id = ids.next("text:$value")
      key(id) {
        RemoteText(
          value.rs,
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
        )
      }
    }
    "canvas" -> {
      val commands = node["commands"] as? JsonArray ?: JsonArray(emptyList())
      val id = ids.next("canvas:$commands")
      key(id) { RemoteCanvas(modifier.componentId(stableId(id))) { draw(commands) } }
    }
    // An element this does not compose yet keeps its space.
    else -> RemoteBox(modifier)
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

/** A canvas's commands: paints, rectangles and circles; the rest is not drawn yet. */
private fun RemoteDrawScope.draw(commands: JsonArray) {
  var paint: RemotePaint? = RemotePaint()
  for (command in commands) {
    val c = command as? JsonObject ?: continue
    when (c.string("type")) {
      "paint" ->
        paint =
          // A shader paint is not composed yet: what it would fill stays empty.
          if (c["shader"] != null) null
          else
            RemotePaint {
              for (op in (c["ops"] as? JsonArray).orEmpty()) {
                val o = op as? JsonObject ?: continue
                color(o.string("color"))?.let { color = it }
                when (o.string("style")) {
                  "stroke" -> style = RemotePaintingStyle.Stroke
                  "fill" -> style = RemotePaintingStyle.Fill
                }
                o.float("strokeWidth")?.let { strokeWidth = it.rf }
              }
            }
      "drawrect" -> {
        val p = paint ?: continue
        val l = c.float("left") ?: 0f
        val t = c.float("top") ?: 0f
        drawRect(
          p,
          RemoteOffset(l.rf, t.rf),
          RemoteSize(((c.float("right") ?: l) - l).rf, ((c.float("bottom") ?: t) - t).rf),
        )
      }
      "drawcircle" -> {
        val p = paint ?: continue
        drawCircle(
          p,
          (c.float("radius") ?: 0f).rf,
          RemoteOffset((c.float("cx") ?: 0f).rf, (c.float("cy") ?: 0f).rf),
        )
      }
    }
  }
}

/** `#AARRGGBB` or `#RRGGBB`. */
private fun color(hex: String?): RemoteColor? {
  val digits = hex?.removePrefix("#") ?: return null
  val argb =
    when (digits.length) {
      8 -> digits.toLongOrNull(16)
      6 -> digits.toLongOrNull(16)?.or(0xFF000000L)
      else -> null
    } ?: return null
  return RemoteColor(argb.toInt())
}

private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.float(name: String): Float? = (this[name] as? JsonPrimitive)?.floatOrNull
