package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.EmojiIndex
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The emoji keyword table, read once from assets on first use (as the web loads emojilib lazily). */
internal object EmojiIndexCache {
    @Volatile private var index: EmojiIndex? = null
    fun get(assets: com.iambishistha.omanote.platform.AssetSource): EmojiIndex = index ?: synchronized(this) {
        index ?: run {
            val start = android.os.SystemClock.elapsedRealtime()
            EmojiIndex.parse(assets.open("emoji/emoji-en-US.json").bufferedReader().readText()).also {
                index = it
                android.util.Log.d("omanote", "emoji table read in ${android.os.SystemClock.elapsedRealtime() - start} ms")
            }
        }
    }
}

