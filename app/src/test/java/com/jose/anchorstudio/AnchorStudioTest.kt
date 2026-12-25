package com.jose.anchorstudio

import com.jose.anchorstudio.data.Block
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.data.blocksFromJson
import com.jose.anchorstudio.data.blocksToJson
import com.jose.anchorstudio.domain.Assist
import com.jose.anchorstudio.domain.CourseKnowledge
import com.jose.anchorstudio.domain.ExportImport
import com.jose.anchorstudio.domain.Json
import com.jose.anchorstudio.domain.Lint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnchorStudioTest {

    private fun node(id: String, parent: String, order: Int, type: String,
                     title: String, text: String) =
        NodeEntity(id, parent, order, type, title,
            blocksToJson(listOf(Block("prose", text))))

    @Test
    fun formulaMath() {
        assertEquals(625.0, CourseKnowledge.Thresholds.beatMs(96.0), 0.001)
        assertEquals(156.25, CourseKnowledge.Thresholds.sixteenthMs(96.0), 0.001)
        assertEquals(731.7, CourseKnowledge.Thresholds.beatMs(82.0), 0.1)
        assertEquals("on-grid", CourseKnowledge.Thresholds.classify(5))
        assertEquals("layback", CourseKnowledge.Thresholds.classify(50))
        assertEquals("pushed", CourseKnowledge.Thresholds.classify(-30))
    }

    @Test
    fun seededDefectSelfTestCatchesAtLeast18() {
        val (caught, total, _) = Lint.selfTest()
        assertEquals(20, total)
        assertTrue("caught $caught of $total", caught >= 18)
    }

    @Test
    fun jsonRoundTrip() {
        val original = mapOf(
            "title" to "da-da-DUM \"quoted\" \\ slash\nnewline",
            "count" to 42,
            "items" to listOf("a", "b", mapOf("nested" to true))
        )
        val parsed = Json.parseObject(Json.stringify(original))
        assertEquals(original["title"], parsed["title"])
        assertEquals(42.0, parsed["count"])
    }

    @Test
    fun blockRoundTrip() {
        val blocks = listOf(
            Block("prose", "Hear the landing."),
            Block("table", "Beat | ms\n1 | 625"),
            Block("diff", "Raw -> repair")
        )
        assertEquals(blocks, blocksFromJson(blocksToJson(blocks)))
    }

    @Test
    fun graphExportImportRoundTripIsLossless() {
        val nodes = listOf(
            node("W1", "PART1", 1, "chapter", "Week 1 — The Anchor", "Diagnostic listening."),
            node("W1.1", "W1", 2, "section", "1.1 Lesson 1", "da-da-DUM landings."),
            node("M5", "PART2", 3, "chapter", "Chapter 5 — Hyperrhyme", "Chains without forced rhyme.")
        )
        val restored = ExportImport.graphFromJson(ExportImport.graphToJson(nodes))
        assertEquals(nodes.map { it.id }, restored.map { it.id })
        assertEquals(nodes.map { it.title }, restored.map { it.title })
        assertEquals(nodes.map { it.plainText }, restored.map { it.plainText })
    }

    @Test
    fun docxExportImportRoundTrip() {
        val nodes = listOf(
            node("W1", "", 1, "chapter", "Week 1 — The Anchor", "Diagnostic listening and landings."),
            node("W1.1", "W1", 2, "section", "Lesson 1", "Mark the da-da-DUM pattern.")
        )
        val bytes = ExportImport.toDocx(nodes)
        assertTrue(bytes.size > 1000)
        assertEquals('P', bytes[0].toInt().toChar())
        assertEquals('K', bytes[1].toInt().toChar())
        val restored = ExportImport.docxToNodes(bytes)
        val allText = restored.joinToString("\n") { it.title + "\n" + it.plainText }
        assertTrue(allText.contains("Week 1"))
        assertTrue(allText.contains("da-da-DUM"))
    }

    @Test
    fun markdownExportContainsNodesAndTables() {
        val tableNode = NodeEntity("APP-C", "PART3", 1, "chapter",
            "Appendix C — Formulas",
            blocksToJson(listOf(
                Block("caption", "Table C.1 Beat durations"),
                Block("table", "BPM | Beat ms\n96 | 625")
            )))
        val md = ExportImport.toMarkdown(listOf(tableNode))
        assertTrue(md.contains("Appendix C"))
        assertTrue(md.contains("| BPM | Beat ms |"))
        assertTrue(md.contains("| --- | --- |"))
    }

    @Test
    fun retrievalCitesMatchingNodes() {
        val nodes = listOf(
            node("M10", "PART2", 1, "chapter", "Chapter 10 — Pocket and micro-timing",
                "Layback is +30 to +80 ms. Pushed is -20 to -50 ms. On-grid is +/-10 ms."),
            node("W2", "PART1", 2, "chapter", "Week 2 — Devices",
                "Internal rhyme binds the passage.")
        )
        val hits = Assist.retrieve(nodes, "pocket layback thresholds")
        assertTrue(hits.isNotEmpty())
        assertEquals("M10", hits.first().node.id)
        val answer = Assist.extractiveAnswer(nodes, "pocket layback thresholds")
        assertTrue(answer.contains("[M10]"))
        assertEquals("Not in the course. No node matches that question.",
            Assist.extractiveAnswer(nodes, "quantum chromodynamics lattice"))
    }

    @Test
    fun lintFlagsMetaProseAndDanglingRefs() {
        val nodes = listOf(
            node("W1", "PART1", 1, "chapter", "Week 1", "Open with the line."),
            node("W1.1", "W1", 2, "section", "Lesson",
                "This section explains rhythm. See Appendix Z for more.")
        )
        val codes = Lint.run(nodes).map { it.code }
        assertTrue("F6" in codes)
        assertTrue("G4" in codes)
    }

    @Test
    fun displayNumberingIsNamespaced() {
        val sections = listOf(
            node("W3.1", "W3", 1, "section", "A", "x"),
            node("W3.2", "W3", 2, "section", "B", "y"),
            node("M3.1", "M3", 3, "section", "C", "z")
        )
        assertEquals("W3.2", ExportImport.displayNumber(sections[1], sections))
        assertEquals("M3.1", ExportImport.displayNumber(sections[2], sections))
    }
}
