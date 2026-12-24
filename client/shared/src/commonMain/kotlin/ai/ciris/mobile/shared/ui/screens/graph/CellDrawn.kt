package ai.ciris.mobile.shared.ui.screens.graph

/**
 * Whether the chat with the AI assistant draws the cell on this device and, if not, what stands in the way.
 *
 * ONE RULE FOR BOTH: the chat draws by it, and the page that tunes the cell says by it when nothing it changes is seen
 * (CSD-026). The page read none of this, so on a phone the probe turned down every control moved a number and nothing else.
 */
enum class CellDrawn {
    YES,

    /** The device did not pass `probeCellVizCapability`: the chat draws the classic view, or nothing. */
    NOT_ON_THIS_DEVICE,

    /** The live background is off: nothing is drawn behind the chat. */
    BACKGROUND_OFF,

    /** The person chose the classic view. */
    CLASSIC_CHOSEN;

    companion object {
        /** What can't be changed comes first: a person is not sent to a switch that would not bring the cell. */
        fun of(capable: Boolean, liveBackground: Boolean, classicChosen: Boolean): CellDrawn = when {
            !capable -> NOT_ON_THIS_DEVICE
            !liveBackground -> BACKGROUND_OFF
            classicChosen -> CLASSIC_CHOSEN
            else -> YES
        }
    }
}
