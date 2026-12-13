package com.shinku.reader.ui.browse.source.globalsearch

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.shinku.reader.core.common.preference.CheckboxState
import com.shinku.reader.core.common.preference.toggle
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.manga.interactor.GetManga
import com.shinku.reader.domain.manga.interactor.NetworkToLocalManga
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.model.toDomainManga
import com.shinku.reader.domain.source.interactor.GeminiVibeSearch
import com.shinku.reader.domain.source.service.SourceManager
import com.shinku.reader.domain.source.service.SourcePreferences
import com.shinku.reader.exh.source.ShinKuPreferences
import com.shinku.reader.extension.ExtensionManager
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.util.ioCoroutineScope
import com.shinku.reader.ui.browse.BrowseSelectionState
import com.shinku.reader.util.system.toast
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.local.isLocal
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.InputStream

abstract class SearchScreenModel(
    initialState: State = State(),
    sourcePreferences: SourcePreferences = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val extensionManager: ExtensionManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
    private val getManga: GetManga = Injekt.get(),
    private val preferences: SourcePreferences = Injekt.get(),
    private val shinkuPreferences: ShinKuPreferences = Injekt.get(),
    private val geminiVibeSearch: GeminiVibeSearch = Injekt.get(),
    private val context: Context = Injekt.get(),
) : StateScreenModel<SearchScreenModel.State>(initialState) {

    private val coroutineDispatcher = Dispatchers.IO.limitedParallelism(5)
    private var searchJob: Job? = null

    private val enabledLanguages = sourcePreferences.enabledLanguages().get()
    private val disabledSources = sourcePreferences.disabledSources().get()
    protected val pinnedSources = sourcePreferences.pinnedSources().get()

    private var lastQuery: String? = null
    private var lastSourceFilter: SourceFilter? = null

    protected var extensionFilter: String? = null

    open val useVibeSearch: Boolean = true

    open val sortComparator = { map: Map<CatalogueSource, SearchItemResult> ->
        compareBy<CatalogueSource>(
            { (map[it] as? SearchItemResult.Success)?.isEmpty ?: true },
            { "${it.id}" !in pinnedSources },
            { "${it.name.lowercase()} (${it.lang})" },
            { it.id },
        )
    }

    init {
        screenModelScope.launch {
            preferences.globalSearchFilterState().changes().collectLatest { state ->
                mutableState.update { it.copy(onlyShowHasResults = state) }
            }
        }
    }

    @Composable
    fun getManga(initialManga: Manga): androidx.compose.runtime.State<Manga> {
        return produceState(initialValue = initialManga) {
            getManga.subscribe(initialManga.url, initialManga.source)
                .filterNotNull()
                .collectLatest { manga ->
                    value = manga
                }
        }
    }

    open fun getEnabledSources(): List<CatalogueSource> {
        return sourceManager.getVisibleCatalogueSources()
            .filter { (it.lang in enabledLanguages || it.isLocal()) && "${it.id}" !in disabledSources }
            .sortedWith(
                compareBy(
                    { "${it.id}" !in pinnedSources },
                    { "${it.name.lowercase()} (${it.lang})" },
                ),
            )
    }

    private suspend fun getSelectedSources(): List<CatalogueSource> {
        val enabledSources = getEnabledSources()

        val filter = extensionFilter
        if (filter.isNullOrEmpty()) {
            return enabledSources
        }

        // SY -->
        val filteredSourceIds = extensionManager.installedExtensionsFlow.first()
            .filter { it.pkgName == filter }
            .flatMap { it.sources }
            .filterIsInstance<CatalogueSource>()
            .map { it.id }
        return enabledSources.filter { it.id in filteredSourceIds }
        // SY <--
    }

    fun updateSearchQuery(query: String?) {
        mutableState.update { it.copy(searchQuery = query) }
    }

    fun setSourceFilter(filter: SourceFilter) {
        mutableState.update { it.copy(sourceFilter = filter) }
        search()
    }

    fun toggleFilterResults() {
        preferences.globalSearchFilterState().toggle()
    }

    fun searchImage(uri: Uri, context: android.content.Context) {
        searchJob?.cancel()

        searchJob = ioCoroutineScope.launch {
            val sources = getSelectedSources()
            val requestContext = currentCoroutineContext()
            mutableState.update {
                requestContext.ensureActive()
                it.copy(noSourcesSelected = sources.isEmpty())
            }
            updateItems(
                sources
                    .associateWith { SearchItemResult.Loading }
                    .toPersistentMap(),
            )
            val apiKey = shinkuPreferences.geminiApiKey().get()
            val model = shinkuPreferences.geminiModel().get()

            if (apiKey.isBlank()) {
                withContext(Dispatchers.Main) {
                    context.toast(MR.strings.gemini_api_key_not_set)
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                context.toast(MR.strings.vibe_search_loading)
            }

            try {
                val base64Image = uri.toBase64(context)
                if (base64Image == null) {
                    updateItems(persistentMapOf())
                    return@launch
                }

                val identifiedTitles = geminiVibeSearch.searchByImage(base64Image, apiKey, model)
                if (identifiedTitles.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        context.toast(MR.strings.no_results_found)
                    }
                    updateItems(persistentMapOf())
                    return@launch
                }

                performSearch(identifiedTitles, sources)
            } catch (e: Exception) {
                logcat(logcat.LogPriority.ERROR, e)
                updateItems(persistentMapOf())
            }
        }
    }

    private fun Uri.toBase64(context: android.content.Context): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(this)
            val bytes = inputStream?.readBytes()
            inputStream?.close()
            if (bytes != null) {
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun performSearch(finalQueries: List<String>, sources: List<CatalogueSource>) {
        coroutineScope {
            sources.map { source ->
                async {
                    try {
                        val allResults = mutableListOf<Manga>()
                        for ((index, q) in finalQueries.withIndex()) {
                            ensureActive()
                            if (index > 0) {
                                kotlinx.coroutines.delay(800)
                            }
                            val page = withContext(coroutineDispatcher) {
                                try {
                                    source.getSearchManga(1, q, source.getFilterList())
                                } catch (e: Exception) {
                                    val is429 = (e is eu.kanade.tachiyomi.network.HttpException && e.code == 429) ||
                                        e.message?.contains("429") == true
                                    if (is429) {
                                        kotlinx.coroutines.delay(1800)
                                        source.getSearchManga(1, q, source.getFilterList())
                                    } else {
                                        throw e
                                    }
                                }
                            }
                            val titles = page.mangas
                                .map { it.toDomainManga(source.id) }
                                .distinctBy { it.url }
                                .let { networkToLocalManga(it) }
                            allResults.addAll(titles)
                        }

                        if (isActive) {
                            updateItem(source, SearchItemResult.Success(allResults.distinctBy { it.url }))
                        }
                    } catch (e: Throwable) {
                        if (isActive) {
                            updateItem(source, SearchItemResult.Error(e))
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun search() {
        val query = state.value.searchQuery
        val sourceFilter = state.value.sourceFilter

        if (query.isNullOrBlank()) return

        val sameQuery = this.lastQuery == query
        if (sameQuery && this.lastSourceFilter == sourceFilter) return

        this.lastQuery = query
        this.lastSourceFilter = sourceFilter

        searchJob?.cancel()

        searchJob = ioCoroutineScope.launch {
            val sources = getSelectedSources()
            val requestContext = currentCoroutineContext()
            mutableState.update {
                requestContext.ensureActive()
                it.copy(noSourcesSelected = sources.isEmpty())
            }

            // Reuse previous results if possible
            if (sameQuery) {
                val existingResults = state.value.items
                updateItems(
                    sources
                        .associateWith { existingResults[it] ?: SearchItemResult.Loading }
                        .toPersistentMap(),
                )
            } else {
                updateItems(
                    sources
                        .associateWith { SearchItemResult.Loading }
                        .toPersistentMap(),
                )
            }
            val apiKey = shinkuPreferences.geminiApiKey().get()
            val model = shinkuPreferences.geminiModel().get()

            val isVibeEnabled = useVibeSearch && shinkuPreferences.isAiConfigured()

            val finalQueries = if (isVibeEnabled) {
                withContext(Dispatchers.Main) {
                    context.toast(MR.strings.vibe_search_loading)
                }
                val vibeTitles = geminiVibeSearch.getMangaTitles(query, apiKey, model)
                if (vibeTitles.isNotEmpty()) vibeTitles else listOf(query)
            } else {
                listOf(query)
            }

            performSearch(finalQueries, sources)
        }
    }

    private fun updateItems(items: PersistentMap<CatalogueSource, SearchItemResult>) {
        mutableState.update {
            it.copy(
                items = items.sorted(),
            )
        }
    }

    private fun updateItem(source: CatalogueSource, result: SearchItemResult) {
        mutableState.update { currentState ->
            val newItems = currentState.items.mutate {
                it[source] = result
            }
            currentState.copy(
                items = newItems.sorted(),
            )
        }
    }

    private fun PersistentMap<CatalogueSource, SearchItemResult>.sorted(): PersistentMap<CatalogueSource, SearchItemResult> {
        return toList()
            .sortedWith(compareBy(sortComparator(this)) { it.first })
            .toMap()
            .toPersistentMap()
    }

    protected fun getSourceOrStub(sourceId: Long) = sourceManager.getOrStub(sourceId)

    fun setMigrateDialog(currentId: Long, target: Manga) {
        screenModelScope.launchIO {
            val current = getManga.await(currentId) ?: return@launchIO
            mutableState.update { it.copy(dialog = Dialog.Migrate(target, current)) }
        }
    }

    fun clearDialog() {
        mutableState.update { it.copy(dialog = null) }
    }

    @Immutable
    data class State(
        val from: Manga? = null,
        val searchQuery: String? = null,
        val sourceFilter: SourceFilter = SourceFilter.PinnedOnly,
        val onlyShowHasResults: Boolean = false,
        val noSourcesSelected: Boolean = false,
        val items: PersistentMap<CatalogueSource, SearchItemResult> = persistentMapOf(),
        val dialog: Dialog? = null,
        val selection: BrowseSelectionState = BrowseSelectionState(),
    ) {
        val progress: Int = items.count { it.value !is SearchItemResult.Loading }
        val total: Int = items.size
        val filteredItems = items.filter { (_, result) -> result.isVisible(onlyShowHasResults) }
            .toImmutableMap()
    }

    sealed interface Dialog {
        data class Migrate(val target: Manga, val current: Manga) : Dialog
        data class BulkChangeMangaCategory(
            val mangas: List<Manga>,
            val initialSelection: ImmutableList<CheckboxState.State<Category>>,
        ) : Dialog
    }
}

enum class SourceFilter {
    All,
    PinnedOnly,
}

sealed interface SearchItemResult {
    data object Loading : SearchItemResult

    data class Error(
        val throwable: Throwable,
    ) : SearchItemResult

    data class Success(
        val result: List<Manga>,
    ) : SearchItemResult {
        val isEmpty: Boolean
            get() = result.isEmpty()
    }

    fun isVisible(onlyShowHasResults: Boolean): Boolean {
        return !onlyShowHasResults || (this is Success && !this.isEmpty)
    }
}
