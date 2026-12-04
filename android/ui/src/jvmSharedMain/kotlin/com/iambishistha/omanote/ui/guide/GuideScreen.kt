package com.iambishistha.omanote.ui.guide

import com.iambishistha.omanote.ui.components.fadingVerticalScroll

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [platform]: "phone" or "desktop" for a topic only one app shows; null for both. */
@Serializable data class GuideTopic(val slug: String, val title: String, val description: String, val hasBody: Boolean, val platform: String? = null)
@Serializable data class GuideCategory(val id: String, val title: String, val topics: List<GuideTopic>)
@Serializable data class GuideManifest(val lastUpdated: String, val categories: List<GuideCategory>)

/** The apps' guide (assets/guide), also what the website shows. Topics for the other app are left out. */
fun loadGuide(assets: com.iambishistha.omanote.platform.AssetSource): GuideManifest = loadGuide(currentGuidePlatform, assets)

fun loadGuide(platform: GuidePlatform, assets: com.iambishistha.omanote.platform.AssetSource): GuideManifest {
    val all = Json { ignoreUnknownKeys = true }.decodeFromString(GuideManifest.serializer(), assets.open("guide/manifest.json").bufferedReader().readText())
    return all.copy(categories = all.categories.map { c -> c.copy(topics = c.topics.filter { it.platform == null || it.platform == platform.marker }) }.filter { it.topics.isNotEmpty() })
}

val currentGuidePlatform: GuidePlatform get() = if (com.iambishistha.omanote.platform.isDesktop) GuidePlatform.Desktop else GuidePlatform.Phone

/**
 * GuideScreen on a phone: the topic list, or one topic's page, which ends with the pages before and
 * after it ([onTurnPage]: the shell swaps the page in place, so Back still returns to the list).
 */
@Composable
fun GuideScreen(topic: String?, onOpenTopic: (String) -> Unit, onTurnPage: (String) -> Unit = onOpenTopic) {
    val c = Omanote.colors
    val assets = com.iambishistha.omanote.platform.rememberAssets()
    val guide = remember { loadGuide(assets) }
    Column(Modifier.fillMaxSize().fadingVerticalScroll().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = BottomNavClearance + 32.dp)) {
        val found = topic?.let { slug -> guide.categories.flatMap { it.topics }.firstOrNull { it.slug == slug && it.hasBody } }
        if (found != null) {
            val body = remember(found.slug) { guideFor(assets.open("guide/${found.slug}.md").bufferedReader().readText(), currentGuidePlatform) }
            MarkdownView(body)
            val pages = guide.categories.flatMap { it.topics }.filter { it.hasBody }
            val at = pages.indexOfFirst { it.slug == found.slug }
            PageTurns(pages.getOrNull(at - 1), pages.getOrNull(at + 1), onTurnPage)
            Text("Last updated ${guide.lastUpdated}", Modifier.padding(top = 32.dp), color = c.inkFaint, fontSize = 12.sp)
        } else {
            Text("Guide", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                for (category in guide.categories) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(category.title.uppercase(), color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(c.line))
                        for (t in category.topics) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (t.hasBody) Modifier.clickable { onOpenTopic(t.slug) } else Modifier)
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(t.title, color = if (t.hasBody) c.ink else c.inkFaint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(t.description, color = c.inkFaint, fontSize = 13.sp, lineHeight = 20.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The previous and next pages, side by side under a page: each says which way and the page's name. */
@Composable
private fun PageTurns(previous: GuideTopic?, next: GuideTopic?, onTurn: (String) -> Unit) {
    if (previous == null && next == null) return
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((t, label) in listOf(previous to "Previous", next to "Next")) {
            if (t == null) {
                Box(Modifier.weight(1f))
                continue
            }
            val end = label == "Next"
            PageTurn(t, label, end, Modifier.weight(1f), onTurn)
        }
    }
}

@Composable
private fun PageTurn(t: GuideTopic, label: String, end: Boolean, modifier: Modifier, onTurn: (String) -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(
        modifier
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { onTurn(t.slug) }
            .semantics(mergeDescendants = true) { contentDescription = "$label: ${t.title}" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = if (end) androidx.compose.ui.Alignment.End else androidx.compose.ui.Alignment.Start,
    ) {
        Text(if (end) "$label →" else "← $label", color = c.inkFaint, fontSize = 12.sp)
        Text(t.title, Modifier.padding(top = 2.dp), color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start)
    }
}
