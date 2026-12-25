package com.jose.anchorstudio.domain

import com.jose.anchorstudio.data.FindingEntity
import com.jose.anchorstudio.data.GeminiClient
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.data.RelationshipEntity
import java.util.UUID

enum class ResearchMode(
    val storageKey: String,
    val label: String,
    val badgeLabel: String,
    val passes: Int,
    val description: String
) {
    EXPANSION(
        storageKey = "expansion",
        label = "Expansion & Depth (5 passes)",
        badgeLabel = "EXPANSION · 5-PASS",
        passes = 5,
        description = "Maps missing frontiers, digs into primary sources & lineage, builds craft/drill extensions, stress-tests claims, and outputs a node-level expansion blueprint."
    ),
    DEEP(
        storageKey = "deep",
        label = "Deep Verify (3 passes)",
        badgeLabel = "DEEP · 3-PASS",
        passes = 3,
        description = "Runs survey, adversarial verification, and synthesis to validate facts, dates, credits, and contradictions."
    ),
    TARGETED(
        storageKey = "targeted",
        label = "Targeted (1 pass)",
        badgeLabel = "TARGETED · 1-PASS",
        passes = 1,
        description = "Single grounded pass for a fast, focused answer or quick expansion check."
    );

    companion object {
        fun fromKey(key: String): ResearchMode =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: DEEP
    }
}

enum class ResearchFocus(val label: String, val directive: String) {
    ALL(
        "All angles",
        "Balance expansion, primary-source depth, cultural/historical lineage, worked craft examples, and cross-book transfer bridges."
    ),
    LINEAGE(
        "Lineage & History",
        "Prioritize primary historical lineage: pioneer artists, producers, regional scenes, exact recordings, release years, interviews, liner notes, and uncredited origins."
    ),
    COGNITIVE(
        "Cognitive Evidence",
        "Prioritize peer-reviewed auditory perception, prosody, timing, entrainment, and working-memory literature. Enforce strict working-model framing; reject clinical overclaims."
    ),
    CRAFT_DRILLS(
        "Drills & Examples",
        "Prioritize high-leverage worked examples, annotated diffs, stress-marked rhythmic edge cases, common failure modes, micro-repairs, and progressive drills with answer keys."
    ),
    CROSS_BOOK(
        "Cross-Book Bridges",
        "Prioritize structural depth across the curriculum graph: missing prerequisites, transfer-verse upgrades, outcome-to-rubric bridges, and concepts taught in one part but unused in another."
    ),
    COUNTER_VIEWS(
        "Counter-Views",
        "Prioritize edge cases, disputed scholarship, alternative rhythmic frameworks, regional exceptions, and strongest counter-evidence against the scope's assumptions."
    )
}

data class ResearchProgress(
    val pass: Int,
    val totalPasses: Int,
    val stage: String,
    val sourceCount: Int,
    val queryCount: Int,
    val recentQueries: List<String> = emptyList()
)

object DeepResearch {

    sealed class Outcome {
        data class Ok(
            val brief: String,
            val sourcesText: String,
            val sourceCount: Int,
            val queryCount: Int,
            val queries: List<String>
        ) : Outcome()

        data class Error(val message: String) : Outcome()
        data object NoKey : Outcome()
    }

    /** Counts nodes matching the author's scope text (prefix match; comma-separated supported). */
    fun matchingNodes(nodes: List<NodeEntity>, scopeText: String): List<NodeEntity> {
        val prefixes = scopeText.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (prefixes.isEmpty()) return nodes
        return nodes.filter { node ->
            prefixes.any { prefix ->
                node.id.equals(prefix, ignoreCase = true) ||
                    node.id.startsWith("$prefix.", ignoreCase = true) ||
                    node.id.startsWith(prefix, ignoreCase = true)
            }
        }
    }

