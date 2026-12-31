package com.shinku.reader.ui.reader

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.ColorInt
import androidx.annotation.IntRange
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.shinku.reader.core.common.preference.toggle
import com.shinku.reader.core.common.storage.UniFileTempFileManager
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.core.common.util.lang.launchNonCancellable
import com.shinku.reader.core.common.util.lang.withIOContext
import com.shinku.reader.core.common.util.lang.withUIContext
import com.shinku.reader.core.common.util.system.ImageUtil
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.data.database.models.toDomainChapter
import com.shinku.reader.data.download.DownloadManager
import com.shinku.reader.data.download.DownloadProvider
import com.shinku.reader.data.download.model.Download
import com.shinku.reader.data.notification.WebhookEvent
import com.shinku.reader.data.notification.WebhookNotifications
import com.shinku.reader.data.saver.Image
import com.shinku.reader.data.saver.ImageSaver
import com.shinku.reader.data.saver.Location
import com.shinku.reader.data.sync.SyncDataJob
import com.shinku.reader.domain.base.BasePreferences
import com.shinku.reader.domain.chapter.interactor.GetChaptersByMangaId
import com.shinku.reader.domain.chapter.interactor.GetMergedChaptersByMangaId
import com.shinku.reader.domain.chapter.interactor.SetReadStatus
import com.shinku.reader.domain.chapter.interactor.UpdateChapter
import com.shinku.reader.domain.chapter.model.Chapter
import com.shinku.reader.domain.chapter.model.ChapterUpdate
import com.shinku.reader.domain.chapter.model.toDbChapter
import com.shinku.reader.domain.chapter.service.getChapterSort
import com.shinku.reader.domain.download.service.DownloadPreferences
import com.shinku.reader.domain.history.interactor.GetNextChapters
import com.shinku.reader.domain.history.interactor.UpsertHistory
import com.shinku.reader.domain.history.model.HistoryUpdate
import com.shinku.reader.domain.library.service.LibraryPreferences
import com.shinku.reader.domain.manga.interactor.GetFlatMetadataById
import com.shinku.reader.domain.manga.interactor.GetManga
import com.shinku.reader.domain.manga.interactor.GetMergedMangaById
import com.shinku.reader.domain.manga.interactor.GetMergedReferencesById
import com.shinku.reader.domain.manga.interactor.SetMangaViewerFlags
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.model.readerOrientation
import com.shinku.reader.domain.manga.model.readingMode
import com.shinku.reader.domain.manga.model.toSManga
import com.shinku.reader.domain.source.interactor.GeminiVibeSearch
import com.shinku.reader.domain.source.interactor.GetIncognitoState
import com.shinku.reader.domain.source.interactor.RemoteAiContext
import com.shinku.reader.domain.source.interactor.RemoteAiPrompt
import com.shinku.reader.domain.source.interactor.TranslationGlossary
import com.shinku.reader.domain.source.interactor.translateLocally
import com.shinku.reader.domain.source.interactor.translationCacheKey
import com.shinku.reader.domain.source.service.SourceManager
import com.shinku.reader.domain.sync.SyncPreferences
import com.shinku.reader.domain.track.interactor.SyncTrack
import com.shinku.reader.domain.track.service.TrackPreferences
import com.shinku.reader.domain.ui.UiPreferences
import com.shinku.reader.exh.metadata.metadata.RaisedSearchMetadata
import com.shinku.reader.exh.source.MERGED_SOURCE_ID
import com.shinku.reader.exh.source.getMainSource
import com.shinku.reader.exh.source.isEhBasedManga
import com.shinku.reader.exh.util.defaultReaderType
import com.shinku.reader.exh.util.mangaType
import com.shinku.reader.i18n.MR
import com.shinku.reader.i18n.sy.SYMR
import com.shinku.reader.ui.reader.chapter.ReaderChapterItem
import com.shinku.reader.ui.reader.loader.ChapterLoader
import com.shinku.reader.ui.reader.loader.DownloadPageLoader
import com.shinku.reader.ui.reader.loader.HttpPageLoader
import com.shinku.reader.ui.reader.model.InsertPage
import com.shinku.reader.ui.reader.model.ReaderChapter
import com.shinku.reader.ui.reader.model.ReaderPage
import com.shinku.reader.ui.reader.model.TranslatedBlock
import com.shinku.reader.ui.reader.model.TranslationCache
import com.shinku.reader.ui.reader.model.ViewerChapters
import com.shinku.reader.ui.reader.setting.ReaderOrientation
import com.shinku.reader.ui.reader.setting.ReaderPreferences
import com.shinku.reader.ui.reader.setting.ReadingMode
import com.shinku.reader.ui.reader.viewer.Viewer
import com.shinku.reader.ui.reader.viewer.pager.PagerViewer
import com.shinku.reader.ui.reader.viewer.pager.R2LPagerViewer
import com.shinku.reader.util.chapter.filterDownloaded
import com.shinku.reader.util.chapter.removeDuplicates
import com.shinku.reader.util.editCover
import com.shinku.reader.util.lang.byteSize
import com.shinku.reader.util.lang.takeBytes
import com.shinku.reader.util.storage.DiskUtil
import com.shinku.reader.util.storage.DiskUtil.MAX_FILE_NAME_BYTES
import com.shinku.reader.util.storage.cacheImageDir
import com.shinku.reader.util.system.activeNetworkState
import com.shinku.reader.util.system.getBitmapOrNull
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.source.local.isLocal
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.source.online.MetadataSource
import eu.kanade.tachiyomi.source.online.all.MergedSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import logcat.LogPriority
import tachiyomi.decoder.ImageDecoder
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.Date

/**
 * Presenter used by the activity to perform background operations.
 */
