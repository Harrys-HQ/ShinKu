package com.shinku.reader.ui.reader.setting

import cafe.adriel.voyager.core.model.ScreenModel
import com.shinku.reader.presentation.util.ioCoroutineScope
import com.shinku.reader.ui.reader.ReaderViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class ReaderSettingsScreenModel(
    readerState: StateFlow<ReaderViewModel.State>,
    val onChangeReadingMode: (ReadingMode) -> Unit,
    val onChangeOrientation: (ReaderOrientation) -> Unit,
    val preferences: ReaderPreferences = Injekt.get(),
    val shinkuPreferences: com.shinku.reader.exh.source.ShinKuPreferences = Injekt.get(),
    val perMangaSettingsStore: PerMangaReaderSettingsStore = Injekt.get(),
) : ScreenModel {

    val viewerFlow = readerState
        .map { it.viewer }
        .distinctUntilChanged()
        .stateIn(ioCoroutineScope, SharingStarted.Lazily, null)

    val mangaFlow = readerState
        .map { it.manga }
        .distinctUntilChanged()
        .stateIn(ioCoroutineScope, SharingStarted.Lazily, null)

    val perMangaSettingsFlow = readerState
        .map { it.perMangaSettings }
        .distinctUntilChanged()
        .stateIn(ioCoroutineScope, SharingStarted.Lazily, com.shinku.reader.domain.reader.PerMangaReaderSettings())

    fun setPerMangaCropBorders(override: com.shinku.reader.domain.reader.TriStateOverride) {
        val mangaId = mangaFlow.value?.id ?: return
        perMangaSettingsStore.update(mangaId) { it.copy(cropBorders = override) }
    }

    fun setPerMangaBlueLightFilter(override: com.shinku.reader.domain.reader.TriStateOverride) {
        val mangaId = mangaFlow.value?.id ?: return
        perMangaSettingsStore.update(mangaId) { it.copy(blueLightFilter = override) }
    }

    fun setPerMangaUpscaling(override: com.shinku.reader.domain.reader.UpscalingLevel?) {
        val mangaId = mangaFlow.value?.id ?: return
        perMangaSettingsStore.update(mangaId) { it.copy(upscalingOverride = override) }
    }

    fun resetPerMangaSettings() {
        val mangaId = mangaFlow.value?.id ?: return
        perMangaSettingsStore.reset(mangaId)
    }
}
