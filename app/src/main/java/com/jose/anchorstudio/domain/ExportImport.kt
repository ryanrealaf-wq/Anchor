package com.jose.anchorstudio.domain

import com.jose.anchorstudio.data.Block
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.data.blocksToJson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Real import/export: JSON course graph, Markdown edition, DOCX (OOXML) write/read. */
object ExportImport {

    fun graphToJson(nodes: List<NodeEntity>): String {
        val graph = mapOf(
            "format" to "anchor-studio-graph",
            "version" to 1,
            "title" to "The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics",
            "nodes" to nodes.sortedBy { it.orderIndex }.map { n ->
                mapOf(
                    "id" to n.id, "parent" to n.parentId, "order" to n.orderIndex,
                    "type" to n.type, "title" to n.title,
                    "blocks" to n.blocks.map { it.toMap() }
                )
            }
        )
        return Json.stringify(graph)
    }

    fun graphFromJson(text: String): List<NodeEntity> {
        val root = Json.parseObject(text)
        require(root["format"].asString() == "anchor-studio-graph") {
            "Not an Anchor Studio graph file"
        }
        return root["nodes"].asList().map { item ->
            val m = item.asMap()
            val blocks = m["blocks"].asList().map { Block.fromMap(it.asMap()) }
            NodeEntity(
                id = m["id"].asString(),
                parentId = m["parent"].asString(),
                orderIndex = m["order"].asInt(),
                type = m["type"].asString().ifBlank { "section" },
                title = m["title"].asString(),
                bodyJson = blocksToJson(blocks)
            )
        }.filter { it.id.isNotBlank() }
    }

    /** Display numbering computed from tree position: chapters keep their
     *  Week/Chapter identity; sections number within their chapter. */
    fun displayNumber(node: NodeEntity, siblings: List<NodeEntity>): String {
        if (node.type != "section") return node.id
        val index = siblings.filter { it.parentId == node.parentId }
            .sortedBy { it.orderIndex }.indexOfFirst { it.id == node.id } + 1
        val parent = node.parentId
        return if (parent.startsWith("W") || parent.startsWith("M")) "$parent.$index" else "${node.id}"
    }

    fun toMarkdown(nodes: List<NodeEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("# The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics")
        sb.appendLine()
        for (node in nodes.sortedBy { it.orderIndex }) {
            val level = when (node.type) {
                "part" -> "#"; "chapter" -> "##"; "outcome", "glossary" -> "###"; else -> "###"
            }
            sb.appendLine("$level ${node.title}  `(${node.id})`")
            sb.appendLine()
            for (block in node.blocks) {
                when (block.type) {
                    "table" -> {
                        val rows = block.text.lines().filter { it.isNotBlank() }
                        rows.forEachIndexed { i, row ->
                            sb.appendLine("| " + row.split("|").joinToString(" | ") { it.trim() } + " |")
                            if (i == 0) {
                                val cols = row.split("|").size
                                sb.appendLine("|" + " --- |".repeat(cols))
                            }
                        }
                        sb.appendLine()
                    }
                    "callout" -> { sb.appendLine("> " + block.text.replace("\n", "\n> ")); sb.appendLine() }
                    "verse", "diff", "formula" -> { sb.appendLine("```"); sb.appendLine(block.text); sb.appendLine("```"); sb.appendLine() }
                    "caption" -> { sb.appendLine("*${block.text}*"); sb.appendLine() }
                    "heading" -> { sb.appendLine("#### ${block.text}"); sb.appendLine() }
                    else -> { sb.appendLine(block.text); sb.appendLine() }
                }
            }
        }
        return sb.toString()
    }

    // ---------- DOCX write (minimal valid OOXML package) -------------------

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun paragraphXml(text: String, style: String? = null, bold: Boolean = false): String {
        val styleXml = if (style != null) "<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>" else ""
        val boldXml = if (bold) "<w:rPr><w:b/></w:rPr>" else ""
        val runs = text.lines().joinToString("<w:r><w:br/></w:r>") { line ->
            "<w:r>$boldXml<w:t xml:space=\"preserve\">${xmlEscape(line)}</w:t></w:r>"
        }
        return "<w:p>$styleXml$runs</w:p>"
    }