class ReaderViewModel(
    private val app: Application,
    savedState: SavedStateHandle,
    private val sourceManager: SourceManager,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val tempFileManager: UniFileTempFileManager,
    private val imageSaver: ImageSaver,
    val readerPreferences: ReaderPreferences,
    private val basePreferences: BasePreferences,
    private val downloadPreferences: DownloadPreferences,
    private val trackPreferences: TrackPreferences,
    private val syncTrack: SyncTrack,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getNextChapters: GetNextChapters,
    private val upsertHistory: UpsertHistory,
    private val updateChapter: UpdateChapter,
    private val setMangaViewerFlags: SetMangaViewerFlags,
    private val getIncognitoState: GetIncognitoState,
    private val libraryPreferences: LibraryPreferences,
    // SY -->
    private val syncPreferences: SyncPreferences,
    private val uiPreferences: UiPreferences,
    private val getFlatMetadataById: GetFlatMetadataById,
    private val getMergedMangaById: GetMergedMangaById,
    private val getMergedReferencesById: GetMergedReferencesById,
    private val getMergedChaptersByMangaId: GetMergedChaptersByMangaId,
    private val setReadStatus: SetReadStatus,
    private val geminiVibeSearch: com.shinku.reader.domain.source.interactor.GeminiVibeSearch,
    private val textRecognitionInteractor: com.shinku.reader.domain.source.interactor.TextRecognitionInteractor,
    private val panelDetectionInteractor: com.shinku.reader.domain.source.interactor.PanelDetectionInteractor,
    private val shinkuPreferences: com.shinku.reader.exh.source.ShinKuPreferences,
    private val atmosphericAudioManager: com.shinku.reader.ui.reader.audio.AtmosphericAudioManager = Injekt.get(),
    private val mlKitTranslationInteractor: com.shinku.reader.domain.source.interactor.MlKitTranslationInteractor = Injekt.get(),
    private val aiEngineRegistry: com.shinku.reader.domain.ai.AiEngineRegistry = Injekt.get(),
    private val chapterCache: com.shinku.reader.data.cache.ChapterCache = Injekt.get(),
    private val perMangaSettingsStore: com.shinku.reader.ui.reader.setting.PerMangaReaderSettingsStore = Injekt.get(),
    // SY <--
) : ViewModel() {

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    private val eventChannel = Channel<Event>()
    val eventFlow = eventChannel.receiveAsFlow()

    /**
     * The manga loaded in the reader. It can be null when instantiated for a short time.
     */
    val manga: Manga?
        get() = state.value.manga

    private val readerPosition = ReaderPosition(savedState)
    private val chapterId get() = readerPosition.chapterId
    private val progressWriter = ReaderProgressWriter(viewModelScope)

    /**
     * The chapter loader for the loaded manga. It'll be null until [manga] is set.
     */
    private var loader: ChapterLoader? = null

    /**
     * The time the chapter was started reading
     */
    private var chapterReadStartTime: kotlin.time.TimeMark? = null

    private var lastPageChangeTime: Long = System.currentTimeMillis()
    private val pageTurnTimes = mutableListOf<Long>()

    private var sampledMangaId: Long? = null
    private val pageAspectRatios = mutableListOf<Float>()

    private var chapterToDownload: Download? = null

    private val unfilteredChapterList by lazy {
        val manga = manga!!
        runBlocking {
            if (manga.source == MERGED_SOURCE_ID) {
                getMergedChaptersByMangaId.await(manga.id, applyScanlatorFilter = false)
            } else {
                getChaptersByMangaId.await(manga.id, applyScanlatorFilter = false)
            }
        }
    }

    /**
     * Chapter list for the active manga. It's retrieved lazily and should be accessed for the first
     * time in a background thread to avoid blocking the UI.
     */
    private val chapterList by lazy {
        val manga = manga!!
        // SY -->
        val (chapters, mangaMap) = runBlocking {
            if (manga.source == MERGED_SOURCE_ID) {
                getMergedChaptersByMangaId.await(manga.id, applyScanlatorFilter = true) to
                    getMergedMangaById.await(manga.id)
                        .associateBy { it.id }
            } else {
                getChaptersByMangaId.await(manga.id, applyScanlatorFilter = true) to null
            }
        }
        fun isChapterDownloaded(chapter: Chapter): Boolean {
            val chapterManga = mangaMap?.get(chapter.mangaId) ?: manga
            return downloadManager.isChapterDownloaded(
                chapterName = chapter.name,
                chapterScanlator = chapter.scanlator,
                chapterUrl = chapter.url,
                mangaTitle = chapterManga.ogTitle,
                sourceId = chapterManga.source,
            )
        }
        // SY <--

        val selectedChapter = chapters.find { it.id == chapterId }
            ?: error("Requested chapter of id $chapterId not found in chapter list")

        val chaptersForReader = when {
            (readerPreferences.skipRead().get() || readerPreferences.skipFiltered().get()) -> {
                val filteredChapters = chapters.filterNot {
                    when {
                        readerPreferences.skipRead().get() && it.read -> true
                        readerPreferences.skipFiltered().get() -> {
                            (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_READ && !it.read) ||
                                (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_UNREAD && it.read) ||
                                // SY -->
                                (
                                    manga.downloadedFilterRaw == Manga.CHAPTER_SHOW_DOWNLOADED &&
                                        !isChapterDownloaded(it)
                                    ) ||
                                (
                                    manga.downloadedFilterRaw == Manga.CHAPTER_SHOW_NOT_DOWNLOADED &&
                                        isChapterDownloaded(it)
                                    ) ||
                                // SY <--
                                (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_BOOKMARKED && !it.bookmark) ||
                                (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_NOT_BOOKMARKED && it.bookmark)
                        }
                        else -> false
                    }
                }

                if (filteredChapters.any { it.id == chapterId }) {
                    filteredChapters
                } else {
                    filteredChapters + listOf(selectedChapter)
                }
            }
            else -> chapters
        }

        chaptersForReader
            .sortedWith(getChapterSort(manga, sortDescending = false))
            .run {
                if (readerPreferences.skipDupe().get()) {
                    removeDuplicates(selectedChapter)
                } else {
                    this
                }
            }
            .run {
                if (basePreferences.downloadedOnly().get()) {
                    filterDownloaded(manga, mangaMap)
                } else {
                    this
                }
            }
            .map { it.toDbChapter() }
            .map { ReaderChapter(it, mangaMap?.get(it.manga_id) ?: manga) }
    }

    private val incognitoMode: Boolean by lazy { getIncognitoState.await(manga?.source) }
    private val downloadAheadAmount = downloadPreferences.autoDownloadWhileReading().get()

    init {
        // SY -->
        state.map { it.manga }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { manga ->
                val request = ImageRequest.Builder(app)
                    .data(manga)
                    .build()
                val result = app.imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bitmap = result.image.asDrawable(app.resources).getBitmapOrNull()
                    if (bitmap != null) {
                        val paletteBitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
                            bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        } else {
                            bitmap
                        }
                        if (paletteBitmap != null) {
                            val palette = Palette.from(paletteBitmap).generate()
                            val color = palette.getVibrantColor(
                                palette.getDominantColor(0),
                            )
                            if (color != 0) {
                                mutableState.update { it.copy(coverColor = color) }
                            }
                        }
                    }
                }
            }
            .launchIn(viewModelScope)

        state.mapLatest { it.ehAutoscrollFreq }
            .distinctUntilChanged()
            .drop(1)
            .onEach { text ->
                val parsed = text.toDoubleOrNull()

                if (parsed == null || parsed <= 0 || parsed > 9999) {
                    readerPreferences.autoscrollInterval().set(-1f)
                    mutableState.update { it.copy(isAutoScrollEnabled = false) }
                } else {
                    readerPreferences.autoscrollInterval().set(parsed.toFloat())
                    mutableState.update { it.copy(isAutoScrollEnabled = true) }
                }
            }
            .launchIn(viewModelScope)

        combine(
            state.map { it.manga }.distinctUntilChanged(),
            shinkuPreferences.atmosphericAudio().changes(),
            shinkuPreferences.atmosphericAudioVolume().changes(),
            shinkuPreferences.atmosphericAudioOverride().changes(),
        ) { manga, enabled, volume, override ->
            listOf(manga, enabled, volume, override)
        }
            .distinctUntilChanged()
            .onEach {
                val manga = state.value.manga
                val enabled = shinkuPreferences.atmosphericAudio().get()
                val volume = shinkuPreferences.atmosphericAudioVolume().get()
                if (enabled && manga != null) {
                    atmosphericAudioManager.play(manga.genre ?: emptyList(), volume)
                } else {
                    atmosphericAudioManager.stop()
                }
            }
            .launchIn(viewModelScope)
        // SY <--
    }

    fun pauseAtmosphericAudio() {
        atmosphericAudioManager.pause()
    }

    fun resumeAtmosphericAudio() {
        atmosphericAudioManager.resume()
    }

    fun stopAtmosphericAudio() {
        atmosphericAudioManager.stop()
    }

    override fun onCleared() {
        perMangaSettingsStore.activeReaderMangaId = null
        atmosphericAudioManager.stop()
        val currentChapters = state.value.viewerChapters
        if (currentChapters != null) {
            currentChapters.unref()
            chapterToDownload?.let {
                downloadManager.addDownloadsToStartOfQueue(listOf(it))
            }
        }
    }

    /**
     * Called when the user pressed the back button and is going to leave the reader. Used to
     * trigger deletion of the downloaded chapters.
     */
    fun onActivityFinish() {
        deletePendingChapters()
    }

    /**
     * Whether this presenter is initialized yet.
     */
    fun needsInit(): Boolean {
        return manga == null
    }

    /**
     * Initializes this presenter with the given [mangaId] and [initialChapterId]. This method will
     * fetch the manga from the database and initialize the initial chapter.
     */
    suspend fun init(mangaId: Long, initialChapterId: Long /* SY --> */, page: Int?/* SY <-- */): Result<Boolean> {
        if (!needsInit()) return Result.success(true)
        return withIOContext {
            try {
                val manga = getManga.await(mangaId)
                if (manga != null) {
                    // SY -->
                    sourceManager.isInitialized.first { it }
                    val source = sourceManager.getOrStub(manga.source)
                    val metadataSource = source.getMainSource<MetadataSource<*, *>>()
                    val metadata = if (metadataSource != null) {
                        getFlatMetadataById.await(mangaId)?.raise(metadataSource.metaClass)
                    } else {
                        null
                    }
                    val mergedReferences = if (source is MergedSource) {
                        runBlocking {
                            getMergedReferencesById.await(manga.id)
                        }
                    } else {
                        emptyList()
                    }
                    val mergedManga = if (source is MergedSource) {
                        runBlocking {
                            getMergedMangaById.await(manga.id)
                        }.associateBy { it.id }
                    } else {
                        emptyMap()
                    }
                    val relativeTime = uiPreferences.relativeTime().get()
                    val autoScrollFreq = readerPreferences.autoscrollInterval().get()
                    perMangaSettingsStore.activeReaderMangaId = manga.id
                    val savedPerManga = perMangaSettingsStore.get(manga.id)
                    perMangaSettingsStore.allSettings
                        .onEach { all ->
                            val updated = all[manga.id] ?: com.shinku.reader.domain.reader.PerMangaReaderSettings()
                            mutableState.update { it.copy(perMangaSettings = updated) }
                        }
                        .launchIn(viewModelScope)
                    // SY <--
                    mutableState.update {
                        it.copy(
                            manga = manga,
                            brightnessOverlayValue = savedPerManga.brightnessOverlay ?: it.brightnessOverlayValue,
                            perMangaSettings = savedPerManga,
                            /* SY --> */
                            meta = metadata,
                            mergedManga = mergedManga,
                            dateRelativeTime = relativeTime,
                            ehAutoscrollFreq = if (autoScrollFreq == -1f) {
                                ""
                            } else {
                                autoScrollFreq.toString()
                            },
                            isAutoScrollEnabled = autoScrollFreq != -1f,
                            /* SY <-- */
                        )
                    }
                    val requestedPage = withUIContext {
                        readerPosition.initialPage(initialChapterId, page).also { initialPage ->
                            readerPosition.save(chapterId ?: initialChapterId, initialPage)
                        }
                    }

                    val context = app
                    // val source = sourceManager.getOrStub(manga.source)
                    val loader = ChapterLoader(
                        context = context,
                        downloadManager = downloadManager,
                        downloadProvider = downloadProvider,
                        manga = manga,
                        source = source, /* SY --> */
                        sourceManager = sourceManager,
                        readerPrefs = readerPreferences,
                        mergedReferences = mergedReferences,
                        mergedManga = mergedManga,
                        avgPageTimeProvider = { state.value.avgPageTime },
                        canLoadAhead = ::canLoadAhead, /* SY <-- */
                    )

                    loadChapter(
                        loader!!,
                        chapterList.first { chapterId == it.chapter.id },
                        /* SY --> */requestedPage, /* SY <-- */
                    )
                    Result.success(true)
                } else {
                    // Unlikely but okay
                    Result.success(false)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Result.failure(e)
            }
        }
    }

    // SY -->
    fun getChapters(): List<ReaderChapterItem> {
        val manga = manga ?: return emptyList()
        val mangaList = state.value.mergedManga?.takeIf { it.isNotEmpty() } ?: mapOf(manga.id to manga)
        val currentChapter = getCurrentChapter()

        return chapterList.map {
            ReaderChapterItem(
                chapter = it.chapter.toDomainChapter()!!,
                manga = mangaList[it.chapter.manga_id] ?: manga,
                isCurrent = it.chapter.id == currentChapter?.chapter?.id,
                dateFormat = UiPreferences.dateFormat(uiPreferences.dateFormat().get()),
            )
        }
    }
    // SY <--

    /**
     * Loads the given [chapter] with this [loader] and updates the currently active chapters.
     * Callers must handle errors.
     */
    private suspend fun loadChapter(
        loader: ChapterLoader,
        chapter: ReaderChapter,
        // SY -->
        page: Int? = null,
        // SY <--
    ): ViewerChapters {
        loader.loadChapter(chapter /* SY --> */, page/* SY <-- */)

        val chapterPos = chapterList.indexOf(chapter)
        val newChapters = ViewerChapters(
            chapter,
            chapterList.getOrNull(chapterPos - 1),
            chapterList.getOrNull(chapterPos + 1),
        )
        preloadNextChapterAfter(newChapters)

        withUIContext {
            readerPosition.save(chapter.chapter.id!!, chapter.requestedPage)
            mutableState.update {
                // Add new references first to avoid unnecessary recycling
                newChapters.ref()
                it.viewerChapters?.unref()

                chapterToDownload = cancelQueuedDownloads(newChapters.currChapter)
                it.copy(
                    viewerChapters = newChapters,
                    bookmarked = newChapters.currChapter.chapter.bookmark,
                )
            }
        }
        return newChapters
    }

    private var nextChapterPreloadJob: Job? = null

    /**
     * Preloads the next chapter of [chapters] once the current one has loaded, so it doesn't take bandwidth from the
     * pages being read. Skipped when loading ahead isn't allowed on this network.
     */
    private fun preloadNextChapterAfter(chapters: ViewerChapters) {
        val nextChapter = chapters.nextChapter ?: return
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = viewModelScope.launch(Dispatchers.IO) {
            if (!readerPreferences.backgroundNextChapterPrefetch().get() || !canLoadAhead()) return@launch
            val current = chapters.currChapter
            // Only wait for the first few pages so current-page bandwidth isn't starved
            if (current.pageLoader is HttpPageLoader) {
                current.pages.orEmpty().take(3).forEach { page ->
                    page.statusFlow.first { it == Page.State.Ready || it is Page.State.Error }
                }
            }
            preload(nextChapter)
        }
    }

    /**
     * Whether online chapters may load past the pages near the one being read.
     */
    private fun canLoadAhead(): Boolean =
        !readerPreferences.loadAheadOnlyOverWifi().get() || app.activeNetworkState().isWifi

    /**
     * Called when the user changed to the given [chapter] when changing pages from the viewer.
     * It's used only to set this chapter as active.
     */
    private fun loadNewChapter(chapter: ReaderChapter) {
        val loader = loader ?: return

        viewModelScope.launchIO {
            logcat { "Loading ${chapter.chapter.url}" }

            updateHistory()
            restartReadTimer()

            try {
                loadChapter(loader, chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    fun loadNewChapterFromDialog(chapter: Chapter) {
        viewModelScope.launchIO {
            val newChapter = chapterList.firstOrNull { it.chapter.id == chapter.id } ?: return@launchIO
            loadAdjacent(newChapter)
        }
    }

    /**
     * Called when the user is going to load the prev/next chapter through the toolbar buttons.
     */
    private suspend fun loadAdjacent(chapter: ReaderChapter) {
        val loader = loader ?: return

        logcat { "Loading adjacent ${chapter.chapter.url}" }

        mutableState.update { it.copy(isLoadingAdjacentChapter = true) }
        try {
            withIOContext {
                loadChapter(loader, chapter)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            logcat(LogPriority.ERROR, e)
        } finally {
            mutableState.update { it.copy(isLoadingAdjacentChapter = false) }
        }
    }

    /**
     * Called when the viewers decide it's a good time to preload a [chapter] and improve the UX so
     * that the user doesn't have to wait too long to continue reading.
     */
    suspend fun preload(chapter: ReaderChapter) {
        if (chapter.state is ReaderChapter.State.Loaded || chapter.state == ReaderChapter.State.Loading) {
            return
        }

        if (chapter.pageLoader?.isLocal == false) {
            val manga = /* SY --> */ state.value.mergedManga?.get(chapter.chapter.manga_id) ?: /* SY <-- */ manga ?: return
            val dbChapter = chapter.chapter
            val isDownloaded = downloadManager.isChapterDownloaded(
                dbChapter.name,
                dbChapter.scanlator,
                dbChapter.url,
                /* SY --> */ manga.ogTitle /* SY <-- */,
                manga.source,
                skipCache = true,
            )
            if (isDownloaded) {
                chapter.state = ReaderChapter.State.Wait
            }
        }

        if (chapter.state != ReaderChapter.State.Wait && chapter.state !is ReaderChapter.State.Error) {
            return
        }

        val loader = loader ?: return
        try {
            logcat { "Preloading ${chapter.chapter.url}" }
            loader.loadChapter(chapter)
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            return
        }
        eventChannel.trySend(Event.ReloadViewerChapters)
    }

    fun onViewerLoaded(viewer: Viewer?) {
        mutableState.update {
            it.copy(viewer = viewer)
        }
    }

    /**
     * Called from the viewer whenever a [page] has its dimensions loaded.
     */
    fun onPageDimensionsLoaded(page: ReaderPage, width: Int, height: Int) {
        val manga = manga ?: return
        if (readerPreferences.useAutoWebtoon().get() &&
            manga.readingMode.toInt() == ReadingMode.DEFAULT.flagValue
        ) {
            val mangaId = manga?.id
            if (mangaId != null) {
                if (sampledMangaId != mangaId) {
                    sampledMangaId = mangaId
                    pageAspectRatios.clear()
                }

                if (pageAspectRatios.size < 5) {
                    if (width > 0 && height > 0) {
                        pageAspectRatios.add(height.toFloat() / width.toFloat())
                    }

                    if (pageAspectRatios.size == 5) {
                        val webtoonCount = pageAspectRatios.count { it > 2.0f }
                        if (webtoonCount >= 3) {
                            setMangaReadingMode(ReadingMode.WEBTOON)
                            eventChannel.trySend(Event.ShowSnackbar(SYMR.strings.eh_auto_webtoon_snack))
                        }
                    }
                }
            }
        }
    }

    /**
     * Called every time a page changes on the reader. Used to mark the flag of chapters being
     * read, update tracking services, enqueue downloaded chapter deletion, and updating the active chapter if this
     * [page]'s chapter is different from the currently active.
     */
    fun onPageSelected(
        page: ReaderPage,
        currentPageText: String,
        /* SY --> */
        hasExtraPage: Boolean,
        /* SY <-- */
        panelProgress: Pair<Int, Int>? = null,
    ) {
        mutableState.update {
            it.copy(
                activePage = page,
                currentPanelIndex = panelProgress?.first ?: 0,
                currentPanelCount = panelProgress?.second ?: 0,
            )
        }
        // InsertPage doesn't change page progress
        if (page is InsertPage) {
            mutableState.update { it.copy(currentPageText = currentPageText) }
            return
        }

        // SY -->
        val now = System.currentTimeMillis()
        val duration = now - lastPageChangeTime
        lastPageChangeTime = now

        // Filter out durations that are too short (< 500ms) or too long (> 2 mins)
        if (duration in 500..120_000) {
            pageTurnTimes.add(duration)
            if (pageTurnTimes.size > 10) {
                pageTurnTimes.removeAt(0)
            }
            val avg = if (pageTurnTimes.isNotEmpty()) pageTurnTimes.average().toLong() else 0L
            mutableState.update { it.copy(currentPageText = currentPageText, avgPageTime = avg) }
        } else {
            mutableState.update { it.copy(currentPageText = currentPageText) }
        }
        // SY <--

        val selectedChapter = page.chapter
        val pages = selectedChapter.pages ?: return
        val pageIndex = page.index
        val changedChapter = selectedChapter != getCurrentChapter()
        selectedChapter.requestedPage = pageIndex
        readerPosition.save(selectedChapter.chapter.id!!, pageIndex)
        mutableState.update { it.copy(currentPage = pageIndex + 1) }

        // Save last page read and mark as read if needed
        progressWriter.enqueue {
            updateChapterProgress(selectedChapter, page/* SY --> */, hasExtraPage/* SY <-- */)
        }

        if (changedChapter) {
            logcat { "Setting ${selectedChapter.chapter.url} as active" }
            loadNewChapter(selectedChapter)
        }

        val inDownloadRange = page.number.toDouble() / pages.size > 0.25
        if (inDownloadRange) {
            downloadNextChapters()
        }

        // Automatically translate current page + prefetch next page when Live Translation is active
        if (shinkuPreferences.liveTranslation().get() && batchTranslationJob?.isActive != true) {
            triggerAutoLiveTranslation(page, selectedChapter)
        }

        eventChannel.trySend(Event.PageChanged)
    }

    private fun downloadNextChapters() {
        if (downloadAheadAmount == 0) return
        val manga = manga ?: return

        // Only download ahead if current + next chapter is already downloaded too to avoid jank
        if (getCurrentChapter()?.pageLoader !is DownloadPageLoader) return
        val nextChapter = state.value.viewerChapters?.nextChapter?.chapter ?: return

        // SY -->
        val mangas = state.value.mergedManga ?: mapOf(manga.id to manga)
        val nextChapterManga = mangas[nextChapter.manga_id] ?: return
        // SY <--

        viewModelScope.launchIO {
            val isNextChapterDownloaded = downloadManager.isChapterDownloaded(
                nextChapter.name,
                nextChapter.scanlator,
                nextChapter.url,
                // SY -->
                nextChapterManga.ogTitle,
                nextChapterManga.source,
                // SY <--
            )
            if (!isNextChapterDownloaded) return@launchIO

            val chaptersToDownload = getNextChapters.await(manga.id, nextChapter.id!!).run {
                if (readerPreferences.skipDupe().get()) {
                    removeDuplicates(nextChapter.toDomainChapter()!!)
                } else {
                    this
                }
            }.take(downloadAheadAmount)

            // SY -->
            chaptersToDownload.groupBy { it.mangaId }.forEach { (mangaId, chapters) ->
                val chapterManga = mangas[mangaId] ?: return@forEach
                downloadManager.downloadChapters(
                    chapterManga,
                    chapters,
                )
            }
            // SY <--
        }
    }

    /**
     * Removes [currentChapter] from download queue
     * if setting is enabled and [currentChapter] is queued for download
     */
    private fun cancelQueuedDownloads(currentChapter: ReaderChapter): Download? {
        return downloadManager.getQueuedDownloadOrNull(currentChapter.chapter.id!!.toLong())?.also {
            downloadManager.cancelQueuedDownloads(listOf(it))
        }
    }

    /**
     * Determines if deleting option is enabled and nth to last chapter actually exists.
     * If both conditions are satisfied enqueues chapter for delete
     * @param currentChapter current chapter, which is going to be marked as read.
     */
    private fun deleteChapterIfNeeded(currentChapter: ReaderChapter) {
        val removeAfterReadSlots = downloadPreferences.removeAfterReadSlots().get()
        if (removeAfterReadSlots == -1) return

        // Determine which chapter should be deleted and enqueue
        val currentChapterPosition = chapterList.indexOf(currentChapter)
        val chapterToDelete = chapterList.getOrNull(currentChapterPosition - removeAfterReadSlots)

        // If chapter is completely read, no need to download it
        chapterToDownload = null

        if (chapterToDelete == null || !chapterToDelete.chapter.read) return

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead().get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_EXISTING)
        val duplicateChapters = if (markDuplicateAsRead) {
            unfilteredChapterList
                .filter {
                    it.id != chapterToDelete.chapter.id &&
                        it.isRecognizedNumber &&
                        it.chapterNumber.toFloat() == chapterToDelete.chapter.chapter_number
                }
                .map { it.copy(read = true) }
        } else {
            emptyList()
        }
        enqueueDeleteReadChapters(listOf(chapterToDelete.chapter.toDomainChapter()!!) + duplicateChapters, chapterToDelete)
    }

    /**
     * Saves the chapter progress (last read page and whether it's read)
     * if incognito mode isn't on.
     */
    private suspend fun updateChapterProgress(
        readerChapter: ReaderChapter,
        page: Page/* SY --> */,
        hasExtraPage: Boolean, /* SY <-- */
    ) {
        val pageIndex = page.index
        val syncTriggerOpt = syncPreferences.getSyncTriggerOptions()
        val isSyncEnabled = syncPreferences.isSyncEnabled()

        if (!incognitoMode && page.status !is Page.State.Error) {
            readerChapter.chapter.last_page_read = pageIndex
            val wasRead = readerChapter.chapter.read

            // SY -->
            if (
                readerChapter.pages?.lastIndex == pageIndex ||
                (hasExtraPage && readerChapter.pages?.lastIndex?.minus(1) == page.index)
            ) {
                // SY <--
                updateChapterProgressOnComplete(readerChapter)

                // Check if syncing is enabled for chapter read:
                if (isSyncEnabled && syncTriggerOpt.syncOnChapterRead) {
                    SyncDataJob.startNow(app)
                }
            }

            updateChapter.await(
                ChapterUpdate(
                    id = readerChapter.chapter.id!!,
                    read = readerChapter.chapter.read,
                    lastPageRead = pageIndex.toLong(),
                ),
            )
            if (!wasRead && readerChapter.chapter.read) {
                notifyChapterRead(readerChapter)
            }

            // SY -->
            // Check if syncing is enabled for chapter open:
            if (isSyncEnabled && syncTriggerOpt.syncOnChapterOpen && readerChapter.chapter.last_page_read == 0) {
                SyncDataJob.startNow(app)
            }
            // SY <--
        }
    }

    private suspend fun notifyChapterRead(readerChapter: ReaderChapter) {
        val webhooks = WebhookNotifications(app)
        if (!webhooks.enabled) return
        val mangaId = readerChapter.chapter.manga_id ?: return
        val series = getManga.await(mangaId) ?: return
        val chapters = try {
            getChaptersByMangaId.await(series.id, applyScanlatorFilter = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (chapters.none { it.id == readerChapter.chapter.id && it.read }) return
        webhooks.notify(WebhookEvent.CHAPTER_READ, series.title)
        val completed = series.status.toInt() in setOf(SManga.COMPLETED, SManga.PUBLISHING_FINISHED)
        if (completed && chapters.all { it.read }) webhooks.notify(WebhookEvent.SERIES_FINISHED, series.title)
    }

    private suspend fun updateChapterProgressOnComplete(readerChapter: ReaderChapter) {
        readerChapter.chapter.read = true
        // SY -->
        if (manga?.isEhBasedManga() == true) {
            viewModelScope.launchNonCancellable {
                val chapterUpdates = unfilteredChapterList
                    .filter { it.sourceOrder > readerChapter.chapter.source_order }
                    .map { chapter ->
                        ChapterUpdate(
                            id = chapter.id,
                            read = true,
                        )
                    }
                updateChapter.awaitAll(chapterUpdates)
            }
        }
        // SY <--

        updateTrackChapterRead(readerChapter)
        deleteChapterIfNeeded(readerChapter)

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead().get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_EXISTING)
        if (!markDuplicateAsRead) return

        val duplicateUnreadChapters = unfilteredChapterList
            .mapNotNull { chapter ->
                if (
                    !chapter.read &&
                    chapter.isRecognizedNumber &&
                    chapter.chapterNumber.toFloat() == readerChapter.chapter.chapter_number
                ) {
                    ChapterUpdate(id = chapter.id, read = true)
                } else {
                    null
                }
            }
        updateChapter.awaitAll(duplicateUnreadChapters)
        // SY -->
        duplicateUnreadChapters.forEach { chapterUpdate ->
            val chapter = unfilteredChapterList.first { it.id == chapterUpdate.id }
            deleteChapterIfNeeded(ReaderChapter(chapter))
        }
        // SY <--
    }

    fun restartReadTimer() {
        chapterReadStartTime = kotlin.time.TimeSource.Monotonic.markNow()
    }

    /**
     * Saves the chapter last read history if incognito mode isn't on.
     */
    suspend fun updateHistory() {
        getCurrentChapter()?.let { readerChapter ->
            if (incognitoMode) return@let

            val chapterId = readerChapter.chapter.id!!
            val endTime = Date()
            val sessionReadDuration = chapterReadStartTime?.elapsedNow()?.inWholeMilliseconds ?: 0L

            upsertHistory.await(HistoryUpdate(chapterId, endTime, sessionReadDuration))
            chapterReadStartTime = null
        }
    }

    /**
     * Called from the activity to load and set the next chapter as active.
     */
    suspend fun loadNextChapter() {
        val nextChapter = state.value.viewerChapters?.nextChapter ?: return
        loadAdjacent(nextChapter)
    }

    /**
     * Called from the activity to load and set the previous chapter as active.
     */
    suspend fun loadPreviousChapter() {
        val prevChapter = state.value.viewerChapters?.prevChapter ?: return
        loadAdjacent(prevChapter)
    }

    /**
     * Returns the currently active chapter.
     */
    private fun getCurrentChapter(): ReaderChapter? {
        return state.value.currentChapter
    }

    fun getSource() = manga?.source?.let { sourceManager.getOrStub(it) } as? HttpSource

    fun getChapterUrl(): String? {
        val current = getCurrentChapter() ?: return null
        val sChapter = current.chapter
        val source = getSource() ?: return null
        val currentManga = current.manga ?: manga

        eu.kanade.tachiyomi.source.online.ChapterMemoCache.ensureChapterMemo(
            sourceId = source.id,
            chapter = sChapter,
            mangaUrl = currentManga?.url,
            mangaTitle = currentManga?.ogTitle,
            mangaMemo = currentManga?.toSManga()?.memo,
        )

        return try {
            source.getChapterUrl(sChapter)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }
    }

    /**
     * Bookmarks the currently active chapter.
     */
    fun toggleChapterBookmark() {
        val chapter = getCurrentChapter()?.chapter ?: return
        val bookmarked = !chapter.bookmark
        chapter.bookmark = bookmarked

        viewModelScope.launchNonCancellable {
            updateChapter.await(
                ChapterUpdate(
                    id = chapter.id!!.toLong(),
                    bookmark = bookmarked,
                ),
            )
        }

        mutableState.update {
            it.copy(
                bookmarked = bookmarked,
            )
        }
    }

    // SY -->
    fun toggleBookmark(chapterId: Long, bookmarked: Boolean) {
        val chapter = chapterList.find { it.chapter.id == chapterId }?.chapter ?: return
        chapter.bookmark = bookmarked
        viewModelScope.launchNonCancellable {
            updateChapter.await(
                ChapterUpdate(
                    id = chapterId,
                    bookmark = bookmarked,
                ),
            )
        }
    }
    // SY <--

    /**
     * Returns the viewer position used by this manga or the default one.
     */
    fun getMangaReadingMode(resolveDefault: Boolean = true): Int {
        val default = readerPreferences.defaultReadingMode().get()
        val manga = manga ?: return default
        val readingMode = ReadingMode.fromPreference(manga.readingMode.toInt())
        // SY -->
        return when {
            resolveDefault && readingMode == ReadingMode.DEFAULT && readerPreferences.useAutoWebtoon().get() -> {
                manga.defaultReaderType(manga.mangaType(sourceName = sourceManager.get(manga.source)?.name))
                    ?: default
            }
            resolveDefault && readingMode == ReadingMode.DEFAULT -> default
            else -> manga.readingMode.toInt()
        }
        // SY <--
    }

    /**
     * Updates the viewer position for the open manga.
     */
    fun setMangaReadingMode(readingMode: ReadingMode) {
        val manga = manga ?: return
        runBlocking(Dispatchers.IO) {
            setMangaViewerFlags.awaitSetReadingMode(manga.id, readingMode.flagValue.toLong())
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                // Save current page
                val currChapter = currChapters.currChapter
                currChapter.requestedPage = currChapter.chapter.last_page_read

                mutableState.update {
                    it.copy(
                        manga = getManga.await(manga.id),
                        viewerChapters = currChapters,
                    )
                }
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    /**
     * Returns the orientation type used by this manga or the default one.
     */
    fun getMangaOrientation(resolveDefault: Boolean = true): Int {
        val default = readerPreferences.defaultOrientationType().get()
        val orientation = ReaderOrientation.fromPreference(manga?.readerOrientation?.toInt())
        return when {
            resolveDefault && orientation == ReaderOrientation.DEFAULT -> default
            else -> manga?.readerOrientation?.toInt() ?: default
        }
    }

    /**
     * Updates the orientation type for the open manga.
     */
    fun setMangaOrientationType(orientation: ReaderOrientation) {
        val manga = manga ?: return
        viewModelScope.launchIO {
            setMangaViewerFlags.awaitSetOrientation(manga.id, orientation.flagValue.toLong())
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                // Save current page
                val currChapter = currChapters.currChapter
                currChapter.requestedPage = currChapter.chapter.last_page_read

                mutableState.update {
                    it.copy(
                        manga = getManga.await(manga.id),
                        viewerChapters = currChapters,
                    )
                }
                eventChannel.send(Event.SetOrientation(getMangaOrientation()))
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    // SY -->
    fun toggleCropBorders(): Boolean {
        val readingMode = getMangaReadingMode()
        val isPagerType = ReadingMode.isPagerType(readingMode)
        val isWebtoon = ReadingMode.WEBTOON.flagValue == readingMode
        return if (isPagerType) {
            readerPreferences.cropBorders().toggle()
        } else if (isWebtoon) {
            readerPreferences.cropBordersWebtoon().toggle()
        } else {
            readerPreferences.cropBordersContinuousVertical().toggle()
        }
    }
    // SY <--

    /**
     * Generate a filename for the given [manga] and [page]
     */
    private fun generateFilename(
        manga: Manga,
        page: ReaderPage,
    ): String {
        val chapter = page.chapter.chapter
        val filenameSuffix = " - ${page.number}"
        return DiskUtil.buildValidFilename(
            "${manga.title} - ${chapter.name}",
            DiskUtil.MAX_FILE_NAME_BYTES - filenameSuffix.byteSize(),
        ) + filenameSuffix
    }

    fun showMenus(visible: Boolean) {
        mutableState.update { it.copy(menuVisible = visible) }
    }

    // SY -->
    fun showEhUtils(visible: Boolean) {
        mutableState.update { it.copy(ehUtilsVisible = visible) }
    }

    fun setIndexChapterToShift(index: Long?) {
        mutableState.update { it.copy(indexChapterToShift = index) }
    }

    fun setIndexPageToShift(index: Int?) {
        mutableState.update { it.copy(indexPageToShift = index) }
    }

    fun openChapterListDialog() {
        mutableState.update { it.copy(dialog = Dialog.ChapterList) }
    }

    fun getSiblingScanlatorUploads(): List<ReaderChapter> {
        val current = state.value.currentChapter ?: return emptyList()
        return ScanlatorSwitchHelper.findSiblingUploads(current, chapterList)
    }

    fun openScanlatorSwitchDialog() {
        mutableState.update { it.copy(dialog = Dialog.ScanlatorSwitch) }
    }

    fun switchScanlatorUpload(targetChapterId: Long) {
        viewModelScope.launchIO {
            val loader = loader ?: return@launchIO
            val target = chapterList.firstOrNull { it.chapter.id == targetChapterId } ?: return@launchIO
            val currentIndex = state.value.currentPage.coerceAtLeast(0)
            val currentTotal = state.value.totalPages.coerceAtLeast(1)
            mutableState.update { it.copy(isLoadingAdjacentChapter = true, dialog = null) }
            try {
                withIOContext {
                    loadChapter(loader, target, page = currentIndex)
                }
                val targetTotal = target.pages?.size ?: currentTotal
                val mapped = ScanlatorSwitchHelper.mapPageIndex(currentIndex, currentTotal, targetTotal)
                val targetPage = target.pages?.getOrNull(mapped)
                if (mapped != currentIndex && targetPage != null) {
                    withUIContext {
                        state.value.viewer?.moveToPage(targetPage)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
            } finally {
                mutableState.update { it.copy(isLoadingAdjacentChapter = false) }
            }
        }
    }

    fun setDoublePages(doublePages: Boolean) {
        mutableState.update { it.copy(doublePages = doublePages) }
    }

    fun openAutoScrollHelpDialog() {
        mutableState.update { it.copy(dialog = Dialog.AutoScrollHelp) }
    }

    fun openBoostPageHelp() {
        mutableState.update { it.copy(dialog = Dialog.BoostPageHelp) }
    }

    fun openRetryAllHelp() {
        mutableState.update { it.copy(dialog = Dialog.RetryAllHelp) }
    }

    fun toggleAutoScroll(enabled: Boolean) {
        mutableState.update { it.copy(autoScroll = enabled) }
    }

    fun setAutoScrollFrequency(frequency: String) {
        mutableState.update { it.copy(ehAutoscrollFreq = frequency) }
    }
    // SY <--

    fun showLoadingDialog() {
        mutableState.update { it.copy(dialog = Dialog.Loading) }
    }

    fun openReadingModeSelectDialog() {
        mutableState.update { it.copy(dialog = Dialog.ReadingModeSelect) }
    }

    fun openOrientationModeSelectDialog() {
        mutableState.update { it.copy(dialog = Dialog.OrientationModeSelect) }
    }

    fun openPageDialog(page: ReaderPage/* SY --> */, extraPage: ReaderPage? = null/* SY <-- */) {
        mutableState.update { it.copy(dialog = Dialog.PageActions(page, extraPage)) }
    }

    fun openSettingsDialog() {
        mutableState.update { it.copy(dialog = Dialog.Settings) }
    }

    fun openTranslationLanguageSelectDialog() {
        mutableState.update { it.copy(dialog = Dialog.TranslationLanguageSelect) }
    }

    fun openTranslationGlossary() {
        val mangaId = manga?.id ?: return
        mutableState.update { it.copy(dialog = Dialog.SeriesGlossary(mangaId, readTranslationGlossary(mangaId))) }
    }

    fun saveTranslationGlossary(mangaId: Long, glossary: TranslationGlossary) {
        if (manga?.id != mangaId) return
        shinkuPreferences.translationGlossary(mangaId).set(kotlinx.serialization.json.Json.encodeToString(glossary.normalized()))
        resetTranslationOverlays()
        closeDialog()
    }

    private fun readTranslationGlossary(mangaId: Long): TranslationGlossary {
        val stored = shinkuPreferences.translationGlossary(mangaId).get()
        if (stored.isBlank()) return TranslationGlossary()
        return runCatching { kotlinx.serialization.json.Json.decodeFromString<TranslationGlossary>(stored).normalized() }
            .getOrDefault(TranslationGlossary())
    }

    private class ReaderTranslationProfile(
        val sourceLanguage: String,
        val targetLanguage: String,
        val engine: String,
        val glossary: TranslationGlossary,
        val provider: GeminiVibeSearch.ReaderTranslationProvider?,
    ) {
        val localKey = translationCacheKey(sourceLanguage, targetLanguage, "mlkit", glossary)
        val remoteKey = provider?.let { translationCacheKey(sourceLanguage, targetLanguage, it.cacheIdentity, glossary) }
        val preferredKey = remoteKey ?: localKey
        val cloudOnly = engine == "cloud" || engine == "gemini_cloud"
        val cacheKeys = if (cloudOnly) listOfNotNull(remoteKey) else listOfNotNull(remoteKey, localKey)
    }

    private fun translationProfile(): ReaderTranslationProfile {
        val globalEngine = shinkuPreferences.translationEngine().get()
        val globalSource = shinkuPreferences.translationSourceLanguage().get()
        val globalTarget = shinkuPreferences.translationTargetLanguage().get()
        val resolved = runCatching {
            val store = Injekt.get<com.shinku.reader.data.translation.OcrTranslationProfileStore>()
            com.shinku.reader.domain.translation.OcrTranslationProfileResolver.resolve(
                profileSet = store.get(),
                mangaId = manga?.id,
                globalEngine = globalEngine,
                globalSourceLang = globalSource,
                globalTargetLang = globalTarget,
            )
        }.getOrNull()
        val engine = resolved?.engine ?: globalEngine
        val sourceLang = resolved?.sourceLanguage ?: globalSource
        val targetLang = resolved?.targetLanguage ?: globalTarget
        val provider = if (engine == "mlkit" || engine == "aicore") {
            null
        } else {
            geminiVibeSearch.readerTranslationProvider(shinkuPreferences.geminiApiKey().get().trim(), shinkuPreferences.geminiModel().get())
        }
        return ReaderTranslationProfile(
            sourceLanguage = sourceLang,
            targetLanguage = targetLang,
            engine = engine,
            glossary = manga?.id?.let(::readTranslationGlossary) ?: TranslationGlossary(),
            provider = provider,
        )
    }

    fun rememberCurrentTranslationRuleForManga(
        autoTranslate: Boolean = false,
        skipConfirmation: Boolean = true,
    ) {
        val mangaId = manga?.id ?: return
        runCatching {
            val store = Injekt.get<com.shinku.reader.data.translation.OcrTranslationProfileStore>()
            store.setMangaRule(
                mangaId = mangaId,
                rule = com.shinku.reader.domain.translation.OcrTranslationRule(
                    engine = shinkuPreferences.translationEngine().get(),
                    sourceLanguage = shinkuPreferences.translationSourceLanguage().get(),
                    targetLanguage = shinkuPreferences.translationTargetLanguage().get(),
                    autoTranslate = autoTranslate,
                    skipConfirmation = skipConfirmation,
                ),
            )
        }
    }

    private fun ReaderPage.showTranslationBlocks(
        profile: ReaderTranslationProfile,
        key: String,
        blocks: List<TranslatedBlock>,
        visible: Boolean,
        sourceIdentity: String? = null,
    ) {
        translationBlocks = blocks
        translationLanguage = profile.targetLanguage
        translationCacheKey = key
        translationSourceIdentity = sourceIdentity
        showTranslation = visible
    }

    private fun ReaderPage.cachedTranslation(
        profile: ReaderTranslationProfile,
        chapterId: Long,
        sourceIdentity: String,
        includeAreaOnly: Boolean = false,
    ): Pair<String, List<TranslatedBlock>>? {
        return profile.cacheKeys.firstNotNullOfOrNull { key ->
            val fullPage = TranslationCache.get(chapterId, index, key, sourceIdentity)
            val areas = TranslationCache.get(chapterId, index, "${key}areas", sourceIdentity)
            if (fullPage == null && (!includeAreaOnly || areas == null)) {
                null
            } else {
                key to mergeTranslationAreas(fullPage.orEmpty(), areas.orEmpty())
            }
        }
    }

    fun hasCompatibleChapterTranslations(chapterId: Long): Boolean =
        translationProfile().cacheKeys.any {
            TranslationCache.hasChapter(chapterId, it) || TranslationCache.hasChapter(chapterId, "${it}areas")
        }

    fun hasOlderChapterTranslations(chapterId: Long): Boolean {
        val profile = translationProfile()
        return (profile.cacheKeys + profile.targetLanguage).any {
            com.shinku.reader.data.cache.TranslationDiskCache.hasOlderChapterTranslation(chapterId, it)
        }
    }

    private suspend fun imageIdentity(stream: () -> InputStream): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val context = kotlinx.coroutines.currentCoroutineContext()
        try {
            stream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
        } catch (_: IOException) {
            return null
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun showPreviouslySavedTranslation() {
        val chapter = state.value.currentChapter ?: return
        val chapterId = chapter.chapter.id ?: return
        val profile = translationProfile()
        viewModelScope.launchIO {
            val olderKeys = profile.cacheKeys + profile.targetLanguage
            val previous = olderKeys.mapNotNull { key -> TranslationCache.getChapter(chapterId, key)?.let { key to it } }
            chapter.pages?.forEach { page ->
                previous.firstNotNullOfOrNull { (key, pages) -> pages[page.index]?.let { key to it } }
                    ?.let { (key, blocks) -> page.showTranslationBlocks(profile, key, blocks, true) }
            }
            eventChannel.send(Event.UpdateAllTranslations)
        }
    }

    fun changeTranslationLanguage(lang: String) {
        shinkuPreferences.translationTargetLanguage().set(lang)
        resetTranslationOverlays()
        closeDialog()
    }

    fun changeTranslationSourceLanguage(lang: String) {
        shinkuPreferences.translationSourceLanguage().set(lang)
    }

    fun changeTranslationTargetLanguage(lang: String) {
        shinkuPreferences.translationTargetLanguage().set(lang)
        resetTranslationOverlays()
    }

    private fun resetTranslationOverlays() {
        manualPageTranslationJob?.cancel()
        areaTranslationJob?.cancel()
        autoPageTranslationJob?.cancel()
        if (batchTranslationJob?.isActive == true) cancelBatchChapterTranslation()
        state.value.viewerChapters?.let { chapters ->
            listOfNotNull(chapters.currChapter, chapters.prevChapter, chapters.nextChapter).forEach { chapter ->
                chapter.pages?.forEach { page ->
                    page.translationBlocks = null
                    page.translationLanguage = null
                    page.translationCacheKey = null
                    page.translationSourceIdentity = null
                    page.showTranslation = false
                }
            }
        }
        eventChannel.trySend(Event.UpdateAllTranslations)
    }

    fun closeDialog() {
        val dialog = state.value.dialog
        if (dialog is Dialog.RemoteTranslationConsent) {
            answerRemoteTranslation(dialog, null)
            return
        }
        if (dialog == Dialog.AiProcessing) {
            manualPageTranslationJob?.cancel()
            areaTranslationJob?.cancel()
        }
        mutableState.update { it.copy(dialog = null) }
    }

    private var readerForeground = false

    fun setReaderForeground(foreground: Boolean) {
        readerForeground = foreground
        if (!foreground) {
            (state.value.dialog as? Dialog.RemoteTranslationConsent)?.decision?.complete(null)
        }
    }

    fun answerRemoteTranslation(request: Dialog.RemoteTranslationConsent, selected: Set<RemoteAiContext>?) {
        if (state.value.dialog === request) {
            request.decision.complete(selected?.takeIf { readerForeground && request.prompt.canSend(it) })
        }
    }

    private suspend fun authorizeRemoteTranslation(destination: String, prompt: RemoteAiPrompt): Set<RemoteAiContext>? =
        authorizeRemoteContext(destination, prompt, MR.strings.reader_remote_translation_title)

    private suspend fun authorizeRemoteContext(
        destination: String,
        prompt: RemoteAiPrompt,
        title: dev.icerock.moko.resources.StringResource,
    ): Set<RemoteAiContext>? {
        val request = Dialog.RemoteTranslationConsent(destination, prompt, title)
        var previous: Dialog? = null
        var approved: Set<RemoteAiContext>? = null
        try {
            withUIContext {
                val dialog = state.value.dialog
                if (readerForeground && (dialog == Dialog.AiProcessing || dialog is Dialog.BatchTranslation)) {
                    previous = dialog
                    mutableState.update { it.copy(dialog = request) }
                }
            }
            if (previous == null) return null
            approved = kotlinx.coroutines.coroutineScope {
                val observeDismissal = launch {
                    state.first { it.dialog !== request }
                    request.decision.complete(null)
                }
                try {
                    request.decision.await()
                } finally {
                    observeDismissal.cancel()
                }
            }
            return approved
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                mutableState.update {
                    if (it.dialog === request) it.copy(dialog = previous.takeIf { approved != null }) else it
                }
            }
        }
    }

    fun setBrightnessOverlayValue(value: Int) {
        mutableState.update { it.copy(brightnessOverlayValue = value) }
        manga?.id?.let { id ->
            perMangaSettingsStore.update(id) { it.copy(brightnessOverlay = value) }
        }
    }

    /**
     * Saves the image of the selected page on the pictures directory and notifies the UI of the result.
     * There's also a notification to allow sharing the image somewhere else or deleting it.
     */
    fun saveImage(useExtraPage: Boolean) {
        // SY -->
        val page = if (useExtraPage) {
            (state.value.dialog as? Dialog.PageActions)?.extraPage
        } else {
            (state.value.dialog as? Dialog.PageActions)?.page
        }
        // SY <--
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return

        val context = Injekt.get<Application>()
        val notifier = SaveImageNotifier(context)
        notifier.onClear()

        val filename = generateFilename(manga, page)

        // Pictures directory.
        val relativePath = if (readerPreferences.folderPerManga().get()) {
            DiskUtil.buildValidFilename(manga.title)
        } else {
            ""
        }

        // Copy file in background.
        viewModelScope.launchNonCancellable {
            try {
                val uri = imageSaver.save(
                    image = Image.Page(
                        inputStream = page.stream!!,
                        name = filename,
                        location = Location.Pictures.create(relativePath),
                    ),
                )
                withUIContext {
                    notifier.onComplete(uri)
                    eventChannel.send(Event.SavedImage(SaveImageResult.Success(uri)))
                }
            } catch (e: Throwable) {
                notifier.onError(e.message)
                eventChannel.send(Event.SavedImage(SaveImageResult.Error(e)))
            }
        }
    }

    // SY -->
    fun saveImages() {
        val (firstPage, secondPage) = (state.value.dialog as? Dialog.PageActions ?: return)
        val viewer = state.value.viewer as? PagerViewer ?: return
        val isLTR = (viewer !is R2LPagerViewer) xor (viewer.config.invertDoublePages)
        val bg = viewer.config.pageCanvasColor

        if (firstPage.status != Page.State.Ready) return
        if (secondPage?.status != Page.State.Ready) return

        val manga = manga ?: return

        val context = Injekt.get<Application>()
        val notifier = SaveImageNotifier(context)
        notifier.onClear()

        // Copy file in background.
        viewModelScope.launchNonCancellable {
            try {
                val uri = saveImages(
                    page1 = firstPage,
                    page2 = secondPage,
                    isLTR = isLTR,
                    bg = bg,
                    location = Location.Pictures.create(DiskUtil.buildValidFilename(manga.title)),
                    manga = manga,
                )
                eventChannel.send(Event.SavedImage(SaveImageResult.Success(uri)))
            } catch (e: Throwable) {
                notifier.onError(e.message)
                eventChannel.send(Event.SavedImage(SaveImageResult.Error(e)))
            }
        }
    }

    private fun saveImages(
        page1: ReaderPage,
        page2: ReaderPage,
        isLTR: Boolean,
        @ColorInt bg: Int,
        location: Location,
        manga: Manga,
    ): Uri {
        val stream1 = page1.stream!!
        ImageUtil.findImageType(stream1) ?: throw Exception("Not an image")
        val stream2 = page2.stream!!
        ImageUtil.findImageType(stream2) ?: throw Exception("Not an image")
        val imageBitmap = ImageDecoder.newInstance(stream1())?.decode()!!
        val imageBitmap2 = ImageDecoder.newInstance(stream2())?.decode()!!

        val chapter = page1.chapter.chapter

        // Build destination file.
        val filenameSuffix = " - ${page1.number}-${page2.number}.jpg"
        val filename = DiskUtil.buildValidFilename(
            "${manga.title} - ${chapter.name}".takeBytes(MAX_FILE_NAME_BYTES - filenameSuffix.byteSize()),
        ) + filenameSuffix

        return imageSaver.save(
            image = Image.Page(
                inputStream = { ImageUtil.mergeBitmaps(imageBitmap, imageBitmap2, isLTR, 0, bg).inputStream() },
                name = filename,
                location = location,
            ),
        )
    }
    // SY <--

    /**
     * Shares the image of the selected page and notifies the UI with the path of the file to share.
     * The image must be first copied to the internal partition because there are many possible
     * formats it can come from, like a zipped chapter, in which case it's not possible to directly
     * get a path to the file and it has to be decompressed somewhere first. Only the last shared
     * image will be kept so it won't be taking lots of internal disk space.
     */
    fun shareImage(copyToClipboard: Boolean, useExtraPage: Boolean) {
        // SY -->
        val page = if (useExtraPage) {
            (state.value.dialog as? Dialog.PageActions)?.extraPage
        } else {
            (state.value.dialog as? Dialog.PageActions)?.page
        }
        // SY <--
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return

        val context = Injekt.get<Application>()
        val destDir = context.cacheImageDir

        val filename = generateFilename(manga, page)

        try {
            viewModelScope.launchNonCancellable {
                destDir.deleteRecursively()
                val uri = imageSaver.save(
                    image = Image.Page(
                        inputStream = page.stream!!,
                        name = filename,
                        location = Location.Cache,
                    ),
                )
                eventChannel.send(if (copyToClipboard) Event.CopyImage(uri) else Event.ShareImage(uri, page))
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
        }
    }

    // SY -->
    fun shareImages(copyToClipboard: Boolean) {
        val (firstPage, secondPage) = (state.value.dialog as? Dialog.PageActions ?: return)
        val viewer = state.value.viewer as? PagerViewer ?: return
        val isLTR = (viewer !is R2LPagerViewer) xor (viewer.config.invertDoublePages)
        val bg = viewer.config.pageCanvasColor

        if (firstPage.status != Page.State.Ready) return
        if (secondPage?.status != Page.State.Ready) return
        val manga = manga ?: return

        val context = Injekt.get<Application>()
        val destDir = context.cacheImageDir

        try {
            viewModelScope.launchNonCancellable {
                destDir.deleteRecursively()
                val uri = saveImages(
                    page1 = firstPage,
                    page2 = secondPage,
                    isLTR = isLTR,
                    bg = bg,
                    location = Location.Cache,
                    manga = manga,
                )
                eventChannel.send(if (copyToClipboard) Event.CopyImage(uri) else Event.ShareImage(uri, firstPage, secondPage))
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
        }
    }
    // SY <--

    // SY -->
    fun toggleTranslation() {
        viewModelScope.launchIO {
            val chapter = state.value.currentChapter ?: return@launchIO
            val pages = chapter.pages ?: return@launchIO
            val chapterId = chapter.chapter.id ?: 0L
            val profile = translationProfile()

            val isCurrentlyShowing = pages.any { it.showTranslation }

            if (isCurrentlyShowing) {
                // Master Disable: Hide overlay across ALL pages in the chapter
                pages.forEach { it.showTranslation = false }
                shinkuPreferences.liveTranslation().set(false)
                eventChannel.trySend(Event.UpdateAllTranslations)
                eventChannel.trySend(Event.ShowToast("Translation overlay hidden"))
            } else {
                // Master Enable: Show overlay across ALL translated pages in the chapter
                shinkuPreferences.liveTranslation().set(true)
                var hasAnyTranslation = false

                pages.filter { it.status == Page.State.Ready }.forEach { p ->
                    val stream = getPageStream(p, null) ?: return@forEach
                    val identity = imageIdentity(stream) ?: return@forEach
                    val cached = p.cachedTranslation(profile, chapterId, identity, includeAreaOnly = true)

                    if (cached != null) {
                        p.showTranslationBlocks(profile, cached.first, cached.second, true, identity)
                        hasAnyTranslation = true
                    }
                }

                if (hasAnyTranslation) {
                    eventChannel.trySend(Event.UpdateAllTranslations)
                    eventChannel.trySend(Event.ShowToast("Translation overlay restored"))
                } else if (batchTranslationJob?.isActive != true) {
                    // If not yet translated, translate the current active page immediately
                    onTranslation()
                }
            }
        }
    }

    fun onTranslation(forceRefresh: Boolean = false) {
        val page = (state.value.dialog as? Dialog.PageActions)?.page
            ?: state.value.activePage
            ?: (state.value.viewer as? com.shinku.reader.ui.reader.viewer.pager.PagerViewer)?.currentPage as? ReaderPage
            ?: (state.value.viewer as? com.shinku.reader.ui.reader.viewer.webtoon.WebtoonViewer)?.currentPage as? ReaderPage
            ?: run {
                eventChannel.trySend(Event.ShowToast("No active page selected"))
                return
            }

        if (page.status != Page.State.Ready) {
            eventChannel.trySend(Event.ShowToast("Page is still loading..."))
            return
        }

        val stream = page.stream ?: run {
            val imageUrl = page.imageUrl
            if (imageUrl != null && chapterCache.isImageInCache(imageUrl)) {
                val fn = { chapterCache.getImageFile(imageUrl).inputStream() }
                page.stream = fn
                fn
            } else {
                null
            }
        } ?: run {
            eventChannel.trySend(Event.ShowToast("Page image not available for translation"))
            return
        }

        val profile = translationProfile()
        // Toggle off if already showing
        if (!forceRefresh && page.showTranslation) {
            page.showTranslation = false
            eventChannel.trySend(Event.TranslationOverlayReady(page))
            eventChannel.trySend(Event.ShowToast("Translation overlay hidden"))
            return
        }

        val chapterId = page.chapter.chapter.id ?: 0L

        val previousJobs = listOfNotNull(manualPageTranslationJob, autoPageTranslationJob, batchTranslationJob)
        areaTranslationJob?.cancel()
        manualPageTranslationJob?.cancel()
        if (batchTranslationJob?.isActive == true) cancelBatchChapterTranslation()
        if (forceRefresh) {
            autoPageTranslationJob?.cancel()
        }
        manualPageTranslationJob = viewModelScope.launchIO {
            mutableState.update { it.copy(dialog = Dialog.AiProcessing) }
            try {
                val identity = imageIdentity(stream)
                if (forceRefresh) {
                    previousJobs.forEach { it.join() }
                } else if (identity != null) {
                    val cached = page.cachedTranslation(profile, chapterId, identity)
                    if (cached != null) {
                        shinkuPreferences.liveTranslation().set(true)
                        page.showTranslationBlocks(profile, cached.first, cached.second, true, identity)
                        mutableState.update { it.copy(dialog = null) }
                        eventChannel.send(Event.TranslationOverlayReady(page))
                        return@launchIO
                    }
                }
                val (key, translatedBlocks) = decodeBitmapUse(stream) { bitmap ->
                    translateBitmap(bitmap, profile)
                } ?: throw Exception("Failed to decode image")

                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (translatedBlocks.isEmpty()) {
                    mutableState.update { it.copy(dialog = Dialog.AiInsight("Translation", "No text detected on page.")) }
                    return@launchIO
                }

                shinkuPreferences.liveTranslation().set(true)
                page.showTranslationBlocks(profile, key, translatedBlocks, true, identity)
                if (identity != null) TranslationCache.put(chapterId, page.index, key, translatedBlocks, identity)

                mutableState.update { it.copy(dialog = null) } // Close loading dialog
                eventChannel.send(Event.TranslationOverlayReady(page))
                eventChannel.send(Event.ShowToast("Live Translation active (${translatedBlocks.size} blocks)"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ReaderTranslationFailure) {
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Translation failed • Original text", e.originalText)) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Translation Error", e.message ?: "Unknown error")) }
            }
        }
    }

    private suspend fun translateBitmap(
        bitmap: Bitmap,
        profile: ReaderTranslationProfile,
        localOnly: Boolean = false,
    ): Pair<String, List<TranslatedBlock>> {
        val ocrResults = textRecognitionInteractor.recognizeText(bitmap, profile.sourceLanguage)
        if (ocrResults.isEmpty()) {
            return profile.preferredKey to emptyList()
        }

        val inputs = ocrResults.mapIndexed { index, result ->
            com.shinku.reader.domain.source.interactor.GeminiVibeSearch.TranslationBlockInput(id = index, text = result.text)
        }

        val (key, translated) = translateReaderBlocks(inputs, profile, localOnly)

        if (translated.isEmpty()) {
            return key to emptyList()
        }
        val translationMap = translated.associate { it.id to it.text }
        val allRects = ocrResults.mapNotNull { it.boundingBox }

        val rawBlocks = ocrResults.mapIndexed { index, result ->
            val translation = translationMap[index] ?: result.text
            val rect = result.boundingBox ?: android.graphics.Rect(0, 0, 0, 0)
            val bgColor = detectBackgroundColor(bitmap, rect)
            val textColor = if (isDarkColor(bgColor)) android.graphics.Color.WHITE else android.graphics.Color.BLACK
            val otherRects = allRects.filterIndexed { i, _ -> i != index }
            val bubbleBounds = detectBubbleBounds(bitmap, rect, bgColor, otherRects)

            TranslatedBlock(
                originalText = result.text,
                translatedText = translation,
                boundingBox = rect,
                bubbleRect = bubbleBounds,
                sourceWidth = bitmap.width,
                sourceHeight = bitmap.height,
                bgColor = bgColor,
                textColor = textColor,
            )
        }
        return key to deduplicateTranslatedBlocks(rawBlocks)
    }

    private class ReaderTranslationFailure(val originalText: String) : Exception("Reader translation failed")

    private suspend fun translateReaderBlocks(
        inputs: List<GeminiVibeSearch.TranslationBlockInput>,
        profile: ReaderTranslationProfile,
        localOnly: Boolean = false,
    ): Pair<String, List<GeminiVibeSearch.TranslationBlockOutput>> = try {
        com.shinku.reader.domain.source.interactor.translateReaderContext(
            engine = if (localOnly) "mlkit" else profile.engine,
            cloudConfigured = { profile.provider != null },
            translateLocally = {
                profile.localKey to profile.glossary.translateLocally(inputs) { segments ->
                    mlKitTranslationInteractor.translateBlocks(
                        segments, profile.targetLanguage, profile.sourceLanguage,
                        languageDetectionText = inputs.joinToString(" ") { it.text },
                    )
                }
            },
            translateRemotely = {
                checkNotNull(profile.remoteKey) to geminiVibeSearch.translateBlocks(
                    inputs, profile.targetLanguage, profile.sourceLanguage,
                    glossary = profile.glossary,
                    provider = checkNotNull(profile.provider),
                    authorize = ::authorizeRemoteTranslation,
                )
            },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw ReaderTranslationFailure(inputs.joinToString("\n") { it.text })
    }

    private fun deduplicateTranslatedBlocks(blocks: List<TranslatedBlock>): List<TranslatedBlock> {
        val result = mutableListOf<TranslatedBlock>()
        val sorted = blocks.sortedByDescending {
            val r = it.bubbleRect ?: it.boundingBox ?: android.graphics.Rect()
            r.width() * r.height()
        }
        for (block in sorted) {
            val rect = block.bubbleRect ?: block.boundingBox ?: continue
            val rectArea = rect.width() * rect.height()
            if (rectArea <= 0) continue

            var isOverlapping = false
            for (kept in result) {
                val keptRect = kept.bubbleRect ?: kept.boundingBox ?: continue
                val intLeft = maxOf(rect.left, keptRect.left)
                val intTop = maxOf(rect.top, keptRect.top)
                val intRight = minOf(rect.right, keptRect.right)
                val intBottom = minOf(rect.bottom, keptRect.bottom)

                if (intLeft < intRight && intTop < intBottom) {
                    val intArea = (intRight - intLeft) * (intBottom - intTop)
                    val keptArea = keptRect.width() * keptRect.height()
                    val minArea = minOf(rectArea, keptArea)
                    val overlapRatio = if (minArea > 0) intArea.toFloat() / minArea.toFloat() else 0f
                    if (overlapRatio > 0.35f) {
                        isOverlapping = true
                        break
                    }
                }
            }
            if (!isOverlapping) {
                result.add(block)
            }
        }
        return result
    }

    private var manualPageTranslationJob: Job? = null
    private var areaTranslationJob: Job? = null
    private var batchTranslationJob: Job? = null
    private var autoPageTranslationJob: Job? = null

    private fun triggerAutoLiveTranslation(page: ReaderPage, chapter: ReaderChapter) {
        val chapterId = chapter.chapter.id ?: return
        if (chapterId <= 0L || manualPageTranslationJob?.isActive == true) return

        val profile = translationProfile()
        autoPageTranslationJob?.cancel()
        autoPageTranslationJob = viewModelScope.launchIO {
            val pagesToTranslate = listOfNotNull(
                page,
                chapter.pages?.getOrNull(page.index + 1),
            )
            for (targetPage in pagesToTranslate) {
                if (!isActive || !shinkuPreferences.liveTranslation().get()) break

                val stream = getPageStream(targetPage, chapter.pageLoader) ?: continue
                try {
                    val identity = imageIdentity(stream) ?: continue
                    val cached = targetPage.cachedTranslation(profile, chapterId, identity, includeAreaOnly = true)
                    if (cached != null) {
                        targetPage.showTranslationBlocks(profile, cached.first, cached.second, true, identity)
                        eventChannel.trySend(Event.TranslationOverlayReady(targetPage))
                        continue
                    }
                    if (targetPage.showTranslation && targetPage.translationSourceIdentity == null) continue
                    if (targetPage.translationSourceIdentity != identity) {
                        targetPage.showTranslation = false
                        targetPage.translationBlocks = null
                        targetPage.translationSourceIdentity = null
                        eventChannel.trySend(Event.TranslationOverlayReady(targetPage))
                    }
                    if (profile.cloudOnly) continue
                    val (key, blocks) = decodeBitmapUse(stream) { bitmap ->
                        translateBitmap(bitmap, profile, localOnly = true)
                    } ?: continue
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    targetPage.showTranslationBlocks(profile, key, blocks, shinkuPreferences.liveTranslation().get(), identity)
                    TranslationCache.put(chapterId, targetPage.index, key, blocks, identity)
                    eventChannel.trySend(Event.TranslationOverlayReady(targetPage))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Auto live translation skipped on page ${targetPage.number}: ${e.message}" }
                }
            }
        }
    }

    fun startBatchChapterTranslation(targetChapter: ReaderChapter? = null) {
        val chapter = targetChapter ?: state.value.currentChapter ?: run {
            eventChannel.trySend(Event.ShowToast("No active chapter"))
            return
        }
        val pages = chapter.pages ?: run {
            eventChannel.trySend(Event.ShowToast("Chapter pages not ready"))
            return
        }

        val chapterId = chapter.chapter.id ?: 0L
        if (chapterId <= 0L) {
            eventChannel.trySend(Event.ShowToast("Chapter ID invalid"))
            return
        }

        // Enable live translation so the overlays actively display across all pages
        shinkuPreferences.liveTranslation().set(true)

        val profile = translationProfile()
        val requiresConsent = profile.provider != null
        if (profile.cloudOnly && !requiresConsent) {
            mutableState.update {
                it.copy(
                    dialog = Dialog.AiInsight(
                        "AI API Key Required",
                        "Please configure your AI Provider API Key in Settings > ShinKu AI & Engines, or select 'Standard ML Kit' for free on-device translation.",
                    ),
                )
            }
            return
        }

        autoPageTranslationJob?.cancel()
        batchTranslationJob?.cancel()
        manualPageTranslationJob?.cancel()
        areaTranslationJob?.cancel()
        batchTranslationJob = viewModelScope.launchIO {
            val total = pages.size
            var translatedCount = 0

            // Start from the user's current active page forward, then wrap around to earlier pages
            val startIdx = (state.value.activePage?.index ?: (state.value.currentPage - 1))
                .coerceIn(0, (total - 1).coerceAtLeast(0))
            val orderedPages = pages.drop(startIdx) + pages.take(startIdx)

            mutableState.update {
                it.copy(
                    batchTranslationProgress = BatchTranslationProgress(
                        currentPage = 1,
                        totalPages = total,
                        translatedCount = 0,
                        requiresConsent = requiresConsent,
                    ),
                    dialog = Dialog.BatchTranslation(
                        currentPage = 1,
                        totalPages = total,
                        translatedCount = 0,
                        requiresConsent = requiresConsent,
                    ),
                )
            }

            for ((stepIndex, page) in orderedPages.withIndex()) {
                if (!isActive) break

                val processedCount = stepIndex + 1
                val progress = BatchTranslationProgress(
                    currentPage = processedCount,
                    totalPages = total,
                    translatedCount = translatedCount,
                    requiresConsent = requiresConsent,
                )
                mutableState.update {
                    it.copy(
                        batchTranslationProgress = progress,
                        dialog = (it.dialog as? Dialog.BatchTranslation)?.copy(
                            currentPage = processedCount,
                            totalPages = total,
                            translatedCount = translatedCount,
                        ) ?: it.dialog,
                    )
                }

                val stream = getPageStream(page, chapter.pageLoader)
                if (stream == null) {
                    logcat(LogPriority.WARN) { "Batch translation: Page ${page.number} stream unavailable, skipping" }
                    continue
                }

                try {
                    val identity = imageIdentity(stream)
                    val cached = identity?.let { page.cachedTranslation(profile, chapterId, it) }
                    if (cached != null) {
                        page.showTranslationBlocks(profile, cached.first, cached.second, shinkuPreferences.liveTranslation().get(), identity)
                        if (cached.second.isNotEmpty()) translatedCount++
                        eventChannel.send(Event.TranslationOverlayReady(page))
                        continue
                    }
                    val result = decodeBitmapUse(stream) { bitmap ->
                        translateBitmap(bitmap, profile)
                    }
                    if (result != null) {
                        val (key, blocks) = result
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        page.showTranslationBlocks(profile, key, blocks, shinkuPreferences.liveTranslation().get(), identity)
                        if (blocks.isNotEmpty()) {
                            translatedCount++
                        }
                        if (identity != null) TranslationCache.put(chapterId, page.index, key, blocks, identity)
                        eventChannel.send(Event.TranslationOverlayReady(page))
                    }
                } catch (e: com.shinku.reader.domain.source.interactor.ReaderTranslationDeclined) {
                    mutableState.update { it.copy(batchTranslationProgress = null) }
                    return@launchIO
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Batch translation error on page ${page.number}: ${e.message}" }
                }

                if (requiresConsent) {
                    kotlinx.coroutines.delay(180)
                }
            }

            mutableState.update {
                it.copy(
                    batchTranslationProgress = null,
                    dialog = if (it.dialog is Dialog.BatchTranslation) null else it.dialog,
                )
            }
            eventChannel.send(Event.ShowToast("Chapter translation complete ($translatedCount pages translated)"))
        }
    }

    fun cancelBatchChapterTranslation() {
        batchTranslationJob?.cancel()
        batchTranslationJob = null
        mutableState.update {
            it.copy(
                batchTranslationProgress = null,
                dialog = if (it.dialog is Dialog.BatchTranslation) null else it.dialog,
            )
        }
        eventChannel.trySend(Event.ShowToast("Chapter translation cancelled"))
    }

    fun showBatchTranslationProgress() {
        val progress = state.value.batchTranslationProgress ?: return
        mutableState.update {
            if (it.dialog is Dialog.RemoteTranslationConsent) return@update it
            it.copy(
                dialog = Dialog.BatchTranslation(
                    currentPage = progress.currentPage,
                    totalPages = progress.totalPages,
                    translatedCount = progress.translatedCount,
                    requiresConsent = progress.requiresConsent,
                ),
            )
        }
    }

    fun clearChapterTranslation(chapterId: Long) {
        viewModelScope.launchIO {
            TranslationCache.clearChapter(chapterId)
            val chapter = state.value.currentChapter
            if (chapter != null && chapter.chapter.id == chapterId) {
                chapter.pages?.forEach {
                    it.translationBlocks = null
                    it.showTranslation = false
                }
                eventChannel.trySend(Event.UpdateAllTranslations)
            }
            eventChannel.trySend(Event.ShowToast("Chapter translation cleared"))
        }
    }

    fun openTranslationOptions() {
        mutableState.update { it.copy(dialog = Dialog.TranslationOptions) }
    }

    fun openBubbleInspector() {
        mutableState.update { it.copy(dialog = Dialog.BubbleInspector) }
    }

    fun retranslateCurrentPage() = onTranslation(forceRefresh = true)

    private suspend fun getPageStream(page: ReaderPage, loader: com.shinku.reader.ui.reader.loader.PageLoader?): (() -> java.io.InputStream)? {
        page.stream?.let { return it }

        val imageUrl = page.imageUrl
        if (imageUrl != null && chapterCache.isImageInCache(imageUrl)) {
            val fn = { chapterCache.getImageFile(imageUrl).inputStream() }
            page.stream = fn
            return fn
        }

        if (loader != null && page.status != Page.State.Ready) {
            val ready = try {
                kotlinx.coroutines.withTimeout(15_000L) {
                    kotlinx.coroutines.coroutineScope {
                        val loadJob = launch { loader.loadPage(page) }
                        try {
                            val terminal = page.statusFlow.first {
                                it == Page.State.Ready || it is Page.State.Error
                            }
                            terminal == Page.State.Ready
                        } finally {
                            loadJob.cancel()
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) false else throw e
            } catch (_: Exception) {
                false
            }
            if (!ready) return null
        }

        return page.stream ?: page.imageUrl?.let { url ->
            if (chapterCache.isImageInCache(url)) {
                val fn = { chapterCache.getImageFile(url).inputStream() }
                page.stream = fn
                fn
            } else {
                null
            }
        }
    }

    private fun detectBackgroundColor(bitmap: Bitmap, rect: android.graphics.Rect): Int {
        // Inflate the bounding box slightly (by 15%) to sample the actual speech balloon area rather than text glyphs
        val paddingX = (rect.width() * 0.15).toInt().coerceAtLeast(8)
        val paddingY = (rect.height() * 0.15).toInt().coerceAtLeast(8)

        val left = (rect.left - paddingX).coerceIn(0, bitmap.width - 1)
        val top = (rect.top - paddingY).coerceIn(0, bitmap.height - 1)
        val right = (rect.right + paddingX).coerceIn(0, bitmap.width - 1)
        val bottom = (rect.bottom + paddingY).coerceIn(0, bitmap.height - 1)

        val colors = mutableListOf<Int>()
        val stepX = kotlin.math.max(1, (right - left) / 12)
        val stepY = kotlin.math.max(1, (bottom - top) / 12)

        // Sample top and bottom borders
        for (x in left..right step stepX) {
            colors.add(bitmap.getPixel(x, top))
            colors.add(bitmap.getPixel(x, bottom))
        }
        // Sample left and right borders
        for (y in top..bottom step stepY) {
            colors.add(bitmap.getPixel(left, y))
            colors.add(bitmap.getPixel(right, y))
        }

        if (colors.isEmpty()) return android.graphics.Color.WHITE

        // In manga scanlation, background paper is either clean white or dark inverted panel.
        // Indiscriminately averaging black ink lines and white paper produces muddy gray.
        var lightCount = 0
        var darkCount = 0
        for (c in colors) {
            val r = android.graphics.Color.red(c)
            val g = android.graphics.Color.green(c)
            val b = android.graphics.Color.blue(c)
            val luminance = 0.299 * r + 0.587 * g + 0.114 * b
            if (luminance >= 140) lightCount++ else darkCount++
        }

        return if (lightCount >= darkCount) {
            android.graphics.Color.WHITE
        } else {
            android.graphics.Color.BLACK
        }
    }

    private fun isDarkColor(color: Int): Boolean {
        val r = android.graphics.Color.red(color)
        val g = android.graphics.Color.green(color)
        val b = android.graphics.Color.blue(color)
        val luminance = 0.299 * r + 0.587 * g + 0.114 * b
        return luminance < 128
    }

    private fun detectBubbleBounds(
        bitmap: Bitmap,
        textRect: android.graphics.Rect,
        bgColor: Int,
        otherRects: List<android.graphics.Rect>,
    ): android.graphics.Rect {
        if (textRect.width() <= 0 || textRect.height() <= 0) return textRect

        val bgR = android.graphics.Color.red(bgColor)
        val bgG = android.graphics.Color.green(bgColor)
        val bgB = android.graphics.Color.blue(bgColor)
        val bgLum = (0.299f * bgR + 0.587f * bgG + 0.114f * bgB).toInt()
        val isLightBg = bgLum >= 128

        fun isBoundaryPixel(pixelColor: Int): Boolean {
            val r = android.graphics.Color.red(pixelColor)
            val g = android.graphics.Color.green(pixelColor)
            val b = android.graphics.Color.blue(pixelColor)
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).toInt()

            return if (isLightBg) {
                lum < 95 || (bgLum - lum) > 80
            } else {
                lum > 160 || (lum - bgLum) > 80
            }
        }

        val width = textRect.width()
        val height = textRect.height()
        val isVerticalText = height > width * 1.25

        val maxHorizontalExpansion = if (isVerticalText) {
            maxOf(width * 3.5f, height * 0.85f).toInt()
        } else {
            (width * 0.5f).toInt().coerceAtLeast(30)
        }
        val maxVerticalExpansion = (height * 0.25f).toInt().coerceAtLeast(20)

        val minLeft = maxOf(0, textRect.left - maxHorizontalExpansion)
        val maxRight = minOf(bitmap.width - 1, textRect.right + maxHorizontalExpansion)
        val minTop = maxOf(0, textRect.top - maxVerticalExpansion)
        val maxBottom = minOf(bitmap.height - 1, textRect.bottom + maxVerticalExpansion)

        val sampleYs = intArrayOf(
            textRect.top + (height * 0.15f).toInt().coerceIn(0, height - 1),
            textRect.top + (height * 0.35f).toInt().coerceIn(0, height - 1),
            textRect.top + (height * 0.50f).toInt().coerceIn(0, height - 1),
            textRect.top + (height * 0.65f).toInt().coerceIn(0, height - 1),
            textRect.top + (height * 0.85f).toInt().coerceIn(0, height - 1),
        )

        var bubbleLeft = textRect.left
        val probeStep = 2
        for (x in textRect.left downTo minLeft step probeStep) {
            if (otherRects.any { other -> x in other.left..other.right && textRect.bottom >= other.top && textRect.top <= other.bottom }) {
                bubbleLeft = (x + probeStep).coerceAtMost(textRect.left)
                break
            }
            var edgeHitCount = 0
            for (y in sampleYs) {
                if (isBoundaryPixel(bitmap.getPixel(x, y))) {
                    edgeHitCount++
                }
            }
            if (edgeHitCount >= 2 || isBoundaryPixel(bitmap.getPixel(x, textRect.centerY()))) {
                bubbleLeft = (x + 3).coerceAtMost(textRect.left)
                break
            }
            bubbleLeft = x
        }

        var bubbleRight = textRect.right
        for (x in textRect.right..maxRight step probeStep) {
            if (otherRects.any { other -> x in other.left..other.right && textRect.bottom >= other.top && textRect.top <= other.bottom }) {
                bubbleRight = (x - probeStep).coerceAtLeast(textRect.right)
                break
            }
            var edgeHitCount = 0
            for (y in sampleYs) {
                if (isBoundaryPixel(bitmap.getPixel(x, y))) {
                    edgeHitCount++
                }
            }
            if (edgeHitCount >= 2 || isBoundaryPixel(bitmap.getPixel(x, textRect.centerY()))) {
                bubbleRight = (x - 3).coerceAtLeast(textRect.right)
                break
            }
            bubbleRight = x
        }

        val sampleXs = intArrayOf(
            bubbleLeft + ((bubbleRight - bubbleLeft) * 0.20f).toInt().coerceIn(0, maxOf(1, bubbleRight - bubbleLeft)),
            bubbleLeft + ((bubbleRight - bubbleLeft) * 0.50f).toInt().coerceIn(0, maxOf(1, bubbleRight - bubbleLeft)),
            bubbleLeft + ((bubbleRight - bubbleLeft) * 0.80f).toInt().coerceIn(0, maxOf(1, bubbleRight - bubbleLeft)),
        )

        var bubbleTop = textRect.top
        for (y in textRect.top downTo minTop step probeStep) {
            if (otherRects.any { other -> y in other.top..other.bottom && bubbleRight >= other.left && bubbleLeft <= other.right }) {
                bubbleTop = (y + probeStep).coerceAtMost(textRect.top)
                break
            }
            var edgeHitCount = 0
            for (x in sampleXs) {
                if (isBoundaryPixel(bitmap.getPixel(x, y))) {
                    edgeHitCount++
                }
            }
            if (edgeHitCount >= 2 || isBoundaryPixel(bitmap.getPixel(textRect.centerX(), y))) {
                bubbleTop = (y + 3).coerceAtMost(textRect.top)
                break
            }
            bubbleTop = y
        }

        var bubbleBottom = textRect.bottom
        for (y in textRect.bottom..maxBottom step probeStep) {
            if (otherRects.any { other -> y in other.top..other.bottom && bubbleRight >= other.left && bubbleLeft <= other.right }) {
                bubbleBottom = (y - probeStep).coerceAtLeast(textRect.bottom)
                break
            }
            var edgeHitCount = 0
            for (x in sampleXs) {
                if (isBoundaryPixel(bitmap.getPixel(x, y))) {
                    edgeHitCount++
                }
            }
            if (edgeHitCount >= 2 || isBoundaryPixel(bitmap.getPixel(textRect.centerX(), y))) {
                bubbleBottom = (y - 3).coerceAtLeast(textRect.bottom)
                break
            }
            bubbleBottom = y
        }

        return android.graphics.Rect(bubbleLeft, bubbleTop, bubbleRight, bubbleBottom)
    }

    fun onFootnotes() {
        val page = (state.value.dialog as? Dialog.PageActions)?.page ?: return
        performAiAction(page, "Interactive Footnotes") { text ->
            val apiKey = shinkuPreferences.geminiApiKey().get().trim()
            val model = shinkuPreferences.geminiModel().get()
            val activeEngine = aiEngineRegistry.getActiveEngine()
            if (!activeEngine.isAvailable && apiKey.isBlank()) {
                "Please configure your AI API Key in Settings > ShinKu AI & Engines to enable Interactive Footnotes."
            } else {
                geminiVibeSearch.explainFootnotes(text, apiKey, model) { destination, prompt ->
                    authorizeRemoteContext(destination, prompt, MR.strings.remote_ai_ocr_title)
                }
            }
        }
    }

    fun onCharacterCodex() {
        val page = (state.value.dialog as? Dialog.PageActions)?.page ?: return
        val currentChapter = state.value.currentChapter
        val activeManga = currentChapter?.manga ?: manga
        performAiAction(page, "Who's Here? • Lore Codex") { text ->
            val apiKey = shinkuPreferences.geminiApiKey().get().trim()
            val model = shinkuPreferences.geminiModel().get()
            val activeEngine = aiEngineRegistry.getActiveEngine()
            if (!activeEngine.isAvailable && apiKey.isBlank()) {
                "Please configure your AI API Key in Settings > ShinKu AI & Engines to enable the Spoiler-Safe Character & Lore Codex."
            } else {
                geminiVibeSearch.explainCharacterAndLoreCodex(
                    text = text,
                    mangaTitle = activeManga?.title.orEmpty(),
                    chapterName = currentChapter?.chapter?.name.orEmpty(),
                    apiKey = apiKey,
                    model = model,
                    synopsis = activeManga?.description,
                    authorize = { destination, prompt ->
                        authorizeRemoteContext(destination, prompt, MR.strings.remote_ai_ocr_title)
                    },
                )
            }
        }
    }

    fun onAreaOcr(snapshot: android.graphics.Bitmap? = null) {
        val page = (state.value.dialog as? Dialog.PageActions)?.page
            ?: state.value.activePage
            ?: (state.value.viewer as? com.shinku.reader.ui.reader.viewer.pager.PagerViewer)?.currentPage as? ReaderPage
            ?: (state.value.viewer as? com.shinku.reader.ui.reader.viewer.webtoon.WebtoonViewer)?.currentPage as? ReaderPage
            ?: run {
                eventChannel.trySend(Event.ShowToast("No active page selected"))
                return
            }

        if (snapshot != null && !ImageUtil.isBlackOrBlank(snapshot)) {
            mutableState.update { it.copy(dialog = Dialog.AreaOcr(page, snapshot)) }
            return
        }

        if (snapshot != null) {
            logcat(LogPriority.WARN) { "Area OCR received blank or black snapshot, falling back to page decoding" }
        }

        val chapter = state.value.currentChapter
        viewModelScope.launchIO {
            mutableState.update { it.copy(dialog = Dialog.AiProcessing) }
            try {
                val stream = getPageStream(page, chapter?.pageLoader)
                    ?: throw Exception("Page image not available for OCR")
                val decoder = ImageDecoder.newInstance(stream())
                    ?: throw Exception("Failed to decode page image")
                val bitmap = try {
                    decoder.decode()
                } finally {
                    decoder.recycle()
                } ?: throw Exception("Failed to decode page image")
                if (ImageUtil.isBlackOrBlank(bitmap)) {
                    bitmap.recycle()
                    throw Exception("Decoded image content is blank")
                }
                mutableState.update { it.copy(dialog = Dialog.AreaOcr(page, bitmap)) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Area OCR Error", e.message ?: "Failed to decode page")) }
            }
        }
    }

    fun openAreaOcrWithBitmap(page: ReaderPage, bitmap: android.graphics.Bitmap) {
        mutableState.update { it.copy(dialog = Dialog.AreaOcr(page, bitmap)) }
    }

    fun applyAreaTranslationAsOverlay(
        page: ReaderPage,
        bitmap: android.graphics.Bitmap,
        cropRect: android.graphics.Rect,
        originalText: String,
        translatedText: String,
        targetLanguage: String,
        cacheKey: String,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0,
        screenCropRect: android.graphics.Rect? = null,
        sourceIdentity: String? = null,
    ) {
        areaTranslationJob?.cancel()
        areaTranslationJob = viewModelScope.launchIO {
            saveAreaTranslationOverlay(
                page, bitmap, cropRect, originalText, translatedText, targetLanguage, cacheKey,
                sourceWidth, sourceHeight, screenCropRect, sourceIdentity,
            )
        }
    }

    private suspend fun saveAreaTranslationOverlay(
        page: ReaderPage,
        bitmap: Bitmap,
        cropRect: android.graphics.Rect,
        originalText: String,
        translatedText: String,
        targetLanguage: String,
        cacheKey: String,
        sourceWidth: Int,
        sourceHeight: Int,
        screenCropRect: android.graphics.Rect?,
        sourceIdentity: String?,
    ) {
        val sWidth = if (sourceWidth > 0) sourceWidth else bitmap.width
        val sHeight = if (sourceHeight > 0) sourceHeight else bitmap.height

        val safeRect = boundedTranslationArea(cropRect, sWidth, sHeight)

        val sampleRect = screenCropRect ?: safeRect
        val sampleSafe = android.graphics.Rect(
            sampleRect.left.coerceIn(0, bitmap.width - 1),
            sampleRect.top.coerceIn(0, bitmap.height - 1),
            sampleRect.right.coerceIn(sampleRect.left + 1, bitmap.width),
            sampleRect.bottom.coerceIn(sampleRect.top + 1, bitmap.height),
        )
        val bgColor = detectBackgroundColor(bitmap, sampleSafe)
        val textColor = if (isDarkColor(bgColor)) android.graphics.Color.WHITE else android.graphics.Color.BLACK

        val newBlock = TranslatedBlock(
            originalText = originalText,
            translatedText = translatedText,
            boundingBox = safeRect,
            bubbleRect = safeRect,
            sourceWidth = sWidth,
            sourceHeight = sHeight,
            bgColor = bgColor,
            textColor = textColor,
        )

        val chapterId = page.chapter.chapter.id ?: 0L
        val currentIdentity = getPageStream(page, null)?.let { imageIdentity(it) }
        val verifiedIdentity = sourceIdentity?.takeIf { it == currentIdentity }
        val currentBlocks = if (verifiedIdentity != null && chapterId > 0L) {
            val areaKey = "${cacheKey}areas"
            val savedAreas = TranslationCache.get(chapterId, page.index, areaKey, verifiedIdentity).orEmpty()
            val updatedAreas = mergeTranslationAreas(savedAreas, listOf(newBlock))
            TranslationCache.put(chapterId, page.index, areaKey, updatedAreas, verifiedIdentity)
            val fullPage = TranslationCache.get(chapterId, page.index, cacheKey, verifiedIdentity).orEmpty()
            mergeTranslationAreas(fullPage, updatedAreas)
        } else {
            val existing = page.translationBlocks.takeIf {
                page.translationCacheKey == cacheKey && page.translationSourceIdentity == currentIdentity
            }.orEmpty()
            mergeTranslationAreas(existing, listOf(newBlock))
        }
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        page.translationLanguage = targetLanguage
        page.translationCacheKey = cacheKey
        page.translationSourceIdentity = verifiedIdentity
        page.translationBlocks = currentBlocks
        page.showTranslation = true
        shinkuPreferences.liveTranslation().set(true)

        mutableState.update { it.copy(dialog = null) }
        eventChannel.trySend(Event.TranslationOverlayReady(page))
        eventChannel.trySend(Event.ShowToast("Translation placed over selected area"))
    }

    private fun boundedTranslationArea(rect: android.graphics.Rect, width: Int, height: Int): android.graphics.Rect {
        val left = rect.left.coerceIn(0, width - 1)
        val top = rect.top.coerceIn(0, height - 1)
        return android.graphics.Rect(left, top, rect.right.coerceIn(left + 1, width), rect.bottom.coerceIn(top + 1, height))
    }

    private fun mergeTranslationAreas(
        pageBlocks: List<TranslatedBlock>,
        areas: List<TranslatedBlock>,
    ): List<TranslatedBlock> = pageBlocks.filterNot { block ->
        val bounds = block.bubbleRect ?: block.boundingBox ?: return@filterNot false
        areas.any { area ->
            val region = area.boundingBox ?: return@any false
            val intersection = android.graphics.Rect()
            if (!intersection.setIntersect(bounds, region)) return@any false
            val smallerArea = minOf(bounds.width().toFloat() * bounds.height(), region.width().toFloat() * region.height())
            smallerArea > 0 && intersection.width().toFloat() * intersection.height() / smallerArea > 0.40f
        }
    } + areas

    fun translateArea(
        page: ReaderPage,
        bitmap: android.graphics.Bitmap,
        cropRect: android.graphics.Rect,
        pageCropRect: android.graphics.Rect = cropRect,
        sourceWidth: Int = 0,
        sourceHeight: Int = 0,
        asOverlay: Boolean = true,
    ) {
        val left = cropRect.left.coerceIn(0, bitmap.width - 1)
        val top = cropRect.top.coerceIn(0, bitmap.height - 1)
        val right = cropRect.right.coerceIn(left + 1, bitmap.width)
        val bottom = cropRect.bottom.coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top

        if (width <= 0 || height <= 0) {
            eventChannel.trySend(Event.ShowToast("Invalid area selected"))
            return
        }

        val safeRect = android.graphics.Rect(left, top, right, bottom)

        manualPageTranslationJob?.cancel()
        areaTranslationJob?.cancel()
        if (batchTranslationJob?.isActive == true) cancelBatchChapterTranslation()
        areaTranslationJob = viewModelScope.launchIO {
            mutableState.update { it.copy(dialog = Dialog.AiProcessing) }
            try {
                val profile = translationProfile()
                val sourceIdentity = getPageStream(page, null)?.let { imageIdentity(it) }

                val cropped = android.graphics.Bitmap.createBitmap(bitmap, left, top, width, height)
                val ocrResults = try {
                    textRecognitionInteractor.recognizeText(cropped, profile.sourceLanguage)
                } finally {
                    cropped.recycle()
                }
                val rawText = ocrResults.joinToString("\n") { it.text }.trim()

                if (rawText.isBlank()) {
                    mutableState.update {
                        it.copy(dialog = Dialog.AiInsight("Area Translation", "No text detected in selected area."))
                    }
                    return@launchIO
                }

                val inputs = listOf(
                    com.shinku.reader.domain.source.interactor.GeminiVibeSearch.TranslationBlockInput(id = 0, text = rawText),
                )

                val pageWidth = sourceWidth.takeIf { it > 0 } ?: bitmap.width
                val pageHeight = sourceHeight.takeIf { it > 0 } ?: bitmap.height
                val region = boundedTranslationArea(pageCropRect, pageWidth, pageHeight)
                val cached = if (asOverlay && sourceIdentity != null) {
                    val chapterId = page.chapter.chapter.id ?: 0L
                    profile.cacheKeys.firstNotNullOfOrNull { key ->
                        TranslationCache.get(chapterId, page.index, "${key}areas", sourceIdentity)
                            ?.firstOrNull {
                                it.boundingBox == region && it.sourceWidth == pageWidth &&
                                    it.sourceHeight == pageHeight && it.originalText == rawText
                            }
                            ?.let { key to it.translatedText }
                    }
                } else {
                    null
                }
                val (cacheKey, translatedText) = cached ?: translateReaderBlocks(inputs, profile).let { (key, translated) ->
                    key to (translated.firstOrNull()?.text ?: rawText)
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()

                if (asOverlay) {
                    saveAreaTranslationOverlay(
                        page = page,
                        bitmap = bitmap,
                        cropRect = pageCropRect,
                        originalText = rawText,
                        translatedText = translatedText,
                        targetLanguage = profile.targetLanguage,
                        cacheKey = cacheKey,
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        screenCropRect = safeRect,
                        sourceIdentity = sourceIdentity,
                    )
                } else {
                    mutableState.update {
                        it.copy(
                            dialog = Dialog.AreaTranslationResult(
                                originalText = rawText,
                                translatedText = translatedText,
                                targetLanguage = profile.targetLanguage,
                                cacheKey = cacheKey,
                                page = page,
                                bitmap = bitmap,
                                cropRect = safeRect,
                                sourceIdentity = sourceIdentity,
                            ),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReaderTranslationFailure) {
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Translation failed • Original text", e.originalText)) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                mutableState.update {
                    it.copy(dialog = Dialog.AiInsight("Translation Error", e.message ?: "Failed to translate area"))
                }
            }
        }
    }

    fun onChapterRecap() {
        val currentChapter = state.value.currentChapter
        val currentChapterName = currentChapter?.chapter?.name ?: "Current Chapter"
        val activeManga = currentChapter?.manga ?: manga
        val mangaTitle = activeManga?.title ?: "Unknown Series"
        val currentChapterId = currentChapter?.chapter?.id

        viewModelScope.launchIO {
            mutableState.update { it.copy(dialog = Dialog.AiProcessing) }
            try {
                val apiKey = shinkuPreferences.geminiApiKey().get().trim()
                val model = shinkuPreferences.geminiModel().get()
                val activeEngine = aiEngineRegistry.getActiveEngine()
                val recap = if (!activeEngine.isAvailable && apiKey.isBlank()) {
                    "Please configure your AI API Key in Settings > ShinKu AI & Engines to enable Story So Far Recaps."
                } else {
                    // Only take chapters strictly up to the chapter currently being read to prevent spoilers/skew
                    val currentIndex = if (currentChapterId != null) {
                        chapterList.indexOfFirst { it.chapter.id == currentChapterId }
                    } else {
                        -1
                    }
                    val chaptersUpToCurrent = if (currentIndex >= 0) {
                        chapterList.take(currentIndex + 1)
                    } else {
                        chapterList
                    }
                    val readChapters = chaptersUpToCurrent
                        .filter { it.chapter.read || it.chapter.id == currentChapterId }
                        .takeLast(8)
                        .map { it.chapter.name }
                        .ifEmpty { listOf(currentChapterName) }

                    geminiVibeSearch.getChapterRecap(
                        title = mangaTitle,
                        chapterNames = readChapters,
                        apiKey = apiKey,
                        model = model,
                        synopsis = activeManga?.description,
                        author = activeManga?.author,
                        genres = activeManga?.genre,
                        originalTitle = activeManga?.ogTitle,
                        authorize = { destination, prompt ->
                            authorizeRemoteContext(destination, prompt, MR.strings.remote_ai_recap_title)
                        },
                    )
                }
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Story So Far • $currentChapterName", recap)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Recap Error", e.message ?: "Unknown error")) }
            }
        }
    }

    private inline fun <T> decodeBitmapUse(
        stream: () -> java.io.InputStream,
        block: (Bitmap) -> T,
    ): T? {
        val decoder = ImageDecoder.newInstance(stream()) ?: return null
        val bitmap = try {
            decoder.decode()
        } finally {
            decoder.recycle()
        } ?: return null
        return try {
            block(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun onPageReady(page: ReaderPage) {
        if (!readerPreferences.guidedView().get()) return

        val stream = page.stream ?: return
        val isRtl = state.value.viewer is com.shinku.reader.ui.reader.viewer.pager.R2LPagerViewer
        viewModelScope.launchIO {
            try {
                val panels = decodeBitmapUse(stream) { bitmap ->
                    panelDetectionInteractor.detectPanels(bitmap, isRtl = isRtl)
                } ?: return@launchIO
                if (panels.isNotEmpty()) {
                    eventChannel.send(Event.PanelsDetected(page, panels))
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    private fun performAiAction(page: ReaderPage, title: String, action: suspend (String) -> String) {
        if (page.status != Page.State.Ready) return
        val stream = page.stream ?: return

        viewModelScope.launchIO {
            mutableState.update { it.copy(dialog = Dialog.AiProcessing) }
            try {
                val ocrResults = decodeBitmapUse(stream) { bitmap ->
                    textRecognitionInteractor.recognizeText(
                        bitmap,
                        shinkuPreferences.translationSourceLanguage().get(),
                    )
                } ?: throw Exception("Failed to decode image")
                val fullText = ocrResults.joinToString("\n") { it.text }

                if (fullText.isBlank()) {
                    mutableState.update { it.copy(dialog = Dialog.AiInsight(title, "No text detected on page.")) }
                    return@launchIO
                }

                val result = action(fullText)
                mutableState.update { it.copy(dialog = Dialog.AiInsight(title, result)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                mutableState.update { it.copy(dialog = Dialog.AiInsight("Error", e.message ?: "Unknown error")) }
            }
        }
    }
    // SY <--

    /**
     * Sets the image of the selected page as cover and notifies the UI of the result.
     */
    fun setAsCover(useExtraPage: Boolean) {
        // SY -->
        val page = if (useExtraPage) {
            (state.value.dialog as? Dialog.PageActions)?.extraPage
        } else {
            (state.value.dialog as? Dialog.PageActions)?.page
        }
        // SY <--
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return
        val stream = page.stream ?: return

        viewModelScope.launchNonCancellable {
            val result = try {
                manga.editCover(Injekt.get(), stream())
                if (manga.isLocal() || manga.favorite) {
                    SetAsCoverResult.Success
                } else {
                    SetAsCoverResult.AddToLibraryFirst
                }
            } catch (e: Exception) {
                SetAsCoverResult.Error
            }
            eventChannel.send(Event.SetCoverResult(result))
        }
    }

    enum class SetAsCoverResult {
        Success,
        AddToLibraryFirst,
        Error,
    }

    sealed interface SaveImageResult {
        class Success(val uri: Uri) : SaveImageResult
        class Error(val error: Throwable) : SaveImageResult
    }

    /**
     * Starts the service that updates the last chapter read in sync services. This operation
     * will run in a background thread and errors are ignored.
     */
    private fun updateTrackChapterRead(readerChapter: ReaderChapter) {
        if (incognitoMode) return
        if (!trackPreferences.autoUpdateTrack().get()) return

        val manga = manga ?: return
        val context = Injekt.get<Application>()

        viewModelScope.launchNonCancellable {
            syncTrack.updateProgress(context, manga.id, readerChapter.chapter.chapter_number.toDouble())
        }
    }

    /**
     * Enqueues these [chapters] to be deleted when [deletePendingChapters] is called. The download
     * manager handles persisting them across process deaths.
     */
    private fun enqueueDeleteReadChapters(chapters: List<Chapter>, chapter: ReaderChapter) {
        if (!chapter.chapter.read) return
        val mergedManga = state.value.mergedManga
        // SY -->
        val manga = if (mergedManga.isNullOrEmpty()) {
            manga
        } else {
            mergedManga[chapter.chapter.manga_id]
        } ?: return
        // SY <--

        viewModelScope.launchNonCancellable {
            downloadManager.enqueueChaptersToDelete(chapters, manga)
        }
    }

    /**
     * Deletes all the pending chapters. This operation will run in a background thread and errors
     * are ignored.
     */
    private fun deletePendingChapters() {
        viewModelScope.launchNonCancellable {
            downloadManager.deletePendingChapters()
            tempFileManager.deleteTempFiles()
        }
    }

    @Immutable
    data class State(
        val manga: Manga? = null,
        val viewerChapters: ViewerChapters? = null,
        val bookmarked: Boolean = false,
        val isLoadingAdjacentChapter: Boolean = false,
        val currentPage: Int = -1,
        val avgPageTime: Long = 0L,

        /**
         * Viewer used to display the pages (pager, webtoon, ...).
         */
        val viewer: Viewer? = null,
        val dialog: Dialog? = null,
        val menuVisible: Boolean = false,
        @IntRange(from = -100, to = 100) val brightnessOverlayValue: Int = 0,
        val perMangaSettings: com.shinku.reader.domain.reader.PerMangaReaderSettings =
            com.shinku.reader.domain.reader.PerMangaReaderSettings(),

        // SY -->
        val currentPageText: String = "",
        val currentPanelIndex: Int = 0,
        val currentPanelCount: Int = 0,
        val meta: RaisedSearchMetadata? = null,
        val mergedManga: Map<Long, Manga>? = null,
        val ehUtilsVisible: Boolean = false,
        val lastShiftDoubleState: Boolean? = null,
        val indexPageToShift: Int? = null,
        val indexChapterToShift: Long? = null,
        val doublePages: Boolean = false,
        val dateRelativeTime: Boolean = true,
        val autoScroll: Boolean = false,
        val isAutoScrollEnabled: Boolean = false,
        val ehAutoscrollFreq: String = "",
        val coverColor: Int? = null,
        val activePage: ReaderPage? = null,
        val batchTranslationProgress: BatchTranslationProgress? = null,
        // SY <--
    ) {
        val currentChapter: ReaderChapter?
            get() = viewerChapters?.currChapter

        val totalPages: Int
            get() = currentChapter?.pages?.size ?: -1
    }

    data class BatchTranslationProgress(
        val currentPage: Int,
        val totalPages: Int,
        val translatedCount: Int,
        val requiresConsent: Boolean,
    )

    sealed interface Dialog {
        data object Loading : Dialog
        data object Settings : Dialog
        data object ReadingModeSelect : Dialog
        data object OrientationModeSelect : Dialog

        // SY -->
        data object ChapterList : Dialog
        data object ScanlatorSwitch : Dialog
        // SY <--

        data class PageActions(
            val page: ReaderPage/* SY --> */,
            val extraPage: ReaderPage? = null, /* SY <-- */
        ) : Dialog

        // SY -->
        data object AutoScrollHelp : Dialog
        data object RetryAllHelp : Dialog
        data object BoostPageHelp : Dialog
        data object AiProcessing : Dialog
        class RemoteTranslationConsent(
            val destination: String,
            val prompt: RemoteAiPrompt,
            val title: dev.icerock.moko.resources.StringResource,
        ) : Dialog {
            internal val decision = CompletableDeferred<Set<RemoteAiContext>?>()
        }
        data class AiInsight(val title: String, val content: String) : Dialog
        data object TranslationLanguageSelect : Dialog
        data class SeriesGlossary(val mangaId: Long, val glossary: TranslationGlossary) : Dialog
        data class BatchTranslation(
            val currentPage: Int,
            val totalPages: Int,
            val translatedCount: Int,
            val requiresConsent: Boolean,
        ) : Dialog
        data object TranslationOptions : Dialog
        data object BubbleInspector : Dialog
        data class AreaOcr(val page: ReaderPage, val bitmap: android.graphics.Bitmap) : Dialog
        data class AreaTranslationResult(
            val originalText: String,
            val translatedText: String,
            val targetLanguage: String,
            val cacheKey: String,
            val page: ReaderPage,
            val bitmap: android.graphics.Bitmap,
            val cropRect: android.graphics.Rect? = null,
            val sourceIdentity: String? = null,
        ) : Dialog
        // SY <--
    }

    sealed interface Event {
        data object ReloadViewerChapters : Event
        data object PageChanged : Event
        data class SetOrientation(val orientation: Int) : Event
        data class SetCoverResult(val result: SetAsCoverResult) : Event
        data class PanelsDetected(val page: ReaderPage, val panels: List<android.graphics.RectF>) : Event
        data class TranslationOverlayReady(val page: ReaderPage) : Event
        data object UpdateAllTranslations : Event

        data class SavedImage(val result: SaveImageResult) : Event
        data class ShareImage(
            val uri: Uri,
            val page: ReaderPage/* SY --> */,
            val secondPage: ReaderPage? = null, /* SY <-- */
        ) : Event
        data class CopyImage(val uri: Uri) : Event
        data class ShowSnackbar(val stringRes: StringResource) : Event
        data class ShowToast(val message: String) : Event
    }
}
