package com.jose.anchorstudio.ui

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun GapsScreen(state: AppState) {
    var severityFilter by remember { mutableStateOf("All") }
    var familyFilter by remember { mutableStateOf("All") }
    var statusFilter by remember { mutableStateOf("open") }
    var scope by remember { mutableStateOf("") }

    val filtered = state.findings.filter { f ->
        (severityFilter == "All" || f.severity == severityFilter) &&
            (familyFilter == "All" || f.code.startsWith(familyFilter)) &&
            (statusFilter == "all" || f.status == statusFilter)
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Gap Inbox", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("${state.openFindings.size} open · " +
                "${state.openFindings.count { it.severity == "Blocker" }} blockers · " +
                "${state.openFindings.count { it.severity == "Major" }} major · " +
                "${state.openFindings.count { it.severity == "Minor" }} minor",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = scope,
                onValueChange = { scope = it.trim() },
                label = { Text("Scope (blank = whole book, e.g. W3 or M5)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { state.runLintAudit(scope) }, modifier = Modifier.weight(1f)) {
                    Text("Run audit")
                }
                OutlinedButton(onClick = { state.runAiAudit(scope) }, modifier = Modifier.weight(1f)) {
                    Text("AI audit")
                }
            }
            Text("Audit runs deterministic checks instantly. AI audit hunts defects AND scans for " +
                "expansion, depth, and coverage gaps (X findings, search-grounded). " +
                "Without a Gemini key it queues and fabricates nothing.",
                color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (s in listOf("All", "Blocker", "Major", "Minor")) {
                    FilterChip(selected = severityFilter == s,
                        onClick = { severityFilter = s }, label = { Text(s, fontSize = 12.sp) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((label, value) in listOf("All" to "All", "Logic" to "L", "Missing" to "G", "Format" to "F", "Expand" to "X")) {
                    FilterChip(selected = familyFilter == value,
                        onClick = { familyFilter = value }, label = { Text(label, fontSize = 12.sp) })
                }
                FilterChip(selected = statusFilter == "all",
                    onClick = { statusFilter = if (statusFilter == "all") "open" else "all" },
                    label = { Text("Show closed", fontSize = 12.sp) })
            }
        }

        if (filtered.isEmpty()) {
            item { EmptyState("No findings match. Run an audit or widen the filters.") }
        }
        items(filtered, key = { it.id }) { finding ->
            AnchorCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CodeChip(finding.code)
                    SeverityChip(finding.severity)
                    IdChip(finding.nodeId)
                    Spacer(Modifier.weight(1f))
                    Text(finding.source, color = Muted, fontSize = 11.sp)
                    if (finding.status != "open") {
                        Text(finding.status, color = OkGreen, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(finding.title, color = OffWhite, fontWeight = FontWeight.SemiBold)
                Text("Evidence: ${finding.evidence}", color = Muted, fontSize = 12.sp)
                Text("Fix: ${finding.suggestedFix}", color = OffWhite, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { state.requestRepair(finding) }) {
                        Text("Draft repair", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        state.selectedNodeId = finding.nodeId
                        state.tab = Tab.COURSE
                    }) { Text("Open node", fontSize = 12.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { state.setFindingStatus(finding, "deferred") }) {
                        Text("Defer", fontSize = 12.sp)
                    }
                    TextButton(onClick = { state.setFindingStatus(finding, "rejected") }) {
                        Text("Reject", fontSize = 12.sp)
                    }
                    if (finding.status != "open") {
                        TextButton(onClick = { state.setFindingStatus(finding, "open") }) {
                            Text("Reopen", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun ReviewScreen(state: AppState) {
    val pending = state.pendingProposals
    val decided = state.proposals.filter { it.status != "pending" }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Review", style = MaterialTheme.typography.headlineSmall,
                color = OffWhite, fontWeight = FontWeight.Bold)
            Text("${pending.size} proposals waiting. Nothing applies without your approval.",
                color = Muted, fontSize = 13.sp)
        }
        if (pending.isEmpty()) {
            item { EmptyState("No pending proposals. Draft a repair from Gaps, or a Develop action from any node.") }
        }
        items(pending, key = { it.id }) { proposal ->
            var edited by remember(proposal.id) { mutableStateOf(proposal.afterText) }
            AnchorCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IdChip(proposal.nodeId)
                    Text(proposal.provenance, color = Accent, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(proposal.confidence, color = Muted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(proposal.title, color = OffWhite, fontWeight = FontWeight.SemiBold)
                Text("Rationale: ${proposal.rationale}", color = Muted, fontSize = 12.sp)
                Text("Citations: ${proposal.citations}", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                DiffText("CURRENT (excerpt)", proposal.beforeText.take(700), BlockerRed)
                Spacer(Modifier.height(8.dp))
                Text("PROPOSED INSERT — edit before accepting", color = OkGreen,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = edited,
                    onValueChange = { edited = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { state.acceptProposal(proposal, edited) },
                        modifier = Modifier.weight(1f)) { Text("Accept & apply") }
                    OutlinedButton(onClick = { state.rejectProposal(proposal) }) { Text("Reject") }
                    OutlinedButton(onClick = { state.regenerateProposal(proposal) }) { Text("Redraft") }
                }
            }
        }
        if (decided.isNotEmpty()) {
            item {
                Text("Decided (${decided.size})", color = OffWhite, fontWeight = FontWeight.Bold)
            }
            items(decided.take(20), key = { it.id }) { proposal ->
                AnchorCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IdChip(proposal.nodeId)
                        Spacer(Modifier.weight(1f))
                        Text(proposal.status,
                            color = if (proposal.status == "accepted") OkGreen else BlockerRed,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(proposal.title, color = OffWhite, fontSize = 14.sp)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
