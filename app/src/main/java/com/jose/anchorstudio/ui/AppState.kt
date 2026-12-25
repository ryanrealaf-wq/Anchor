package com.jose.anchorstudio.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jose.anchorstudio.data.AiJobEntity
import com.jose.anchorstudio.data.Block
import com.jose.anchorstudio.data.ConceptUseEntity
import com.jose.anchorstudio.data.EditionEntity
import com.jose.anchorstudio.data.FindingEntity
import com.jose.anchorstudio.data.GeminiClient
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.data.ProposalEntity
import com.jose.anchorstudio.data.ResearchEntity
import com.jose.anchorstudio.data.RelationshipEntity
import com.jose.anchorstudio.data.Repository
import com.jose.anchorstudio.data.SecureSettings
import com.jose.anchorstudio.data.VersionEntity
import com.jose.anchorstudio.data.blocksToJson
import com.jose.anchorstudio.domain.Assist
import com.jose.anchorstudio.domain.DeepResearch
import com.jose.anchorstudio.domain.ExportImport
import com.jose.anchorstudio.domain.Json
import com.jose.anchorstudio.domain.Lint
import com.jose.anchorstudio.domain.ResearchFocus
import com.jose.anchorstudio.domain.ResearchMode
import com.jose.anchorstudio.domain.ResearchProgress
import com.jose.anchorstudio.domain.asList
import com.jose.anchorstudio.domain.asMap
import com.jose.anchorstudio.domain.asString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class Tab(val label: String) {
    COURSE("Course"), GAPS("Gaps"), REVIEW("Review"), ASK("Ask"), RESEARCH("Research"), PUBLISH("Publish")
}

/** Single state holder: graph, findings, proposals, editions, jobs, settings.
 *  Every mutation writes through Room and refreshes state. */
class AppState(context: Context, private val scope: CoroutineScope) {
    private val repo = Repository(context)
    val settings = SecureSettings(context)
    private val gemini = GeminiClient(settings)

    var loading by mutableStateOf(true)
    var tab by mutableStateOf(Tab.COURSE)
    var nodes by mutableStateOf<List<NodeEntity>>(emptyList())
    var relationships by mutableStateOf<List<RelationshipEntity>>(emptyList())
    var conceptUses by mutableStateOf<List<ConceptUseEntity>>(emptyList())
    var findings by mutableStateOf<List<FindingEntity>>(emptyList())
    var proposals by mutableStateOf<List<ProposalEntity>>(emptyList())
    var editions by mutableStateOf<List<EditionEntity>>(emptyList())
    var jobs by mutableStateOf<List<AiJobEntity>>(emptyList())
    var research by mutableStateOf<List<ResearchEntity>>(emptyList())
    var researchProgress by mutableStateOf<ResearchProgress?>(null)
    var selectedNodeId by mutableStateOf<String?>(null)
    var statusMessage by mutableStateOf("")
    var busy by mutableStateOf(false)
    var showSettings by mutableStateOf(false)

    val byId: Map<String, NodeEntity> get() = nodes.associateBy { it.id }
    val children: Map<String, List<NodeEntity>>
        get() = nodes.groupBy { it.parentId }.mapValues { (_, v) -> v.sortedBy { it.orderIndex } }
    val openFindings: List<FindingEntity> get() = findings.filter { it.status == "open" }
    val pendingProposals: List<ProposalEntity> get() = proposals.filter { it.status == "pending" }
    val totalWords: Int get() = nodes.sumOf { it.wordCount }
    val totalTables: Int get() = nodes.sumOf { n -> n.blocks.count { it.type == "table" } }

