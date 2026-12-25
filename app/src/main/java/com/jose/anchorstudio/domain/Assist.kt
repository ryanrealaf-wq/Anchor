package com.jose.anchorstudio.domain

import com.jose.anchorstudio.data.FindingEntity
import com.jose.anchorstudio.data.NodeEntity

/**
 * On-device assistance that works without any API key:
 * extractive course retrieval for Ask, and rule-based repair/develop drafts.
 * Drafts are proposals for the author to edit and approve — labeled as such.
 * When a Gemini key is configured, the same jobs run through the model instead.
 */
object Assist {

    data class Hit(val node: NodeEntity, val score: Int, val excerpt: String)

    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "is", "are", "what",
        "where", "when", "how", "why", "does", "do", "it", "this", "that", "with", "for"
    )

    fun retrieve(nodes: List<NodeEntity>, query: String, limit: Int = 6): List<Hit> {
        val terms = query.lowercase().split(Regex("[^a-z0-9.]+"))
            .filter { it.length > 2 && it !in stopWords }.distinct()
        if (terms.isEmpty()) return emptyList()
        return nodes.mapNotNull { node ->
            val titleLower = node.title.lowercase()
            val bodyLower = node.plainText.lowercase()
            var score = 0
            for (term in terms) {
                if (titleLower.contains(term)) score += 5
                score += bodyLower.split(term).size - 1
                if (node.id.lowercase() == term) score += 20
            }
            if (score == 0) null else {
                val firstTerm = terms.firstOrNull { bodyLower.contains(it) }
                val excerpt = if (firstTerm == null) node.plainText.take(240)
                else {
                    val idx = bodyLower.indexOf(firstTerm)
                    val start = maxOf(0, idx - 110)
                    val end = minOf(node.plainText.length, idx + 220)
                    node.plainText.substring(start, end).replace("\n", " ").trim()
                }
                Hit(node, score, excerpt)
            }
        }.sortedByDescending { it.score }.take(limit)
    }

    fun extractiveAnswer(nodes: List<NodeEntity>, question: String): String {
        val hits = retrieve(nodes, question)
        if (hits.isEmpty()) return "Not in the course. No node matches that question."
        val sb = StringBuilder()
        sb.appendLine("From the course graph (extractive — add a Gemini key in Settings for synthesized answers):")
        sb.appendLine()
        for (hit in hits) {
            sb.appendLine("[${hit.node.id}] ${hit.node.title}")
            sb.appendLine(hit.excerpt)
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    /** Context bundle for an AI job: target node + neighborhood, ID-labeled. */
    fun contextBundle(nodes: List<NodeEntity>, targetId: String, maxChars: Int = 24000): String {
        val byId = nodes.associateBy { it.id }
        val target = byId[targetId] ?: return ""
        val related = ArrayList<NodeEntity>()
        related += target
        byId[target.parentId]?.let { related += it }
        related += nodes.filter { it.parentId == targetId }
        related += retrieve(nodes, target.title, 4).map { it.node }
        val sb = StringBuilder()
        for (node in related.distinctBy { it.id }) {
            sb.appendLine("=== [${node.id}] ${node.title} (${node.type}) ===")
            sb.appendLine(node.plainText.take(6000))
            sb.appendLine()
            if (sb.length > maxChars) break
        }
        return sb.toString().take(maxChars)
    }

    /** Rule-based repair draft for a finding. Returns text to append/replace as a proposal. */
    fun repairDraft(finding: FindingEntity, node: NodeEntity): String {
        val term = finding.title.substringAfter(": ", "").trim()
        return when (finding.code) {
            "G1" -> {
                val def = CourseKnowledge.GLOSSARY[term.lowercase()]
                if (def != null) "Glossary entry to add in Appendix B — $term: $def"
                else "Glossary entry to add in Appendix B — $term: define in one sentence, then one worked example from ${node.id}."
            }
            "G6" -> "Boundary note to insert at first use in ${node.id}: \"Cognitive terms in this course — entrainment, working memory, cognitive load — are working models for teaching, not settled medical fact. No clinical or therapeutic claim is made.\""
            "G2" -> "Supplied material to insert in ${node.id}: use the transfer verse stage for this week as the default passage. Selection spec for alternatives: 4 bars, anapestic landings marked, tempo stated, content note attached."
            "G3" -> "Answer key to add to ${node.id}: expected landings marked da-da-DUM per bar; acceptable variation named; the two most common failure modes and their micro-repairs; calibration: what Proficient evidence sounds like."
            "G4" -> "Reference repair in ${node.id}: replace the dangling reference with the correct node ID, or delete the pointer sentence if the target material was cut."
            "G5" -> if (finding.title.contains("Transfer"))
                "Transfer verse stage to add: the same 4-bar verse, revised for this week's mechanic. Show the text, mark what changed, name what was protected."
            else
                "Annotated diff to add: Raw line (actual text) → Failure heard (named) → Micro-repair (actual text, stress marks, bar.beat) → Why it lands (one sentence, ear-first)."
            "G7" -> "Access route to add to ${node.id}: seated/tap/written alternative with no penalty; transcript and large-print handout; no forced solo performance."
            "F6" -> "Rewrite the opener of ${node.id}: begin with the listening prompt, the line, or the constraint. Delete narration about the section."
            "F2" -> "Caption to add above the table in ${node.id}: \"Table — what the rows show, what to compare, what decision it supports.\""
            "F1" -> "Renumber the duplicate section in ${node.id}; publish computes display numbers from position."
            "L1" -> "Pointer to insert at first use in ${node.id}: \"($term is defined in the glossary and taught in full later; here, hear it as: ${CourseKnowledge.GLOSSARY[term.lowercase()] ?: "see Appendix B"}.)\""
            "L3" -> "Correction for ${node.id}: ${finding.suggestedFix}"
            "L5" -> "Assessment mapping to add: name the evidence check or capstone element that proves this outcome, with rubric level descriptors."
            else -> "Repair draft for ${node.id}: ${finding.suggestedFix}"
        }
    }

    /** Rule-based Develop draft for a node action. */
    fun developDraft(action: String, node: NodeEntity): String {
        val firstLine = node.plainText.lineSequence().firstOrNull { it.isNotBlank() } ?: node.title
        return when (action) {
            "Worked example" ->
                "Worked example for ${node.id} — start from: \"$firstLine\" " +
                "Mark the landings (da-da-DUM), name the mechanic at work, show one failure and its micro-repair, end with what the learner should hear."
            "Annotated diff" ->
                "Annotated diff for ${node.id}:\nRaw line: (actual line, stress marks)\nFailure heard: (named, ear-first)\n" +
                "Micro-repair: (actual line, stress marks, bar.beat)\nWhy it lands: (one sentence)"
            "Drill + key" ->
                "Drill for ${node.id}: supplied passage (transfer verse stage), one constraint, 10 minutes. " +
                "Answer key: expected landings, acceptable variation, two common failures with micro-repairs, calibration note."
            "Misconception" ->
                "Misconception clinic for ${node.id}: the wrong belief learners bring, the listening test that exposes it, " +
                "the repair move, and the evidence that it worked."
            "Tighten prose" ->
                "Tightening pass for ${node.id}: cut meta-prose openers, convert abstracts to annotated diffs, " +
                "move governance to Appendix F with a one-line pointer, keep every worked artifact."
            "Claims check" ->
                "Claims check for ${node.id}: every cognitive term framed as a working model; no clinical efficacy claim; " +
                "hip-hop mechanics credited; source-derived versus extension labeled."
            else -> "Development draft for ${node.id}: $action."
        }
    }

    val DEVELOP_ACTIONS = listOf(
        "Worked example", "Annotated diff", "Drill + key",
        "Misconception", "Tighten prose", "Claims check"
    )
}
