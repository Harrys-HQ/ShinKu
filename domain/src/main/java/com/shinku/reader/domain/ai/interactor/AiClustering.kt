package com.shinku.reader.domain.ai.interactor

import com.shinku.reader.domain.ai.model.MangaEmbedding
import com.shinku.reader.domain.library.service.LibraryPreferences
import com.shinku.reader.domain.manga.repository.MangaRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.sqrt
import kotlin.random.Random

class AiClustering(
    private val mangaRepository: MangaRepository,
    private val libraryPreferences: LibraryPreferences,
    private val getMangaEmbeddings: GetMangaEmbeddings,
) {
    data class Group(val name: String, val members: List<Member>)
    data class Member(val id: Long, val title: String)

    val hasAppliedGroups get() = mangaRepository.hasGeneratedCategories()

    suspend fun preview(): List<Group> {
        val favorites = mangaRepository.getFavorites().associateBy { it.id }
        val embeddings = getMangaEmbeddings.all()
            .filter {
                favorites[it.mangaId]?.lastMetadataUpdate == it.lastMetadataUpdate &&
                    it.embedding.all(Float::isFinite) && it.embedding.any { value -> value != 0f }
            }
            .sortedBy { it.mangaId }
            .groupBy { it.embedding.size }
            .maxByOrNull { it.value.size }?.value.orEmpty()
        if (embeddings.size < 10) return emptyList()

        val k = (sqrt(embeddings.size.toDouble()) / 2).toInt().coerceIn(3, 8)
        val clusters = kMeans(embeddings, k)
        val groups = linkedMapOf<String, MutableList<Member>>()
        clusters.forEach { cluster ->
            currentCoroutineContext().ensureActive()
            val mangaInCluster = cluster.map { favorites.getValue(it.mangaId) }
            if (mangaInCluster.isEmpty()) return@forEach

            val dominantGenre = mangaInCluster
                .flatMap { it.genre.orEmpty() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }?.key ?: "Group ${groups.size + 1}"
            groups.getOrPut("AI: $dominantGenre", ::mutableListOf)
                .addAll(mangaInCluster.map { Member(it.id, it.title) })
        }
        return groups.map { (name, members) -> Group(name, members) }
    }

    suspend fun apply(groups: List<Group>) {
        if (groups.isEmpty()) return
        val sorting = libraryPreferences.sortingMode().get()
        mangaRepository.replaceGeneratedCategories(
            groups.associate { it.name to it.members.map(Member::id) },
            sorting.type.flag or sorting.direction.flag,
        )
    }

    suspend fun undo() {
        mangaRepository.undoGeneratedCategories()
    }

    private suspend fun kMeans(embeddings: List<MangaEmbedding>, k: Int): List<List<MangaEmbedding>> {
        val context = currentCoroutineContext()
        var centroids = embeddings.shuffled(Random(0)).take(k).map { it.embedding }
        val clusters = MutableList(k) { mutableListOf<MangaEmbedding>() }

        repeat(10) { // Fixed iterations for simplicity
            clusters.forEach { it.clear() }

            // Assign to nearest centroid
            embeddings.forEach { embedding ->
                context.ensureActive()
                val nearestIndex = centroids.indices.minByOrNull { i ->
                    cosineDistance(embedding.embedding, centroids[i])
                } ?: 0
                clusters[nearestIndex].add(embedding)
            }

            // Update centroids
            centroids = clusters.mapIndexed { index, cluster ->
                if (cluster.isEmpty()) {
                    centroids[index]
                } else {
                    val dim = cluster[0].embedding.size
                    val newCentroid = FloatArray(dim)
                    cluster.forEach { emb ->
                        for (i in 0 until dim) newCentroid[i] += emb.embedding[i]
                    }
                    for (i in 0 until dim) newCentroid[i] /= cluster.size.toFloat()
                    newCentroid
                }
            }
        }
        return clusters
    }

    private fun cosineDistance(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val magnitude = sqrt(normA) * sqrt(normB)
        return if (magnitude > 0f) 1f - dot / magnitude else 1f
    }
}
