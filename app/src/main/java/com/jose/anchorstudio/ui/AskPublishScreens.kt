package com.jose.anchorstudio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jose.anchorstudio.data.NodeEntity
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


@Composable
fun ResearchScreen(state: AppState) {
    var scopeText by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var deep by remember { mutableStateOf(true) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Targeted Deep Research", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("Search-grounded research aimed at a scope of the book. " +
                "Targeted runs one grounded pass; Deep runs survey, adversarial verify, " +
                "then synthesis. Briefs save here with their sources and can be sent to Review.",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = scopeText,
                onValueChange = { scopeText = it },
                label = { Text("Scope (blank = whole book, e.g. W3, M5, APP-E)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("Research question") },
                placeholder = { Text("e.g. Verify the layback lineage claims and dates in this scope") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = deep, onCheckedChange = { deep = it })
                Text("Deep (3 passes)", color = OffWhite, fontSize = 14.sp)
            }
            Button(
                onClick = { state.runResearch(scopeText, question, deep) },
                enabled = question.isNotBlank() && !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.busy) "Researching…" else if (deep) "Run deep research" else "Run targeted research") }
            if (!state.settings.hasApiKey()) {
                Spacer(Modifier.height(6.dp))
                Text("Needs your Gemini key — add it in Settings (gear icon).",
                    color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text("Try:", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            for (example in listOf(
                "Verify every historical claim, name, and date in this scope against primary sources",
                "Find peer-reviewed evidence for or against the cognitive claims in this scope",
                "Trace the lineage of the pocket/layback technique taught here — who, where, when",
                "What do current sources say that contradicts this scope?"
            )) {
                TextButtonRow(example) { question = example }
            }
        }
        items(state.research, key = { it.id }) { brief ->
            AnchorCard {
                Text("${brief.depth.uppercase()} · ${brief.scope}",
                    color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(brief.question, color = OffWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(brief.createdAt)) +
                        " · " + brief.sources.lines().count { it.isNotBlank() } + " sources",
                    color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                if (expandedId == brief.id) {
                    Text(brief.brief, color = OffWhite, fontSize = 14.sp, lineHeight = 20.sp)
                    if (brief.sources.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Sources", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(brief.sources, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                } else {
                    Text(brief.brief.take(280) + "…", color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        expandedId = if (expandedId == brief.id) null else brief.id
                    }) { Text(if (expandedId == brief.id) "Collapse" else "Read brief") }
                    OutlinedButton(onClick = { state.proposalFromResearch(brief) }) {
                        Text("Send to Review")
                    }
                    OutlinedButton(onClick = { state.deleteResearch(brief) }) {
                        Text("Delete")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
