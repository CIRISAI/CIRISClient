package ai.ciris.mobile.shared.testing

/**
 * UX VARIANTS FOR A/B, IN TEST MODE ONLY (the harness's `ab_variant: CIRIS_VARIANT_<NAME>=<value>`).
 *
 * A UX change can ship behind a variant: the code asks [of] for its name and gets [CONTROL] unless arm B of an A/B
 * run turned it on. Each platform hands its launch arguments to [load] once, at startup, with its test-mode gate:
 *
 *   desktop  the process environment (the harness's leg exports each pair into the job's environment)
 *   Android  `am start --es CIRIS_VARIANT_<NAME> <value>` extras (testing/gate/bringup.py android_plan)
 *   iOS      `SIMCTL_CHILD_CIRIS_VARIANT_<NAME>` (bringup.ios_simulator_plan), read with the process environment
 *
 * Outside test mode nothing is loaded and every variant is [CONTROL]: a person's app can never be put in arm B.
 * /state reports [reported] (`variants`), which the platform host checks against what the leg was given.
 *
 * Only well-formed pairs are taken, the same shape the harness emits (ab.VARIANT_RE), and at most [MAX].
 */
object UxVariants {
    const val PREFIX = "CIRIS_VARIANT_"
    const val CONTROL = "control"
    const val MAX = 16

    /**
     * THE DEMONSTRATION VARIANT. It changes nothing on screen: it is read here and reported on /state, so the A/B
     * plumbing (the harness's arm B environment -> the launch -> the app -> /state -> the leg record) is proven end
     * to end without a UI change. testing/gate/harness_runs/demo_variant_ab.yaml runs it.
     */
    const val DEMO = "DEMO"

    /**
     * THE SHELL (CSD-149, CIRISClient#543, #547). The destinations shell (Chats, People, Files, Me, More) is what
     * every person's app draws, in and out of test mode: [CONTROL] and [SHELL_DESTINATIONS] both draw it.
     * [SHELL_CIRCLES], taken in test mode only like every variant, draws the old grid of circles and tabs, so the
     * recorded arm-A runs of CIRISClient#385 (`ux_before_*`) can still be run as recordings; the grid's code goes in
     * phase 2 of #547. Read through `shellIsDestinations()` where the shell is drawn, never kept from the first frame:
     * iOS loads the variants in a LaunchedEffect, after CIRISApp's first composition, and [values] is not Compose state.
     */
    const val SHELL = "SHELL"
    const val SHELL_DESTINATIONS = "destinations"
    const val SHELL_CIRCLES = "circles"

    /** The variants this build knows; each is reported, as [CONTROL] when not given. */
    val KNOWN: List<String> = listOf(DEMO, SHELL)

    private val NAME = Regex("[A-Z][A-Z0-9_]{0,47}")
    private val VALUE = Regex("[A-Za-z0-9._:/@+,-]{0,128}")

    /**
     * MOTION IN TEST MODE. Not reported and not known: given as `CIRIS_VARIANT_MOTION=on`, it lets the first run's
     * school swim in test mode, for footage of a scene. Absent, [holdsStill] is true in test mode.
     */
    const val MOTION = "MOTION"

    private var values: Map<String, String> = emptyMap()
    private var testMode: Boolean = false

    /**
     * Whether the app holds its looping animation still: in test mode unless `CIRIS_VARIANT_MOTION=on`. Read where
     * the animation is drawn (SchoolBand), so two runs of one build take the same still of the first run's header.
     * CIRISClient#541 measured the school as 2 to 4.6% of a still's pixels differing between two identical arms, and
     * between two frames of one arm 0.4 s apart. Outside test mode it is false and motion is the person's own setting.
     */
    fun holdsStill(): Boolean = testMode && of(MOTION) != "on"

    /**
     * Take the CIRIS_VARIANT_* pairs of [source] (anything else is ignored). With [testMode] false nothing is taken
     * and what was loaded is forgotten. Returns what is in force, by short name (`DEMO` -> `on`).
     */
    fun load(source: Map<String, String>, testMode: Boolean): Map<String, String> {
        this.testMode = testMode
        if (!testMode) {
            values = emptyMap()
            return values
        }
        values = source.entries.asSequence()
            .filter { it.key.startsWith(PREFIX) }
            .map { it.key.removePrefix(PREFIX) to it.value }
            .filter { (k, v) -> NAME.matches(k) && VALUE.matches(v) }
            .sortedBy { it.first }
            .take(MAX)
            .toMap()
        return values
    }

    /** This variant's value: what arm B gave it, else [CONTROL]. [name] is the short name (`DEMO`). */
    fun of(name: String): String = values[name.removePrefix(PREFIX)] ?: CONTROL

    /** Every known variant and every one given, by its full name (`CIRIS_VARIANT_DEMO`), for /state. */
    fun reported(): Map<String, String> =
        (KNOWN.associateWith { CONTROL } + values).entries.associate { (k, v) -> PREFIX + k to v }
}
