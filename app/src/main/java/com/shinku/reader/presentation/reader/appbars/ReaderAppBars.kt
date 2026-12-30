package com.shinku.reader.presentation.reader.appbars

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryShapes
import com.shinku.reader.presentation.reader.components.ChapterNavigator
import com.shinku.reader.ui.reader.setting.ReaderOrientation
import com.shinku.reader.ui.reader.setting.ReadingMode
import com.shinku.reader.ui.reader.viewer.Viewer
import com.shinku.reader.ui.reader.viewer.pager.R2LPagerViewer
import kotlinx.collections.immutable.ImmutableSet
import com.shinku.reader.presentation.core.components.material.padding

private val readerBarsSlideAnimationSpec = tween<IntOffset>(200)
private val readerBarsFadeAnimationSpec = tween<Float>(150)

// SY -->
enum class NavBarType {
    VerticalRight,
    VerticalLeft,
    Bottom,
}

@Composable
fun BoxIgnoreLayoutDirection(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val layoutDirection = LocalLayoutDirection.current
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) {
        Box(modifier) {
            CompositionLocalProvider(
                LocalLayoutDirection provides layoutDirection,
            ) {
                content()
            }
        }
    }
}
// SY <--

@Composable
fun ReaderAppBars(
    visible: Boolean,

    mangaTitle: String?,
    chapterTitle: String?,
    navigateUp: () -> Unit,
    onClickTopAppBar: () -> Unit,
    // bookmarked: Boolean,
    // onToggleBookmarked: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onOpenInBrowser: (() -> Unit)?,
    onShare: (() -> Unit)?,

    viewer: Viewer?,
    onNextChapter: () -> Unit,
    enabledNext: Boolean,
    onPreviousChapter: () -> Unit,
    enabledPrevious: Boolean,
    currentPage: Int,
    totalPages: Int,
    onPageIndexChange: (Int) -> Unit,
    onPageIndexChangeFinished: () -> Unit = {},

    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onClickSettings: () -> Unit,
    // SY -->
    isExhToolsVisible: Boolean,
    onSetExhUtilsVisibility: (Boolean) -> Unit,
    isAutoScroll: Boolean,
    isAutoScrollEnabled: Boolean,
    onToggleAutoscroll: (Boolean) -> Unit,
    autoScrollFrequency: String,
    onSetAutoScrollFrequency: (String) -> Unit,
    onClickAutoScrollHelp: () -> Unit,
    onClickRetryAll: () -> Unit,
    onClickRetryAllHelp: () -> Unit,
    onClickBoostPage: () -> Unit,
    onClickBoostPageHelp: () -> Unit,
    navBarType: NavBarType,
    onClickSwitchScanlator: (() -> Unit)? = null,
    currentPageText: String,
    enabledButtons: ImmutableSet<String>,
    currentReadingMode: ReadingMode,
    dualPageSplitEnabled: Boolean,
    doublePages: Boolean,
    onClickChapterList: () -> Unit,
    onClickPageLayout: () -> Unit,
    onClickShiftPage: () -> Unit,
    onClickTranslate: (() -> Unit)? = null,
    onLongClickTranslate: (() -> Unit)? = null,
    isTranslationActive: Boolean = false,
    // SY <--
) {
    val isRtl = viewer is R2LPagerViewer
    val backgroundColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)

    val modifierWithInsetsPadding = Modifier.systemBarsPadding()

    // SY -->
    BoxIgnoreLayoutDirection(
        Modifier.fillMaxWidth(),
    ) {
        AnimatedVisibility(
            visible = visible && navBarType == NavBarType.VerticalLeft,
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = readerBarsSlideAnimationSpec,
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = readerBarsSlideAnimationSpec,
            ),
            modifier = modifierWithInsetsPadding
                .padding(bottom = 48.dp, top = 120.dp)
                .align(Alignment.TopStart),
        ) {
            ChapterNavigator(
                isRtl = isRtl,
                onNextChapter = onNextChapter,
                enabledNext = enabledNext,
                onPreviousChapter = onPreviousChapter,
                enabledPrevious = enabledPrevious,
                currentPage = currentPage,
                totalPages = totalPages,
                onPageIndexChange = onPageIndexChange,
                onPageIndexChangeFinished = onPageIndexChangeFinished,
                isVerticalSlider = true,
                currentPageText = currentPageText,
            )
        }

        AnimatedVisibility(
            visible = visible && navBarType == NavBarType.VerticalRight,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = readerBarsSlideAnimationSpec,
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = readerBarsSlideAnimationSpec,
            ),
            modifier = modifierWithInsetsPadding
                .padding(bottom = 48.dp, top = 120.dp)
                .align(Alignment.TopEnd),
        ) {
            ChapterNavigator(
                isRtl = isRtl,
                onNextChapter = onNextChapter,
                enabledNext = enabledNext,
                onPreviousChapter = onPreviousChapter,
                enabledPrevious = enabledPrevious,
                currentPage = currentPage,
                totalPages = totalPages,
                onPageIndexChange = onPageIndexChange,
                onPageIndexChangeFinished = onPageIndexChangeFinished,
                isVerticalSlider = true,
                currentPageText = currentPageText,
            )
        }
        // SY <--
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    initialOffsetY = { -it },
                    animationSpec = readerBarsSlideAnimationSpec,
                ) + fadeIn(animationSpec = readerBarsFadeAnimationSpec),
                exit = slideOutVertically(
                    targetOffsetY = { -it },
                    animationSpec = readerBarsSlideAnimationSpec,
                ) + fadeOut(animationSpec = readerBarsFadeAnimationSpec),
            ) {
                // SY -->
                Column {
                    // SY <--
                    ReaderTopBar(
                        modifier = Modifier
                            .background(backgroundColor)
                            .clickable(onClick = onClickTopAppBar),
                        mangaTitle = mangaTitle,
                        chapterTitle = chapterTitle,
                        navigateUp = navigateUp,
                    )
                    if (onClickSwitchScanlator != null) {
                        androidx.compose.material3.TextButton(
                            onClick = onClickSwitchScanlator,
                            modifier = Modifier
                                .background(backgroundColor)
                                .fillMaxWidth(),
                        ) {
                            androidx.compose.material3.Text("Switch scanlator upload")
                        }
                    }
                    // SY -->
                    ExhUtils(
                        isVisible = isExhToolsVisible,
                        onSetExhUtilsVisibility = onSetExhUtilsVisibility,
                        backgroundColor = backgroundColor,
                        isAutoScroll = isAutoScroll,
                        isAutoScrollEnabled = isAutoScrollEnabled,
                        onToggleAutoscroll = onToggleAutoscroll,
                        autoScrollFrequency = autoScrollFrequency,
                        onSetAutoScrollFrequency = onSetAutoScrollFrequency,
                        onClickAutoScrollHelp = onClickAutoScrollHelp,
                        onClickRetryAll = onClickRetryAll,
                        onClickRetryAllHelp = onClickRetryAllHelp,
                        onClickBoostPage = onClickBoostPage,
                        onClickBoostPageHelp = onClickBoostPageHelp,
                    )
                }
                // SY <--
            }

            Spacer(modifier = Modifier.weight(1f))

            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = readerBarsSlideAnimationSpec,
                ) + fadeIn(animationSpec = readerBarsFadeAnimationSpec),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = readerBarsSlideAnimationSpec,
                ) + fadeOut(animationSpec = readerBarsFadeAnimationSpec),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    // SY -->
                    if (navBarType == NavBarType.Bottom) { // <-- SY
                        ChapterNavigator(
                            isRtl = isRtl,
                            onNextChapter = onNextChapter,
                            enabledNext = enabledNext,
                            onPreviousChapter = onPreviousChapter,
                            enabledPrevious = enabledPrevious,
                            currentPage = currentPage,
                            totalPages = totalPages,
                            onPageIndexChange = onPageIndexChange,
                            onPageIndexChangeFinished = onPageIndexChangeFinished,
                            isVerticalSlider = false,
                            currentPageText = currentPageText,
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .windowInsetsPadding(WindowInsets.navigationBars),
                        shape = SanctuaryShapes.hero,
                        color = backgroundColor,
                        border = SanctuaryBrushes.subtleBorder(),
                        tonalElevation = 6.dp,
                        shadowElevation = 12.dp,
                    ) {
                        ReaderBottomBar(
                            // SY -->
                            enabledButtons = enabledButtons,
                            // SY <--
                            readingMode = readingMode,
                            onClickReadingMode = onClickReadingMode,
                            orientation = orientation,
                            onClickOrientation = onClickOrientation,
                            cropEnabled = cropEnabled,
                            onClickCropBorder = onClickCropBorder,
                            onClickSettings = onClickSettings,
                            // SY -->
                            currentReadingMode = currentReadingMode,
                            dualPageSplitEnabled = dualPageSplitEnabled,
                            doublePages = doublePages,
                            onClickChapterList = onClickChapterList,
                            onClickWebView = onOpenInWebView,
                            onClickBrowser = onOpenInBrowser,
                            onClickShare = onShare,
                            onClickPageLayout = onClickPageLayout,
                            onClickShiftPage = onClickShiftPage,
                            onClickTranslate = onClickTranslate,
                            onLongClickTranslate = onLongClickTranslate,
                            isTranslationActive = isTranslationActive,
                            // SY <--
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MaterialTheme.padding.small, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
