package com.shinku.reader.domain.extensionrepo.interactor

import com.shinku.reader.domain.extensionrepo.model.ExtensionRepo
import com.shinku.reader.domain.extensionrepo.repository.ExtensionRepoRepository
import com.shinku.reader.domain.extensionrepo.service.ExtensionRepoService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CreateExtensionRepoTest {

    private val repository = mockk<ExtensionRepoRepository>(relaxed = true)
    private val service = mockk<ExtensionRepoService>()
    private val interactor = CreateExtensionRepo(repository, service)

    @Test
    fun `returns InvalidUrl for non-HTTPS or malformed URLs`() = runTest {
        assertEquals(CreateExtensionRepo.Result.InvalidUrl, interactor.await("not a url"))
        assertEquals(CreateExtensionRepo.Result.InvalidUrl, interactor.await("http://example.com/repo"))
        coVerify(exactly = 0) { service.fetchRepoDetails(any()) }
    }

    @Test
    fun `returns RepoFetchFailed when valid HTTPS repo metadata cannot be fetched`() = runTest {
        coEvery { service.fetchRepoDetails("https://github.com/keiyoushi/extensions/raw/repo") } returns null

        val result = interactor.await("https://github.com/keiyoushi/extensions/raw/repo/index.pb")

        assertEquals(CreateExtensionRepo.Result.RepoFetchFailed, result)
    }

    @Test
    fun `normalizes index suffixes and inserts fetched repo`() = runTest {
        val repo = ExtensionRepo(
            baseUrl = "https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo",
            name = "Keiyoushi",
            shortName = "Keiyoushi",
            website = "https://keiyoushi.github.io",
            signingKeyFingerprint = "ab".repeat(32),
        )
        coEvery { service.fetchRepoDetails("https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo") } returns repo

        val result = interactor.await("https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo/index.min.json")

        assertEquals(CreateExtensionRepo.Result.Success, result)
        coVerify(exactly = 1) {
            repository.insertRepo(
                "https://cdn.jsdelivr.net/gh/keiyoushi/extensions@repo",
                "Keiyoushi",
                "Keiyoushi",
                "https://keiyoushi.github.io",
                "ab".repeat(32),
            )
        }
    }
}
