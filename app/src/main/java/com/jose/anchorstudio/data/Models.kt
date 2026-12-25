package com.jose.anchorstudio.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jose.anchorstudio.domain.Json
import com.jose.anchorstudio.domain.asList
import com.jose.anchorstudio.domain.asMap
import com.jose.anchorstudio.domain.asString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One structured block inside a node. Types: prose, table, callout, verse,
 *  diff, formula, caption, heading. */
data class Block(val type: String, val text: String) {
    fun toMap(): Map<String, Any?> = mapOf("type" to type, "text" to text)
    companion object {
        fun fromMap(m: Map<String, Any?>) = Block(m["type"].asString().ifBlank { "prose" }, m["text"].asString())
        val TYPES = listOf("prose", "table", "callout", "verse", "diff", "formula", "caption", "heading")
    }
}

fun blocksToJson(blocks: List<Block>): String = Json.stringify(blocks.map { it.toMap() })
fun blocksFromJson(json: String): List<Block> =
    if (json.isBlank()) emptyList()
    else Json.parse(json).asList().map { Block.fromMap(it.asMap()) }

data class NodeEntity(
    val id: String,
    val parentId: String,
    val orderIndex: Int,
    val type: String, // part, chapter, section, outcome, glossary, concept
    val title: String,
    val bodyJson: String,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val blocks: List<Block> get() = blocksFromJson(bodyJson)
    val plainText: String get() = blocks.joinToString("\n") { it.text }
    val wordCount: Int get() = plainText.split(Regex("\\s+")).count { it.isNotBlank() }
}

data class RelationshipEntity(val fromId: String, val toId: String, val type: String)

data class ConceptUseEntity(val nodeId: String, val concept: String, val role: String)

data class FindingEntity(
    val id: String,
    val code: String,
    val severity: String, // Blocker, Major, Minor
    val nodeId: String,
    val title: String,
    val evidence: String,
    val suggestedFix: String,
    val status: String = "open", // open, accepted, rejected, deferred
    val source: String = "lint", // lint, ai, author
    val createdAt: Long = System.currentTimeMillis()
)

data class ProposalEntity(
    val id: String,
    val nodeId: String,
    val findingId: String,
    val title: String,
    val beforeText: String,
    val afterText: String,
    val rationale: String,
    val citations: String,
    val confidence: String,
    val provenance: String, // source-derived, extension, rule-based draft, ai draft
    val status: String = "pending", // pending, accepted, rejected
    val createdAt: Long = System.currentTimeMillis()
)

