package com.shinku.reader.ui.reader.viewer.pager

import android.graphics.Color
import androidx.annotation.ColorInt
import com.shinku.reader.ui.reader.setting.ReaderPreferences
import com.shinku.reader.ui.reader.viewer.ReaderPageImageView
import com.shinku.reader.ui.reader.viewer.ViewerConfig
import com.shinku.reader.ui.reader.viewer.ViewerNavigation
import com.shinku.reader.ui.reader.viewer.navigation.DisabledNavigation
import com.shinku.reader.ui.reader.viewer.navigation.EdgeNavigation
import com.shinku.reader.ui.reader.viewer.navigation.KindlishNavigation
import com.shinku.reader.ui.reader.viewer.navigation.LNavigation
import com.shinku.reader.ui.reader.viewer.navigation.RightAndLeftNavigation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Configuration used by pager viewers.
 */
class PagerConfig(
    private val viewer: PagerViewer,
    scope: CoroutineScope,
    readerPreferences: ReaderPreferences = Injekt.get(),
) : ViewerConfig(readerPreferences, scope) {

    var theme = readerPreferences.readerTheme().get()
        private set

    var automaticBackground = false
        private set

    var dualPageSplitChangedListener: ((Boolean) -> Unit)? = null

    var splitPanels = false

    var splitPanelsAiMode = false

    var splitPanelsChangedListener: ((Boolean) -> Unit)? = null

    var reloadChapterListener: ((Boolean) -> Unit)? = null

    var imageScaleType = 1
        private set

    var imageZoomType = ReaderPageImageView.ZoomStartPosition.LEFT
        private set

    var imageCropBorders = false
        private set

    var cropBordersOverride: com.shinku.reader.domain.reader.TriStateOverride =
        com.shinku.reader.domain.reader.TriStateOverride.GLOBAL

    val effectiveCropBorders: Boolean
        get() = cropBordersOverride.resolve(imageCropBorders)

    var navigateToPan = false
        private set

    var landscapeZoom = false
        private set

    // SY -->
    var usePageTransitions = false

    var shiftDoublePage = false

    var doublePages =
        readerPreferences.pageLayout().get() == PageLayout.DOUBLE_PAGES &&
            !readerPreferences.dualPageSplitPaged().get() &&
            !readerPreferences.splitPanels().get()
        set(value) {
            field = value
            if (!value) {
                shiftDoublePage = false
            }
        }

    var invertDoublePages = false

    var autoDoublePages = readerPreferences.pageLayout().get() == PageLayout.AUTOMATIC

    @ColorInt
    var pageCanvasColor = Color.WHITE

    var centerMarginType = CenterMarginType.NONE

    // SY <--

    init {
        readerPreferences.readerTheme()
            .register(
                {
                    theme = it
                    automaticBackground = it == 3
                },
                { imagePropertyChangedListener?.invoke() },
            )

        readerPreferences.imageScaleType()
            .register({ imageScaleType = it }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.zoomStart()
            .register({ zoomTypeFromPreference(it) }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.cropBorders()
            .register({ imageCropBorders = it }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.navigateToPan()
            .register({ navigateToPan = it })

        readerPreferences.landscapeZoom()
            .register({ landscapeZoom = it }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.navigationModePager()
            .register({ navigationMode = it }, { updateNavigation(navigationMode) })

        readerPreferences.pagerNavInverted()
            .register({ tappingInverted = it }, { navigator.invertMode = it })
        readerPreferences.pagerNavInverted().changes()
            .drop(1)
            .onEach { navigationModeChangedListener?.invoke() }
            .launchIn(scope)

        readerPreferences.dualPageSplitPaged()
            .register(
                {
                    dualPageSplit = it
                    if (!autoDoublePages) {
                        doublePages = readerPreferences.pageLayout().get() == PageLayout.DOUBLE_PAGES && !it && !splitPanels
                    }
                },
                {
                    imagePropertyChangedListener?.invoke()
                    if (!autoDoublePages) {
                        doublePages = readerPreferences.pageLayout().get() == PageLayout.DOUBLE_PAGES && !it && !splitPanels
                    }
                    // doublePages was already recomputed in the assignment pass, so the
                    // previous value cannot be compared here - rejoin items unconditionally
                    // like a layout change does.
                    reloadChapterListener?.invoke(doublePages)
                    dualPageSplitChangedListener?.invoke(it)
                },
            )

        readerPreferences.splitPanels()
            .register(
                {
                    splitPanels = it
                    if (!autoDoublePages) {
                        doublePages = readerPreferences.pageLayout().get() == PageLayout.DOUBLE_PAGES && !dualPageSplit && !it
                    }
                },
                {
                    imagePropertyChangedListener?.invoke()
                    if (!autoDoublePages) {
                        doublePages = readerPreferences.pageLayout().get() == PageLayout.DOUBLE_PAGES && !dualPageSplit && !it
                    }
                    reloadChapterListener?.invoke(doublePages)
                    splitPanelsChangedListener?.invoke(it)
                },
            )

        readerPreferences.splitPanelsAiMode()
            .register(
                { splitPanelsAiMode = it },
                {
                    if (splitPanels) {
                        imagePropertyChangedListener?.invoke()
                        reloadChapterListener?.invoke(doublePages)
                        splitPanelsChangedListener?.invoke(splitPanels)
                    }
                },
            )

        readerPreferences.dualPageInvertPaged()
            .register({ dualPageInvert = it }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.dualPageRotateToFit()
            .register(
                { dualPageRotateToFit = it },
                { imagePropertyChangedListener?.invoke() },
            )

        readerPreferences.dualPageRotateToFitInvert()
            .register(
                { dualPageRotateToFitInvert = it },
                { imagePropertyChangedListener?.invoke() },
            )

        // SY -->
        val performanceMode = Injekt.get<com.shinku.reader.domain.base.BasePreferences>().performanceMode().get()
        readerPreferences.pageTransitionsPager()
            .register(
                {
                    usePageTransitions = if (performanceMode == 1) false else it
                },
                { imagePropertyChangedListener?.invoke() },
            )
        readerPreferences.readerTheme()
            .register(
                {
                    themeToColor(it)
                },
                {
                    themeToColor(it)
                    reloadChapterListener?.invoke(doublePages)
                },
            )
        readerPreferences.pageLayout()
            .register(
                {
                    autoDoublePages = it == PageLayout.AUTOMATIC
                    if (!autoDoublePages) {
                        doublePages = it == PageLayout.DOUBLE_PAGES && dualPageSplit == false
                    }
                },
                {
                    autoDoublePages = it == PageLayout.AUTOMATIC
                    if (!autoDoublePages) {
                        doublePages = it == PageLayout.DOUBLE_PAGES && dualPageSplit == false
                    }
                    reloadChapterListener?.invoke(doublePages)
                },
            )

        readerPreferences.centerMarginType()
            .register({ centerMarginType = it }, { imagePropertyChangedListener?.invoke() })

        readerPreferences.invertDoublePages()
            .register({ invertDoublePages = it && dualPageSplit == false }, { imagePropertyChangedListener?.invoke() })
        // SY <--
    }

    private fun zoomTypeFromPreference(value: Int) {
        imageZoomType = when (value) {
            // Auto
            1 -> when (viewer) {
                is L2RPagerViewer -> ReaderPageImageView.ZoomStartPosition.LEFT
                is R2LPagerViewer -> ReaderPageImageView.ZoomStartPosition.RIGHT
                else -> ReaderPageImageView.ZoomStartPosition.CENTER
            }
            // Left
            2 -> ReaderPageImageView.ZoomStartPosition.LEFT
            // Right
            3 -> ReaderPageImageView.ZoomStartPosition.RIGHT
            // Center
            4 -> ReaderPageImageView.ZoomStartPosition.CENTER
            // Off
            5 -> ReaderPageImageView.ZoomStartPosition.OFF
            else -> ReaderPageImageView.ZoomStartPosition.CENTER
        }
    }

    override var navigator: ViewerNavigation = defaultNavigation()
        set(value) {
            field = value.also { it.invertMode = this.tappingInverted }
        }

    override fun defaultNavigation(): ViewerNavigation {
        return when (viewer) {
            is VerticalPagerViewer -> LNavigation()
            else -> RightAndLeftNavigation()
        }
    }

    override fun updateNavigation(navigationMode: Int) {
        navigator = when (navigationMode) {
            0 -> defaultNavigation()
            1 -> LNavigation()
            2 -> KindlishNavigation()
            3 -> EdgeNavigation()
            4 -> RightAndLeftNavigation()
            5 -> DisabledNavigation()
            else -> defaultNavigation()
        }
        navigationModeChangedListener?.invoke()
    }

    object CenterMarginType {
        const val NONE = 0
        const val DOUBLE_PAGE_CENTER_MARGIN = 1
        const val WIDE_PAGE_CENTER_MARGIN = 2
        const val DOUBLE_AND_WIDE_CENTER_MARGIN = 3
    }

    object PageLayout {
        const val SINGLE_PAGE = 0
        const val DOUBLE_PAGES = 1
        const val AUTOMATIC = 2
    }

    fun themeToColor(theme: Int) {
        pageCanvasColor = when (theme) {
            1 -> Color.BLACK
            2 -> 0x202125
            else -> Color.WHITE
        }
    }
}
