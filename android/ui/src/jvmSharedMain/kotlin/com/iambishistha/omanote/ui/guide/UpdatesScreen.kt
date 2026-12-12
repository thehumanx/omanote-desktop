package com.iambishistha.omanote.ui.guide

import com.iambishistha.omanote.ui.components.fadingVerticalScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.theme.Omanote

data class ChangelogVersion(val heading: String, val summary: String?, val body: String)

/** The "## Versions" section of CHANGELOG.md: one entry per `### vX.Y.Z` heading, newest first, its `>` line as the summary. */
fun parseChangelogVersions(markdown: String): List<ChangelogVersion> {
    val lines = markdown.lines()
    val start = lines.indexOfFirst { it.trim() == "## Versions" }
    if (start < 0) return emptyList()
    val end = (start + 1 until lines.size).firstOrNull { lines[it].startsWith("## ") } ?: lines.size
    val out = mutableListOf<ChangelogVersion>()
    var heading: String? = null
    val buf = mutableListOf<String>()
    fun flush() {
        val h = heading ?: return
        val summary = buf.firstOrNull { it.trim().startsWith(">") }?.trim()?.removePrefix(">")?.trim()
        val body = buf.filterNot { it.trim().startsWith(">") || it.trim().startsWith("<!--") }.joinToString("\n").trim()
        out += ChangelogVersion(h, summary, body)
        buf.clear()
    }
    for (i in start + 1 until end) {
        val l = lines[i]
        if (l.startsWith("### ")) { flush(); heading = l.removePrefix("### ").trim() } else if (heading != null) buf += l
    }
    flush()
    return out
}

/** UpdatesScreen's Application changelog: the newest release open, older ones folded. */
@Composable
fun UpdatesScreen() {
    val c = Omanote.colors
    val assets = com.iambishistha.omanote.platform.rememberAssets()
    val versions = remember { parseChangelogVersions(assets.open("CHANGELOG.md").bufferedReader().readText()) }
    Column(Modifier.fillMaxSize().fadingVerticalScroll().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = BottomNavClearance + 32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).padding(20.dp)) {
            Text("OMANOTE UPDATES", color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("What shipped and what is coming next.", Modifier.padding(top = 12.dp), color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Black, lineHeight = 30.sp)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            versions.forEachIndexed { index, v ->
                if (index == 0) {
                    Text(v.heading, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    v.summary?.let { Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted).padding(horizontal = 16.dp, vertical = 10.dp), color = c.inkMuted, fontSize = 14.sp, lineHeight = 22.sp) }
                    MarkdownView(v.body)
                } else {
                    var open by remember { mutableStateOf(false) }
                    Column {
                        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(v.heading, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                v.summary?.let { Text(it, Modifier.padding(top = 4.dp), color = c.inkFaint, fontSize = 12.sp, lineHeight = 18.sp) }
                            }
                            Icon(Phosphor.CaretRight, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp).rotate(if (open) 90f else 0f))
                        }
                        if (open) MarkdownView(v.body, Modifier.padding(bottom = 16.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    }
                }
            }
        }
    }
}
