package com.jose.anchorstudio.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.domain.DeepResearch
import com.jose.anchorstudio.domain.ResearchFocus
import com.jose.anchorstudio.domain.ResearchMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AskScreen(state: AppState) {
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Ask the Course", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("Answers come only from the course graph, with node citations. " +
                if (state.settings.hasApiKey()) "Gemini synthesis is on."
                else "No Gemini key set: extractive answers with citations. Add a key in Settings for synthesis.",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("e.g. Where is pocket offset first defined?") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    asking = true
                    scope.launch {
                        answer = state.ask(question)
                        asking = false
                    }
                },
                enabled = question.isNotBlank() && !asking,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (asking) "Asking…" else "Ask") }
        }
        if (answer.isNotBlank()) {
            item {
                AnchorCard {
                    Text(answer, color = OffWhite, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { state.spawnFindingFromAsk(question) }) {
                    Text("Turn this into a Gap finding")
                }
            }
        }
        item {
            Text("Try:", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            for (example in listOf(
                "Where is pocket offset defined and what are the thresholds?",
                "What does the paraphrase test catch?",
                "How does the transfer verse change in Week 4?",
                "What is the annotated diff format?",
                "What are the capstone portfolio weights?"
            )) {
                TextButtonRow(example) { question = example }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TextButtonRow(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) {
        Text(text, color = Accent, fontSize = 13.sp)
    }
}

@Composable
fun PublishScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editionName by remember { mutableStateOf("Instructor Edition") }
    var waive by remember { mutableStateOf(false) }
    var publishResult by remember { mutableStateOf("") }
    var formatReport by remember { mutableStateOf("") }
    var importPreview by remember { mutableStateOf<Pair<List<NodeEntity>, String>?>(null) }
    var exportFormat by remember { mutableStateOf("docx") }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            when (exportFormat) {
                "json" -> "application/json"
                "md" -> "text/markdown"
                else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            }
        )
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { state.exportBytes(exportFormat) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
                publishResult = "Exported ${bytes.size} bytes (${exportFormat.uppercase()})."
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val name = uri.lastPathSegment ?: "import"
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.readBytes()
                    } ?: error("Could not read file")
                    val isDocx = bytes.size > 4 && bytes[0] == 'P'.code.toByte() &&
                        bytes[1] == 'K'.code.toByte() &&
                        !bytes.toString(Charsets.UTF_8).trimStart().startsWith("{")
                    importPreview = state.previewImport(bytes, if (isDocx) "import.docx" else name)
                } catch (e: Exception) {
                    publishResult = "Import failed: ${e.message}"
                }
            }
        }
    }

    val blockers = state.openFindings.count { it.severity == "Blocker" }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Publish", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("${state.nodes.size} nodes · ${state.totalWords} words · ${state.totalTables} tables · " +
                "$blockers open blockers",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))

            AnchorCard {
                Text("Format pass", color = OffWhite, fontWeight = FontWeight.Bold)
                Text("Numbering, captions, contents, index, and cross-references computed from the graph.",
                    color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { formatReport = state.formatPassReport() }) {
                    Text("Run format pass")
                }
                if (formatReport.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(formatReport, color = OffWhite, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            Spacer(Modifier.height(10.dp))

            AnchorCard {
                Text("Edition snapshot", color = OffWhite, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = editionName,
                    onValueChange = { editionName = it },
                    label = { Text("Edition name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (blockers > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = waive, onCheckedChange = { waive = it })
                        Text("Waive $blockers open Blocker findings for this edition",
                            color = MajorAmber, fontSize = 13.sp)
                    }
                }
                Button(
                    onClick = { state.publishEdition(editionName, waive) { publishResult = it } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Publish edition") }
            }
            Spacer(Modifier.height(10.dp))

            AnchorCard {
                Text("Export", color = OffWhite, fontWeight = FontWeight.Bold)
                Text("The graph renders to a file you choose. DOCX opens in Word/Google Docs; " +
                    "JSON is the lossless graph; Markdown is the readable edition.",
                    color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (format in listOf("docx", "json", "md")) {
                        OutlinedButton(onClick = {
                            exportFormat = format
                            exportLauncher.launch("anapestic-anchor.$format")
                        }, modifier = Modifier.weight(1f)) {
                            Text(format.uppercase())
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            AnchorCard {
                Text("Import", color = OffWhite, fontWeight = FontWeight.Bold)
                Text("JSON graph or DOCX manuscript. Import previews as a diff summary first; " +
                    "nothing replaces the graph until you apply it.",
                    color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    importLauncher.launch(arrayOf(
                        "application/json",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "*/*"
                    ))
                }) { Text("Choose file to import") }
                val preview = importPreview
                if (preview != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(preview.second, color = OffWhite, fontSize = 13.sp, lineHeight = 19.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            state.applyImport(preview.first)
                            importPreview = null
                        }) { Text("Apply import") }
                        OutlinedButton(onClick = { importPreview = null }) { Text("Discard") }
                    }
                }
            }

            if (publishResult.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                AnchorCard {
                    Text(publishResult, color = OffWhite, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }

        if (state.editions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("Editions", color = OffWhite, fontWeight = FontWeight.Bold)
            }
            items(state.editions, key = { it.id }) { edition ->
                val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .format(Date(edition.createdAt))
                AnchorCard {
                    Text("${edition.name} — $date", color = OffWhite,
                        fontWeight = FontWeight.SemiBold)
                    Text(edition.changeLog, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SettingsScreen(state: AppState) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(state.settings.model) }
    var selfTestResult by remember { mutableStateOf("") }
    val hasKey = state.settings.hasApiKey()

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Settings", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            AnchorCard {
                Text("Gemini API", color = OffWhite, fontWeight = FontWeight.Bold)
                Text(
                    if (hasKey) "A key is saved (encrypted with Android Keystore). " +
                        "AI audit, repair drafts, Develop, and Ask synthesis use it."
                    else "No key saved. Deterministic audit, rule-based drafts, and extractive Ask " +
                        "work without one. AI jobs queue until a key is added.",
                    color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(if (hasKey) "Replace API key" else "Gemini API key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (apiKey.isNotBlank()) state.settings.setApiKey(apiKey)
                        state.settings.model = model
                        apiKey = ""
                        state.statusMessage = "Settings saved."
                        state.showSettings = false
                    }) { Text("Save") }
                    if (hasKey) {
                        OutlinedButton(onClick = {
                            state.settings.setApiKey("")
                            state.statusMessage = "API key removed."
                            state.showSettings = false
                        }) { Text("Remove key") }
                    }
                    OutlinedButton(onClick = { state.showSettings = false }) { Text("Close") }
                }
            }
            Spacer(Modifier.height(10.dp))
            AnchorCard {
                Text("Seeded-defect self-test", color = OffWhite, fontWeight = FontWeight.Bold)
                Text("Plants 20 known defects in a synthetic graph and runs the real lint engine. " +
                    "Pass mark: at least 18 caught.",
                    color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { state.runSelfTest { selfTestResult = it } }) {
                    Text("Run self-test")
                }
                if (selfTestResult.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(selfTestResult, color = OffWhite, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            AnchorCard {
                Text("AI job queue", color = OffWhite, fontWeight = FontWeight.Bold)
                if (state.jobs.isEmpty()) {
                    Text("No AI jobs yet.", color = Muted, fontSize = 12.sp)
                } else {
                    for (job in state.jobs.take(10)) {
                        Text("• ${job.kind} (${job.payload}) — ${job.status}. ${job.detail}",
                            color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
            val crashLog = remember {
                try {
                    val f = java.io.File(context.filesDir, "crash.txt")
                    if (f.exists()) f.readText().take(3000) else ""
                } catch (e: Exception) { "" }
            }
            if (crashLog.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                AnchorCard {
                    Text("Last crash log", color = BlockerRed, fontWeight = FontWeight.Bold)
                    Text(crashLog, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            AnchorCard {
                Text("About", color = OffWhite, fontWeight = FontWeight.Bold)
                Text("Anchor Studio 1.0 — single-purpose curriculum development for " +
                    "The Anapestic Anchor. The course graph on this device is the master copy; " +
                    "documents are exports. AI proposes; you approve.",
                    color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResearchScreen(state: AppState) {
    val context = LocalContext.current
    var scopeText by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(ResearchMode.EXPANSION) }
    var focus by remember { mutableStateOf(ResearchFocus.ALL) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val matchedCount = remember(state.nodes, scopeText) {
        DeepResearch.matchingNodes(state.nodes, scopeText).size
    }
    val progress = state.researchProgress

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Deep Research", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("Search-grounded, graph-aware research built for expansion and depth. " +
                "Expansion mode maps frontiers, investigates primary sources & lineage, " +
                "builds worked craft extensions, stress-tests claims, and outputs a node-level blueprint.",
                color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))

            AnchorCard {
                Text("Research depth", color = OffWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (option in ResearchMode.entries) {
                        val selected = mode == option
                        FilterChip(
                            selected = selected,
                            onClick = { mode = option },
                            label = {
                                Text(
                                    when (option) {
                                        ResearchMode.EXPANSION -> "Expansion · 5-pass"
                                        ResearchMode.DEEP -> "Verify · 3-pass"
                                        ResearchMode.TARGETED -> "Targeted · 1-pass"
                                    },
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent.copy(alpha = 0.22f),
                                selectedLabelColor = Accent
                            ),
                            modifier = Modifier.testTag("research_mode_${option.storageKey}")
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(mode.description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)

                Spacer(Modifier.height(12.dp))
                Text("Focus angle", color = OffWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (option in ResearchFocus.entries) {
                        FilterChip(
                            selected = focus == option,
                            onClick = { focus = option },
                            label = { Text(option.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent.copy(alpha = 0.22f),
                                selectedLabelColor = Accent
                            ),
                            modifier = Modifier.testTag("research_focus_${option.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(focus.directive, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = scopeText,
                onValueChange = { scopeText = it },
                label = { Text("Scope (blank = whole book; comma-separate e.g. W3, M5)") },
                supportingText = {
                    Text("$matchedCount course nodes matched (+ connected neighbors & book outline)",
                        color = Muted, fontSize = 11.sp)
                },
                modifier = Modifier.fillMaxWidth().testTag("research_scope_input"),
                singleLine = true
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                for (preset in listOf("" to "Whole book", "W1" to "W1", "W2" to "W2", "W3" to "W3",
                    "W4" to "W4", "W5" to "W5", "W6" to "W6", "M5" to "M5", "APP-E" to "APP-E")) {
                    val isSelected = scopeText.trim().equals(preset.first, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { scopeText = preset.first },
                        label = { Text(preset.second, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent.copy(alpha = 0.22f),
                            selectedLabelColor = Accent
                        ),
                        modifier = Modifier.testTag("research_scope_${preset.first.ifBlank { "all" }.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("Research question") },
                placeholder = { Text("e.g. Where can this scope expand with primary lineage, edge cases, and deeper drills?") },
                modifier = Modifier.fillMaxWidth().testTag("research_question_input"),
                minLines = 3
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { state.runResearch(scopeText, question, mode, focus) },
                enabled = question.isNotBlank() && !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("run_research_button")
            ) {
                Text(
                    if (state.busy && progress != null) "Running pass ${progress.pass}/${progress.totalPasses}…"
                    else if (state.busy) "Working…"
                    else when (mode) {
                        ResearchMode.EXPANSION -> "Run 5-pass expansion research"
                        ResearchMode.DEEP -> "Run 3-pass verification research"
                        ResearchMode.TARGETED -> "Run targeted research"
                    }
                )
            }
            if (!state.settings.hasApiKey()) {
                Spacer(Modifier.height(6.dp))
                Text("Needs your Gemini key — add it in Settings (gear icon). Jobs queue if run without one.",
                    color = Muted, fontSize = 12.sp)
            }
        }

        if (progress != null) {
            item {
                AnchorCard {
                    Text(
                        "LIVE · PASS ${progress.pass} OF ${progress.totalPasses}",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(progress.stage, color = OffWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress.pass.toFloat() / progress.totalPasses.coerceAtLeast(1) },
                        color = Accent,
                        trackColor = InkBlack,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${progress.sourceCount} grounded sources · ${progress.queryCount} web searches",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    if (progress.recentQueries.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Recent searches:", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        for (q in progress.recentQueries.takeLast(4)) {
                            Text("• $q", color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }

        item {
            Text("Try:", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            for (example in listOf(
                "Map the highest-leverage expansions, missing sub-topics, and thin concepts in this scope",
                "Trace primary hip-hop lineage, recordings, producers, and regional innovations to deepen this scope",
                "Expand this scope with comparative case studies, ear-first failure modes, and progressive drills",
                "Find peer-reviewed evidence, nuances, and counter-views on the cognitive/rhythm claims here",
                "Find missing cross-book bridges and transfer opportunities connecting this scope to other chapters"
            )) {
                TextButtonRow(example) { question = example }
            }
            if (state.research.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Saved research briefs (${state.research.size})", color = OffWhite,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        items(state.research, key = { it.id }) { brief ->
            val briefMode = ResearchMode.fromKey(brief.depth)
            val badgeColor = when (briefMode) {
                ResearchMode.EXPANSION -> Accent
                ResearchMode.DEEP -> MinorBlue
                ResearchMode.TARGETED -> Muted
            }
            val wordCount = brief.brief.split(Regex("\\s+")).count { it.isNotBlank() }
            val sourceLines = brief.sources.lines().filter { it.isNotBlank() }
            val isExpanded = expandedId == brief.id

            AnchorCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(badgeColor.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            briefMode.badgeLabel,
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(brief.scope, color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.height(6.dp))
                Text(brief.question, color = OffWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(brief.createdAt)) +
                        " · $wordCount words · ${sourceLines.size} sources",
                    color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                if (isExpanded) {
                    Text(brief.brief, color = OffWhite, fontSize = 14.sp, lineHeight = 20.sp)
                    if (sourceLines.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Grounded Sources (${sourceLines.size})",
                            color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        for ((idx, line) in sourceLines.withIndex()) {
                            Text("${idx + 1}. $line", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                } else {
                    Text(
                        brief.brief.take(320).let { if (brief.brief.length > 320) "$it…" else it },
                        color = Muted, fontSize = 13.sp, lineHeight = 18.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = {
                        expandedId = if (isExpanded) null else brief.id
                    }) { Text(if (isExpanded) "Collapse" else "Read brief") }
                    OutlinedButton(onClick = { state.findingsFromResearch(brief) }) {
                        Text("Send to Gaps")
                    }
                    OutlinedButton(onClick = { state.proposalFromResearch(brief) }) {
                        Text("Send to Review")
                    }
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clipText = buildString {
                            appendLine(brief.question)
                            appendLine("Scope: ${brief.scope} · Mode: ${briefMode.badgeLabel}")
                            appendLine()
                            appendLine(brief.brief)
                            if (sourceLines.isNotEmpty()) {
                                appendLine()
                                appendLine("Sources:")
                                sourceLines.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
                            }
                        }
                        clipboard.setPrimaryClip(ClipData.newPlainText("Anchor Research Brief", clipText))
                        state.statusMessage = "Research brief copied."
                    }) { Text("Copy") }
                    OutlinedButton(onClick = { state.deleteResearch(brief) }) {
                        Text("Delete")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
