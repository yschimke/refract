package refract.cmpplayer.live

import ee.schimke.composeai.rcplayer.edit.combineAsStates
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

fun editedTransition(from: RcDocument, to: RcDocument): RcDocument =
  from.combineAsStates(to, stateName = STATE).document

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
