package com.shinku.reader.macrobenchmark

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ReaderBenchmark {
    @get:Rule
    val benchmark = MacrobenchmarkRule()

    @Test
    @OptIn(ExperimentalMetricApi::class)
    fun openChapterAndTurnTenPages() {
        val arguments = InstrumentationRegistry.getArguments()
        val mangaId = arguments.getString("readerMangaId")?.toLongOrNull()
        val chapterName = arguments.getString("readerChapter")
        val pageCount = arguments.getString("readerPageCount")?.toIntOrNull()
        assumeTrue(
            "Provide readerMangaId, readerChapter, and readerPageCount (at least 7).",
            mangaId != null && !chapterName.isNullOrBlank() && pageCount != null && pageCount >= 7,
        )
        requireNotNull(mangaId)
        requireNotNull(chapterName)
        requireNotNull(pageCount)
        val openManga = Intent("com.shinku.reader.SHOW_MANGA")
            .setClassName(PACKAGE, "com.shinku.reader.ui.main.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("manga", mangaId)

        benchmark.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(FrameTimingMetric(), MemoryUsageMetric(MemoryUsageMetric.Mode.Max)),
            compilationMode = CompilationMode.Partial(),
            iterations = 5,
            setupBlock = {
                startActivityAndWait(openManga)
                check(device.wait(Until.hasObject(By.text(chapterName)), WAIT_MS)) { "Fixture chapter is not visible" }
            },
        ) {
            val openStarted = SystemClock.elapsedRealtime()
            device.findObject(By.text(chapterName)).click()
            device.awaitPage(1, pageCount)
            Log.i("ReaderBenchmark", "Chapter tap to first page indicator: ${SystemClock.elapsedRealtime() - openStarted} ms")
            for (page in 2..6) {
                device.turnPage(forward = true)
                device.awaitPage(page, pageCount)
            }
            for (page in 5 downTo 1) {
                device.turnPage(forward = false)
                device.awaitPage(page, pageCount)
            }
        }
    }

    private fun UiDevice.awaitPage(page: Int, total: Int) {
        check(wait(Until.hasObject(By.text("$page / $total")), WAIT_MS)) { "Reader did not reach page $page of $total" }
    }

    private fun UiDevice.turnPage(forward: Boolean) {
        val left = displayWidth / 4
        val right = displayWidth * 3 / 4
        val middle = displayHeight / 2
        check(swipe(if (forward) right else left, middle, if (forward) left else right, middle, 20))
    }

    private companion object {
        const val PACKAGE = "com.shinku.reader.benchmark"
        const val WAIT_MS = 10_000L
    }
}