    /**
     * Builds a rich, graph-aware context bundle:
     * 1) Full text (within generous per-node budget) of direct scoped nodes.
     * 2) Neighboring nodes linked by relationships or parent/child edges so the model
     *    knows what is already taught elsewhere and avoids duplication.
     * 3) Compact whole-book map (IDs + titles) for cross-graph integration proposals.
     */
    fun buildScopeContext(
        nodes: List<NodeEntity>,
        relationships: List<RelationshipEntity>,
        scopeText: String
    ): String {
        val byId = nodes.associateBy { it.id }
        val direct = matchingNodes(nodes, scopeText)
        val directIds = direct.map { it.id }.toSet()

        // Neighboring context via graph relationships and parent pointers.
        val neighborIds = LinkedHashSet<String>()
        for (rel in relationships) {
            if (rel.fromId in directIds && rel.toId !in directIds && rel.toId in byId) {
                neighborIds += rel.toId
            } else if (rel.toId in directIds && rel.fromId !in directIds && rel.fromId in byId) {
                neighborIds += rel.fromId
            }
        }
        for (node in direct) {
            if (node.parentId.isNotBlank() && node.parentId !in directIds && node.parentId in byId) {
                neighborIds += node.parentId
            }
        }

        val sb = StringBuilder()

        // Direct scoped nodes (up to 60 nodes, 38,000 chars budget)
        val directBudget = 38_000
        val selectedDirect = direct.take(60)
        val perNodeCap = if (selectedDirect.isEmpty()) 1200
        else (directBudget / selectedDirect.size).coerceIn(700, 3800)

        sb.appendLine("### DIRECT SCOPE (${direct.size} matched nodes, showing ${selectedDirect.size})")
        for (node in selectedDirect) {
            if (sb.length >= directBudget) break
            sb.appendLine("\n[${node.id}] ${node.title} (${node.type}, ${node.wordCount}w)")
            sb.appendLine(node.plainText.take(perNodeCap))
        }

        // Connected neighbors (up to 16 nodes, 7,000 chars budget)
        if (neighborIds.isNotEmpty()) {
            sb.appendLine("\n### CONNECTED NEIGHBORS (already in graph — link, do not duplicate)")
            val neighborBudget = sb.length + 7_000
            for (nid in neighborIds.take(16)) {
                val n = byId[nid] ?: continue
                if (sb.length >= neighborBudget) break
                sb.appendLine("- [${n.id}] ${n.title}: ${n.plainText.replace(Regex("\\s+"), " ").take(360)}")
            }
        }

        // Compact outline of the full book so integration targets are exact.
        sb.appendLine("\n### FULL BOOK OUTLINE (chapters/weeks/appendices for cross-linking)")
        nodes.filter {
            it.type in setOf("chapter", "week", "appendix", "part", "module") ||
                (!it.id.contains(".") && !it.id.startsWith("CON:"))
        }.take(65).forEach { n ->
            sb.appendLine("- [${n.id}] ${n.title} (${n.type})")
        }

        return sb.toString()
    }

    fun systemPrompt(mode: ResearchMode, focus: ResearchFocus): String =
        GeminiClient.SYSTEM_CONTRACT + """

DEEP RESEARCH MODE — EXPANSION & DEPTH (exception to course-only rule): you may use web search.
- Aim for genuine expansion, intellectual depth, and publishable craft — not surface summaries.
- Primary sources first: original recordings, release dates, producer/artist interviews, liner notes, archival transcripts, peer-reviewed studies.
- Every external factual claim MUST cite a grounded source (author/artist/publication, title, year/date, URL if available). Flag anything unverified explicitly.
- Respect what already exists in CONNECTED NEIGHBORS and FULL BOOK OUTLINE: link to existing nodes rather than proposing duplicate explanations.
- Maintain strict cognitive claims discipline: frame neuroscience/psychology concepts as working models for pedagogy, never settled clinical fact.
- Hip-hop lineage and credit are mandatory with specific names, places, tracks, and years.
- Mode: ${mode.label}.
- Focus angle: ${focus.label} — ${focus.directive}
- Teach first, comment second. Rank recommendations by leverage."""

    suspend fun run(
        gemini: GeminiClient,
        nodes: List<NodeEntity>,
        relationships: List<RelationshipEntity>,
        scopeText: String,
        question: String,
        mode: ResearchMode,
        focus: ResearchFocus,
        onProgress: (ResearchProgress) -> Unit
    ): Outcome {
        val context = buildScopeContext(nodes, relationships, scopeText)
        val system = systemPrompt(mode, focus)
        val scopeLabel = scopeText.trim().ifBlank { "whole book" }
        val basePrompt = """SCOPE: $scopeLabel
FOCUS ANGLE: ${focus.label}
RESEARCH QUESTION: $question

COURSE MATERIAL & GRAPH CONTEXT:
$context"""

        val allSources = LinkedHashMap<String, String>()
        val allQueries = LinkedHashSet<String>()
        return runInternal(mode, basePrompt, allSources, allQueries, onProgress, gemini, system)
    }

