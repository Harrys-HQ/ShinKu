package com.shinku.reader.domain.release

import com.shinku.reader.domain.release.interactor.GetApplicationRelease
import com.shinku.reader.domain.release.model.Release
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppUpdateMatchingTest {

    private val releaseAssets = listOf(
        "https://github.com/Harrys-HQ/ShinKu/releases/download/v2.8.15/ShinKu-dev-arm64-v8a-release.apk",
        "https://github.com/Harrys-HQ/ShinKu/releases/download/v2.8.15/ShinKu-dev-armeabi-v7a-release.apk",
        "https://github.com/Harrys-HQ/ShinKu/releases/download/v2.8.15/ShinKu-dev-universal-release.apk",
        "https://github.com/Harrys-HQ/ShinKu/releases/download/v2.8.15/ShinKu-dev-x86-release.apk",
        "https://github.com/Harrys-HQ/ShinKu/releases/download/v2.8.15/ShinKu-dev-x86_64-release.apk",
    )

    private val release = Release(
        version = "v2.8.15",
        info = "Changelog",
        releaseLink = "https://github.com/Harrys-HQ/ShinKu/releases/tag/v2.8.15",
        assets = releaseAssets,
    )

    @Test
    fun `getDownloadLink matches exact ABI across devRelease assets and falls back to universal`() {
        assertEquals(releaseAssets[0], release.getDownloadLink(arrayOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(releaseAssets[1], release.getDownloadLink(arrayOf("armeabi-v7a", "armeabi")))
        assertEquals(releaseAssets[3], release.getDownloadLink(arrayOf("x86")))
        assertEquals(releaseAssets[4], release.getDownloadLink(arrayOf("x86_64", "x86")))
        assertEquals(releaseAssets[2], release.getDownloadLink(arrayOf("riscv64")))
    }

    @Test
    fun `isNewVersion handles semver upgrades, higher local minor version, and preview to stable`() {
        assertTrue(GetApplicationRelease.isNewVersion(false, "", "2.8.14", "v2.8.15"))
        assertFalse(GetApplicationRelease.isNewVersion(false, "", "2.8.14", "v2.8.14"))
        assertFalse(GetApplicationRelease.isNewVersion(false, "", "2.9.0", "v2.8.14"))
        assertTrue(GetApplicationRelease.isNewVersion(false, "", "2.8.13-preview.1", "v2.8.13"))
        assertTrue(GetApplicationRelease.isNewVersion(false, "", "2.8.13-preview.1", "v2.8.13-preview.2"))
        assertFalse(GetApplicationRelease.isNewVersion(false, "", "2.8.13", "v2.8.13-preview.2"))
    }
}
