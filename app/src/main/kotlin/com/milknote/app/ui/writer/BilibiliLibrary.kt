package com.milknote.app.ui.writer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class BilibiliLibraryPage(val label: String) {
    LOCAL_FAVORITES("应用内收藏"),
    HISTORY("观看历史"),
    ACCOUNT_FAVORITES("B 站收藏"),
}

internal fun BilibiliVideoRef.isSameVideo(other: BilibiliVideoRef): Boolean =
    if (bvid != null && other.bvid != null) bvid == other.bvid else aid != null && aid == other.aid

internal data class BilibiliSavedVideo(
    val ref: BilibiliVideoRef,
    val title: String,
    val author: String = "",
    val coverUrl: String = "",
    val durationText: String = "",
    val partLabel: String = "",
    val positionSec: Int = 0,
    val finished: Boolean = false,
) {
    val playbackRef: BilibiliVideoRef
        get() = ref.copy(startSec = positionSec.takeIf { it > 0 && !finished })

    fun withPreviousMetadata(previous: BilibiliSavedVideo): BilibiliSavedVideo = copy(
        ref = ref.copy(bvid = ref.bvid ?: previous.ref.bvid, aid = ref.aid ?: previous.ref.aid),
        title = title.takeUnless { it.isBlank() || it == ref.displayId } ?: previous.title,
        author = author.ifBlank { previous.author },
        coverUrl = coverUrl.ifBlank { previous.coverUrl },
        durationText = durationText.ifBlank { previous.durationText.takeIf { ref.page == previous.ref.page }.orEmpty() },
        partLabel = partLabel.ifBlank { previous.partLabel.takeIf { ref.page == previous.ref.page }.orEmpty() },
    )

    fun asCard() = BilibiliVideoCard(
        bvid = ref.bvid.orEmpty(),
        aid = ref.aid.orEmpty(),
        title = title,
        author = author,
        coverUrl = coverUrl,
        durationText = durationText,
    )
}

internal data class BilibiliLibrary(
    val favorites: List<BilibiliSavedVideo> = emptyList(),
    val history: List<BilibiliSavedVideo> = emptyList(),
)

private val Context.bilibiliLibraryDataStore by preferencesDataStore(name = "bilibili_library")

internal class BilibiliLibraryStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.bilibiliLibraryDataStore)

    val library = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { BilibiliLibrary(favorites = decode(it[FAVORITES]), history = decode(it[HISTORY])) }

    suspend fun setFavorite(video: BilibiliSavedVideo, saved: Boolean) {
        store.edit { prefs ->
            val previous = decode(prefs[FAVORITES])
            val edited = if (saved) previous.withVideo(video) else previous.withoutVideo(video.ref)
            prefs[FAVORITES] = encode(edited)
        }
    }

    suspend fun recordPlayback(video: BilibiliSavedVideo) {
        store.edit { prefs ->
            val history = decode(prefs[HISTORY]).withVideo(video).take(MAX_HISTORY)
            prefs[HISTORY] = encode(history)

            val favorites = decode(prefs[FAVORITES])
            val updated = favorites.map { favorite ->
                if (favorite.ref.isSameVideo(video.ref)) {
                    video.copy(
                        ref = video.ref.copy(page = favorite.ref.page),
                        durationText = video.durationText.takeIf { video.ref.page == favorite.ref.page }.orEmpty(),
                        partLabel = video.partLabel.takeIf { video.ref.page == favorite.ref.page }.orEmpty(),
                        positionSec = 0,
                        finished = false,
                    ).withPreviousMetadata(favorite)
                } else {
                    favorite
                }
            }
            if (favorites != updated) prefs[FAVORITES] = encode(updated)
        }
    }

    suspend fun removeHistory(ref: BilibiliVideoRef) {
        store.edit { it[HISTORY] = encode(decode(it[HISTORY]).withoutVideo(ref)) }
    }

    private fun List<BilibiliSavedVideo>.withVideo(video: BilibiliSavedVideo): List<BilibiliSavedVideo> {
        val previous = firstOrNull { it.ref.isSameVideo(video.ref) }
        return listOf(previous?.let(video::withPreviousMetadata) ?: video) + withoutVideo(video.ref)
    }

    private fun List<BilibiliSavedVideo>.withoutVideo(ref: BilibiliVideoRef): List<BilibiliSavedVideo> =
        filterNot { it.ref.isSameVideo(ref) }

    private fun encode(items: List<BilibiliSavedVideo>): String = JSONArray().apply {
        items.forEach { video ->
            put(JSONObject().apply {
                put("bvid", video.ref.bvid)
                put("aid", video.ref.aid)
                put("page", video.ref.page)
                put("title", video.title)
                put("author", video.author)
                put("coverUrl", video.coverUrl)
                put("durationText", video.durationText)
                put("partLabel", video.partLabel)
                put("positionSec", video.positionSec)
                put("finished", video.finished)
            })
        }
    }.toString()

    private fun decode(value: String?): List<BilibiliSavedVideo> {
        if (value == null) return emptyList()
        val array = try {
            JSONArray(value)
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val ref = BilibiliVideoRef(
                bvid = item.optString("bvid").takeIf(String::isNotBlank),
                aid = item.optString("aid").takeIf(String::isNotBlank),
                page = item.optInt("page", 1).coerceAtLeast(1),
            )
            if (BilibiliUrlParser.desktopVideoUrl(ref) == null) return@mapNotNull null
            BilibiliSavedVideo(
                ref = ref,
                title = item.optString("title", ref.displayId),
                author = item.optString("author"),
                coverUrl = item.optString("coverUrl"),
                durationText = item.optString("durationText"),
                partLabel = item.optString("partLabel"),
                positionSec = item.optInt("positionSec").coerceAtLeast(0),
                finished = item.optBoolean("finished"),
            )
        }
    }

    private companion object {
        val FAVORITES = stringPreferencesKey("favorites")
        val HISTORY = stringPreferencesKey("history")
        const val MAX_HISTORY = 200
    }
}
