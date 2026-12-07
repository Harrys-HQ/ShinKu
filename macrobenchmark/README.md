# Baseline profiles

The baseline profile for this app is located at [`app/src/main/baseline-prof.txt`](../app/src/main/baseline-prof.txt).
It contains rules that enable AOT compilation of the critical user path taken during app launch.
For more information on baseline profiles, read [this document](https://developer.android.com/studio/profile/baselineprofiles).

> Note: The baseline profile needs to be re-generated for release builds that touch code which changes app startup.

To generate the baseline profile, select the `devBenchmark` build variant and run the
`BaselineProfileGenerator` benchmark test on an AOSP Android Emulator.
Then copy the resulting baseline profile from the emulator to [`app/src/main/baseline-prof.txt`](../app/src/main/baseline-prof.txt).

## Reader frame timing

Use the benchmark APK on a physical device with a local fixture chapter of at least seven pages. In the benchmark app, finish onboarding, configure the local source, and open the fixture once to set left-to-right single-page mode with page numbers visible. Leave the chapter on page 1 and ensure its chapter row is visible when the title opens. Use the fixture's database ID, the exact chapter row text, and its page count as instrumentation arguments `readerMangaId`, `readerChapter`, and `readerPageCount`.

Run `ReaderBenchmark.openChapterAndTurnTenPages`. It opens the chapter and records frame timing and peak observed memory while advancing five pages and returning to page 1, checking each page indicator. The `ReaderBenchmark` log records the elapsed time to the first page indicator. Use a render trace to measure when the first decoded image appears. Keep the fixture, display settings, device, and build type fixed for comparisons.
