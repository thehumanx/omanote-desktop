package com.iambishistha.omanote.data.repo

import com.iambishistha.omanote.data.db.HashtagEntity
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.SearchEntity
import com.iambishistha.omanote.domain.parseHashtags

/** What an artifact contributes to the hashtag index and full-text search. */
internal data class IndexDoc(val type: String, val id: String, val title: String, val body: String, val hashtagSource: String?)

/** Rebuilds one artifact's hashtag and search rows. A deleted artifact (live = false) keeps none. */
internal suspend fun reindex(db: OmanoteDb, doc: IndexDoc, live: Boolean) {
    val index = db.index()
    index.deleteHashtags(doc.type, doc.id)
    index.deleteSearch(doc.type, doc.id)
    if (!live) return
    doc.hashtagSource?.let { source ->
        index.insertHashtags(parseHashtags(source).map { HashtagEntity(it, it, doc.type, doc.id) })
    }
    index.insertSearch(SearchEntity(doc.type, doc.id, doc.title, doc.body))
}
