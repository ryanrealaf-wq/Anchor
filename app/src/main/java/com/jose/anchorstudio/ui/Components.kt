package com.jose.anchorstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jose.anchorstudio.data.Block

val Accent = Color(0xFFE86A2C)
val InkBlack = Color(0xFF0D0C0A)
val WarmSurface = Color(0xFF1A1815)
val WarmCard = Color(0xFF23201B)
val OffWhite = Color(0xFFF2EDE4)
val Muted = Color(0xFFA79E8F)
val BlockerRed = Color(0xFFE5484D)
val MajorAmber = Color(0xFFF5A524)
val MinorBlue = Color(0xFF6E9BD8)
val OkGreen = Color(0xFF46A758)

@Composable
fun SeverityChip(severity: String) {
    val color = when (severity) {
        "Blocker" -> BlockerRed
        "Major" -> MajorAmber
        else -> MinorBlue
    }
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(severity, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun CodeChip(code: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Accent.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(code, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun IdChip(id: String) {
    Text(id, color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
}

@Composable
fun HealthBadges(blockers: Int, majors: Int, minors: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (blockers > 0) BadgeDot(blockers, BlockerRed)
        if (majors > 0) BadgeDot(majors, MajorAmber)
        if (minors > 0) BadgeDot(minors, MinorBlue)
    }
}

@Composable
private fun BadgeDot(count: Int, color: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(color)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(count.toString(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AnchorCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
               content: @Composable () -> Unit) {
    val cardModifier = if (onClick != null) modifier.fillMaxWidth().clickable { onClick() }
        else modifier.fillMaxWidth()
    Card(
        modifier = cardModifier,
        colors = CardDefaults.cardColors(containerColor = WarmCard),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
fun BlockView(block: Block) {
    when (block.type) {
        "heading" -> Text(block.text, style = MaterialTheme.typography.titleMedium,
            color = OffWhite, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 6.dp))
        "caption" -> Text(block.text, color = Muted, fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        "callout" -> Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(Accent.copy(alpha = 0.10f)).padding(12.dp)
        ) {
            Text(block.text, color = OffWhite, fontSize = 14.sp, lineHeight = 20.sp)
        }
        "verse", "diff", "formula" -> Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(InkBlack).padding(12.dp)
        ) {
            Text(block.text, color = OffWhite, fontSize = 13.sp, lineHeight = 19.sp,
                fontFamily = FontFamily.Monospace)
        }
        "table" -> TableView(block.text)
        else -> Text(block.text, color = OffWhite, fontSize = 15.sp, lineHeight = 22.sp)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
fun TableView(text: String) {
    val rows = text.lines().filter { it.isNotBlank() }
        .map { row -> row.split("|").map { it.trim() } }
    if (rows.isEmpty()) return
    val cols = rows.maxOf { it.size }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(InkBlack).padding(8.dp)
            .horizontalScroll(rememberScrollState())
    ) {
        Column {
            rows.forEachIndexed { rowIndex, row ->
                Row {
                    for (c in 0 until cols) {
                        Text(
                            row.getOrElse(c) { "" },
                            color = if (rowIndex == 0) Accent else OffWhite,
                            fontSize = 12.sp,
                            fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.width(150.dp).padding(4.dp)
                        )
                    }
                }
                if (rowIndex == 0) Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
fun DiffText(label: String, text: String, color: Color) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(InkBlack).padding(10.dp)
        ) {
            Text(text.ifBlank { "(empty)" }, color = OffWhite, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp)
    }
}
