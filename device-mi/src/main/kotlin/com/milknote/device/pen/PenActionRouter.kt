package com.milknote.device.pen

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val Context.penMappingStore by preferencesDataStore(name = "pen_mapping")

/** 映射表持久化编解码(`T=A,T=A,...`;损坏输入返回 null 走默认) */
object PenMappingCodec {
    fun serialize(m: Map<PenTrigger, PenAction>): String =
        m.entries.joinToString(",") { "${it.key.name}=${it.value.name}" }

    fun parse(raw: String): Map<PenTrigger, PenAction>? = runCatching {
        raw.split(",").associate { pair ->
            val (t, a) = pair.split("=")
            PenTrigger.valueOf(t) to PenAction.valueOf(a)
        }
    }.getOrNull()
}

/**
 * 按键映射路由(PEN-ADAPTATION §4.4):
 * - `Map<PenTrigger, PenAction>` 持久化到 DataStore,device-mi 只读写、不解释语义
 * - 设置页「笔与手势」可改绑;「恢复默认」重置
 */
class PenActionRouter(
    private val store: DataStore<Preferences>,
    private val scope: CoroutineScope,
) {
    constructor(context: Context, scope: CoroutineScope) : this(context.penMappingStore, scope)

    private val _mapping = MutableStateFlow(DEFAULT_MAPPING)
    val mapping: StateFlow<Map<PenTrigger, PenAction>> = _mapping

    init {
        scope.launch {
            store.data.collect { prefs ->
                _mapping.value = prefs[MAPPING_KEY]?.let(PenMappingCodec::parse) ?: DEFAULT_MAPPING
            }
        }
    }

    fun actionOf(trigger: PenTrigger): PenAction = _mapping.value[trigger] ?: PenAction.NONE

    fun rebind(trigger: PenTrigger, action: PenAction) {
        updateMapping { it + (trigger to action) }
    }

    fun resetDefault() {
        updateMapping { DEFAULT_MAPPING }
    }

    private fun updateMapping(transform: (Map<PenTrigger, PenAction>) -> Map<PenTrigger, PenAction>) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                store.edit { prefs ->
                    val previous = prefs[MAPPING_KEY]?.let(PenMappingCodec::parse) ?: DEFAULT_MAPPING
                    prefs[MAPPING_KEY] = PenMappingCodec.serialize(transform(previous))
                }
            } catch (error: IOException) {
                android.util.Log.w("PenActionRouter", "Unable to save stylus mapping", error)
            }
        }
    }

    companion object {
        private val MAPPING_KEY = stringPreferencesKey("mapping_v1")
    }
}
