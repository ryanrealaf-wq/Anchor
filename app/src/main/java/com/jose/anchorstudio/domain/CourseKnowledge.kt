package com.jose.anchorstudio.domain

/** Canonical course knowledge: outcomes, glossary, concepts, thresholds, rulebook.
 *  Seeded into the graph alongside the textbook nodes. */
object CourseKnowledge {

    val OUTCOMES = listOf(
        "Identify and compose anapestic tetrameter (da-da-DUM) and explain the metrical hook, temporal expectation, neural entrainment as a working model, and cognitive load.",
        "Use internal rhyme, phonic cohesion, repetition, accumulation, parallel syntax, neologism, and enjambment deliberately.",
        "Build and decode multi-syllabic hyperrhyme chains that create semantic density without forced rhyme.",
        "Adapt the same rhythmic skeleton across boom-bap, drill, and trap, and explain each genre's metrical role and effect.",
        "Design polyrhythmic, syncopated flow over a 16-bar emotional arc.",
        "Map lyrics to a beat grid: BPM math, bar.beat notation, pickup placement, pocket offset, breath and rest windows.",
        "Translate a vocal cadence into a MIDI piano-roll sketch: anchor points, velocity, quantization versus humanization, the blue note, break-and-return.",
        "Evaluate ideological stickiness and creator responsibility, including cultural equity and the Seussian legacy case study.",
        "Produce, peer-review, revise, and perform or record a polished 16-bar verse with a cadence map and critical reflection."
    )

    /** term -> definition */
    val GLOSSARY: Map<String, String> = linkedMapOf(
        "anapestic anchor" to "The recurring da-da-DUM landing pattern that organizes expectation across a line; four anchors make anapestic tetrameter.",
        "metrical hook" to "A predictable landing pattern the ear learns to anticipate, freeing attention for meaning and density.",
        "temporal expectation" to "The listener's learned prediction of when the next landing will arrive; the engine the anchor runs on.",
        "neural entrainment" to "Working model: rhythmic prediction aligning attention to a recurring pulse. Taught as a model, not settled medical fact.",
        "cognitive load" to "Working-memory demand. Extraneous load is waste; germane load is the productive work of meaning.",
        "phonic cohesion" to "Sound patterning (internal rhyme, echo, accumulation) that binds a passage so sense travels with sound.",
        "internal rhyme" to "Rhyme placed inside the line rather than only at line ends, creating binding echoes the ear tracks.",
        "enjambment" to "Syntax running past the line ending, creating cognitive tension between metrical and grammatical boundaries.",
        "hyperrhyme" to "Multi-syllabic rhyme chains that pack semantic density into matched sound; fails when rhyme forces meaning.",
        "semantic density" to "Meaning carried per syllable; the quantity hyperrhyme raises and forced rhyme counterfeits.",
        "ideological stickiness" to "The tendency of rhythmically packaged claims to lodge and spread; the ethical weight of the craft.",
        "pocket" to "Where landings sit relative to the grid: on-grid, laid back, or pushed, consistently and by choice.",
        "layback" to "Landings placed after the grid point, roughly +30 to +80 ms, calibrated by ear and genre.",
        "pushed" to "Landings placed before the grid point, roughly -20 to -50 ms, calibrated by ear and genre.",
        "on-grid" to "Landings within roughly +/-10 ms of the grid point.",
        "pickup" to "Syllables launched before the downbeat, typically on 4&, that throw weight onto bar 1.",
        "anchor point" to "A fixed landing in the cadence map or piano roll that surrounding flexibility is measured against.",
        "blue note" to "The unstressed flexible syllable between anchors, free to bend without breaking the pattern.",
        "break-and-return" to "Deliberately leaving the pattern and landing back on the anchor so the ear feels both events.",
        "quantization" to "Snapping performed timing to grid positions; full quantization erases pocket, partial preserves it.",
        "humanization" to "Restoring performed timing variation after quantization, by percentage or by hand.",
        "transfer verse" to "One original 4-bar verse carried through all six weeks, revised at each stage, showing transfer happen.",
        "annotated diff" to "Raw line, failure heard, micro-repair, why it lands: revision shown as evidence, not summary.",
        "paraphrase test" to "Restate the line in plain words; if the rhyme survives but the meaning dies, the rhyme was forced.",
        "bar.beat notation" to "Position written as bar.beat (for example 3.2), with & for offbeats, so timing is auditable.",
        "caesura" to "A scored pause inside the line; silence placed with the same intent as sound.",
        "catalexis" to "A missing final unstressed syllable, truncating the foot and sharpening the landing.",
        "tetrameter" to "Four metrical feet per line; with anapests, four da-da-DUM landings.",
        "syncopation" to "Accent displaced off the expected beat, with return discipline so the grid stays audible.",
        "polyrhythm" to "Two or more rhythmic layers running against each other over a shared grid.",
        "cadence map" to "Word/syllable timing table: bar.beat position, offset in ms, duration, breath and rest rows.",
        "teacher's desk" to "Appendix F: differentiation, calibration, materials, and moderation governance in one place."
    )

