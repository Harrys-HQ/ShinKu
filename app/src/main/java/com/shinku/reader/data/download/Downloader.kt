package com.shinku.reader.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import com.shinku.reader.core.common.archive.ZipWriter
import com.shinku.reader.core.common.i18n.stringResource
import com.shinku.reader.core.common.storage.extension
import com.shinku.reader.core.common.storage.openFileDescriptor
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.core.common.util.lang.launchNow
import com.shinku.reader.core.common.util.lang.withIOContext
import com.shinku.reader.core.common.util.system.ImageUtil
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.core.metadata.comicinfo.COMIC_INFO_FILE
import com.shinku.reader.core.metadata.comicinfo.ComicInfo
import com.shinku.reader.data.cache.ChapterCache
import com.shinku.reader.data.download.model.Download
import com.shinku.reader.data.library.LibraryUpdateNotifier
import com.shinku.reader.data.notification.NotificationHandler
import com.shinku.reader.domain.category.interactor.GetCategories
import com.shinku.reader.domain.chapter.model.Chapter
import com.shinku.reader.domain.chapter.model.toSChapter
import com.shinku.reader.domain.download.service.DownloadPreferences
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.model.getComicInfo
import com.shinku.reader.domain.manga.model.toSManga
import com.shinku.reader.domain.source.service.SourceManager
import com.shinku.reader.domain.source.service.SourcePreferences
import com.shinku.reader.domain.track.interactor.GetTracks
import com.shinku.reader.exh.source.isEhBasedSource
import com.shinku.reader.exh.util.DataSaver
import com.shinku.reader.exh.util.DataSaver.Companion.getImage
import com.shinku.reader.i18n.MR
import com.shinku.reader.util.storage.CbzCrypto
import com.shinku.reader.util.storage.DiskUtil
import com.shinku.reader.util.storage.DiskUtil.NOMEDIA_FILE
import com.shinku.reader.util.storage.saveTo
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import logcat.LogPriority
import nl.adaptivity.xmlutil.serialization.XML
import okhttp3.Request
import okhttp3.Response
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.util.Locale

/**
 * This class is the one in charge of downloading chapters.
 *
 * Its queue contains the list of chapters to download.
 */
