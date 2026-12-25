package com.jose.anchorstudio.data

import android.content.Context
import com.jose.anchorstudio.domain.CourseKnowledge
import com.jose.anchorstudio.domain.ExportImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Repository(context: Context) {
    private val appContext = context.applicationContext
    val dao: AnchorDao = AnchorDao(appContext)

    suspend fun ensureSeeded() {
        if (dao.nodeCount() > 0) return
        val seedText = withContext(Dispatchers.IO) {
            appContext.assets.open("course_seed.json").bufferedReader().readText()
        }
        val textbookNodes = ExportImport.graphFromJson(seedText)
        val supplemental = supplementalNodes(startOrder = (textbookNodes.maxOfOrNull { it.orderIndex } ?: 0) + 100)
        val all = textbookNodes + supplemental
        dao.insertNodes(all)
        dao.insertRelationships(buildRelationships(all))
        dao.insertConceptUses(buildConceptUses(all))
        rebuildFts(all)
    }

    /** Outcomes and glossary as first-class graph nodes. */
    private fun supplementalNodes(startOrder: Int): List<NodeEntity> {
        val nodes = ArrayList<NodeEntity>()
        var order = startOrder
        nodes += NodeEntity("OUT", "", order++, "part", "Learning Outcomes",
            blocksToJson(listOf(Block("prose",
                "Nine outcomes. Every lesson and evidence check maps to at least one."))))
        CourseKnowledge.OUTCOMES.forEachIndexed { i, text ->
            nodes += NodeEntity("OUT:${i + 1}", "OUT", order++, "outcome",
                "Outcome ${i + 1}", blocksToJson(listOf(Block("prose", text))))
        }
        nodes += NodeEntity("GLOSS", "", order++, "part", "Glossary (canonical)",
            blocksToJson(listOf(Block("prose",
                "Canonical definitions. Appendix B renders these; lint checks the book against them."))))
        for ((term, definition) in CourseKnowledge.GLOSSARY) {
            val slug = term.replace(" ", "-").replace("'", "")
            nodes += NodeEntity("GLOSS:$slug", "GLOSS", order++, "glossary", term,
                blocksToJson(listOf(Block("prose", definition))))
        }
        nodes += NodeEntity("RULEBOOK", "", order++, "part", "Editorial Rulebook",
            blocksToJson(CourseKnowledge.RULEBOOK.mapIndexed { i, rule ->
                Block("prose", "${i + 1}. $rule")
            }))
        return nodes
    }

    fun buildRelationships(nodes: List<NodeEntity>): List<RelationshipEntity> {
        val ids = nodes.map { it.id }.toSet()
        val rels = ArrayList<RelationshipEntity>()
        for ((week, outcomes) in CourseKnowledge.WEEK_OUTCOMES) {
            if (week !in ids) continue
            for (o in outcomes) {
                rels += RelationshipEntity(week, "OUT:$o", "teaches")
                // evidence-check sections of the week assess the outcome
                nodes.filter { it.parentId == week && it.title.lowercase().contains("evidence check") }
                    .forEach { rels += RelationshipEntity(it.id, "OUT:$o", "assesses") }
            }
        }
        for ((mech, week) in CourseKnowledge.MECHANICS_SUPPORT) {
            if (mech in ids && week in ids) rels += RelationshipEntity(mech, week, "supports")
        }
        // transfer-verse chain
        val stages = nodes.filter { it.title.lowercase().contains("transfer verse") }
            .sortedBy { it.orderIndex }
        for (i in 0 until stages.size - 1) {
            rels += RelationshipEntity(stages[i].id, stages[i + 1].id, "transfer-stage-of")
        }
        // week sequence prerequisites
        for (w in 1..5) {
            if ("W$w" in ids && "W${w + 1}" in ids)
                rels += RelationshipEntity("W$w", "W${w + 1}", "prerequisite-of")
        }
        return rels.distinct()
    }

    fun buildConceptUses(nodes: List<NodeEntity>): List<ConceptUseEntity> {
        val uses = ArrayList<ConceptUseEntity>()
        for (node in nodes) {
            if (node.type == "part") continue
            val lower = (node.title + "\n" + node.plainText).lowercase()
            for (term in CourseKnowledge.CONCEPTS) {
                if (!lower.contains(term)) continue
                val role = when {
                    node.type == "glossary" && node.title == term -> "defines"
                    node.title.lowercase().contains(term) -> "introduces"
                    node.title.lowercase().contains("evidence check") -> "assesses"
                    else -> "uses"
                }
                uses += ConceptUseEntity(node.id, term, role)
            }
        }
        return uses.distinct()
    }

    suspend fun rebuildFts(nodes: List<NodeEntity>) = dao.rebuildFts(nodes)

    /** FTS5 search; returns matching node IDs ranked by bm25. */
    suspend fun ftsSearch(query: String): List<String> = dao.ftsSearch(query)

    suspend fun replaceGraph(nodes: List<NodeEntity>) {
        dao.deleteAllNodes()
        dao.deleteAllRelationships()
        dao.deleteAllConceptUses()
        dao.insertNodes(nodes)
        dao.insertRelationships(buildRelationships(nodes))
        dao.insertConceptUses(buildConceptUses(nodes))
        rebuildFts(nodes)
    }
}