    val CONCEPTS: List<String> = GLOSSARY.keys.toList()

    /** Pocket thresholds, stated identically everywhere. */
    object Thresholds {
        const val ON_GRID_MS = 10
        const val LAYBACK_MIN_MS = 30
        const val LAYBACK_MAX_MS = 80
        const val PUSHED_MIN_MS = -50
        const val PUSHED_MAX_MS = -20
        fun beatMs(bpm: Double): Double = 60000.0 / bpm
        fun sixteenthMs(bpm: Double): Double = beatMs(bpm) / 4.0
        fun classify(offsetMs: Int): String = when {
            offsetMs in -ON_GRID_MS..ON_GRID_MS -> "on-grid"
            offsetMs in LAYBACK_MIN_MS..LAYBACK_MAX_MS -> "layback"
            offsetMs in PUSHED_MIN_MS..PUSHED_MAX_MS -> "pushed"
            else -> "outside working thresholds"
        }
    }

    val RULEBOOK = listOf(
        "No aboutness tax: sections open with the listening prompt, the line, the constraint, or the instructor move.",
        "Annotated diffs over abstracts in every mechanics chapter.",
        "No drill without supplied material or a precise selection spec, and an answer key.",
        "Transfer verse with actual text in all six weeks; show what changed and what was protected.",
        "Ear-first: revise the line, do not blame the listener; latency is not pocket; craft evidence is not taste.",
        "Claims discipline: cognitive terms are working models, not settled medical fact; no clinical efficacy claims.",
        "Hip-hop mechanics with specific history and credit; borrowing named as borrowing.",
        "De-templated apparatus: architecture varies with each week's pivot.",
        "Governance lives in Appendix F Teacher's Desk; chapters carry one-line pointers.",
        "Accessibility by default: non-performance, low-tech, and transcript routes for every activity.",
        "One stress-mark system, one bar.beat convention, pocket thresholds identical everywhere.",
        "Source-derived versus extension labeled; exemplars carry content notes; capstone lyrics original."
    )

    /** Week -> outcomes served (1-based outcome numbers). */
    val WEEK_OUTCOMES: Map<String, List<Int>> = mapOf(
        "W1" to listOf(1), "W2" to listOf(2), "W3" to listOf(3),
        "W4" to listOf(4, 5), "W5" to listOf(6, 7), "W6" to listOf(8, 9)
    )

    /** Mechanics chapter -> week it supports. */
    val MECHANICS_SUPPORT: Map<String, String> = mapOf(
        "M1" to "W1", "M2" to "W1", "M3" to "W1", "M4" to "W2", "M5" to "W3",
        "M6" to "W2", "M7" to "W4", "M8" to "W4", "M9" to "W5", "M10" to "W5",
        "M11" to "W5", "M12" to "W5", "M13" to "W6"
    )
}
