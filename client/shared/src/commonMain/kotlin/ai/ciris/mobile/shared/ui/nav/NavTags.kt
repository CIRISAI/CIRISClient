package ai.ciris.mobile.shared.ui.nav

/**
 * THE SHELL'S ROW TAGS (CSD-149 §2.11), the part of the old grid's `CirclesNav` the destinations shell still draws.
 *
 * The grid of circles and tabs went in phase 2 of CIRISClient#547; its circles, tabs, instruments and My things went
 * with it. What stayed is how a card's row is named wherever it is listed (an entry's list on Me or More, a row on the
 * page an entry opens on), and the stop's tag. `testing/gate/nav_map.py` mirrors [navTag] and [slug].
 */
object NavTags {
    /** The one rule for a tag stem: `-` becomes `_`. */
    fun slug(id: String): String = id.replace('-', '_')

    /** A card's row, wherever it is listed: `nav_epistemic_<surface id>`. */
    fun navTag(surface: NavSurface): String = "nav_epistemic_" + slug(surface.id)

    /** CSD-145's stop, at the end of the top bar in every destination. */
    const val STOP_TAG = "btn_stop_everything"
}