    fun start() {
        scope.launch {
            try {
                com.jose.anchorstudio.StageLog.mark("ensureSeeded")
                repo.ensureSeeded()
                com.jose.anchorstudio.StageLog.mark("refresh")
                refresh()
                if (findings.isEmpty()) runLintAudit()
            } catch (e: Exception) {
                statusMessage = "Startup error: ${e.javaClass.simpleName}: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    suspend fun refresh() {
        nodes = repo.dao.allNodes()
        relationships = repo.dao.allRelationships()
        conceptUses = repo.dao.allConceptUses()
        findings = repo.dao.allFindings()
        proposals = repo.dao.allProposals()
        editions = repo.dao.allEditions()
        jobs = repo.dao.recentJobs()
        research = repo.dao.allResearch()
    }

    private fun launchBusy(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (e: Exception) {
                statusMessage = "Error: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    // ---------- Course editing ---------------------------------------------

    fun saveNodeBlocks(node: NodeEntity, blocks: List<Block>, note: String) = launchBusy {
        repo.dao.insertVersion(
            VersionEntity(nodeId = node.id, version = node.version,
                bodyJson = node.bodyJson, note = note))
        val updated = node.copy(
            bodyJson = blocksToJson(blocks), version = node.version + 1,
            updatedAt = System.currentTimeMillis())
        repo.dao.updateNode(updated)
        refresh()
        repo.rebuildFts(nodes)
        statusMessage = "${node.id} saved as version ${updated.version}."
    }

    suspend fun versionsFor(nodeId: String): List<VersionEntity> = repo.dao.versionsFor(nodeId)

    fun restoreVersion(node: NodeEntity, version: VersionEntity) = launchBusy {
        repo.dao.insertVersion(
            VersionEntity(nodeId = node.id, version = node.version,
                bodyJson = node.bodyJson, note = "before restore of v${version.version}"))
        repo.dao.updateNode(node.copy(
            bodyJson = version.bodyJson, version = node.version + 1,
            updatedAt = System.currentTimeMillis()))
        refresh(); repo.rebuildFts(nodes)
        statusMessage = "${node.id} restored from version ${version.version}."
    }

    suspend fun search(query: String): List<NodeEntity> {
        val ftsIds = repo.ftsSearch(query)
        if (ftsIds.isNotEmpty()) return ftsIds.mapNotNull { byId[it] }
        return Assist.retrieve(nodes, query, 40).map { it.node }
    }

    // ---------- Audit --------------------------------------------------------

    fun runLintAudit(scopePrefix: String = "") = launchBusy {
        val fresh = Lint.run(nodes, scopePrefix)
        // Preserve author decisions on findings that still exist.
        val previous = findings.associateBy { it.id }
        val merged = fresh.map { f ->
            val old = previous[f.id]
            if (old != null && old.status != "open") f.copy(status = old.status) else f
        }
        if (scopePrefix.isBlank()) repo.dao.deleteFindingsBySource("lint")
        repo.dao.insertFindings(merged)
        refresh()
        statusMessage = "Audit complete: ${merged.count { it.status == "open" }} open findings " +
            "(${merged.count { it.severity == "Blocker" && it.status == "open" }} blockers)."
    }

    fun setFindingStatus(finding: FindingEntity, status: String) = launchBusy {
        repo.dao.updateFinding(finding.copy(status = status))
        refresh()
    }

    /** AI audit for a scope. Without a key the job queues; findings are never fabricated. */
    fun runAiAudit(scopePrefix: String) = launchBusy {
        val scopeNodes = if (scopePrefix.isBlank()) nodes.take(40)
            else nodes.filter { it.id == scopePrefix || it.id.startsWith("$scopePrefix.") }
        val bundle = scopeNodes.joinToString("\n\n") { n ->
            "=== [${n.id}] ${n.title} ===\n${n.plainText.take(3000)}"
        }.take(60000)
        val prompt = """Audit this curriculum scope in two directions:
1. DEFECTS: logic gaps, missing information, formatting defects.
2. OPPORTUNITIES: intelligently search the scope for areas of EXPANSION, DEPTH, and COVERAGE GAPS —
   concepts introduced but underdeveloped, claims that deserve deeper treatment, drills/examples that
   could carry more weight, lineage/history not yet credited, transfer opportunities not exploited,
   and high-leverage places where added depth would raise the whole book. Rank by leverage, not volume.
Return ONLY a JSON array. Each item: {"code":"L1|L2|L3|L4|L5|L6|G1|G2|G3|G4|G5|G6|G7|F1|F2|F3|F4|F5|F6|X1|X2|X3",
"severity":"Blocker|Major|Minor","nodeId":"W3.5","title":"short title",
"evidence":"exact quote from the node","suggestedFix":"concrete fix or expansion plan"}
Codes: L logic, G missing information, F formatting, X1 expansion opportunity,
X2 depth opportunity (present but thin), X3 coverage gap (absent but belongs here).
For X findings, evidence is the anchor quote where the expansion attaches, and
suggestedFix states what to add, why it has leverage, and what it connects to.
Evidence must be quoted from the text. No evidence, no finding. Do not pad:
every finding must be worth the author's time.

$bundle"""
        when (val result = gemini.generate(GeminiClient.SYSTEM_CONTRACT, prompt, jsonMode = true)) {
            is GeminiClient.Result.NoKey -> {
                repo.dao.insertJob(AiJobEntity(
                    id = UUID.randomUUID().toString(), kind = "ai-audit",
                    payload = scopePrefix.ifBlank { "book" }, status = "queued",
                    detail = "Waiting for a Gemini API key in Settings."))
                refresh()
                statusMessage = "AI audit queued. Add a Gemini key in Settings to run it. Deterministic audit already ran."
            }
            is GeminiClient.Result.Error -> statusMessage = result.message
            is GeminiClient.Result.Ok -> {
                statusMessage = "AI audit: defect pass done, scanning for expansion/depth…"
                val parsed = parseAiFindings(result.text) + opportunityScan(scopePrefix, bundle)
                val verified = criticPass(parsed)
                repo.dao.insertFindings(verified)
                repo.dao.insertJob(AiJobEntity(
                    id = UUID.randomUUID().toString(), kind = "ai-audit",
                    payload = scopePrefix.ifBlank { "book" }, status = "done",
                    detail = "${verified.size} findings survived the critic pass."))
                refresh()
                statusMessage = "AI audit complete: ${verified.size} findings in the Gap Inbox."
            }
        }
    }

    private fun parseAiFindings(text: String): List<FindingEntity> {
        val jsonText = text.substringAfter("[").let { "[$it" }.substringBeforeLast("]") + "]"
        return try {
            Json.parse(jsonText).asList().mapNotNull { item ->
                val m = item.asMap()
                val nodeId = m["nodeId"].asString()
                val evidence = m["evidence"].asString()
                if (nodeId !in byId || evidence.isBlank()) return@mapNotNull null
                // Evidence must actually appear in the node (normalized whitespace).
                val nodeText = byId[nodeId]!!.plainText.replace(Regex("\\s+"), " ")
                val evNorm = evidence.replace(Regex("\\s+"), " ").trim()
                if (!nodeText.contains(evNorm.take(80))) return@mapNotNull null
                FindingEntity(
                    id = "AI-" + UUID.randomUUID().toString().take(12),
                    code = m["code"].asString().ifBlank { "L2" },
                    severity = m["severity"].asString().ifBlank { "Major" },
                    nodeId = nodeId,
                    title = m["title"].asString().ifBlank { "AI finding" },
                    evidence = evidence.take(400),
                    suggestedFix = m["suggestedFix"].asString(),
                    source = "ai"
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }


    /** Search-grounded opportunity scan: where can this scope expand, deepen,
     *  or cover what it currently misses? Sources checked against the web. */
    private suspend fun opportunityScan(scopePrefix: String, bundle: String): List<FindingEntity> {
        val prompt = """Search the web and intelligently scan this curriculum scope for areas of
EXPANSION, DEPTH, and COVERAGE GAPS. Compare what the scope teaches against what primary
sources, the field, and the culture actually offer: underdeveloped concepts, uncredited
lineage, missing history, thin evidence, absent drills/examples, transfer not exploited.
Return ONLY a JSON array. Each item: {"code":"X1|X2|X3","severity":"Major|Minor",
"nodeId":"W3.5","title":"short title","evidence":"exact quote from the node",
"suggestedFix":"what to add, why it has leverage, sources to use"}
X1 expansion, X2 depth (present but thin), X3 coverage gap (absent but belongs).
Evidence must be quoted from the course text below. Maximum 12 findings, highest leverage first.

$bundle"""
        val (result, sources) = gemini.generateGrounded(GeminiClient.SYSTEM_CONTRACT, prompt)
        return when (result) {
            is GeminiClient.Result.Ok -> parseAiFindings(result.text).map { f ->
                if (sources.isEmpty()) f else f.copy(
                    suggestedFix = f.suggestedFix + "\nSources: " +
                        sources.take(6).joinToString("; ") { "${it.first} — ${it.second}" })
            }
            else -> emptyList()
        }
    }

    /** Second model call tries to refute each AI finding; survivors only. */
    private suspend fun criticPass(candidates: List<FindingEntity>): List<FindingEntity> {
        if (candidates.isEmpty()) return candidates
        val listing = candidates.mapIndexed { i, f ->
            "$i. [${f.code}] node ${f.nodeId}: ${f.title} — evidence: \"${f.evidence.take(200)}\""
        }.joinToString("\n")
        val prompt = """You are the critic. For each numbered finding, decide if the quoted evidence
actually supports it in context. Return ONLY a JSON array of the indexes that SURVIVE, e.g. [0,2,5].
Reject vague, duplicated, or unsupported findings.

$listing"""
        return when (val result = gemini.generate(GeminiClient.SYSTEM_CONTRACT, prompt, jsonMode = true)) {
            is GeminiClient.Result.Ok -> try {
                val keep = Json.parse(result.text.substringAfter("[").let { "[$it" }
                    .substringBeforeLast("]") + "]").asList()
                    .mapNotNull { (it as? Double)?.toInt() }.toSet()
                candidates.filterIndexed { i, _ -> i in keep }
            } catch (e: Exception) {
                candidates
            }
            else -> candidates
        }
    }

    // ---------- Proposals -----------------------------------------------------

    fun requestRepair(finding: FindingEntity) = launchBusy {
        val node = byId[finding.nodeId] ?: return@launchBusy
        val aiDraft = aiDraft(
            "Draft the repair for this finding as insertable course text. " +
                "Finding [${finding.code}] ${finding.title}. Evidence: \"${finding.evidence}\". " +
                "Suggested fix: ${finding.suggestedFix}\n\n" +
                Assist.contextBundle(nodes, node.id))
        val draft = aiDraft ?: Assist.repairDraft(finding, node)
        val proposal = ProposalEntity(
            id = UUID.randomUUID().toString(),
            nodeId = node.id,
            findingId = finding.id,
            title = "Repair ${finding.code}: ${finding.title}",
            beforeText = node.plainText.take(1200),
            afterText = draft,
            rationale = finding.suggestedFix,
            citations = node.id,
            confidence = if (aiDraft != null) "model draft — verify" else "rule-based draft — edit before accepting",
            provenance = if (aiDraft != null) "ai draft" else "rule-based draft"
        )
        repo.dao.insertProposal(proposal)
        refresh()
        tab = Tab.REVIEW
        statusMessage = "Repair proposal ready in Review."
    }

    fun requestDevelop(action: String, node: NodeEntity) = launchBusy {
        val aiDraft = aiDraft(
            "Develop action: $action for node [${node.id}] ${node.title}. " +
                "Produce insertable course text following the rulebook.\n\n" +
                Assist.contextBundle(nodes, node.id))
        val draft = aiDraft ?: Assist.developDraft(action, node)
        repo.dao.insertProposal(ProposalEntity(
            id = UUID.randomUUID().toString(),
            nodeId = node.id, findingId = "",
            title = "$action — ${node.id}",
            beforeText = node.plainText.take(1200),
            afterText = draft,
            rationale = "Develop action requested by author.",
            citations = node.id,
            confidence = if (aiDraft != null) "model draft — verify" else "rule-based draft — edit before accepting",
            provenance = if (aiDraft != null) "ai draft" else "rule-based draft"
        ))
        refresh()
        tab = Tab.REVIEW
        statusMessage = "Proposal ready in Review."
    }

    private suspend fun aiDraft(prompt: String): String? =
        when (val result = gemini.generate(GeminiClient.SYSTEM_CONTRACT, prompt)) {
            is GeminiClient.Result.Ok -> result.text
            else -> null
        }

    /** Accept: appends the proposal text as a new block, versions the node,
     *  closes the linked finding. Nothing applies without this tap. */
    fun acceptProposal(proposal: ProposalEntity, editedText: String) = launchBusy {
        val node = byId[proposal.nodeId] ?: return@launchBusy
        repo.dao.insertVersion(VersionEntity(
            nodeId = node.id, version = node.version, bodyJson = node.bodyJson,
            note = "before proposal: ${proposal.title}"))
        val blockType = when {
            editedText.contains("Raw line") -> "diff"
            editedText.startsWith("Glossary entry") -> "callout"
            else -> "prose"
        }
        val updated = node.copy(
            bodyJson = blocksToJson(node.blocks + Block(blockType, editedText)),
            version = node.version + 1, updatedAt = System.currentTimeMillis())
        repo.dao.updateNode(updated)
        repo.dao.updateProposal(proposal.copy(status = "accepted", afterText = editedText))
        findings.firstOrNull { it.id == proposal.findingId }?.let {
            repo.dao.updateFinding(it.copy(status = "accepted"))
        }
        refresh(); repo.rebuildFts(nodes)
        statusMessage = "Applied to ${node.id} as version ${updated.version}."
    }

    fun rejectProposal(proposal: ProposalEntity) = launchBusy {
        repo.dao.updateProposal(proposal.copy(status = "rejected"))
        refresh()
    }

    fun regenerateProposal(proposal: ProposalEntity) = launchBusy {
        val node = byId[proposal.nodeId] ?: return@launchBusy
        val finding = findings.firstOrNull { it.id == proposal.findingId }
        val draft = aiDraft(
            "Redraft this proposal differently. Title: ${proposal.title}. " +
                "Previous draft: ${proposal.afterText.take(800)}\n\n" +
                Assist.contextBundle(nodes, node.id))
            ?: if (finding != null) Assist.repairDraft(finding, node)
               else Assist.developDraft(proposal.title.substringBefore(" —"), node)
        repo.dao.updateProposal(proposal.copy(afterText = draft, status = "pending"))
        refresh()
        statusMessage = "Proposal redrafted."
    }

    // ---------- Ask -------------------------------------------------------------

    suspend fun ask(question: String): String {
        val hits = Assist.retrieve(nodes, question, 6)
        if (hits.isEmpty()) return "Not in the course. No node matches that question."
        val context = hits.joinToString("\n\n") { hit ->
            "=== [${hit.node.id}] ${hit.node.title} ===\n${hit.node.plainText.take(3500)}"
        }
        return when (val result = gemini.generate(
            GeminiClient.SYSTEM_CONTRACT,
            "Question: $question\n\nCourse context:\n$context\n\nAnswer only from the context, citing node IDs."
        )) {
            is GeminiClient.Result.Ok -> result.text
            else -> Assist.extractiveAnswer(nodes, question)
        }
    }

    fun spawnFindingFromAsk(question: String) = launchBusy {
        val hit = Assist.retrieve(nodes, question, 1).firstOrNull()
        val node = hit?.node ?: nodes.firstOrNull() ?: return@launchBusy
        repo.dao.insertFindings(listOf(FindingEntity(
            id = "ASK-" + UUID.randomUUID().toString().take(12),
            code = "G5", severity = "Minor", nodeId = node.id,
            title = "Author question: ${question.take(90)}",
            evidence = hit?.excerpt ?: question,
            suggestedFix = "Answer this in the course text or add a bridge section.",
            source = "author"
        )))
        refresh()
        statusMessage = "Finding created in the Gap Inbox."
    }

    // ---------- Publish / import / export --------------------------------------

    fun publishEdition(name: String, waiveBlockers: Boolean, onDone: (String) -> Unit) = launchBusy {
        val blockers = openFindings.count { it.severity == "Blocker" }
        if (blockers > 0 && !waiveBlockers) {
            onDone("Blocked: $blockers open Blocker findings. Resolve them or waive explicitly.")
            return@launchBusy
        }
        val accepted = proposals.filter { it.status == "accepted" }
        val changeLog = buildString {
            appendLine("Edition: $name")
            appendLine("Nodes: ${nodes.size} · Words: $totalWords · Tables: $totalTables")
            appendLine("Open findings at publish: ${openFindings.size} (blockers: $blockers${if (waiveBlockers && blockers > 0) ", waived by author" else ""})")
            appendLine("Accepted proposals in graph history: ${accepted.size}")
            accepted.take(30).forEach { appendLine("- ${it.nodeId}: ${it.title}") }
        }
        repo.dao.insertEdition(EditionEntity(
            id = UUID.randomUUID().toString(), name = name,
            createdAt = System.currentTimeMillis(), changeLog = changeLog,
            nodeCount = nodes.size, wordCount = totalWords, tableCount = totalTables))
        refresh()
        onDone("Edition \"$name\" snapshot saved.")
    }

    fun exportBytes(format: String): ByteArray = when (format) {
        "json" -> ExportImport.graphToJson(nodes).toByteArray(Charsets.UTF_8)
        "md" -> ExportImport.toMarkdown(nodes).toByteArray(Charsets.UTF_8)
        "docx" -> ExportImport.toDocx(nodes)
        else -> ByteArray(0)
    }

    /** Import preview: parse without applying. Returns (nodes, summary). */
    fun previewImport(bytes: ByteArray, fileName: String): Pair<List<NodeEntity>, String> {
        val imported = if (fileName.lowercase().endsWith(".docx")) {
            ExportImport.docxToNodes(bytes)
        } else {
            ExportImport.graphFromJson(bytes.toString(Charsets.UTF_8))
        }
        val currentIds = nodes.map { it.id }.toSet()
        val importedIds = imported.map { it.id }.toSet()
        val summary = "Imported graph: ${imported.size} nodes, " +
            "${imported.sumOf { it.wordCount }} words, " +
            "${imported.sumOf { n -> n.blocks.count { b -> b.type == "table" } }} tables. " +
            "New IDs: ${(importedIds - currentIds).size}. " +
            "IDs only in current graph: ${(currentIds - importedIds).size}. " +
            "Applying replaces the graph; current editions and versions remain recorded."
        return imported to summary
    }

    fun applyImport(imported: List<NodeEntity>) = launchBusy {
        repo.replaceGraph(imported)
        refresh()
        val fresh = Lint.run(nodes)
        repo.dao.deleteFindingsBySource("lint")
        repo.dao.insertFindings(fresh)
        refresh()
        statusMessage = "Import applied: ${imported.size} nodes. Audit reran: ${fresh.size} findings."
    }

    fun runSelfTest(onResult: (String) -> Unit) = launchBusy {
        val (caught, total, codes) = withContext(Dispatchers.Default) { Lint.selfTest() }
        onResult("Seeded-defect self-test: caught $caught of $total planted defects.\n" +
            "Findings: ${codes.joinToString(", ")}")
    }

    fun formatPassReport(): String {
        val numberingIssues = findings.count { it.code == "F1" && it.status == "open" }
        val captionIssues = findings.count { it.code == "F2" && it.status == "open" }
        val dangling = findings.count { it.code == "G4" && it.status == "open" }
        val chapters = nodes.count { it.type == "chapter" }
        val sections = nodes.count { it.type == "section" }
        return "Format pass (computed from graph):\n" +
            "Chapters: $chapters · Sections: $sections · Tables: $totalTables · Words: $totalWords\n" +
            "Display numbering: computed from tree position at export (W/M namespaced, no duplicates rendered).\n" +
            "Open format findings — numbering: $numberingIssues · captions: $captionIssues · dangling refs: $dangling\n" +
            "Contents and index render from node titles and glossary terms at export."
    }

    // ---------- Deeper research for expansion & depth -----------------------
    // Graph-aware, search-grounded research with 3 modes:
    // Expansion & Depth (5 passes), Deep Verify (3 passes), Targeted (1 pass).

    fun runResearch(
        scopeText: String,
        question: String,
        mode: ResearchMode = ResearchMode.EXPANSION,
        focus: ResearchFocus = ResearchFocus.ALL
    ) = launchBusy {
        if (!settings.hasApiKey()) {
            repo.dao.insertJob(
                AiJobEntity(
                    id = UUID.randomUUID().toString(),
                    kind = "research-${mode.storageKey}",
                    payload = scopeText.trim().ifBlank { "whole book" },
                    status = "queued",
                    detail = "Waiting for a Gemini API key in Settings."
                )
            )
            refresh()
            statusMessage = "Research needs your Gemini key (Settings, gear icon)."
            return@launchBusy
        }
        val scopeLabel = scopeText.trim().ifBlank { "whole book" }
        try {
            val outcome = DeepResearch.run(
                gemini = gemini,
                nodes = nodes,
                relationships = relationships,
                scopeText = scopeText,
                question = question.trim(),
                mode = mode,
                focus = focus,
                onProgress = { progress ->
                    researchProgress = progress
                }
            )
            when (outcome) {
                is DeepResearch.Outcome.NoKey -> {
                    statusMessage = "No Gemini key set."
                }
                is DeepResearch.Outcome.Error -> {
                    repo.dao.insertJob(
                        AiJobEntity(
                            id = UUID.randomUUID().toString(),
                            kind = "research-${mode.storageKey}",
                            payload = scopeLabel,
                            status = "failed",
                            detail = outcome.message.take(240)
                        )
                    )
                    refresh()
                    statusMessage = outcome.message
                }
                is DeepResearch.Outcome.Ok -> {
                    val entity = ResearchEntity(
                        id = UUID.randomUUID().toString(),
                        scope = scopeLabel,
                        question = question.trim(),
                        depth = mode.storageKey,
                        brief = outcome.brief,
                        sources = outcome.sourcesText
                    )
                    repo.dao.insertResearch(entity)
                    repo.dao.insertJob(
                        AiJobEntity(
                            id = UUID.randomUUID().toString(),
                            kind = "research-${mode.storageKey}",
                            payload = scopeLabel,
                            status = "done",
                            detail = "${mode.passes} passes · ${outcome.sourceCount} sources · ${outcome.queryCount} web searches (${focus.label})."
                        )
                    )
                    refresh()
                    statusMessage = "${mode.label} brief saved (${outcome.sourceCount} sources, ${outcome.queryCount} searches)."
                }
            }
        } finally {
            researchProgress = null
        }
    }

    fun deleteResearch(brief: ResearchEntity) = launchBusy {
        repo.dao.deleteResearch(brief.id)
        refresh()
        statusMessage = "Research brief deleted."
    }

    fun proposalFromResearch(brief: ResearchEntity) = launchBusy {
        val targetId = DeepResearch.extractPrimaryNodeId(
            briefText = brief.brief,
            scope = brief.scope,
            nodes = nodes,
            fallbackId = selectedNodeId
        )
        val target = targetId?.let { byId[it] }
        if (target == null) {
            statusMessage = "No target node for this brief."
            return@launchBusy
        }
        val mode = ResearchMode.fromKey(brief.depth)
        repo.dao.insertProposal(ProposalEntity(
            id = UUID.randomUUID().toString(),
            nodeId = target.id, findingId = "",
            title = "Research (${mode.storageKey}): ${brief.question.take(62)}",
            beforeText = target.plainText.take(1200),
            afterText = brief.brief,
            rationale = "${mode.label}, scope ${brief.scope}. Sources:\n${brief.sources}",
            citations = target.id,
            confidence = "research brief — author edits before accepting",
            provenance = "gemini research (${mode.storageKey})",
            status = "pending"))
        refresh()
        tab = Tab.REVIEW
        statusMessage = "Brief sent to Review against ${target.id}."
    }

    fun findingsFromResearch(brief: ResearchEntity) = launchBusy {
        val extracted = DeepResearch.extractFindings(
            briefText = brief.brief,
            scope = brief.scope,
            nodes = nodes,
            sourcesText = brief.sources,
            fallbackId = selectedNodeId
        )
        if (extracted.isEmpty()) {
            statusMessage = "No structured [NODE_ID] items found under WHAT TO CHANGE. Use Send to Review instead."
            return@launchBusy
        }
        repo.dao.insertFindings(extracted)
        refresh()
        tab = Tab.GAPS
        statusMessage = "Added ${extracted.size} expansion/depth items to the Gap Inbox."
    }

}
