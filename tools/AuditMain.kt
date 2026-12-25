import com.jose.anchorstudio.domain.ExportImport
import com.jose.anchorstudio.domain.Lint
import java.io.File

fun main(args: Array<String>) {
    val seed = File(args[0]).readText()
    val nodes = ExportImport.graphFromJson(seed)
    println("seed nodes=${nodes.size} words=${nodes.sumOf { it.wordCount }} tables=${nodes.sumOf { n -> n.blocks.count { it.type == "table" } }}")
    val findings = Lint.run(nodes)
    println("lint findings=${findings.size}")
    findings.groupBy { it.severity }.forEach { (sev, list) -> println("$sev=${list.size}") }
    findings.groupBy { it.code }.toSortedMap().forEach { (code, list) -> println("$code=${list.size}") }
    findings.take(15).forEach { println("[${it.code}/${it.severity}] ${it.nodeId} ${it.title}") }
    val (caught, total, _) = Lint.selfTest()
    println("self-test caught=$caught/$total")
}
