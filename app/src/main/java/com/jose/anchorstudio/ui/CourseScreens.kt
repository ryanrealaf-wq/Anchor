package com.jose.anchorstudio.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jose.anchorstudio.data.Block
import com.jose.anchorstudio.data.NodeEntity
import com.jose.anchorstudio.data.VersionEntity
import com.jose.anchorstudio.domain.Assist
import kotlinx.coroutines.launch

@Composable
fun CourseScreen(state: AppState) {
    val selected = state.selectedNodeId?.let { state.byId[it] }
    if (selected != null) {
        NodeDetailScreen(state, selected) { state.selectedNodeId = null }
        return
    }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<NodeEntity>?>(null) }
    var partFilter by remember { mutableStateOf("All") }
    val scope = rememberCoroutineScope()

    val openByNode = state.openFindings.groupBy { it.nodeId }
    fun health(nodeId: String): Triple<Int, Int, Int> {
        // chapter health includes its sections
        val ids = if (state.byId[nodeId]?.type == "chapter")
            listOf(nodeId) + (state.children[nodeId]?.map { it.id } ?: emptyList())
        else listOf(nodeId)
        val fs = ids.flatMap { openByNode[it] ?: emptyList() }
        return Triple(
            fs.count { it.severity == "Blocker" },
            fs.count { it.severity == "Major" },
            fs.count { it.severity == "Minor" })
    }

    val chapters = state.nodes.filter { it.type == "chapter" }
        .filter { chapter ->
            when (partFilter) {
                "Weeks" -> chapter.id.startsWith("W")
                "Mechanics" -> chapter.id.startsWith("M")
                "Back matter" -> chapter.parentId == "PART3"
                "Front" -> chapter.parentId == "FM"
                else -> true
            }
        }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("The Anapestic Anchor", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("${state.nodes.size} nodes · ${state.totalWords} words · ${state.totalTables} tables · " +
                "${state.openFindings.size} open findings",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search the course (full-text)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                trailingIcon = {
                    TextButton(onClick = {
                        scope.launch { results = if (query.isBlank()) null else state.search(query) }
                    }) { Text("Go") }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (filter in listOf("All", "Weeks", "Mechanics", "Back matter", "Front")) {
                    FilterChip(
                        selected = partFilter == filter,
                        onClick = { partFilter = filter },
                        label = { Text(filter, fontSize = 12.sp) }
                    )
                }
            }
        }

        val searchResults = results
        if (searchResults != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${searchResults.size} results for \"$query\"",
                        color = OffWhite, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { results = null; query = "" }) { Text("Clear") }
                }
            }
            if (searchResults.isEmpty()) item { EmptyState("No matches in the course graph.") }
            items(searchResults, key = { it.id }) { node ->
                val (b, m, mi) = health(node.id)
                AnchorCard(onClick = { state.selectedNodeId = node.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IdChip(node.id)
                        Spacer(Modifier.weight(1f))
                        HealthBadges(b, m, mi)
                    }
                    Text(node.title, color = OffWhite, fontWeight = FontWeight.SemiBold)
                    Text(node.plainText.take(160).replace("\n", " "),
                        color = Muted, fontSize = 12.sp, maxLines = 2)
                }
            }
        } else {
            items(chapters, key = { it.id }) { chapter ->
                var expanded by remember(chapter.id) { mutableStateOf(false) }
                val (b, m, mi) = health(chapter.id)
                AnchorCard {
                    Row(
                        Modifier.fillMaxWidth().clickable { expanded = !expanded },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            IdChip(chapter.id)
                            Text(chapter.title, color = OffWhite, fontWeight = FontWeight.Bold)
                            Text("${state.children[chapter.id]?.size ?: 0} sections · v${chapter.version}",
                                color = Muted, fontSize = 12.sp)
                        }
                        HealthBadges(b, m, mi)
                        Text(if (expanded) "▾" else "▸", color = Accent, fontSize = 20.sp,
                            modifier = Modifier.padding(start = 8.dp))
                    }
                    if (expanded) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { state.selectedNodeId = chapter.id }) {
                            Text("Open chapter node")
                        }
                        for (section in state.children[chapter.id] ?: emptyList()) {
                            val (sb, sm, smi) = health(section.id)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { state.selectedNodeId = section.id }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(section.title, color = OffWhite, fontSize = 14.sp)
                                    IdChip(section.id)
                                }
                                HealthBadges(sb, sm, smi)
                            }
                        }
                    }
                }
            }
            // Supplemental roots: outcomes, glossary, rulebook
            items(state.nodes.filter { it.id in listOf("OUT", "GLOSS", "RULEBOOK") },
                key = { it.id }) { root ->
                var expanded by remember(root.id) { mutableStateOf(false) }
                AnchorCard {
                    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            IdChip(root.id)
                            Text(root.title, color = OffWhite, fontWeight = FontWeight.Bold)
                        }
                        Text(if (expanded) "▾" else "▸", color = Accent, fontSize = 20.sp)
                    }
                    if (expanded) {
                        for (child in state.children[root.id] ?: emptyList()) {
                            Row(Modifier.fillMaxWidth()
                                .clickable { state.selectedNodeId = child.id }
                                .padding(vertical = 6.dp)) {
                                Column {
                                    Text(child.title, color = OffWhite, fontSize = 14.sp)
                                    IdChip(child.id)
                                }
                            }
                        }
                        if ((state.children[root.id] ?: emptyList()).isEmpty()) {
                            TextButton(onClick = { state.selectedNodeId = root.id }) { Text("Open") }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun NodeDetailScreen(state: AppState, node: NodeEntity, onBack: () -> Unit) {
    var editing by remember(node.id) { mutableStateOf(false) }
    var versions by remember(node.id) { mutableStateOf<List<VersionEntity>>(emptyList()) }
    var showVersions by remember { mutableStateOf(false) }
    LaunchedEffect(node.id, node.version) { versions = state.versionsFor(node.id) }

    val nodeFindings = state.findings.filter { it.nodeId == node.id && it.status == "open" }
    val concepts = state.conceptUses.filter { it.nodeId == node.id }
    val rels = state.relationships.filter { it.fromId == node.id || it.toId == node.id }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = OffWhite)
                }
                IdChip("${node.id} · ${node.type} · v${node.version} · ${node.wordCount} words")
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { editing = !editing }) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit blocks", tint = Accent)
                }
            }
            Text(node.title, style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            if (concepts.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Concepts: " + concepts.joinToString(", ") { "${it.concept} (${it.role})" },
                    color = Muted, fontSize = 12.sp)
            }
            if (rels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                for (rel in rels.take(8)) {
                    val other = if (rel.fromId == node.id) rel.toId else rel.fromId
                    Text("• ${rel.type}: $other ${state.byId[other]?.title ?: ""}",
                        color = Muted, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            if (state.byId.containsKey(other)) state.selectedNodeId = other
                        }.padding(vertical = 2.dp))
                }
            }
        }

        if (nodeFindings.isNotEmpty()) {
            item {
                Text("Open findings here (${nodeFindings.size})",
                    color = OffWhite, fontWeight = FontWeight.Bold)
            }
            items(nodeFindings, key = { it.id }) { finding ->
                AnchorCard(onClick = { state.tab = Tab.GAPS }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CodeChip(finding.code); SeverityChip(finding.severity)
                    }
                    Text(finding.title, color = OffWhite, fontSize = 14.sp)
                    Text(finding.evidence, color = Muted, fontSize = 12.sp, maxLines = 3)
                }
            }
        }

        item {
            Text("Develop", color = OffWhite, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (action in Assist.DEVELOP_ACTIONS.take(3)) {
                        OutlinedButton(onClick = { state.requestDevelop(action, node) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(action, fontSize = 12.sp)
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (action in Assist.DEVELOP_ACTIONS.drop(3)) {
                        OutlinedButton(onClick = { state.requestDevelop(action, node) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(action, fontSize = 12.sp)
                        }
                    }
                }
            }
            Text("Develop drafts land in Review as proposals. Nothing applies without your approval.",
                color = Muted, fontSize = 11.sp)
        }

        if (editing) {
            item { BlockEditor(state, node) { editing = false } }
        } else {
            items(node.blocks.indices.toList(), key = { it }) { i ->
                BlockView(node.blocks[i])
            }
            if (node.blocks.isEmpty()) {
                item { EmptyState("No blocks yet. Tap the edit icon to add content.") }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Version history (${versions.size})", color = OffWhite,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showVersions = !showVersions }) {
                    Text(if (showVersions) "Hide" else "Show")
                }
            }
            if (showVersions) {
                if (versions.isEmpty()) Text("No prior versions.", color = Muted, fontSize = 12.sp)
                for (version in versions) {
                    AnchorCard {
                        Text("Version ${version.version} — ${version.note}",
                            color = OffWhite, fontSize = 13.sp)
                        TextButton(onClick = { state.restoreVersion(node, version) }) {
                            Text("Restore this version")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun BlockEditor(state: AppState, node: NodeEntity, onDone: () -> Unit) {
    var blocks by remember(node.id, node.version) { mutableStateOf(node.blocks) }
    var newBlockType by remember { mutableStateOf("prose") }
    var typeMenuOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Block editor — ${node.id}", color = OffWhite, fontWeight = FontWeight.Bold)
        blocks.forEachIndexed { index, block ->
            AnchorCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CodeChip(block.type)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        if (index > 0) blocks = blocks.toMutableList().also {
                            val t = it[index - 1]; it[index - 1] = it[index]; it[index] = t
                        }
                    }) { Icon(Icons.Filled.KeyboardArrowUp, "Move up", tint = Muted) }
                    IconButton(onClick = {
                        if (index < blocks.lastIndex) blocks = blocks.toMutableList().also {
                            val t = it[index + 1]; it[index + 1] = it[index]; it[index] = t
                        }
                    }) { Icon(Icons.Filled.KeyboardArrowDown, "Move down", tint = Muted) }
                    IconButton(onClick = {
                        blocks = blocks.toMutableList().also { it.removeAt(index) }
                    }) { Icon(Icons.Filled.Delete, "Delete block", tint = BlockerRed) }
                }
                OutlinedTextField(
                    value = block.text,
                    onValueChange = { text ->
                        blocks = blocks.toMutableList().also { it[index] = block.copy(text = text) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton(onClick = { typeMenuOpen = true }) { Text("Type: $newBlockType") }
                DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                    for (type in Block.TYPES) {
                        DropdownMenuItem(text = { Text(type) }, onClick = {
                            newBlockType = type; typeMenuOpen = false
                        })
                    }
                }
            }
            OutlinedButton(onClick = { blocks = blocks + Block(newBlockType, "") }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Add block")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                state.saveNodeBlocks(node, blocks.filter { it.text.isNotBlank() }, "manual edit")
                onDone()
            }) { Text("Save (new version)") }
            OutlinedButton(onClick = onDone) { Text("Cancel") }
        }
    }
}

// Small local Box wrapper to avoid import churn in editor row.
@Composable
private fun Box(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box { content() }
}