    private suspend fun runInternal(
        mode: ResearchMode,
        basePrompt: String,
        allSources: LinkedHashMap<String, String>,
        allQueries: LinkedHashSet<String>,
        onProgress: (ResearchProgress) -> Unit,
        gemini: GeminiClient,
        system: String
    ): Outcome {
        suspend fun pass(
            index: Int,
            stage: String,
            temperature: Double,
            maxTokens: Int,
            instruction: String
        ): Pair<String?, Outcome?> {
            onProgress(
                ResearchProgress(
                    pass = index,
                    totalPasses = mode.passes,
                    stage = stage,
                    sourceCount = allSources.size,
                    queryCount = allQueries.size,
                    recentQueries = allQueries.toList().takeLast(6)
                )
            )
            val rich = gemini.generateGroundedRich(
                system = system,
                prompt = basePrompt + "\n\n" + instruction,
                temperature = temperature,
                maxOutputTokens = maxTokens
            )
            rich.sources.forEach { (title, uri) -> allSources[uri] = title }
            rich.searchQueries.forEach { allQueries += it }
            onProgress(
                ResearchProgress(
                    pass = index,
                    totalPasses = mode.passes,
                    stage = stage,
                    sourceCount = allSources.size,
                    queryCount = allQueries.size,
                    recentQueries = allQueries.toList().takeLast(6)
                )
            )
            return when (val r = rich.result) {
                is GeminiClient.Result.Ok -> r.text to null
                is GeminiClient.Result.Error -> null to Outcome.Error(r.message)
                GeminiClient.Result.NoKey -> null to Outcome.NoKey
            }
        }

        val finalBrief: String = when (mode) {
            ResearchMode.TARGETED -> {
                val (text, err) = pass(
                    1,
                    "Pass 1/1: Targeted grounded research…",
                    temperature = 0.3,
                    maxTokens = 6144,
                    instruction = """Write a sharp, grounded research brief answering the question for this scope.
Include:
1. KEY FINDINGS (with sources)
2. EXPANSION OPPORTUNITIES (what deserves deeper treatment or missing context)
3. CONTRADICTIONS OR GAPS (vs. the course text)
4. WHAT TO CHANGE (concrete node-level edits per node ID, ranked by leverage)"""
                )
                if (err != null) return err
                text ?: return Outcome.Error("Empty targeted brief.")
            }

            ResearchMode.DEEP -> {
                val (survey, err1) = pass(
                    1,
                    "Pass 1/3: Primary source survey…",
                    temperature = 0.3,
                    maxTokens = 6144,
                    instruction = """PASS 1 — SURVEY.
Map the strongest primary and peer-reviewed sources relevant to this question and scope.
Include exact names, recordings/publications, dates, lineage, key claims, and areas where the course text is thin or missing depth."""
                )
                if (err1 != null) return err1

                val (verify, err2) = pass(
                    2,
                    "Pass 2/3: Adversarial verify…",
                    temperature = 0.2,
                    maxTokens = 6144,
                    instruction = """PASS 2 — ADVERSARIAL VERIFY.
Challenge every major claim in the survey AND in the course text:
- Flag wrong dates, miscredited lineage, weak secondary sourcing, or unsupported generalizations.
- Flag any cognitive/neuroscience claim that overreaches beyond a working model.
- Identify the highest-leverage contradictions and genuine open disputes.

SURVEY:
${survey!!.take(14_000)}"""
                )
                if (err2 != null) return err2

                val (synthesis, err3) = pass(
                    3,
                    "Pass 3/3: Synthesis & node edits…",
                    temperature = 0.25,
                    maxTokens = 8192,
                    instruction = """PASS 3 — SYNTHESIS.
Produce the final concise, deeply sourced research brief:
## VERIFIED FINDINGS
(with inline citations)
## DEPTH & EXPANSION OPPORTUNITIES
(what to add that raises the ceiling of this scope)
## UNRESOLVED DISPUTES & FLAGS
(what could not be verified or remains debated)
## WHAT TO CHANGE
(bullet per node ID: `- [NODE_ID] Action — concrete edit, rationale, source`)

SURVEY:
${survey.take(10_000)}

VERIFY:
${verify!!.take(10_000)}"""
                )
                if (err3 != null) return err3
                synthesis ?: return Outcome.Error("Empty synthesis brief.")
            }

            ResearchMode.EXPANSION -> {
                val (frontiers, err1) = pass(
                    1,
                    "Pass 1/5: Frontier map & coverage gaps…",
                    temperature = 0.35,
                    maxTokens = 6144,
                    instruction = """PASS 1 — FRONTIER MAP & COVERAGE GAPS.
Compare the scoped course material against the broader field, primary scholarship, and musical/cultural history.
Identify:
1. UNDERDEVELOPED CONCEPTS (present in scope, but treated too thinly)
2. MISSING FRONTIERS (absent concepts, traditions, sub-genres, edge cases, or frameworks that belong here)
3. MISSING HISTORICAL/CULTURAL LINEAGE (artists, producers, engineers, eras, scenes, recordings lacking credit or context)
4. HIGH-LEVERAGE RESEARCH THREADS (4–6 concrete sub-questions to search next in Pass 2 & Pass 3)
Rank every item by pedagogical leverage. Do NOT repeat content already listed in CONNECTED NEIGHBORS."""
                )
                if (err1 != null) return err1

                val (deepSources, err2) = pass(
                    2,
                    "Pass 2/5: Primary sources & lineage deep dive…",
                    temperature = 0.25,
                    maxTokens = 8192,
                    instruction = """PASS 2 — PRIMARY SOURCES & LINEAGE DEEP DIVE.
Run targeted web searches to investigate the highest-leverage threads from Pass 1.
Prioritize:
- Original recordings, release years, producers, engineers, interviews, liner notes, oral histories
- Peer-reviewed research on rhythm, prosody, timing, perception, microtiming, and entrainment
- Specific measurable facts, quotes, dates, and primary references (with exact source details)
- Where literature disagrees or only offers working hypotheses

FRONTIER MAP:
${frontiers!!.take(12_000)}"""
                )
                if (err2 != null) return err2

                val (craft, err3) = pass(
                    3,
                    "Pass 3/5: Craft, examples & transfer architecture…",
                    temperature = 0.4,
                    maxTokens = 8192,
                    instruction = """PASS 3 — CRAFT, WORKED EXAMPLES & TRANSFER ARCHITECTURE.
Turn the findings and frontiers into deep, teach-first curriculum extensions that fit Anchor Studio's method:
- Comparative case studies (concrete tracks, rhythmic patterns, prosodic choices, or historical contrasts — cite verified details)
- Technical edge cases & failure modes (what learners mishear or mis-execute, with ear-first diagnostics and micro-repairs)
- Progressive drills + answer-key structure (transfer verse adaptations, constraints, calibration notes)
- Cross-week / cross-appendix transfer bridges pointing to specific existing node IDs in the FULL BOOK OUTLINE
Keep drafts crisp, concrete, and ready for the author to adapt (no meta-prose).

FRONTIER MAP:
${frontiers.take(6_000)}

PRIMARY SOURCES & LINEAGE:
${deepSources!!.take(11_000)}"""
                )
                if (err3 != null) return err3

                val (audit, err4) = pass(
                    4,
                    "Pass 4/5: Adversarial stress-test & calibration…",
                    temperature = 0.2,
                    maxTokens = 6144,
                    instruction = """PASS 4 — ADVERSARIAL STRESS-TEST & CALIBRATION.
Critically audit every proposed expansion, factual claim, citation, and craft extension from Passes 1–3:
1. Verify dates, names, credits, track details, and research findings — flag anything unverified, vague, or wrong.
2. Check cognitive claims discipline: rewrite or cut any claim framed as settled medical/clinical fact; keep working-model framing.
3. Check redundancy against CONNECTED NEIGHBORS and FULL BOOK OUTLINE: flag anything already taught elsewhere that should be linked instead of duplicated.
4. Prune low-leverage scope creep — keep ONLY additions that meaningfully raise the book's depth and rigor.
5. Note genuine scholarly/artistic disputes that should stay transparent rather than flattened.

PRIMARY SOURCES & LINEAGE:
${deepSources.take(9_000)}

CRAFT EXTENSIONS:
${craft!!.take(9_000)}"""
                )
                if (err4 != null) return err4

                val (blueprint, err5) = pass(
                    5,
                    "Pass 5/5: Expansion blueprint & synthesis…",
                    temperature = 0.25,
                    maxTokens = 8192,
                    instruction = """PASS 5 — FINAL EXPANSION & DEPTH BLUEPRINT.
Write the authoritative, cohesive final research brief integrating ONLY what survived Pass 4's audit.
Use these exact sections:

## EXECUTIVE EXPANSION THESIS
2–4 tight sentences on the single highest-leverage way to deepen this scope and why it raises the whole book.

## VERIFIED DEPTH UPGRADES & PRIMARY LINEAGE
Concrete additions with names, dates, recordings/studies, and inline source citations. Preserve working-model framing for cognitive claims.

## NEW EXAMPLES, DRILLS & TRANSFER ARTIFACTS
Ready-to-adapt teach-first material (case comparisons, failure modes/micro-repairs, annotated diff sketches, drill specs with key criteria). No meta-prose.

## CROSS-GRAPH INTEGRATION MAP
How these additions connect to, update, or avoid duplicating existing nodes across the book (use exact [NODE_ID] references).

## UNRESOLVED QUESTIONS & EVIDENCE GAPS
Disputes, weakly sourced leads, or claims intentionally left open for further primary investigation.

## WHAT TO CHANGE
Ranked highest leverage first. One concrete bullet per edit using this exact format so the app can parse items into the Gap Inbox:
- [NODE_ID] (X1|X2|X3) Title — concrete expansion or edit, why it matters, and source backing.
(X1 = new expansion, X2 = deepen existing concept, X3 = coverage gap)

FRONTIER MAP:
${frontiers.take(4_500)}

PRIMARY SOURCES & LINEAGE:
${deepSources.take(7_000)}

CRAFT EXTENSIONS:
${craft.take(7_000)}

ADVERSARIAL AUDIT:
${audit!!.take(7_000)}"""
                )
                if (err5 != null) return err5
                blueprint ?: return Outcome.Error("Empty expansion blueprint.")
            }
        }

        val sourcesText = allSources.entries.joinToString("\n") { "${it.value} — ${it.key}" }
        return Outcome.Ok(
            brief = finalBrief,
            sourcesText = sourcesText,
            sourceCount = allSources.size,
            queryCount = allQueries.size,
            queries = allQueries.toList()
        )
    }

