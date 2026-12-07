package com.shinku.reader.domain.extensionrepo.model

import com.shinku.reader.domain.extensionrepo.interactor.UpdateExtensionRepo
import com.shinku.reader.domain.extensionrepo.repository.ExtensionRepoRepository
import com.shinku.reader.domain.extensionrepo.service.ExtensionRepoService
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class ExtensionRepoFingerprintTest {
    @Test
    fun `hex and certificate display format normalize to the same SHA-256 fingerprint`() {
        val fingerprint = "0a94".repeat(16)
        normalizeSigningKeyFingerprint(fingerprint) shouldBe fingerprint
        normalizeSigningKeyFingerprint("  ${fingerprint.uppercase()}\t") shouldBe fingerprint
        normalizeSigningKeyFingerprint(fingerprint.uppercase().chunked(2).joinToString(":")) shouldBe fingerprint
    }

    @Test
    fun `legacy placeholders and malformed hashes cannot establish trust`() {
        normalizeSigningKeyFingerprint("NOFINGERPRINT-1") shouldBe null
        normalizeSigningKeyFingerprint("a".repeat(63)) shouldBe null
        normalizeSigningKeyFingerprint("z".repeat(64)) shouldBe null
    }

    @Test
    fun `refresh updates repository details when a legacy spelling has the same key`() = runTest {
        val repository = mockk<ExtensionRepoRepository>(relaxed = true)
        val service = mockk<ExtensionRepoService>()
        val original = ExtensionRepo("https://repo.example", "Original", null, "", "AB".repeat(32))
        val refreshed = original.copy(name = "Updated", signingKeyFingerprint = "ab".repeat(32))
        coEvery { service.fetchRepoDetails(original.baseUrl) } returns refreshed

        UpdateExtensionRepo(repository, service).await(original)

        coVerify(exactly = 1) { repository.upsertRepo(refreshed.copy(signingKeyFingerprint = original.signingKeyFingerprint)) }
    }

    @Test
    fun `refresh never switches an already pinned key`() = runTest {
        val repository = mockk<ExtensionRepoRepository>(relaxed = true)
        val service = mockk<ExtensionRepoService>()
        val original = ExtensionRepo("https://repo.example", "Original", null, "", "ab".repeat(32))
        coEvery { service.fetchRepoDetails(original.baseUrl) } returns original.copy(signingKeyFingerprint = "cd".repeat(32))

        UpdateExtensionRepo(repository, service).await(original)

        coVerify(exactly = 0) { repository.upsertRepo(any()) }
    }
}
