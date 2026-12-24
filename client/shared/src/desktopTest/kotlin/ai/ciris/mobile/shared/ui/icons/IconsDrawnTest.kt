package ai.ciris.mobile.shared.ui.icons

import ai.ciris.mobile.shared.ui.components.createCIRISSignetVector
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.glyphs.glyphVector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every icon of the app is seen, and is a picture of its own.
 *
 * 47 of the 138 had a path without a fill, which paints nothing: a person met an empty button for showing a secret,
 * for opening a row, for a source's kind. No list of names stands here. The icons are found in the compiled file and
 * the glyphs by their enum, so a new one is covered on the day it is written.
 */
class IconsDrawnTest {

    /** The getters of `CIRISMaterialIcons.kt`, by the icon's name. */
    private val icons: Map<String, ImageVector> =
        Class.forName("ai.ciris.mobile.shared.ui.icons.CIRISMaterialIconsKt").declaredMethods
            .filter { it.returnType == ImageVector::class.java && it.parameterCount == 1 }
            .associate { it.name.removePrefix("get") to it.invoke(null, CIRISMaterialIcons.Filled) as ImageVector }
            .toSortedMap()

    @Test
    fun everyIconIsSeenOnALightAndOnADarkGround() {
        val all = icons +
            GlyphName.entries.associate { "glyph ${it.name}" to glyphVector(it, Color.Black) } +
            ("the signet" to createCIRISSignetVector())
        for ((ground, ink) in listOf(Color.White to Color.Black, Color.Black to Color.White)) {
            val drawn = draw(all.values.toList(), ground, ink)
            val empty = all.keys.filterIndexed { at, _ -> drawn[at].count { it } < SEEN }
            assertEquals(emptyList(), empty, "nothing is painted on $ground")
        }
    }

    /** The builders of the app are the three this test draws from, and the icon file holds none it did not find. */
    @Test
    fun noIconIsLeftOut() {
        val sources = File("src/commonMain/kotlin")
        assertTrue(sources.isDirectory, "run from client/shared: ${File(".").absolutePath}")
        val builders = sources.walkTopDown().filter { it.extension == "kt" }
            .associate { it.name to it.readText().split("ImageVector.Builder(").size - 1 }.filterValues { it > 0 }
        assertEquals(setOf("CIRISMaterialIcons.kt", "CIRISSignet.kt", "Glyph.kt"), builders.keys, "draw the new file's icons here too")
        assertEquals(builders["CIRISMaterialIcons.kt"], icons.size)
    }

    /** AccountBalance was the shield of Security, AutoMode the arrows of Sync, Blinds the bar of Remove. */
    @Test
    fun noTwoIconsAreTheSamePicture() {
        val drawn = draw(icons.values.toList(), Color.White, Color.Black)
        val same = icons.keys.toList().indices.groupBy { drawn[it].toList() }.values.filter { it.size > 1 }
            .map { twins -> twins.map { icons.keys.elementAt(it) } }
        assertEquals(emptyList(), same)
    }

    /**
     * What makes a picture say its name: how many painted pieces it has, and how many pieces of the ground they shut
     * in. A clock without its face, a disc whose tick had the disc's own colour and layers whose lines had run into
     * one block came out with other numbers.
     */
    @Test
    fun theShapesThatWereWrongHaveTheirPiecesAndTheirGaps() {
        val wanted = sortedMapOf(
            "AccountBalance" to (5 to 0), // roof, three columns, base
            "AutoMode" to (6 to 0), // four pieces of the circle, the arrow, the star
            "Blinds" to (1 to 5),
            "CameraAlt" to (2 to 1), // the body around the ring, the lens in it
            "Construction" to (2 to 0), // the tools, the piece of the handle that lies apart
            "DataObject" to (2 to 0), // two braces
            "Insights" to (3 to 0), // the line, two sparkles
            "Psychology" to (2 to 1), // the head around the wheel, the wheel's middle
            "Schedule" to (2 to 1), // the face, the hands on it
            "Speed" to (2 to 0), // the arc with the needle, the arc beyond it
            "CIRISAdapter" to (3 to 2), // the plug with its open body and box, two pins
            "CIRISInstructions" to (6 to 0), // 1, 2, 3 and their lines
            "CIRISModel" to (1 to 3), // three open layers, joined
            "CIRISSkill" to (2 to 5), // the card, the diamond with its four fields
            "CIRISTaskComplete" to (1 to 1), // the disc, the tick cut out of it
        )
        val drawn = draw(wanted.keys.map { icons.getValue(it) }, Color.White, Color.Black)
        assertEquals(wanted.toMap(), wanted.keys.mapIndexed { at, name -> name to (pieces(drawn[at], painted = true) to pieces(drawn[at], painted = false)) }.toMap())
    }

    /** Each vector in a square of its own; true where it is painted. */
    private fun draw(vectors: List<ImageVector>, ground: Color, ink: Color): List<BooleanArray> {
        val rows = (vectors.size + COLUMNS - 1) / COLUMNS
        val scene = ImageComposeScene(COLUMNS * SIDE, rows * SIDE, Density(1f)) {
            Box(Modifier.fillMaxSize().background(ground)) {
                vectors.forEachIndexed { at, vector ->
                    Icon(
                        vector, contentDescription = null, tint = ink,
                        modifier = Modifier.offset((at % COLUMNS * SIDE).dp, (at / COLUMNS * SIDE).dp).size(SIDE.dp),
                    )
                }
            }
        }
        try {
            val picture = scene.render(0L).use { Bitmap.makeFromImage(it) }
            return vectors.indices.map { at ->
                BooleanArray(SIDE * SIDE) {
                    val light = picture.getColor(at % COLUMNS * SIDE + it % SIDE, at / COLUMNS * SIDE + it / SIDE) and 0xFF
                    if (ink == Color.Black) light < 128 else light > 127
                }
            }
        } finally {
            scene.close()
        }
    }

    /** How many [painted] pieces do not touch each other, or how many pieces of the ground reach no edge. */
    private fun pieces(drawn: BooleanArray, painted: Boolean): Int {
        val seen = BooleanArray(drawn.size)
        var count = 0
        for (start in drawn.indices) {
            if (seen[start] || drawn[start] != painted) continue
            val open = ArrayDeque(listOf(start)).also { seen[start] = true }
            var size = 0
            var edge = false
            while (open.isNotEmpty()) {
                val at = open.removeLast()
                val (x, y) = at % SIDE to at / SIDE
                size++
                if (x == 0 || y == 0 || x == SIDE - 1 || y == SIDE - 1) edge = true
                for (dy in -1..1) for (dx in -1..1) {
                    // A painted line holds over its corners; the ground does not slip through them.
                    if (!painted && dx != 0 && dy != 0) continue
                    if (x + dx !in 0 until SIDE || y + dy !in 0 until SIDE) continue
                    val next = (y + dy) * SIDE + x + dx
                    if (!seen[next] && drawn[next] == painted) { seen[next] = true; open += next }
                }
            }
            if (size > SPECK && (painted || !edge)) count++
        }
        return count
    }

    private companion object {
        /** An icon's square, in pixels: 24 dp at the density of a good phone, drawn larger. */
        const val SIDE = 96
        const val COLUMNS = 12
        /** Fewer painted pixels than this are nothing a person sees; the thinnest icon there is has ten times as many. */
        const val SEEN = 40
        /** A few pixels where two edges meet are no piece. */
        const val SPECK = 5
    }
}
