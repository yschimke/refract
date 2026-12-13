package refract.cmpplayer.live

import androidx.compose.runtime.CompositionLocalProvider
import ee.schimke.composeai.rccreation.compose.capture.RemoteCreationDisplayInfo
import ee.schimke.composeai.rccreation.compose.capture.captureCommonRemoteDocument
import ee.schimke.composeai.rccreation.compose.modifier.LocalKeyedComponentIds
import ee.schimke.composeai.rccreation.compose.modifier.MaxExplicitComponentId
import ee.schimke.composeai.rcplayer.edit.RcCombinedDocument
import ee.schimke.composeai.rcplayer.edit.combineAsStates
import ee.schimke.composeai.rcplayer.protocol.RcBoxLayout
import ee.schimke.composeai.rcplayer.protocol.RcCanvasLayout
import ee.schimke.composeai.rcplayer.protocol.RcColumnLayout
import ee.schimke.composeai.rcplayer.protocol.RcCoreText
import ee.schimke.composeai.rcplayer.protocol.RcFitBoxLayout
import ee.schimke.composeai.rcplayer.protocol.RcFlowLayout
import ee.schimke.composeai.rcplayer.protocol.RcImageLayout
import ee.schimke.composeai.rcplayer.protocol.RcRowLayout
import ee.schimke.composeai.rcplayer.protocol.RcTextLayout
import kotlinx.serialization.json.JsonObject
import ee.schimke.composeai.rcplayer.protocol.RcDocument
import ee.schimke.composeai.rcplayer.protocol.RcDocumentCodec
import ee.schimke.composeai.rcplayer.protocol.RcFloatExpression
import ee.schimke.composeai.rcplayer.protocol.RcFloatWord
import ee.schimke.composeai.rcplayer.protocol.RcIntegerConstant
import ee.schimke.composeai.rcplayer.protocol.RcNamedVariable
import ee.schimke.composeai.rcplayer.protocol.RcSystemVariables

/**
 * EXPERIMENTAL, the second variant of live mode: the transition is written into the document
 * rather than played by the player.
 *
 * Given the slide shown ([from]) and the slide to show ([to]), both as refract compiled them
 * (no `--transitions`), rc-players' edit library combines them as the two branches of one
 * `StateLayout` (`combineAsStates`): the ids of [to] are moved clear of [from]'s, definitions both
 * carry are kept once, and each text and image both show exactly once gets one animation id, so
 * it moves between its two places while the rest cross-fades.
 *
 * The branch is the integer named value [EDITED_STATE]: the host plays the document as it comes
 * (on [from]) and sets it to 1 to animate to [to]. Nothing is specific to direction: going back is
 * `editedTransition(current, previous)`.
 */
fun editedTransition(from: ByteArray, to: ByteArray, selfPlaying: Boolean = false): ByteArray =
  RcDocumentCodec.encode(
    editedTransition(RcDocumentCodec.decode(from), RcDocumentCodec.decode(to)).let {
      if (selfPlaying) it.selfPlaying() else it
    }
  )

fun editedTransition(from: RcDocument, to: RcDocument): RcDocument = combined(from, to).document

/**
 * [from] and [to] combined: besides the text and images both show once, every component the two
 * carry under the same explicit id is paired. Live mode's slides key each element
 * ([stableId]: a graph's node by its label, a text by its words), so composed live
 * ([captureSlide]) a node both slides show moves to its new place. json2rc's compile gives no
 * explicit ids, so its slides pair by content only.
 */
internal fun combined(from: RcDocument, to: RcDocument): RcCombinedDocument {
  val shared = keyedComponentIds(from).intersect(keyedComponentIds(to))
  return from.combineAsStates(to, stateName = STATE, matches = shared.map { it to it })
}

/** The component ids [document] was given explicitly ([stableId]): at most [MaxExplicitComponentId]. */
internal fun keyedComponentIds(document: RcDocument): Set<Int> =
  document.operations.mapNotNullTo(HashSet()) { op ->
    when (op) {
      is RcBoxLayout -> op.componentId
      is RcRowLayout -> op.componentId
      is RcColumnLayout -> op.componentId
      is RcFlowLayout -> op.componentId
      is RcFitBoxLayout -> op.componentId
      is RcCanvasLayout -> op.componentId
      is RcImageLayout -> op.componentId
      is RcTextLayout -> op.componentId
      is RcCoreText -> op.componentId
      else -> null
    }?.takeIf { it <= MaxExplicitComponentId }
  }

/** The named value choosing [editedTransition]'s branch: 0 the slide left, 1 the slide reached. */
const val EDITED_STATE = "USER:refractSlide"

/**
 * This [editedTransition] switching itself: the branch becomes `min(floor(animTime * 6), 1)`,
 * refract's own switch, so the document opens on the slide left and changes as soon as it is
 * shown, with no host. A float's value is read as an integer too, as AndroidX's `updateFloat`
 * publishes both.
 *
 * rc-players' `RcComposePlayer` does not advance it yet: a `StateLayout` reading its index from a
 * float expression over the animation clock is not re-evaluated frame by frame (refract's own
 * `--transitions` crossfades stall the same way there), which is why the host-driven form is the
 * default.
 */
fun RcDocument.selfPlaying(): RcDocument {
  val state = operations.filterIsInstance<RcNamedVariable>().single { it.name == EDITED_STATE }.id
  return RcDocument(
    header,
    operations.mapNotNull { operation ->
      when {
        operation is RcNamedVariable && operation.id == state -> null
        operation is RcIntegerConstant && operation.id == state -> RcFloatExpression(state, SWITCH, null)
        else -> operation
      }
    },
  )
}

private const val STATE = "refractSlide"

/** `min(floor(animTime * 6), 1)` in reverse Polish: 0 for the first sixth of a second, then 1. */
private val SWITCH =
  listOf(
    RcFloatWord(REFERENCE or RcSystemVariables.ANIMATION_TIME),
    RcFloatWord.literal(6f),
    operator(3), // MUL
    operator(14), // FLOOR
    RcFloatWord.literal(1f),
    operator(6), // MIN
  )

private fun operator(code: Int) = RcFloatWord(OPERATOR or (OPERATOR_OFFSET + code))

private const val REFERENCE = 0x7fc00000
private const val OPERATOR = 0xff800000.toInt()
private const val OPERATOR_OFFSET = 0x310000

/**
 * [slide] (refract's component JSON) composed live at [width]×[height], each element under its
 * key's explicit id, as one document: the input [editedTransition] pairs by id.
 */
suspend fun captureSlide(slide: JsonObject, width: Int, height: Int): ByteArray =
  captureCommonRemoteDocument(RemoteCreationDisplayInfo(width, height, 160), profile = LiveProfile, encodePng = LiveImages.encodePng) {
    CompositionLocalProvider(LocalKeyedComponentIds provides true) { LiveSlide(slide) }
  }
