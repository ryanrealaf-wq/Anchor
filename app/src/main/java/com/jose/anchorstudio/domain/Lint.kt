package com.jose.anchorstudio.domain

import com.jose.anchorstudio.data.FindingEntity
import com.jose.anchorstudio.data.NodeEntity
import java.security.MessageDigest

/**
 * Deterministic curriculum lint. Pure functions over the course graph:
 * dangling references, undefined terms, used-before-taught, meta-prose,
 * drill material/keys, transfer spine, annotated diffs, formula math,
 * threshold consistency, claims discipline, accessibility routes,
 * outcome coverage, table captions, duplicate numbering.
 */
object Lint {

    private fun findingId(code: String, nodeId: String, evidence: String): String {
        val raw = "$code|$nodeId|${evidence.take(120)}"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
        return "F-" + digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun make(
        code: String, severity: String, node: NodeEntity,
        title: String, evidence: String, fix: String
    ) = FindingEntity(
        id = findingId(code, node.id, evidence),
        code = code, severity = severity, nodeId = node.id,
        title = title, evidence = evidence.take(400), suggestedFix = fix, source = "lint"
    )

    private fun snippet(text: String, around: Int, radius: Int = 90): String {
        val start = maxOf(0, around - radius)
        val end = minOf(text.length, around + radius)
        return text.substring(start, end).replace("\n", " ").trim()
    }

    fun run(nodes: List<NodeEntity>, scopePrefix: String = ""): List<FindingEntity> {
        val all = nodes.sortedBy { it.orderIndex }
        val scoped = if (scopePrefix.isBlank()) all
            else all.filter { it.id == scopePrefix || it.id.startsWith("$scopePrefix.") || it.parentId == scopePrefix }
        val byId = all.associateBy { it.id }
        val children = all.groupBy { it.parentId }
        val findings = ArrayList<FindingEntity>()

        fun textWithChildren(n: NodeEntity): String =
            n.plainText + "\n" + (children[n.id] ?: emptyList()).joinToString("\n") { it.title + "\n" + it.plainText }

        // ---- G4 dangling cross-references ---------------------------------
        val refRegex = Regex("""\b(?:W[1-6]|M(?:1[0-3]|[1-9]))(?:\.\d+)?\b|\bU\d{2}\b|\bAppendix [A-Z]\b""")
        for (node in scoped) {
            val text = node.plainText
            for (m in refRegex.findAll(text)) {
                val ref = m.value
                val target = when {
                    ref.startsWith("Appendix") -> "APP-" + ref.last()
                    ref.startsWith("U") -> ref
                    else -> ref
                }
                if (target !in byId && target != node.id) {
                    findings += make("G4", "Major", node, "Dangling reference to $ref",
                        snippet(text, m.range.first),
                        "Point the reference at an existing node or remove it.")
                }
            }
        }

        // ---- F6 meta-prose / aboutness ------------------------------------
        val metaPhrases = listOf(
            "this section explains", "this section shows", "this chapter explains",
            "this chapter shows", "the week in the course arc", "in the course arc",
            "this lesson will explore", "this section will explore"
        )
        for (node in scoped) {
            val lower = node.plainText.lowercase()
            for (phrase in metaPhrases) {
                val idx = lower.indexOf(phrase)
                if (idx >= 0) {
                    findings += make("F6", "Major", node, "Meta-prose opener (aboutness tax)",
                        snippet(node.plainText, idx),
                        "Open with the listening prompt, the line, the constraint, or the instructor move.")
                }
            }
        }

        // ---- G6 claims discipline -----------------------------------------
        // A boundary statement in front matter covers cognitive terms book-wide;
        // therapeutic/clinical claims are flagged wherever they appear.
        val claimTerms = listOf("neural entrainment", "working memory", "cognitive load")
        val boundaryTerms = listOf("working model", "not settled", "no clinical", "model, not", "framed as")
        val bookBoundary = all.filter { it.id.startsWith("FM") }
            .any { n -> boundaryTerms.any { n.plainText.lowercase().contains(it) } }
        val chaptersFlagged = HashSet<String>()
        for (node in scoped) {
            val lower = node.plainText.lowercase()
            val therapyIdx = listOf("therapeutic", "therapy")
                .map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull()
            if (therapyIdx != null && boundaryTerms.none { lower.contains(it) }) {
                findings += make("G6", "Blocker", node, "Therapeutic claim without boundary framing",
                    snippet(node.plainText, therapyIdx),
                    "Remove clinical or therapeutic efficacy claims; frame as working model only.")
                continue
            }
            if (bookBoundary) continue
            val chapterKey = node.parentId.ifBlank { node.id }
            if (chapterKey in chaptersFlagged) continue
            for (term in claimTerms) {
                val idx = lower.indexOf(term)
                if (idx >= 0 && boundaryTerms.none { lower.contains(it) }) {
                    findings += make("G6", "Blocker", node, "Cognitive claim without boundary framing: $term",
                        snippet(node.plainText, idx),
                        "Frame as a working model; remove any clinical or therapeutic efficacy claim.")
                    chaptersFlagged += chapterKey
                    break
                }
            }
        }

        // ---- G2/G3 drills: supplied material + answer key ------------------
        for (node in scoped) {
            val titleLower = node.title.lowercase()
            val isDrill = listOf("drill", "exercise", "lab", "studio", "clinic", "bench", "workshop")
                .any { titleLower.contains(it) }
            if (!isDrill || node.type == "part") continue
            val full = textWithChildren(node).lowercase()
            if (full.contains("choose an excerpt") || full.contains("choose a passage") ||
                full.contains("select an excerpt") || full.contains("pick a passage")) {
                if (!full.contains("supplied") && !full.contains("default")) {
                    findings += make("G2", "Major", node, "Drill without supplied material",
                        node.title, "Supply the material, or a precise selection spec with a supplied default.")
                }
            }
            val hasKey = listOf("answer key", "key:", "calibration", "what to listen for", "evidence check", "check your",
                "answer", "expected", "rubric", "criteria", "proficient", "evidence")
                .any { full.contains(it) }
            if (!hasKey && node.wordCount > 40) {
                findings += make("G3", "Minor", node, "Drill without answer key or calibration guidance",
                    node.title, "Add an answer key, calibration notes, or an evidence check.")
            }
        }

        // ---- Transfer spine: verse stage in every week ---------------------
        for (w in 1..6) {
            val week = byId["W$w"] ?: continue
            if (scopePrefix.isNotBlank() && scopePrefix != "W$w") continue
            val kids = children["W$w"] ?: emptyList()
            val subtree = (listOf(week) + kids)
                .joinToString("\n") { it.title + "\n" + it.plainText }.lowercase()
            if (!subtree.contains("transfer verse")) {
                findings += make("G5", "Blocker", week, "Transfer verse stage missing in Week $w",
                    week.title, "Add the transfer-verse stage with actual text: what changed, what was protected.")
            }
        }

        // ---- Annotated diff in every mechanics chapter ---------------------
        for (m in 1..13) {
            val chapter = byId["M$m"] ?: continue
            if (scopePrefix.isNotBlank() && scopePrefix != "M$m") continue
            val kids = children["M$m"] ?: emptyList()
            val hasDiff = kids.any { it.title.lowercase().contains("annotated diff") } ||
                chapter.blocks.any { it.type == "diff" } ||
                kids.any { k -> k.blocks.any { it.type == "diff" } }
            if (!hasDiff) {
                findings += make("G5", "Major", chapter, "Mechanics chapter without annotated diff",
                    chapter.title, "Add Raw line → Failure heard → Micro-repair → Why it lands, with stress marks.")
            }
        }

        // ---- F2 table captions ---------------------------------------------
        for (node in scoped) {
            node.blocks.forEachIndexed { i, block ->
                if (block.type == "table") {
                    val prev = node.blocks.getOrNull(i - 1)
                    val next = node.blocks.getOrNull(i + 1)
                    val captioned = (prev != null && (prev.type == "caption" ||
                        prev.text.lowercase().startsWith("table") ||
                        prev.text.lowercase().startsWith("figure"))) ||
                        (next != null && next.type == "caption")
                    if (!captioned) {
                        findings += make("F2", "Minor", node, "Table without caption",
                            block.text.lineSequence().firstOrNull() ?: node.title,
                            "Add a caption naming what the table shows.")
                    }
                }
            }
        }

        // ---- Formula recomputation: stated beat/sixteenth ms vs BPM --------
        val bpmMs = Regex("""(\d{2,3})\s*BPM[^.\n]{0,60}?(\d{2,4})\s*ms""")
        for (node in scoped) {
            for (m in bpmMs.findAll(node.plainText)) {
                val segment = m.value.lowercase()
                if (!listOf("beat", "sixteenth", "duration", "quarter").any { segment.contains(it) }) continue
                val bpm = m.groupValues[1].toDouble()
                val stated = m.groupValues[2].toDouble()
                val beat = CourseKnowledge.Thresholds.beatMs(bpm)
                val sixteenth = CourseKnowledge.Thresholds.sixteenthMs(bpm)
                val ok = kotlin.math.abs(stated - beat) <= 2 || kotlin.math.abs(stated - sixteenth) <= 2 ||
                    kotlin.math.abs(stated - beat / 2) <= 2
                if (!ok) {
                    findings += make("L3", "Blocker", node,
                        "Formula error: $stated ms does not match $bpm BPM",
                        snippet(node.plainText, m.range.first),
                        "Beat = ${"%.1f".format(beat)} ms, sixteenth = ${"%.1f".format(sixteenth)} ms at $bpm BPM. Correct the number.")
                }
            }
        }

        // ---- L3 pocket threshold consistency -------------------------------
        val laybackRegex = Regex("""layback[^.\n]{0,40}?\+?(\d+)\s*(?:to|–|-)\s*\+?(\d+)\s*ms""", RegexOption.IGNORE_CASE)
        for (node in scoped) {
            for (m in laybackRegex.findAll(node.plainText)) {
                val lo = m.groupValues[1].toInt(); val hi = m.groupValues[2].toInt()
                if (lo != CourseKnowledge.Thresholds.LAYBACK_MIN_MS ||
                    hi != CourseKnowledge.Thresholds.LAYBACK_MAX_MS) {
                    findings += make("L3", "Major", node,
                        "Layback threshold conflict: +$lo to +$hi ms",
                        snippet(node.plainText, m.range.first),
                        "Canonical: +30 to +80 ms, calibrated by ear and genre. Align or justify.")
                }
            }
        }

        // ---- G1/L1 glossary terms: defined, and not used before taught -----
        val glossaryText = (byId["APP-B"]?.let { textWithChildren(it) } ?: "").lowercase()
        val firstUse = HashMap<String, NodeEntity>()
        val firstTeach = HashMap<String, NodeEntity>()
        for (node in all) {
            if (node.type == "part") continue
            val lower = (node.title + "\n" + node.plainText).lowercase()
            for (term in CourseKnowledge.CONCEPTS) {
                if (lower.contains(term)) {
                    if (term !in firstUse) firstUse[term] = node
                    val teaches = node.title.lowercase().contains(term) ||
                        lower.contains("$term is") || lower.contains("$term:") ||
                        node.id.startsWith("GLOSS") || node.id == "APP-B" || node.parentId == "APP-B"
                    if (teaches && term !in firstTeach) firstTeach[term] = node
                }
            }
        }
        for (term in CourseKnowledge.CONCEPTS) {
            val use = firstUse[term] ?: continue
            if (scopePrefix.isNotBlank() && !use.id.startsWith(scopePrefix)) continue
            if (glossaryText.isNotBlank() && !glossaryText.contains(term) && !use.id.startsWith("GLOSS")) {
                findings += make("G1", "Major", use, "Term used but missing from glossary: $term",
                    use.title, "Add \"$term\" to Appendix B with an example, or define it in place.")
            }
            val teach = firstTeach[term]
            if (teach != null && use.orderIndex < teach.orderIndex &&
                !use.id.startsWith("FM") && use.type != "glossary") {
                findings += make("L1", "Major", use, "Used before taught: $term",
                    "\"$term\" first used in ${use.id}, first defined in ${teach.id}.",
                    "Add a pointer to ${teach.id} at first use, or move the definition earlier.")
            }
        }

        // ---- G7 accessibility routes for performance activities ------------
        for (node in scoped) {
            val lower = textWithChildren(node).lowercase()
            val performance = node.title.lowercase().contains("performance") ||
                listOf("perform aloud", "solo performance", "record one take", "sing it", "rap aloud",
                    "perform it", "perform for")
                    .any { lower.contains(it) }
            val route = listOf("alternative", "seated", "transcript", "large-print", "large print",
                "low-tech", "silent", "written", "tap", "no solo", "option", "no penalty", "opt out")
                .any { lower.contains(it) }
            if (performance && !route && (node.type == "section")) {
                findings += make("G7", "Minor", node, "Performance activity without an alternative route",
                    node.title, "Add a non-performance, low-tech, or transcript route with no penalty.")
            }
        }

        // ---- F1 duplicate section numbering within a chapter ---------------
        val numberRegex = Regex("""^(\d+\.\d+)\b""")
        for ((parent, kids) in children) {
            if (scopePrefix.isNotBlank() && parent != scopePrefix) continue
            val seen = HashMap<String, NodeEntity>()
            for (kid in kids) {
                val num = numberRegex.find(kid.title.trim())?.groupValues?.get(1) ?: continue
                val prev = seen[num]
                if (prev != null) {
                    findings += make("F1", "Minor", kid, "Duplicate section number $num",
                        "\"${prev.title}\" and \"${kid.title}\" share $num.",
                        "Renumber; display numbers are computed from position at publish.")
                } else seen[num] = kid
            }
        }

        // ---- L5 outcome coverage -------------------------------------------
        val outcomeNodes = all.filter { it.id.startsWith("OUT:") }
        for (outcome in outcomeNodes) {
            if (scopePrefix.isNotBlank()) continue
            val assessed = all.any { n ->
                n.title.lowercase().contains("evidence check") &&
                    CourseKnowledge.WEEK_OUTCOMES[n.parentId]?.contains(
                        outcome.id.removePrefix("OUT:").toIntOrNull() ?: -1) == true
            }
            if (!assessed) {
                findings += make("L5", "Major", outcome, "Outcome with no evidence check",
                    outcome.title, "Map an evidence check or capstone element to this outcome.")
            }
        }

        return findings.distinctBy { it.id }
            .sortedWith(compareBy({ severityRank(it.severity) }, { it.code }, { it.nodeId }))
    }

    fun severityRank(s: String): Int = when (s) { "Blocker" -> 0; "Major" -> 1; else -> 2 }

    /** Seeded-defect self-test: builds a synthetic graph with 20 planted defects
     *  and runs the real lint over it. Returns (caught, total, codes caught). */
    fun selfTest(): Triple<Int, Int, List<String>> {
        var order = 0
        fun node(id: String, parent: String, type: String, title: String, vararg blocks: Pair<String, String>) =
            NodeEntity(id, parent, ++order, type, title,
                com.jose.anchorstudio.data.blocksToJson(blocks.map { com.jose.anchorstudio.data.Block(it.first, it.second) }))

        val nodes = ArrayList<NodeEntity>()
        nodes += node("PART1", "", "part", "Part I")
        nodes += node("PART2", "", "part", "Part II")
        // Weeks 1-6, Week 3 missing transfer verse (defect: G5)
        for (w in 1..6) {
            nodes += node("W$w", "PART1", "chapter", "Week $w",
                "prose" to "Week $w opens with a listening prompt and the line itself.")
            if (w != 3) nodes += node("W$w.1", "W$w", "section", "The transfer verse — Week $w",
                "verse" to "da-da-DUM da-da-DUM da-da-DUM da-da-DUM")
            nodes += node("W$w.2", "W$w", "section", "Evidence check",
                "prose" to "Evidence check with answer key and calibration notes. Alternative seated route and transcript provided.")
        }
        // Mechanics 1-13, M2 missing annotated diff (defect: G5)
        for (m in 1..13) {
            nodes += node("M$m", "PART2", "chapter", "Chapter $m",
                "prose" to "Mechanics chapter $m starts with the constraint.")
            if (m != 2) nodes += node("M$m.1", "M$m", "section", "Annotated diff",
                "diff" to "Raw line -> failure heard -> micro-repair -> why it lands")
        }
        nodes += node("APP-B", "", "chapter", "Appendix B — Glossary",
            "prose" to CourseKnowledge.CONCEPTS.filter { it != "catalexis" }.joinToString(". ") { "$it is defined here" })
        // Planted defects in W1.9 / W2.9
        nodes += node("W1.9", "W1", "section", "1.9 Diagnostic lab",
            "prose" to "This section explains the anchor. See U99 and M13.99 for details. " +
                "Neural entrainment improves memory. At 82 BPM the beat is 500 ms. " +
                "Layback sits at +10 to +20 ms. Choose an excerpt and perform it aloud for the class. " +
                "Catalexis sharpens the landing. Hyperrhyme is used here before it is taught in Week 3.",
            "table" to "Beat | ms\n82 | 500")
        nodes += node("W1.10", "W1", "section", "1.9 Duplicate numbering drill",
            "prose" to "This chapter shows the drill. Therapeutic claims are made here. " +
                "At 96 BPM the sixteenth is 300 ms. Pick a passage and sing it. " +
                "See Appendix Z. Working memory expands with practice.")
        nodes += node("OUT:1", "", "outcome", "Outcome 1", "prose" to CourseKnowledge.OUTCOMES[0])

        val found = run(nodes)
        val codes = found.map { it.code }
        // 20 planted: F6 x2, G4 x3 (U99, M13.99, Appendix Z), G6 x2 (entrainment, therapeutic),
        // L3 x3 (82BPM ms, layback range, 96BPM ms), G2 x2, G5 x2 (transfer, diff), G1 catalexis,
        // F1 duplicate, F2 table caption, G7 x2 performance routes, G3 drill key = 20
        val expected = listOf("F6","F6","G4","G4","G4","G6","G6","L3","L3","L3",
            "G2","G2","G5","G5","G1","F1","F2","G7","G7","G3")
        val remaining = codes.toMutableList()
        var caught = 0
        for (e in expected) if (remaining.remove(e)) caught++
        return Triple(caught, expected.size, found.map { "${it.code}:${it.nodeId}" })
    }
}
