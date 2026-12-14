package com.shinku.reader.data.backup.models

import com.shinku.reader.domain.manga.model.MergedMangaReference
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/*
* SY merged manga backup class
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.BackupMergedMangaReference")
data class BackupMergedMangaReference(
    @EncodeDefault @ProtoNumber(1) var isInfoManga: Boolean = false,
    @EncodeDefault @ProtoNumber(2) var getChapterUpdates: Boolean = false,
    @EncodeDefault @ProtoNumber(3) var chapterSortMode: Int = 0,
    @EncodeDefault @ProtoNumber(4) var chapterPriority: Int = 0,
    @EncodeDefault @ProtoNumber(5) var downloadChapters: Boolean = false,
    @EncodeDefault @ProtoNumber(6) var mergeUrl: String = "",
    @EncodeDefault @ProtoNumber(7) var mangaUrl: String = "",
    @EncodeDefault @ProtoNumber(8) var mangaSourceId: Long = 0,
) {
    fun getMergedMangaReference(): MergedMangaReference {
        return MergedMangaReference(
            isInfoManga = isInfoManga,
            getChapterUpdates = getChapterUpdates,
            chapterSortMode = chapterSortMode,
            chapterPriority = chapterPriority,
            downloadChapters = downloadChapters,
            mergeUrl = mergeUrl,
            mangaUrl = mangaUrl,
            mangaSourceId = mangaSourceId,
            mergeId = null,
            mangaId = null,
            id = -1,
        )
    }
}

val backupMergedMangaReferenceMapper =
    {
            _: Long,
            isInfoManga: Boolean,
            getChapterUpdates: Boolean,
            chapterSortMode: Long,
            chapterPriority: Long,
            downloadChapters: Boolean,
            _: Long,
            mergeUrl: String,
            _: Long?,
            mangaUrl: String,
            mangaSourceId: Long,
        ->
        BackupMergedMangaReference(
            isInfoManga = isInfoManga,
            getChapterUpdates = getChapterUpdates,
            chapterSortMode = chapterSortMode.toInt(),
            chapterPriority = chapterPriority.toInt(),
            downloadChapters = downloadChapters,
            mergeUrl = mergeUrl,
            mangaUrl = mangaUrl,
            mangaSourceId = mangaSourceId,
        )
    }