@OptIn(DelicateCoroutinesApi::class)
class Downloader(
    private val context: Context,
    private val provider: DownloadProvider,
    private val cache: DownloadCache,
    private val sourceManager: SourceManager = Injekt.get(),
    private val chapterCache: ChapterCache = Injekt.get(),
    private val downloadPreferences: DownloadPreferences = Injekt.get(),
    private val xml: XML = Injekt.get(),
    private val getCategories: GetCategories = Injekt.get(),
    private val getTracks: GetTracks = Injekt.get(),
    private val handler: com.shinku.reader.data.DatabaseHandler = Injekt.get(),
    // SY -->
    private val sourcePreferences: SourcePreferences = Injekt.get(),
    // SY <--
) {

    /**
     * Store for persisting downloads across restarts.
     */
    private val store = DownloadStore(context)

    /**
     * Queue where active downloads are kept.
     */
    private val _queueState = MutableStateFlow<List<Download>>(emptyList())
    val queueState = _queueState.asStateFlow()

    private val _failedChapters = MutableStateFlow<List<FailedChapterRecord>>(emptyList())
    val failedChapters = _failedChapters.asStateFlow()

    fun clearFailedChapters() {
        _failedChapters.value = emptyList()
    }

    fun getFailedChapterIds(): Set<Long> = _failedChapters.value.map { it.chapterId }.toHashSet()

    /**
     * Notifier for the downloader state and progress.
     */
    private val notifier by lazy { DownloadNotifier(context) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runState = DownloadRunState()
    val isRunningFlow = runState.isRunning

    /**
     * Whether the downloader is running.
     */
    val isRunning: Boolean
        get() = isRunningFlow.value

    /**
     * Whether the downloader is paused
     */
    @Volatile
    var isPaused: Boolean = false

    init {
        launchNow {
            val chapters = async { store.restore() }
            addAllToQueue(chapters.await())
        }
    }

    /**
     * Starts the downloader. It doesn't do anything if it's already running or there isn't anything
     * to download.
     *
     * @return true if the downloader is started, false otherwise.
     */
    fun start(): Boolean {
        if (isRunning || queueState.value.isEmpty()) {
            return false
        }

        val pending = queueState.value.filter { it.status != Download.State.DOWNLOADED }
        if (pending.isEmpty()) {
            return false
        }

        val storageCheck = DownloadStorageGuard.checkDownloadDirectory(context, provider.findRootDirOrNull())
        if (!storageCheck.allowed) {
            notifier.onWarning("Insufficient storage space (at least 200 MB free required).")
            return false
        }

        pending.forEach { if (it.status != Download.State.QUEUE) it.status = Download.State.QUEUE }

        isPaused = false

        launchDownloaderJob()

        return true
    }

    /**
     * Stops the downloader.
     */
    fun stop(reason: String? = null) {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.ERROR }

        if (reason != null) {
            notifier.onWarning(reason)
            return
        }

        if (isPaused && queueState.value.isNotEmpty()) {
            notifier.onPaused()
        } else {
            notifier.onComplete()
        }

        isPaused = false

        DownloadJob.stop(context)
    }

    /**
     * Pauses the downloader
     */
    fun pause() {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.QUEUE }
        isPaused = true
    }

    /**
     * Removes everything from the queue.
     */
    fun clearQueue() {
        cancelDownloaderJob()

        internalClearQueue()
        notifier.dismissProgress()
    }

    /**
     * Prepares the subscriptions to start downloading.
     */
    private fun launchDownloaderJob() {
        if (isRunning) return

        runState.launch(scope) {
            val activeDownloadsFlow = combine(
                queueState,
                downloadPreferences.parallelSourceLimit().changes(),
            ) { a, b -> a to b }.transformLatest { (queue, parallelCount) ->
                while (true) {
                    val activeDownloads = queue.asSequence()
                        // Ignore completed downloads, leave them in the queue
                        .filter { it.status.value <= Download.State.DOWNLOADING.value }
                        .groupBy { it.source }
                        .toList()
                        .take(parallelCount)
                        .map { (_, downloads) -> downloads.first() }
                    emit(activeDownloads)

                    if (activeDownloads.isEmpty()) break
                    // Suspend until a download enters the ERROR state
                    val activeDownloadsErroredFlow =
                        combine(activeDownloads.map(Download::statusFlow)) { states ->
                            states.contains(Download.State.ERROR)
                        }.filter { it }
                    activeDownloadsErroredFlow.first()
                }
            }
                .distinctUntilChanged()

            // Use supervisorScope to cancel child jobs when the downloader job is cancelled
            supervisorScope {
                val downloadJobs = mutableMapOf<Download, Job>()

                activeDownloadsFlow.collectLatest { activeDownloads ->
                    val downloadJobsToStop = downloadJobs.filter { it.key !in activeDownloads }
                    downloadJobsToStop.forEach { (download, job) ->
                        job.cancel()
                        downloadJobs.remove(download)
                    }

                    val downloadsToStart = activeDownloads.filter { it !in downloadJobs }
                    downloadsToStart.forEach { download ->
                        downloadJobs[download] = launchDownloadJob(download)
                    }
                }
            }
        }
    }

    private fun CoroutineScope.launchDownloadJob(download: Download) = launchIO {
        try {
            val maxAttempts = downloadPreferences.maxChapterRetryAttempts().get().coerceIn(1, 5)
            val retryConfig = RetryPolicyConfig(maxAttempts = maxAttempts)
            var attempt = 1
            while (true) {
                downloadChapter(download)
                if (download.status == Download.State.DOWNLOADED) {
                    _failedChapters.update { list -> list.filterNot { it.chapterId == download.chapter.id } }
                    break
                }
                if (download.status != Download.State.ERROR || !DownloadRetryPolicy.shouldRetry(attempt, retryConfig)) {
                    if (download.status == Download.State.ERROR) {
                        val record = FailedChapterRecord(
                            chapterId = download.chapter.id,
                            mangaId = download.manga.id,
                            mangaTitle = download.manga.title,
                            chapterName = download.chapter.name,
                            attempts = attempt,
                            lastError = "Download failed after $attempt attempt(s)",
                            failedAtMs = System.currentTimeMillis(),
                        )
                        _failedChapters.update { list ->
                            listOf(record) + list.filterNot { it.chapterId == record.chapterId }
                        }
                    }
                    break
                }
                val backoff = DownloadRetryPolicy.computeBackoffMs(attempt, retryConfig)
                attempt++
                delay(backoff)
                download.status = Download.State.QUEUE
            }

            // Remove successful download from queue
            if (download.status == Download.State.DOWNLOADED) {
                removeFromQueue(download)
            }
            if (areAllDownloadsFinished()) {
                stop()
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            notifier.onError(e.message)
            stop()
        }
    }

    /**
     * Destroys the downloader subscriptions.
     */
    private fun cancelDownloaderJob() {
        runState.cancel()
    }

    /**
     * Creates a download object for every chapter and adds them to the downloads queue.
     *
     * @param manga the manga of the chapters to download.
     * @param chapters the list of chapters to download.
     * @param autoStart whether to start the downloader after enqueing the chapters.
     */
    fun queueChapters(manga: Manga, chapters: List<Chapter>, autoStart: Boolean) {
        if (chapters.isEmpty()) return

        val source = sourceManager.get(manga.source) as? HttpSource ?: return
        val wasEmpty = queueState.value.isEmpty()
        val chaptersToQueue = chapters.asSequence()
            // Filter out those already downloaded.
            .filter {
                provider.findChapterDir(
                    it.name,
                    it.scanlator,
                    it.url,
                    /* SY --> */ manga.ogTitle, /* SY <-- */
                    source,
                ) == null
            }
            // Add chapters to queue from the start.
            .sortedByDescending { it.sourceOrder }
            // Filter out those already enqueued.
            .filter { chapter -> queueState.value.none { it.chapter.id == chapter.id } }
            // Create a download for each one.
            .map { Download(source, manga, it) }
            .toList()

        if (chaptersToQueue.isNotEmpty()) {
            addAllToQueue(chaptersToQueue)

            // Start downloader if needed
            if (autoStart && wasEmpty) {
                val queuedDownloads = queueState.value.count { it.source !is UnmeteredSource }
                val maxDownloadsFromSource = queueState.value
                    .groupBy { it.source }
                    .filterKeys { it !is UnmeteredSource }
                    .maxOfOrNull { it.value.size }
                    ?: 0
                if (
                    queuedDownloads > DOWNLOADS_QUEUED_WARNING_THRESHOLD ||
                    maxDownloadsFromSource > CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD
                ) {
                    notifier.onWarning(
                        context.stringResource(
                            MR.strings.download_queue_size_warning,
                            context.stringResource(MR.strings.app_name),
                        ),
                        WARNING_NOTIF_TIMEOUT_MS,
                        NotificationHandler.openUrl(context, LibraryUpdateNotifier.HELP_WARNING_URL),
                    )
                }
                DownloadJob.start(context)
            }
        }
    }

    /**
     * Downloads a chapter.
     *
     * @param download the chapter to be downloaded.
     */
    private suspend fun downloadChapter(download: Download) {
        val storageCheck = DownloadStorageGuard.checkDownloadDirectory(context, provider.findRootDirOrNull())
        if (!storageCheck.allowed) {
            stop("Insufficient storage space: at least 200 MB free space is required to download chapters.")
            return
        }

        val mangaDir =
            provider.getMangaDir(/* SY --> */ download.manga.ogTitle /* SY <-- */, download.source).getOrElse { e ->
                download.status = Download.State.ERROR
                notifier.onError(e.message, download.chapter.name, download.manga.title, download.manga.id)
                return
            }

        val availSpace = DiskUtil.getAvailableStorageSpace(mangaDir)
        if (availSpace != -1L && availSpace < MIN_DISK_SPACE) {
            download.status = Download.State.ERROR
            notifier.onError(
                context.stringResource(MR.strings.download_insufficient_space),
                download.chapter.name,
                download.manga.title,
                download.manga.id,
            )
            return
        }

        val chapterDirname = provider.getChapterDirName(
            download.chapter.name,
            download.chapter.scanlator,
            download.chapter.url,
        )

        // Being stopped after the download is moved into place but before it's indexed leaves a finished download
        // on disk that is still queued, and downloading it again would save a second copy next to it
        if (mangaDir.findFile("$chapterDirname.cbz") != null || mangaDir.findFile(chapterDirname) != null) {
            mangaDir.findFile(chapterDirname + TMP_DIR_SUFFIX)?.delete()
            cache.addChapter(chapterDirname, mangaDir, download.manga)
            download.status = Download.State.DOWNLOADED
            return
        }

        val tmpDir = mangaDir.createDirectory(chapterDirname + TMP_DIR_SUFFIX)!!

        try {
            // If the page list already exists, start from the file
            val pageList = download.pages ?: run {
                val sChapter = download.chapter.toSChapter()
                var memo = sChapter.memo?.takeIf { !it.isEmpty() }
                    ?: eu.kanade.tachiyomi.source.online.ChapterMemoCache.get(download.source.id, sChapter.url)

                val needsNetworkFetch = memo == null ||
                    (memo["slug"] as? kotlinx.serialization.json.JsonPrimitive)?.content.isNullOrBlank() ||
                    (memo["number"] as? kotlinx.serialization.json.JsonPrimitive)?.content.isNullOrBlank()

                if (needsNetworkFetch) {
                    try {
                        val networkChapters = download.source.getChapterList(download.manga.toSManga())
                        networkChapters.forEach { netChapter ->
                            netChapter.memo?.let { m ->
                                eu.kanade.tachiyomi.source.online.ChapterMemoCache.put(download.source.id, netChapter.url, m)
                            }
                        }
                    } catch (t: Throwable) {
                        // ignore
                    }
                }

                sChapter.memo = eu.kanade.tachiyomi.source.online.ChapterMemoCache.ensureChapterMemo(
                    sourceId = download.source.id,
                    chapter = sChapter,
                    mangaUrl = download.manga.url,
                    mangaTitle = download.manga.ogTitle,
                    mangaMemo = download.manga.toSManga().memo,
                )

                var pages = download.source.getPageList(sChapter)

                if (pages.isEmpty()) {
                    pages = extractRscPagesFallback(download.source, download.manga, sChapter)
                }

                if (pages.isEmpty()) {
                    throw Exception(context.stringResource(MR.strings.page_list_empty_error))
                }
                // Don't trust index from source
                val reIndexedPages = pages.mapIndexed { index, page -> Page(index, page.url, page.imageUrl, page.uri) }
                download.pages = reIndexedPages
                reIndexedPages
            }

            val dataSaver = if (sourcePreferences.dataSaverDownloader().get()) {
                DataSaver(download.source, sourcePreferences)
            } else {
                DataSaver.NoOp
            }

            download.status = Download.State.DOWNLOADING

            // Start downloading images, consider we can have downloaded images already
            pageList.asFlow().flatMapMerge(concurrency = downloadPreferences.parallelPageLimit().get()) { page ->
                flow {
                    // Fetch image URL if necessary
                    if (page.imageUrl.isNullOrEmpty()) {
                        page.status = Page.State.LoadPage
                        try {
                            val resolvedUrl = if (page.url.isNotBlank()) {
                                try {
                                    download.source.getImageUrl(page)
                                } catch (e: UnsupportedOperationException) {
                                    null
                                }
                            } else {
                                null
                            }

                            if (!resolvedUrl.isNullOrEmpty()) {
                                page.imageUrl = resolvedUrl
                            } else {
                                val freshChapter = download.chapter.toSChapter().also {
                                    eu.kanade.tachiyomi.source.online.ChapterMemoCache.ensureChapterMemo(
                                        sourceId = download.source.id,
                                        chapter = it,
                                        mangaUrl = download.manga.url,
                                        mangaTitle = download.manga.ogTitle,
                                        mangaMemo = download.manga.toSManga().memo,
                                    )
                                }
                                val freshPages = download.source.getPageList(freshChapter)
                                page.imageUrl = freshPages.getOrNull(page.index)?.imageUrl
                            }
                        } catch (e: Throwable) {
                            page.status = Page.State.Error(e)
                        }
                    }

                    if (page.imageUrl?.startsWith("https://mangadex.org/data") == true) {
                        page.imageUrl = page.imageUrl?.removePrefix("https://mangadex.org")
                    }

                    withIOContext { getOrDownloadImage(page, download, tmpDir, dataSaver) }
                    emit(page)
                }
                    .flowOn(Dispatchers.IO)
            }
                .collect {
                    // Do when page is downloaded.
                    notifier.onProgressChange(download)
                }

            // Do after download completes

            if (!isDownloadSuccessful(download, tmpDir)) {
                download.status = Download.State.ERROR
                return
            }

            createComicInfoFile(
                tmpDir,
                download.manga,
                download.chapter,
                download.source,
            )

            // Only rename the directory if it's downloaded
            if (downloadPreferences.saveChaptersAsCBZ().get()) {
                archiveChapter(mangaDir, chapterDirname, tmpDir)
            } else {
                tmpDir.renameTo(chapterDirname)
            }
            cache.addChapter(chapterDirname, mangaDir, download.manga)

            DiskUtil.createNoMediaFile(tmpDir, context)

            download.status = Download.State.DOWNLOADED
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // If the page list threw, it will resume here
            logcat(LogPriority.ERROR, error)
            download.status = Download.State.ERROR
            notifier.onError(error.message, download.chapter.name, download.manga.title, download.manga.id)
        }
    }

    /**
     * Gets the image from the filesystem if it exists or downloads it otherwise.
     *
     * @param page the page to download.
     * @param download the download of the page.
     * @param tmpDir the temporary directory of the download.
     */
    private suspend fun getOrDownloadImage(page: Page, download: Download, tmpDir: UniFile, dataSaver: DataSaver) {
        // If the image URL is empty, do nothing
        if (page.imageUrl == null) {
            return
        }

        val digitCount = (download.pages?.size ?: 0).toString().length.coerceAtLeast(3)
        val filename = "%0${digitCount}d".format(Locale.ENGLISH, page.number)

        // Try to find the image file
        val imageFile = tmpDir.listFiles()?.firstOrNull {
            val name = it.name
            if (name == null || name.endsWith(".tmp")) return@firstOrNull false
            name.startsWith("$filename.") || name.startsWith("${filename}__001")
        }

        try {
            // If the image is already downloaded, do nothing. Otherwise download from network
            val file = when {
                imageFile != null -> imageFile
                chapterCache.isImageInCache(page.imageUrl!!) ->
                    copyImageFromCache(chapterCache.getImageFile(page.imageUrl!!), tmpDir, filename)

                else -> downloadImage(page, download, tmpDir, filename, dataSaver)
            }

            // When the page is ready, set page path, progress (just in case) and status
            splitTallImageIfNeeded(page, tmpDir)

            page.uri = file.uri
            page.progress = 100
            page.status = Page.State.Ready
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            // Mark this page as error and allow to download the remaining
            page.progress = 0
            page.status = Page.State.Error(e)
            notifier.onError(e.message, download.chapter.name, download.manga.title, download.manga.id)
        }
    }

    /**
     * Downloads the image from network to a file in tmpDir.
     *
     * @param page the page to download.
     * @param source the source of the page.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private suspend fun downloadImage(
        page: Page,
        download: Download,
        tmpDir: UniFile,
        filename: String,
        dataSaver: DataSaver,
    ): UniFile {
        page.status = Page.State.DownloadImage
        page.progress = 0

        val source = download.source
        val threads = downloadPreferences.downloadThreadsPerPage().get()
        return if (threads > 1 && !source.isEhBasedSource()) {
            try {
                chunkedDownload(page, download, tmpDir, filename, threads)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Chunked download failed for ${page.number}, falling back" }
                tmpDir.findFile("$filename.tmp")?.delete()
                downloadImageSingleThreaded(page, source, tmpDir, filename, dataSaver)
            }
        } else {
            downloadImageSingleThreaded(page, source, tmpDir, filename, dataSaver)
        }
    }

    private suspend fun downloadImageSingleThreaded(
        page: Page,
        source: HttpSource,
        tmpDir: UniFile,
        filename: String,
        dataSaver: DataSaver,
    ): UniFile {
        return flow {
            val file = tmpDir.findFile("$filename.tmp")
                ?: tmpDir.createFile("$filename.tmp")!!

            val response = source.getImage(page, dataSaver, file.length())
            try {
                response.body
                    .source()
                    .saveTo(
                        // If the server supports partial downloads (HTTP 206),
                        // append to the existing file.
                        // Otherwise, start from scratch and overwrite the file.
                        file.openOutputStream(response.code == 206),
                    )
                val extension = getImageExtension(response, file)
                file.renameTo("$filename.$extension")
            } catch (e: Exception) {
                response.close()
                if (response.code == 416) {
                    file.delete()
                }
                throw e
            }
            emit(file)
        }
            // Retry 3 times, waiting 2, 4 and 8 seconds between attempts.
            .retryWhen { _, attempt ->
                if (attempt < 3) {
                    delay((2L shl attempt.toInt()) * 1000)
                    if (source.isEhBasedSource()) {
                        page.imageUrl = source.getImageUrl(page)
                    }
                    true
                } else {
                    false
                }
            }
            .first()
    }

    /**
     * Copies the image from cache to file in tmpDir.
     *
     * @param cacheFile the file from cache.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private fun copyImageFromCache(cacheFile: File, tmpDir: UniFile, filename: String): UniFile {
        tmpDir.findFile("$filename.tmp")?.delete()
        val tmpFile = tmpDir.createFile("$filename.tmp")!!
        cacheFile.inputStream().use { input ->
            tmpFile.openOutputStream().use { output ->
                input.copyTo(output)
            }
        }
        val extension = ImageUtil.findImageType(cacheFile.inputStream()) ?: return tmpFile
        tmpFile.renameTo("$filename.${extension.extension}")
        cacheFile.delete()
        return tmpFile
    }

    /**
     * Returns the extension of the downloaded image from the network response, or if it's null,
     * analyze the file. If everything fails, assume it's a jpg.
     *
     * @param response the network response of the image.
     * @param file the file where the image is already downloaded.
     */
    private fun getImageExtension(response: Response, file: UniFile): String {
        val mime = response.body.contentType()?.run { if (type == "image") "image/$subtype" else null }
        return ImageUtil.getExtensionFromMimeType(mime) { file.openInputStream() }
    }

    private suspend fun chunkedDownload(
        page: Page,
        download: Download,
        tmpDir: UniFile,
        filename: String,
        threads: Int,
    ): UniFile {
        val url = page.imageUrl
            ?: if (page.url.isNotBlank()) {
                download.source.getImageUrl(page)
            } else {
                throw IllegalArgumentException("Missing image URL for page ${page.index + 1}")
            }
        val source = download.source
        val client = source.client
        val downloadId = download.chapter.id

        // 1. Check for range support
        val headRequest = Request.Builder()
            .url(url)
            .headers(source.headers)
            .head()
            .build()
        val headResponse = client.newCall(headRequest).awaitSuccess()
        val contentLength = headResponse.header("Content-Length")?.toLong() ?: -1L
        val acceptRanges = headResponse.header("Accept-Ranges") == "bytes"
        val contentType = headResponse.header("Content-Type")
        headResponse.close()

        if (contentLength <= 1024 * 512 || !acceptRanges) { // Skip for < 512KB or no range support
            return downloadImageSingleThreaded(page, source, tmpDir, filename, DataSaver.NoOp)
        }

        val file = tmpDir.findFile("$filename.tmp") ?: tmpDir.createFile("$filename.tmp")!!

        // Load existing progress if any
        val existingChunks = handler.awaitListExecutable {
            download_progressQueries.getChunkProgress(url)
        }

        val chunks = if (existingChunks.isNotEmpty() && existingChunks.size == threads) {
            existingChunks.map {
                Chunk(it.chunk_index.toInt(), it.start_byte, it.end_byte, it.bytes_downloaded, it.is_complete == 1L)
            }
        } else {
            // Clean up old progress if mismatch or new download
            handler.await { download_progressQueries.deleteByPageUrl(url) }
            val chunkSize = contentLength / threads
            (0 until threads).map { i ->
                val start = i * chunkSize
                val end = if (i == threads - 1) contentLength - 1 else (i + 1) * chunkSize - 1
                Chunk(i, start, end, 0, false)
            }
        }

        // Pre-allocate if new file
        if (file.length() == 0L) {
            file.openFileDescriptor(context, "rw").use { pfd ->
                try {
                    android.system.Os.posix_fallocate(pfd.fileDescriptor, 0, contentLength)
                } catch (e: Exception) {
                    // Ignore if not supported on the filesystem
                }
            }
        }

        val progressMap = java.util.concurrent.ConcurrentHashMap<Int, Long>()
        chunks.forEach { progressMap[it.index] = it.bytesDownloaded }

        supervisorScope {
            chunks.filter { !it.isComplete }.map { chunk ->
                async(Dispatchers.IO) {
                    val actualStart = chunk.startByte + chunk.bytesDownloaded
                    if (actualStart > chunk.endByte) return@async

                    val request = Request.Builder()
                        .url(url)
                        .headers(source.headers)
                        .addHeader("Range", "bytes=$actualStart-${chunk.endByte}")
                        .build()

                    client.newCall(request).awaitSuccess().use { res ->
                        if (res.code != 206) throw Exception("Chunk ${chunk.index} expected 206 Partial Content, got ${res.code}")

                        file.openFileDescriptor(context, "rw").use { pfd ->
                            FileOutputStream(pfd.fileDescriptor).use { outStream ->
                                val channel = outStream.channel
                                channel.position(actualStart)

                                val sourceBuffer = res.body.source()
                                val buffer = ByteArray(8192)
                                var bytesRead: Int
                                var downloadedInThisSession = 0L
                                var bytesSincePersist = 0L

                                while (sourceBuffer.read(buffer).also { bytesRead = it } != -1) {
                                    val byteBuf = java.nio.ByteBuffer.wrap(buffer, 0, bytesRead)
                                    while (byteBuf.hasRemaining()) {
                                        channel.write(byteBuf)
                                    }
                                    downloadedInThisSession += bytesRead
                                    bytesSincePersist += bytesRead
                                    val totalChunkDownloaded = chunk.bytesDownloaded + downloadedInThisSession
                                    progressMap[chunk.index] = totalChunkDownloaded

                                    // Update total progress
                                    val totalDownloaded = progressMap.values.sum()
                                    page.progress = (totalDownloaded * 100 / contentLength).toInt()

                                    // Persist chunk progress periodically
                                    if (bytesSincePersist >= 1024 * 100) { // Every 100KB
                                        bytesSincePersist = 0L
                                        handler.await {
                                            download_progressQueries.updateChunkProgress(
                                                pageUrl = url,
                                                chunkIndex = chunk.index.toLong(),
                                                downloadId = downloadId,
                                                startByte = chunk.startByte,
                                                endByte = chunk.endByte,
                                                bytesDownloaded = totalChunkDownloaded,
                                                isComplete = if (totalChunkDownloaded >= (chunk.endByte - chunk.startByte + 1)) 1L else 0L,
                                            )
                                        }
                                    }
                                }

                                // Final chunk update
                                val finalChunkDownloaded = chunk.bytesDownloaded + downloadedInThisSession
                                handler.await {
                                    download_progressQueries.updateChunkProgress(
                                        pageUrl = url,
                                        chunkIndex = chunk.index.toLong(),
                                        downloadId = downloadId,
                                        startByte = chunk.startByte,
                                        endByte = chunk.endByte,
                                        bytesDownloaded = finalChunkDownloaded,
                                        isComplete = 1L,
                                    )
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        val extension = ImageUtil.getExtensionFromMimeType(contentType) { file.openInputStream() }
        file.renameTo("$filename.$extension")

        // Clean up DB on success
        handler.await {
            download_progressQueries.deleteByPageUrl(url)
        }

        return file
    }

    private data class Chunk(
        val index: Int,
        val startByte: Long,
        val endByte: Long,
        val bytesDownloaded: Long,
        val isComplete: Boolean,
    )
    private fun splitTallImageIfNeeded(page: Page, tmpDir: UniFile) {
        if (!downloadPreferences.splitTallImages().get()) return

        try {
            val filenamePrefix = "%03d".format(Locale.ENGLISH, page.number)
            val imageFile = tmpDir.listFiles()?.firstOrNull { it.name.orEmpty().startsWith(filenamePrefix) }
                ?: error(context.stringResource(MR.strings.download_notifier_split_page_not_found, page.number))

            // If the original page was previously split, then skip
            if (imageFile.name.orEmpty().startsWith("${filenamePrefix}__")) return

            ImageUtil.splitTallImage(
                tmpDir,
                imageFile,
                filenamePrefix,
            )
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to split downloaded image" }
        }
    }

    /**
     * Checks if the download was successful.
     *
     * @param download the download to check.
     * @param tmpDir the directory where the download is currently stored.
     */
    private fun isDownloadSuccessful(
        download: Download,
        tmpDir: UniFile,
    ): Boolean {
        // Page list hasn't been initialized
        val downloadPageCount = download.pages?.size ?: return false

        // Ensure that all pages have been downloaded
        if (download.downloadedImages != downloadPageCount) {
            return false
        }

        // Ensure that the chapter folder has all the pages
        val downloadedImagesCount = tmpDir.listFiles().orEmpty().count {
            val fileName = it.name.orEmpty()
            when {
                fileName in listOf(COMIC_INFO_FILE, NOMEDIA_FILE) -> false
                fileName.endsWith(".tmp") -> false
                // Only count the first split page and not the others
                fileName.contains("__") && !fileName.endsWith("__001.jpg") -> false
                else -> true
            }
        }
        return downloadedImagesCount == downloadPageCount
    }

    /**
     * Archive the chapter pages as a CBZ.
     */
    private fun archiveChapter(
        mangaDir: UniFile,
        dirname: String,
        tmpDir: UniFile,
    ) {
        // SY -->
        val encrypt = CbzCrypto.getPasswordProtectDlPref() && CbzCrypto.isPasswordSet()
        // SY <--

        val zip = mangaDir.createFile("$dirname.cbz$TMP_DIR_SUFFIX")
            ?: throw Exception(context.stringResource(MR.strings.download_cbz_create_error))
        ZipWriter(context, zip, /* SY --> */ encrypt /* SY <-- */).use { writer ->
            tmpDir.listFiles()?.forEach { file ->
                writer.write(file)
            }
        }
        zip.renameTo("$dirname.cbz")
        tmpDir.delete()
    }

    /**
     * Creates a ComicInfo.xml file inside the given directory.
     */
    private suspend fun createComicInfoFile(
        dir: UniFile,
        manga: Manga,
        chapter: Chapter,
        source: HttpSource,
    ) {
        val categories = getCategories.await(manga.id).map { it.name.trim() }.takeUnless { it.isEmpty() }
        val sChapter = chapter.toSChapter().also {
            eu.kanade.tachiyomi.source.online.ChapterMemoCache.ensureChapterMemo(
                sourceId = source.id,
                chapter = it,
                mangaUrl = manga.url,
                mangaTitle = manga.ogTitle,
                mangaMemo = manga.toSManga().memo,
            )
        }
        val urls = getTracks.await(manga.id)
            .mapNotNull { track ->
                track.remoteUrl.takeUnless { url -> url.isBlank() }?.trim()
            }
            .plus(source.getChapterUrl(sChapter).trim())
            .distinct()

        val comicInfo = getComicInfo(
            manga,
            chapter,
            urls,
            categories,
            source.name,
        )

        // Remove the old file
        dir.findFile(COMIC_INFO_FILE)?.delete()
        dir.createFile(COMIC_INFO_FILE)!!.openOutputStream().use {
            val comicInfoString = xml.encodeToString(ComicInfo.serializer(), comicInfo)
            it.write(comicInfoString.toByteArray())
        }
    }

    /**
     * Returns true if all the queued downloads are in DOWNLOADED or ERROR state.
     */
    private fun areAllDownloadsFinished(): Boolean {
        return queueState.value.none { it.status.value <= Download.State.DOWNLOADING.value }
    }

    private fun addAllToQueue(downloads: List<Download>) {
        _queueState.update {
            downloads.forEach { download ->
                download.status = Download.State.QUEUE
            }
            store.addAll(downloads)
            it + downloads
        }
    }

    private fun removeFromQueue(download: Download) {
        _queueState.update {
            store.remove(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
            it - download
        }
    }

    private inline fun removeFromQueueIf(predicate: (Download) -> Boolean) {
        _queueState.update { queue ->
            val downloads = queue.filter { predicate(it) }
            store.removeAll(downloads)
            downloads.forEach { download ->
                if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                    download.status = Download.State.NOT_DOWNLOADED
                }
            }
            queue - downloads
        }
    }

    fun removeFromQueue(chapters: List<Chapter>) {
        val chapterIds = chapters.map { it.id }
        removeFromQueueIf { it.chapter.id in chapterIds }
    }

    fun removeFromQueue(manga: Manga) {
        removeFromQueueIf { it.manga.id == manga.id }
    }

    private fun internalClearQueue() {
        _queueState.update {
            it.forEach { download ->
                if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                    download.status = Download.State.NOT_DOWNLOADED
                }
            }
            store.clear()
            emptyList()
        }
    }

    fun updateQueue(downloads: List<Download>) {
        val wasRunning = isRunning

        if (downloads.isEmpty()) {
            clearQueue()
            stop()
            return
        }

        pause()
        internalClearQueue()
        addAllToQueue(downloads)

        if (wasRunning) {
            start()
        }
    }

    private suspend fun extractRscPagesFallback(source: eu.kanade.tachiyomi.source.Source, manga: Manga, sChapter: SChapter): List<Page> {
        val httpSource = source as? HttpSource ?: return emptyList()
        return withIOContext {
            try {
                val memo = sChapter.memo?.takeIf { !it.isEmpty() }
                    ?: eu.kanade.tachiyomi.source.online.ChapterMemoCache.get(httpSource.id, sChapter.url)
                    ?: eu.kanade.tachiyomi.source.online.ChapterMemoCache.get(sChapter.url)

                val slug = (memo?.get("slug") as? kotlinx.serialization.json.JsonPrimitive)?.content
                    ?: (manga.toSManga().memo?.get("slug") as? kotlinx.serialization.json.JsonPrimitive)?.content
                    ?: manga.url.substringAfter("-s-").substringBefore('?')

                val number = (memo?.get("number") as? kotlinx.serialization.json.JsonPrimitive)?.content
                    ?: if (sChapter.chapter_number >= 0f) {
                        if (sChapter.chapter_number % 1.0f == 0.0f) {
                            sChapter.chapter_number.toInt().toString()
                        } else {
                            sChapter.chapter_number.toString()
                        }
                    } else {
                        Regex("""(?:chapter\s*|ch\.\s*|#\s*)?(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                            .find(sChapter.name)?.groupValues?.get(1) ?: "1"
                    }

                if (slug.isBlank()) return@withIOContext emptyList()

                val chapterUrl = "${httpSource.baseUrl.trimEnd('/')}/series/comic/$slug/chapter/$number"
                val request = Request.Builder()
                    .url(chapterUrl)
                    .header("rsc", "1")
                    .headers(httpSource.headers)
                    .build()

                val response = httpSource.client.newCall(request).awaitSuccess()
                val body = response.body?.string().orEmpty()
                response.close()

                val matches = Regex("""\"imageUrl\"\s*:\s*\"([^\"]+)\"""").findAll(body)
                val urls = matches.map { it.groupValues[1] }
                    .filter { it.contains("/uploads/series/") || it.endsWith(".webp") || it.endsWith(".jpg") || it.endsWith(".png") }
                    .distinct()
                    .toList()

                if (urls.isNotEmpty()) {
                    urls.mapIndexed { index, url ->
                        val fullUrl = if (url.startsWith("http")) url else "${httpSource.baseUrl.trimEnd('/')}$url"
                        Page(index, imageUrl = fullUrl)
                    }
                } else {
                    emptyList()
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    companion object {
        const val TMP_DIR_SUFFIX = "_tmp"
        const val WARNING_NOTIF_TIMEOUT_MS = 30_000L
        const val CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 15
        private const val DOWNLOADS_QUEUED_WARNING_THRESHOLD = 30
    }
}

// Arbitrary minimum required space to start a download: 200 MB
private const val MIN_DISK_SPACE = 200L * 1024 * 1024
