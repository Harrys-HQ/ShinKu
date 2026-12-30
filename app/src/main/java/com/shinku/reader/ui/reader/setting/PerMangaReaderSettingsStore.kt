package com.shinku.reader.ui.reader.setting

import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.domain.reader.PerMangaReaderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PerMangaReaderSettingsStore(
    preferenceStore: PreferenceStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val pref = preferenceStore.getString("per_manga_reader_settings_v1", "{}")

    private val _allSettings = MutableStateFlow(decodeMap(pref.get()))
    val allSettings: StateFlow<Map<Long, PerMangaReaderSettings>> = _allSettings.asStateFlow()

    @Volatile
    var activeReaderMangaId: Long? = null

    fun get(mangaId: Long): PerMangaReaderSettings {
        return _allSettings.value[mangaId] ?: PerMangaReaderSettings()
    }

    fun update(mangaId: Long, transform: (PerMangaReaderSettings) -> PerMangaReaderSettings) {
        val current = _allSettings.value.toMutableMap()
        val updated = transform(current[mangaId] ?: PerMangaReaderSettings())
        if (updated.isEmpty()) {
            current.remove(mangaId)
        } else {
            current[mangaId] = updated
        }
        _allSettings.value = current
        pref.set(encodeMap(current))
    }

    fun reset(mangaId: Long) {
        val current = _allSettings.value.toMutableMap()
        if (current.remove(mangaId) != null) {
            _allSettings.value = current
            pref.set(encodeMap(current))
        }
    }

    private fun decodeMap(raw: String): Map<Long, PerMangaReaderSettings> {
        if (raw.isBlank() || raw == "{}") return emptyMap()
        return runCatching {
            val stringMap = json.decodeFromString<Map<String, PerMangaReaderSettings>>(raw)
            stringMap.entries.mapNotNull { (key, value) ->
                key.toLongOrNull()?.let { it to value }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun encodeMap(map: Map<Long, PerMangaReaderSettings>): String {
        val stringMap = map.entries.associate { (k, v) -> k.toString() to v }
        return json.encodeToString(stringMap)
    }
}
