package com.shinku.reader.exh.assets.ehassets.exh

import androidx.compose.ui.graphics.vector.ImageVector
import com.shinku.reader.exh.assets.ehassets.ExhGroup
import com.shinku.reader.exh.assets.ehassets.exh.assets.AllAssets
import com.shinku.reader.exh.assets.ehassets.exh.assets.Ehassets
import kotlin.collections.List as ____KtList

public object AssetsGroup

public val ExhGroup.Assets: AssetsGroup
    get() = AssetsGroup

@Suppress("ObjectPropertyName", "ktlint:standard:backing-property-naming")
private var __AllAssets: ____KtList<ImageVector>? = null

public val AssetsGroup.AllAssets: ____KtList<ImageVector>
    get() {
        if (__AllAssets != null) {
            return __AllAssets!!
        }
        __AllAssets = Ehassets.AllAssets + listOf()
        return __AllAssets!!
    }