    fun toDocx(nodes: List<NodeEntity>): ByteArray {
        val body = StringBuilder()
        body.append(paragraphXml("The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics", "Title"))
        for (node in nodes.sortedBy { it.orderIndex }) {
            val style = when (node.type) {
                "part" -> "Heading1"; "chapter" -> "Heading1"; else -> "Heading2"
            }
            body.append(paragraphXml(node.title, style))
            for (block in node.blocks) {
                when (block.type) {
                    "table" -> {
                        body.append("<w:tbl><w:tblPr><w:tblBorders>" +
                            listOf("top", "left", "bottom", "right", "insideH", "insideV")
                                .joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\"/>" } +
                            "</w:tblBorders></w:tblPr>")
                        for (row in block.text.lines().filter { it.isNotBlank() }) {
                            body.append("<w:tr>")
                            for (cell in row.split("|")) {
                                body.append("<w:tc>").append(paragraphXml(cell.trim())).append("</w:tc>")
                            }
                            body.append("</w:tr>")
                        }
                        body.append("</w:tbl>")
                    }
                    "caption" -> body.append(paragraphXml(block.text, "Caption"))
                    "heading" -> body.append(paragraphXml(block.text, "Heading3"))
                    "callout" -> body.append(paragraphXml(block.text, "Quote"))
                    else -> body.append(paragraphXml(block.text))
                }
            }
        }
        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="12240" w:h="15840"/><w:pgMar w:top="1440" w:bottom="1440" w:left="1440" w:right="1440"/></w:sectPr></w:body></w:document>"""
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>"""
        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
        val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
        fun styleDef(id: String, name: String, size: Int, bold: Boolean) =
            "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$name\"/>" +
            "<w:rPr>${if (bold) "<w:b/>" else ""}<w:sz w:val=\"$size\"/></w:rPr></w:style>"
        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            styleDef("Normal", "Normal", 22, false) +
            styleDef("Title", "Title", 52, true) +
            styleDef("Heading1", "heading 1", 36, true) +
            styleDef("Heading2", "heading 2", 28, true) +
            styleDef("Heading3", "heading 3", 24, true) +
            styleDef("Caption", "Caption", 20, false) +
            styleDef("Quote", "Quote", 22, false) +
            "</w:styles>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", contentTypes)
            entry("_rels/.rels", rels)
            entry("word/document.xml", documentXml)
            entry("word/styles.xml", styles)
            entry("word/_rels/document.xml.rels", docRels)
        }
        return out.toByteArray()
    }

    // ---------- DOCX read ---------------------------------------------------

    /** Parses a DOCX into graph nodes: Heading1 -> chapter, Heading2 -> section,
     *  tables -> table blocks, other paragraphs -> prose/callout blocks. */
    fun docxToNodes(bytes: ByteArray): List<NodeEntity> {
        var documentXml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    documentXml = zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        val xml = documentXml ?: error("Not a DOCX file: word/document.xml missing")

        data class MutableNode(val id: String, val parent: String, val order: Int,
                               val type: String, val title: String,
                               val blocks: MutableList<Block> = ArrayList())

        val nodes = ArrayList<MutableNode>()
        var order = 0
        var chapterCount = 0
        var sectionCount = 0
        var current = MutableNode("FM-IMPORT", "FM", ++order, "chapter", "Imported Manuscript")
        nodes += MutableNode("FM", "", 0, "part", "Front Matter")
        nodes += current

        // Tokenize paragraphs and tables in document order.
        val tokenRegex = Regex("""<w:tbl>.*?</w:tbl>|<w:p(?:\s[^>]*)?>.*?</w:p>""", RegexOption.DOT_MATCHES_ALL)
        val styleRegex = Regex("""<w:pStyle w:val="([^"]+)"""")
        val textRegex = Regex("""<w:t[^>]*>(.*?)</w:t>""", RegexOption.DOT_MATCHES_ALL)
        fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

        for (token in tokenRegex.findAll(xml)) {
            val chunk = token.value
            if (chunk.startsWith("<w:tbl")) {
                val rows = Regex("""<w:tr(?:\s[^>]*)?>.*?</w:tr>""", RegexOption.DOT_MATCHES_ALL)
                    .findAll(chunk).map { row ->
                        Regex("""<w:tc(?:\s[^>]*)?>.*?</w:tc>""", RegexOption.DOT_MATCHES_ALL)
                            .findAll(row.value).joinToString(" | ") { cell ->
                                textRegex.findAll(cell.value)
                                    .joinToString(" ") { unescape(it.groupValues[1]) }.trim()
                            }
                    }.filter { it.isNotBlank() }.toList()
                if (rows.isNotEmpty()) current.blocks += Block("table", rows.joinToString("\n"))
                continue
            }
            val text = textRegex.findAll(chunk).joinToString("") { unescape(it.groupValues[1]) }.trim()
            if (text.isBlank()) continue
            val style = styleRegex.find(chunk)?.groupValues?.get(1) ?: ""
            when {
                style.contains("Heading1") || style.contains("ChapterTitle") || style == "Title" -> {
                    chapterCount++; sectionCount = 0
                    current = MutableNode("IMP-C$chapterCount", "", ++order, "chapter", text)
                    nodes += current
                }
                style.contains("Heading2") -> {
                    sectionCount++
                    val parent = current.id.substringBefore(".")
                    current = MutableNode("$parent.$sectionCount", parent, ++order, "section", text)
                    nodes += current
                }
                style.contains("Heading3") -> current.blocks += Block("heading", text)
                style.contains("Quote") -> current.blocks += Block("callout", text)
                style.contains("Caption") -> current.blocks += Block("caption", text)
                else -> current.blocks += Block("prose", text)
            }
        }
        return nodes.filter { it.blocks.isNotEmpty() || it.type == "part" }.map {
            NodeEntity(it.id, it.parent, it.order, it.type, it.title, blocksToJson(it.blocks))
        }
    }
}