    /** Picks the best target node ID referenced in `WHAT TO CHANGE` or matching scope. */
    fun extractPrimaryNodeId(
        briefText: String,
        scope: String,
        nodes: List<NodeEntity>,
        fallbackId: String?
    ): String? {
        val byId = nodes.associateBy { it.id }
        val section = briefText.substringAfter("WHAT TO CHANGE", "")
        val match = Regex("\\[([A-Za-z0-9_.:-]+)]").findAll(section)
            .map { it.groupValues[1] }
            .firstOrNull { it in byId }
        if (match != null) return match

        if (scope != "whole book") {
            nodes.firstOrNull { it.id.startsWith(scope.trim(), ignoreCase = true) }?.let { return it.id }
        }
        if (fallbackId != null && fallbackId in byId) return fallbackId
        return nodes.firstOrNull()?.id
    }

    /**
     * Parses concrete node-level recommendations from a research brief's `WHAT TO CHANGE`
     * section into trackable Gap Inbox findings (X1 expansion, X2 depth, X3 coverage gap).
     */
    fun extractFindings(
        briefText: String,
        scope: String,
        nodes: List<NodeEntity>,
        sourcesText: String,
        fallbackId: String?
    ): List<FindingEntity> {
        val byId = nodes.associateBy { it.id }
        val section = briefText.substringAfter("WHAT TO CHANGE", "").trim()
        if (section.isBlank()) return emptyList()

        val defaultTarget = extractPrimaryNodeId(briefText, scope, nodes, fallbackId) ?: return emptyList()
        val lineRegex = Regex("""^[-*•]\s*(?:\*{0,2})\[([A-Za-z0-9_.:-]+)](?:\*{0,2})\s*(?:\((X[123]|[A-Z]\d)\))?\s*(.+)$""")

        val out = ArrayList<FindingEntity>()
        for (rawLine in section.lines()) {
            val line = rawLine.trim()
            val m = lineRegex.matchEntire(line) ?: continue
            val citedId = m.groupValues[1]
            val targetId = if (citedId in byId) citedId else defaultTarget
            val code = m.groupValues[2].ifBlank { "X1" }
            val body = m.groupValues[3].replace(Regex("\\*\\*"), "").trim()
            val parts = body.split(Regex("\\s+[—–-]\\s+"), limit = 2)
            val title = parts[0].trim().take(110).ifBlank { "Expansion from research" }
            val fix = parts.getOrNull(1)?.trim()?.ifBlank { body } ?: body
            val sourceSuffix = sourcesText.lines().filter { it.isNotBlank() }.take(4)
                .takeIf { it.isNotEmpty() }
                ?.joinToString("\n• ", prefix = "\n\nSources:\n• ") ?: ""

            out += FindingEntity(
                id = "RES-" + UUID.randomUUID().toString().take(12),
                code = code,
                severity = if (code == "X3") "Major" else "Minor",
                nodeId = targetId,
                title = title,
                evidence = "From deep research ($scope): ${body.take(260)}",
                suggestedFix = fix + sourceSuffix,
                source = "research"
            )
            if (out.size >= 16) break
        }
        return out
    }
}