data class VersionEntity(
    val rowId: Long = 0,
    val nodeId: String,
    val version: Int,
    val bodyJson: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class EditionEntity(
    val id: String,
    val name: String,
    val createdAt: Long,
    val changeLog: String,
    val nodeCount: Int,
    val wordCount: Int,
    val tableCount: Int
)

data class ResearchEntity(
    val id: String,
    val scope: String,
    val question: String,
    val depth: String, // targeted, deep
    val brief: String,
    val sources: String, // newline-separated "title — url"
    val createdAt: Long = System.currentTimeMillis()
)

data class AiJobEntity(
    val id: String,
    val kind: String,
    val payload: String,
    val status: String, // queued, done, failed
    val detail: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * SQLite storage (FTS5 full-text index included). Direct SQLiteOpenHelper:
 * no annotation processing, no code generation, fully offline.
 */
class AnchorDao(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "anchor_studio.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE nodes(
            id TEXT PRIMARY KEY, parentId TEXT NOT NULL, orderIndex INTEGER NOT NULL,
            type TEXT NOT NULL, title TEXT NOT NULL, bodyJson TEXT NOT NULL,
            version INTEGER NOT NULL, updatedAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE relationships(
            fromId TEXT NOT NULL, toId TEXT NOT NULL, type TEXT NOT NULL,
            PRIMARY KEY(fromId, toId, type))""")
        db.execSQL("""CREATE TABLE concept_uses(
            nodeId TEXT NOT NULL, concept TEXT NOT NULL, role TEXT NOT NULL,
            PRIMARY KEY(nodeId, concept, role))""")
        db.execSQL("""CREATE TABLE findings(
            id TEXT PRIMARY KEY, code TEXT NOT NULL, severity TEXT NOT NULL,
            nodeId TEXT NOT NULL, title TEXT NOT NULL, evidence TEXT NOT NULL,
            suggestedFix TEXT NOT NULL, status TEXT NOT NULL, source TEXT NOT NULL,
            createdAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE proposals(
            id TEXT PRIMARY KEY, nodeId TEXT NOT NULL, findingId TEXT NOT NULL,
            title TEXT NOT NULL, beforeText TEXT NOT NULL, afterText TEXT NOT NULL,
            rationale TEXT NOT NULL, citations TEXT NOT NULL, confidence TEXT NOT NULL,
            provenance TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE node_versions(
            rowId INTEGER PRIMARY KEY AUTOINCREMENT, nodeId TEXT NOT NULL,
            version INTEGER NOT NULL, bodyJson TEXT NOT NULL, note TEXT NOT NULL,
            createdAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE editions(
            id TEXT PRIMARY KEY, name TEXT NOT NULL, createdAt INTEGER NOT NULL,
            changeLog TEXT NOT NULL, nodeCount INTEGER NOT NULL,
            wordCount INTEGER NOT NULL, tableCount INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE ai_jobs(
            id TEXT PRIMARY KEY, kind TEXT NOT NULL, payload TEXT NOT NULL,
            status TEXT NOT NULL, detail TEXT NOT NULL, createdAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS research_briefs(
            id TEXT PRIMARY KEY, scope TEXT NOT NULL, question TEXT NOT NULL,
            depth TEXT NOT NULL, brief TEXT NOT NULL, sources TEXT NOT NULL,
            createdAt INTEGER NOT NULL)""")
        try {
            db.execSQL("CREATE VIRTUAL TABLE node_fts USING fts5(id, title, body)")
        } catch (e: Exception) {
            try {
                db.execSQL("CREATE VIRTUAL TABLE node_fts USING fts4(id, title, body)")
            } catch (e2: Exception) {
                // No FTS module on this device: search falls back to in-memory retrieval.
            }
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Migrations add tables without dropping the graph.
        if (oldVersion < 2) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS research_briefs(
                id TEXT PRIMARY KEY, scope TEXT NOT NULL, question TEXT NOT NULL,
                depth TEXT NOT NULL, brief TEXT NOT NULL, sources TEXT NOT NULL,
                createdAt INTEGER NOT NULL)""")
        }
    }

    private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)) ?: ""
    private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))
    private fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))

    private suspend fun <T> io(block: (SQLiteDatabase) -> T): T =
        withContext(Dispatchers.IO) { block(writableDatabase) }

    private fun <T> query(db: SQLiteDatabase, sql: String, args: Array<String>? = null,
                          map: (Cursor) -> T): List<T> {
        val out = ArrayList<T>()
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) out += map(cursor)
        }
        return out
    }

    // ---- nodes -------------------------------------------------------------
    suspend fun allNodes(): List<NodeEntity> = io { db ->
        query(db, "SELECT * FROM nodes ORDER BY orderIndex") { c ->
            NodeEntity(c.str("id"), c.str("parentId"), c.int("orderIndex"), c.str("type"),
                c.str("title"), c.str("bodyJson"), c.int("version"), c.long("updatedAt"))
        }
    }

    suspend fun nodeCount(): Int = io { db ->
        query(db, "SELECT COUNT(*) AS n FROM nodes") { it.int("n") }.firstOrNull() ?: 0
    }

    private fun nodeValues(n: NodeEntity) = ContentValues().apply {
        put("id", n.id); put("parentId", n.parentId); put("orderIndex", n.orderIndex)
        put("type", n.type); put("title", n.title); put("bodyJson", n.bodyJson)
        put("version", n.version); put("updatedAt", n.updatedAt)
    }

    suspend fun insertNodes(nodes: List<NodeEntity>) = io { db ->
        db.beginTransaction()
        try {
            for (n in nodes) db.insertWithOnConflict(
                "nodes", null, nodeValues(n), SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    suspend fun updateNode(node: NodeEntity) = io { db ->
        db.update("nodes", nodeValues(node), "id = ?", arrayOf(node.id))
    }

    suspend fun deleteAllNodes() = io { it.delete("nodes", null, null) }

    // ---- relationships / concept uses ---------------------------------------
    suspend fun allRelationships(): List<RelationshipEntity> = io { db ->
        query(db, "SELECT * FROM relationships") { c ->
            RelationshipEntity(c.str("fromId"), c.str("toId"), c.str("type"))
        }
    }

    suspend fun insertRelationships(rels: List<RelationshipEntity>) = io { db ->
        db.beginTransaction()
        try {
            for (r in rels) db.insertWithOnConflict("relationships", null,
                ContentValues().apply {
                    put("fromId", r.fromId); put("toId", r.toId); put("type", r.type)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    suspend fun deleteAllRelationships() = io { it.delete("relationships", null, null) }

    suspend fun allConceptUses(): List<ConceptUseEntity> = io { db ->
        query(db, "SELECT * FROM concept_uses") { c ->
            ConceptUseEntity(c.str("nodeId"), c.str("concept"), c.str("role"))
        }
    }

    suspend fun insertConceptUses(uses: List<ConceptUseEntity>) = io { db ->
        db.beginTransaction()
        try {
            for (u in uses) db.insertWithOnConflict("concept_uses", null,
                ContentValues().apply {
                    put("nodeId", u.nodeId); put("concept", u.concept); put("role", u.role)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    suspend fun deleteAllConceptUses() = io { it.delete("concept_uses", null, null) }

    // ---- findings -------------------------------------------------------------
    private fun findingValues(f: FindingEntity) = ContentValues().apply {
        put("id", f.id); put("code", f.code); put("severity", f.severity)
        put("nodeId", f.nodeId); put("title", f.title); put("evidence", f.evidence)
        put("suggestedFix", f.suggestedFix); put("status", f.status)
        put("source", f.source); put("createdAt", f.createdAt)
    }

    suspend fun allFindings(): List<FindingEntity> = io { db ->
        query(db, """SELECT * FROM findings ORDER BY
            CASE severity WHEN 'Blocker' THEN 0 WHEN 'Major' THEN 1 ELSE 2 END, code, nodeId""") { c ->
            FindingEntity(c.str("id"), c.str("code"), c.str("severity"), c.str("nodeId"),
                c.str("title"), c.str("evidence"), c.str("suggestedFix"), c.str("status"),
                c.str("source"), c.long("createdAt"))
        }
    }

    suspend fun insertFindings(findings: List<FindingEntity>) = io { db ->
        db.beginTransaction()
        try {
            for (f in findings) db.insertWithOnConflict(
                "findings", null, findingValues(f), SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    suspend fun updateFinding(finding: FindingEntity) = io { db ->
        db.update("findings", findingValues(finding), "id = ?", arrayOf(finding.id))
    }

    suspend fun deleteFindingsBySource(source: String) = io { db ->
        db.delete("findings", "source = ?", arrayOf(source))
    }

    // ---- proposals -------------------------------------------------------------
    private fun proposalValues(p: ProposalEntity) = ContentValues().apply {
        put("id", p.id); put("nodeId", p.nodeId); put("findingId", p.findingId)
        put("title", p.title); put("beforeText", p.beforeText); put("afterText", p.afterText)
        put("rationale", p.rationale); put("citations", p.citations)
        put("confidence", p.confidence); put("provenance", p.provenance)
        put("status", p.status); put("createdAt", p.createdAt)
    }

    suspend fun allProposals(): List<ProposalEntity> = io { db ->
        query(db, "SELECT * FROM proposals ORDER BY createdAt DESC") { c ->
            ProposalEntity(c.str("id"), c.str("nodeId"), c.str("findingId"), c.str("title"),
                c.str("beforeText"), c.str("afterText"), c.str("rationale"), c.str("citations"),
                c.str("confidence"), c.str("provenance"), c.str("status"), c.long("createdAt"))
        }
    }

    suspend fun insertProposal(proposal: ProposalEntity) = io { db ->
        db.insertWithOnConflict("proposals", null, proposalValues(proposal),
            SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun updateProposal(proposal: ProposalEntity) = io { db ->
        db.update("proposals", proposalValues(proposal), "id = ?", arrayOf(proposal.id))
    }

    // ---- versions / editions / jobs ---------------------------------------------
    suspend fun insertVersion(version: VersionEntity) = io { db ->
        db.insert("node_versions", null, ContentValues().apply {
            put("nodeId", version.nodeId); put("version", version.version)
            put("bodyJson", version.bodyJson); put("note", version.note)
            put("createdAt", version.createdAt)
        })
    }

    suspend fun versionsFor(nodeId: String): List<VersionEntity> = io { db ->
        query(db, "SELECT * FROM node_versions WHERE nodeId = ? ORDER BY version DESC",
            arrayOf(nodeId)) { c ->
            VersionEntity(c.long("rowId"), c.str("nodeId"), c.int("version"),
                c.str("bodyJson"), c.str("note"), c.long("createdAt"))
        }
    }

    suspend fun allEditions(): List<EditionEntity> = io { db ->
        query(db, "SELECT * FROM editions ORDER BY createdAt DESC") { c ->
            EditionEntity(c.str("id"), c.str("name"), c.long("createdAt"), c.str("changeLog"),
                c.int("nodeCount"), c.int("wordCount"), c.int("tableCount"))
        }
    }

    suspend fun insertEdition(edition: EditionEntity) = io { db ->
        db.insertWithOnConflict("editions", null, ContentValues().apply {
            put("id", edition.id); put("name", edition.name)
            put("createdAt", edition.createdAt); put("changeLog", edition.changeLog)
            put("nodeCount", edition.nodeCount); put("wordCount", edition.wordCount)
            put("tableCount", edition.tableCount)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun recentJobs(): List<AiJobEntity> = io { db ->
        query(db, "SELECT * FROM ai_jobs ORDER BY createdAt DESC LIMIT 50") { c ->
            AiJobEntity(c.str("id"), c.str("kind"), c.str("payload"), c.str("status"),
                c.str("detail"), c.long("createdAt"))
        }
    }

    private fun jobValues(j: AiJobEntity) = ContentValues().apply {
        put("id", j.id); put("kind", j.kind); put("payload", j.payload)
        put("status", j.status); put("detail", j.detail); put("createdAt", j.createdAt)
    }

    suspend fun allResearch(): List<ResearchEntity> = io { db ->
        query(db, "SELECT * FROM research_briefs ORDER BY createdAt DESC") { c ->
            ResearchEntity(c.str("id"), c.str("scope"), c.str("question"), c.str("depth"),
                c.str("brief"), c.str("sources"), c.long("createdAt"))
        }
    }

    suspend fun insertResearch(brief: ResearchEntity) = io { db ->
        db.insertWithOnConflict("research_briefs", null, ContentValues().apply {
            put("id", brief.id); put("scope", brief.scope); put("question", brief.question)
            put("depth", brief.depth); put("brief", brief.brief); put("sources", brief.sources)
            put("createdAt", brief.createdAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun deleteResearch(id: String) = io { db ->
        db.delete("research_briefs", "id = ?", arrayOf(id))
    }

    suspend fun insertJob(job: AiJobEntity) = io { db ->
        db.insertWithOnConflict("ai_jobs", null, jobValues(job), SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun updateJob(job: AiJobEntity) = io { db ->
        db.update("ai_jobs", jobValues(job), "id = ?", arrayOf(job.id))
    }

    // ---- FTS5 -------------------------------------------------------------------
    suspend fun rebuildFts(nodes: List<NodeEntity>) = io { db ->
        try {
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM node_fts")
            val stmt = db.compileStatement("INSERT INTO node_fts(id, title, body) VALUES (?, ?, ?)")
            for (node in nodes) {
                stmt.bindString(1, node.id)
                stmt.bindString(2, node.title)
                stmt.bindString(3, node.plainText)
                stmt.executeInsert()
                stmt.clearBindings()
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        } catch (e: Exception) {
            // FTS unavailable: in-memory retrieval covers search.
        }
    }

    suspend fun ftsSearch(queryText: String): List<String> = io { db ->
        val terms = queryText.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length > 2 }.distinct()
        if (terms.isEmpty()) return@io emptyList()
        val match = terms.joinToString(" OR ") { "\"$it\"*" }
        try {
            query(db, "SELECT id FROM node_fts WHERE node_fts MATCH ? ORDER BY bm25(node_fts) LIMIT 60",
                arrayOf(match)) { it.str("id") }
        } catch (e: Exception) {
            try {
                query(db, "SELECT id FROM node_fts WHERE node_fts MATCH ? LIMIT 60",
                    arrayOf(match)) { it.str("id") }
            } catch (e2: Exception) {
                emptyList()
            }
        }
    }
}
